package io.github.nexalloy.`2eno`.instagram.collections

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.Toast
import io.github.nexalloy.HookDsl
import io.github.nexalloy.IScopedHookCallback
import io.github.nexalloy.PatcherLog
import io.github.nexalloy.hookMethod
import io.github.nexalloy.patch
import io.github.nexalloy.scopedHook
import io.github.nexalloy.`2eno`.instagram.ApiHeaders
import io.github.nexalloy.`2eno`.instagram.COLLECTION_OPTIONS_MODULE
import io.github.nexalloy.`2eno`.instagram.SAVED_COLLECTION_CLASS
import io.github.nexalloy.`2eno`.instagram.captureApiHeaders
import io.github.nexalloy.`2eno`.instagram.collectionOptionsBuilderClass
import io.github.nexalloy.`2eno`.instagram.collectionOptionsMethod
import io.github.nexalloy.`2eno`.instagram.savedCollectionIdField
import io.github.nexalloy.`2eno`.instagram.savedCollectionNameField
import io.github.nexalloy.`2eno`.instagram.tigonStartRequestMethods
import io.github.nexalloy.`2eno`.instagram.userAgentMethod
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.lang.reflect.Modifier
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

private const val API = "https://i.instagram.com/api/v1/"
private const val EXPORT_LABEL = "Export links"
private const val EXPORT_FOLDER = "Instagram"

/** The type of the "All posts" collection, whose posts come from the saved feed instead of a collection feed. */
private const val ALL_POSTS_COLLECTION = "ALL_MEDIA_AUTO_COLLECTION"

/** The longest list offered to share; longer ones are only saved, as an intent cannot hold them. */
private const val MAX_SHARED_TEXT = 200_000

/** Pages fetched at most, so a broken pagination cannot loop forever. */
private const val MAX_PAGES = 500

private fun log(message: String) = Log.i("NexAlloy", "Export collection: $message").let { }

private fun activityOf(context: Context?): Activity? {
    var current = context
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

private const val SHORTCODE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

/** The shortcode of a post from its numeric id, for media without a "code". */
private fun shortcodeOf(pk: String): String? {
    var number = pk.substringBefore('_').toBigIntegerOrNull()?.takeIf { it.signum() > 0 } ?: return null
    val base = 64.toBigInteger()
    val code = StringBuilder()
    while (number.signum() > 0) {
        val (quotient, remainder) = number.divideAndRemainder(base)
        code.append(SHORTCODE_ALPHABET[remainder.toInt()])
        number = quotient
    }
    return code.reverse().toString()
}

/**
 * The link of a post of the API, `https://www.instagram.com/reel/<code>/` for reels and `/p/<code>/` otherwise.
 */
private fun linkOf(media: JSONObject): String? {
    val code = media.optString("code").takeIf { it.isNotEmpty() && it != "null" }
        ?: shortcodeOf(media.optString("pk").ifEmpty { media.optString("id") })
        ?: return null
    val path = if (media.optString("product_type") == "clips") "reel" else "p"
    return "https://www.instagram.com/$path/$code/"
}

/** Whether [json] is a post: it has a shortcode, or an id and a media type. */
private fun isMedia(json: JSONObject) =
    (json.optString("code").isNotEmpty() && (json.has("pk") || json.has("id") || json.has("media_type"))) ||
        (json.has("media_type") && (json.has("pk") || json.has("id")))

/**
 * Adds the links of the posts anywhere in [json] to [links]. The posts of a page are nested differently by the
 * endpoints ("items", "save_media_response.items", "media" of an item), so the whole response is searched; a post
 * is not searched further, so the items of a carousel are not listed on their own.
 */
private fun collectLinks(json: Any?, links: MutableSet<String>) {
    when (json) {
        is JSONObject -> {
            if (isMedia(json)) {
                linkOf(json)?.let(links::add)
                return
            }
            for (key in json.keys()) {
                if (key == "collection_info" || key == "tabs") continue
                collectLinks(json.opt(key), links)
            }
        }
        is JSONArray -> for (i in 0 until json.length()) collectLinks(json.opt(i), links)
    }
}

/**
 * The links of a collection. [complete] is false when Instagram stopped answering before the last page;
 * [responses] holds the first response of each endpoint and the failed ones, to see why.
 */
private class Export(val links: List<String>, val complete: Boolean, val responses: String)

/** How long to wait before asking again for a page Instagram failed to give. */
private val RETRY_DELAYS = listOf(2_000L, 5_000L, 10_000L)

/**
 * A page of a collection feed, retried when Instagram answers with an error ("status": "fail" or an HTTP error),
 * which it does now and then for a page of a collection, in the app too. Null when every attempt failed.
 */
private fun fetchPage(url: String, failures: StringBuilder): JSONObject? {
    for (attempt in 0..RETRY_DELAYS.size) {
        if (attempt > 0) Thread.sleep(RETRY_DELAYS[attempt - 1])
        val text = try {
            get(url, ApiHeaders.forUrl(url))
        } catch (e: IOException) {
            failures.append("\n${url.removePrefix(API)} failed: $e\n")
            continue
        }
        val body = runCatching { JSONObject(text) }.getOrNull()
        if (body != null && body.optString("status") != "fail") return body
        failures.append("\n${url.removePrefix(API)}:\n").append(text.take(2_000)).append('\n')
    }
    return null
}

/**
 * The links of all posts of a collection, fetched page by page from the collection feed with the headers of
 * Instagram's own requests. When Instagram stops giving pages of one endpoint, the next endpoint is read too and its
 * posts are added, so a page Instagram fails to give in one feed may still be read in another. [progress] is called
 * with the number of links so far after each page.
 */
private fun fetchLinks(collectionId: String, allPosts: Boolean, progress: (Int) -> Unit): Export {
    val headers = ApiHeaders.forUrl(API)
    if (headers.keys.none { it.equals("Authorization", ignoreCase = true) }) {
        throw IOException("Instagram's sign-in is not available yet. Scroll your feed for a moment and try again")
    }
    val endpoints = if (allPosts) listOf("feed/saved/all/", "feed/saved/posts/")
    else listOf("feed/collection/$collectionId/all/", "feed/collection/$collectionId/posts/", "feed/collection/$collectionId/")

    val responses = StringBuilder("Request headers: ${headers.keys.sorted()}\n")
    val links = LinkedHashSet<String>()
    for (endpoint in endpoints) {
        var maxId: String? = null
        for (page in 0 until MAX_PAGES) {
            val url = API + endpoint + (maxId?.let { "?max_id=" + URLEncoder.encode(it, "UTF-8") } ?: "")
            val body = fetchPage(url, responses)
            if (body == null) {
                log("$endpoint stopped at page ${page + 1} with ${links.size} links")
                break
            }
            if (page == 0) responses.append("\n$endpoint:\n").append(body.toString().take(20_000)).append('\n')
            val before = links.size
            collectLinks(body, links)
            if (page == 0 && links.size == before) log("$endpoint: no posts in the keys ${body.keys().asSequence().toList()}")
            progress(links.size)
            // The collection feeds ("/all/") nest the paging in "save_media_response", the others have it at the top.
            val response = body.optJSONObject("save_media_response") ?: body
            fun paging(key: String) = if (response.has(key)) response else body
            maxId = paging("next_max_id").optString("next_max_id").takeIf { it.isNotEmpty() && it != "null" }
            if (!paging("more_available").optBoolean("more_available") || maxId == null) {
                // The last page: complete, unless this endpoint gave nothing and another one may.
                if (links.isNotEmpty()) return Export(links.toList(), complete = true, responses = "")
                break
            }
            Thread.sleep(400)
        }
    }
    return Export(links.toList(), complete = false, responses = responses.toString())
}

private fun get(url: String, headers: Map<String, String>): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        val code = connection.responseCode
        if (code !in 200..299) {
            val error = runCatching { connection.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
            throw IOException("HTTP $code ${error.orEmpty().take(300)}".trim())
        }
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

/**
 * Saves [text] as a text file in Downloads/Instagram. Returns the file name, or null when it could not be saved.
 */
private fun saveText(context: Context, name: String, text: String): String? = runCatching {
    val fileName = name.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").trim().ifEmpty { "collection" } + ".txt"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_FOLDER")
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore did not create $fileName")
        resolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
    } else {
        @Suppress("DEPRECATION")
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), EXPORT_FOLDER)
        folder.mkdirs()
        File(folder, fileName).writeText(text)
    }
    fileName
}.onFailure { log("could not save the file: $it") }.getOrNull()

val ExportCollection = patch(
    name = "Export collections",
    description = "Adds \"$EXPORT_LABEL\" to the \"⋯\" menu of a saved collection. It exports the links of all " +
        "posts of the collection as a list: saved as a text file in Downloads/$EXPORT_FOLDER, copied to the " +
        "clipboard and offered to share.",
) {
    val mainHandler = Handler(Looper.getMainLooper())
    val executor = Executors.newSingleThreadExecutor { Thread(it, "NexAlloy collection export") }
    fun toast(context: Context, text: String) = mainHandler.post { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }

    // The headers of Instagram's API requests, reused for the requests of the patch.
    captureApiHeaders(::tigonStartRequestMethods.dexMethodList.map { it.getMethodInstance(classLoader) }, classLoader)
    runCatching { ::userAgentMethod.method.apply { isAccessible = true } }
        .onFailure { PatcherLog.error(it) { "User agent builder not found" } }
        .getOrNull()?.let { userAgent -> ApiHeaders.userAgentProvider = { userAgent.invoke(null, appContext) as? String } }

    val collectionClass = classLoader.loadClass(SAVED_COLLECTION_CLASS)
    val idField = ::savedCollectionIdField.field.apply { isAccessible = true }
    val nameField = ::savedCollectionNameField.field.apply { isAccessible = true }

    val builderClass = ::collectionOptionsBuilderClass.clazz
    // addItem(String label, OnClickListener), a plain row of the sheet.
    val addItem = builderClass.declaredMethods.filter { method ->
        !Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE &&
            method.parameterTypes.contentEquals(arrayOf(String::class.java, View.OnClickListener::class.java))
    }.minByOrNull { it.name }?.apply { isAccessible = true } ?: throw Exception("Collection menu row not found")

    /** The collection of the menu: a no-argument getter returning a `SavedCollection` of a field of [owner]. */
    fun collectionOf(owner: Any): Any? {
        val fields = owner.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
        for (field in fields) {
            field.isAccessible = true
            val value = field.get(owner) ?: continue
            if (collectionClass.isInstance(value)) return value
            for (getter in value.javaClass.methods) {
                if (getter.parameterCount != 0 || !collectionClass.isAssignableFrom(getter.returnType)) continue
                runCatching { getter.invoke(value) }.getOrNull()?.let { return it }
            }
        }
        return null
    }

    /**
     * Whether [collection] is "All posts": its id or the type (an enum of the collection holding the type name) is
     * [ALL_POSTS_COLLECTION].
     */
    fun isAllPosts(collection: Any, id: String): Boolean {
        if (id == ALL_POSTS_COLLECTION) return true
        return collection.javaClass.declaredFields.filter { it.type.isEnum }.any { field ->
            field.isAccessible = true
            val type = field.get(collection) ?: return@any false
            type.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
                .any { runCatching { it.isAccessible = true; it.get(type) }.getOrNull() == ALL_POSTS_COLLECTION }
        }
    }

    fun export(context: Context, collectionId: String, allPosts: Boolean, name: String) {
        val activity = activityOf(context)
        val appContext = context.applicationContext ?: context
        toast(appContext, "Exporting \"$name\"…")
        executor.execute {
            try {
                var lastReported = 0
                val export = fetchLinks(collectionId, allPosts) { count ->
                    if (count - lastReported >= 200) {
                        lastReported = count
                        toast(appContext, "$count links so far…")
                    }
                }
                val links = export.links
                if (links.isEmpty()) {
                    // Instagram's answer is saved, so it can be checked why no post was found.
                    val file = saveText(appContext, "$name (Instagram response)", export.responses)
                    toast(
                        appContext,
                        "No posts found in \"$name\"" +
                            (file?.let { ". Instagram's response was saved to Downloads/$EXPORT_FOLDER/$it" } ?: ""),
                    )
                    return@execute
                }
                val text = links.joinToString("\n", postfix = "\n")
                val file = saveText(appContext, name, text)
                // Instagram stopped giving pages before the end: what was read is exported, and its answers saved.
                val incomplete = if (export.complete) "" else {
                    saveText(appContext, "$name (Instagram response)", export.responses)
                    ". Instagram stopped loading more (like when scrolling in the app), try again later for the rest"
                }
                mainHandler.post {
                    try {
                        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(name, text))
                    } catch (e: Exception) {
                        log("could not copy: $e")
                    }
                    Toast.makeText(
                        appContext,
                        "${links.size} links copied" + (file?.let { ", saved to Downloads/$EXPORT_FOLDER/$it" } ?: "") +
                            incomplete,
                        Toast.LENGTH_LONG,
                    ).show()
                    // A very long list does not fit in an intent; it is in the file then.
                    if (text.length > MAX_SHARED_TEXT) return@post
                    val share = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, name)
                        .putExtra(Intent.EXTRA_TEXT, text)
                    val chooser = Intent.createChooser(share, name)
                    runCatching {
                        if (activity != null) activity.startActivity(chooser)
                        else appContext.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { log("could not share: $it") }
                }
                log("exported ${links.size} links of $collectionId")
            } catch (e: Exception) {
                PatcherLog.error(e) { "Could not export the collection $collectionId" }
                toast(appContext, "Export failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    val addExport: HookDsl<IScopedHookCallback>.() -> Unit = {
        after { param ->
            if (COLLECTION_OPTIONS_MODULE !in param.args) return@after
            try {
                val collection = collectionOf(outerParam.thisObject ?: return@after)
                    ?: return@after log("no collection in the menu")
                val id = idField.get(collection) as? String ?: return@after log("collection without id")
                val name = (nameField.get(collection) as? String)?.takeIf { it.isNotBlank() } ?: "Collection"
                val allPosts = isAllPosts(collection, id)
                val context = param.args.firstNotNullOfOrNull { it as? Context }
                    ?: return@after log("no context for the menu")
                addItem.invoke(param.thisObject, EXPORT_LABEL, View.OnClickListener { export(context, id, allPosts, name) })
            } catch (e: Exception) {
                PatcherLog.error(e) { "Could not add the export option" }
            }
        }
    }
    val builderConstructors = builderClass.declaredConstructors.map { it to addExport }.toTypedArray()
    ::collectionOptionsMethod.method.hookMethod(scopedHook(*builderConstructors))
}
