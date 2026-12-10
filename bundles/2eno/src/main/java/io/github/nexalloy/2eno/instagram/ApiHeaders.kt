package io.github.nexalloy.`2eno`.instagram

import android.util.Log
import io.github.nexalloy.PatcherLog
import io.github.nexalloy.hookMethod
import java.lang.reflect.Member
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Headers of Instagram's requests that are not copied to the requests of the patches. */
internal val SKIPPED_HEADERS = setOf("host", "content-length", "content-type", "accept-encoding", "connection")

private fun log(message: String) = Log.i("NexAlloy", "API headers: $message").let { }

/**
 * Header names that mark a request as the signed-in API traffic whose headers the patch reuses. Instagram holds its
 * request headers in a `Map<String, String>` field of the request (the same map Piko's LimitFeedToFollowingProfiles
 * reads), so the capture keys off one of these rather than a literal "Authorization" that a build may not carry.
 */
private val AUTH_HEADERS = setOf("authorization", "cookie", "ig-u-ds-user-id", "ig-u-rur", "x-ig-www-claim")

/**
 * The headers Instagram sends with its API requests, so the patches can call the API as the signed-in account.
 */
internal object ApiHeaders {
    @Volatile
    var headers: Map<String, String> = emptyMap()
        private set

    // The size of the fullest authenticated header set captured so far, so a later, sparser request does not replace
    // a good capture.
    @Volatile
    private var captured = 0

    private val objectFields = ConcurrentHashMap<Class<*>, List<Field>>()

    // Instagram's IGTigonAuthHandler, which gives the sign-in headers (Authorization, IG-U-DS-USER-ID, ...) of a URL.
    // Tigon adds them below the Java request, so they are not in the captured [headers].
    @Volatile
    private var authHandler: WeakReference<Any>? = null

    @Volatile
    private var authHeadersMethod: Method? = null

    /** Builds Instagram's user agent ("Instagram <version> Android (...)"), which Tigon also adds natively. */
    @Volatile
    var userAgentProvider: (() -> String?)? = null

    @Volatile
    private var userAgent: String? = null

    fun setAuthHandler(handler: Any) {
        if (authHandler?.get() === handler) return
        authHeadersMethod = authHeadersMethod ?: runCatching {
            handler.javaClass.getMethod("getAllHeaders", String::class.java).apply { isAccessible = true }
        }.onFailure { log("getAllHeaders not found: $it") }.getOrNull()
        authHandler = WeakReference(handler)
        log("auth handler captured")
    }

    /**
     * The headers for a request to [url] as the signed-in account: the captured headers of Instagram's requests, the
     * sign-in headers of the auth handler and the user agent.
     */
    fun forUrl(url: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        fun put(name: String, value: String) {
            result.keys.firstOrNull { it.equals(name, ignoreCase = true) }?.let(result::remove)
            result[name] = value
        }
        headers.forEach { (name, value) -> put(name, value) }
        val handler = authHandler?.get()
        val method = authHeadersMethod
        if (handler != null && method != null) {
            runCatching { method.invoke(handler, url) as? Map<*, *> }
                .onFailure { log("could not get the sign-in headers: $it") }
                .getOrNull()?.forEach { (name, value) -> if (name != null && value != null) put(name.toString(), value.toString()) }
        }
        val agent = userAgent ?: runCatching { userAgentProvider?.invoke() }
            .onFailure { log("could not build the user agent: $it") }.getOrNull()?.also { userAgent = it }
        agent?.let { put("User-Agent", it) }
        return result
    }

    /**
     * Reads the headers of an authenticated request among [args] (the `TigonServiceLayer.startRequest` request). The
     * headers are a `Map<String, String>` field of the request, or on some builds a list of `Name: value` / map-entry
     * header objects. The fullest set carrying an auth header is kept.
     */
    fun capture(args: Array<Any?>) {
        for (request in args) {
            request ?: continue
            for (field in objectFields(request.javaClass)) {
                val value = runCatching { field.get(request) }.getOrNull() ?: continue
                val pairs = when (value) {
                    is Map<*, *> -> value.entries.mapNotNull { pair(it.key?.toString(), it.value?.toString()) }
                    is List<*> -> value.mapNotNull(::headerPair)
                    else -> continue
                }
                if (pairs.none { it.first.lowercase() in AUTH_HEADERS }) continue
                val kept = pairs.filter { it.first.lowercase() !in SKIPPED_HEADERS }.toMap()
                if (kept.size < captured) continue
                headers = kept
                captured = kept.size
                log("captured ${kept.size} request headers: ${kept.keys.sorted().joinToString()}")
                return
            }
        }
    }

    /** A `Name: value` string, a `Name=value` string, or a map entry turned into a header pair. */
    private fun headerPair(header: Any?): Pair<String, String>? {
        header ?: return null
        if (header is Map.Entry<*, *>) return pair(header.key?.toString(), header.value?.toString())
        val text = header.toString()
        text.indexOf(": ").takeIf { it > 0 }?.let { return pair(text.substring(0, it), text.substring(it + 2)) }
        text.indexOf('=').takeIf { it > 0 }?.let { return pair(text.substring(0, it), text.substring(it + 1)) }
        return null
    }

    private fun pair(name: String?, value: String?): Pair<String, String>? =
        if (name.isNullOrEmpty() || value == null) null else name to value

    private fun objectFields(clazz: Class<*>) = objectFields.getOrPut(clazz) {
        generateSequence(clazz) { it.superclass }
            .takeWhile { it != Any::class.java }
            .flatMap { it.declaredFields.asSequence() }
            .filter { !Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
            .onEach { it.isAccessible = true }
            .toList()
    }
}

private val headerCaptureHooked = AtomicBoolean()

/**
 * Reads the headers of Instagram's API requests into [ApiHeaders] from `TigonServiceLayer.startRequest` ([methods]).
 * Hooked once, however many patches need the headers.
 * Also keeps Instagram's auth handler for [ApiHeaders.forUrl].
 */
internal fun captureApiHeaders(methods: List<Member>, classLoader: ClassLoader) {
    if (!headerCaptureHooked.compareAndSet(false, true)) return
    methods.ifEmpty { throw Exception("TigonServiceLayer.startRequest not found") }.forEach { method ->
        method.hookMethod {
            before { param ->
                try {
                    ApiHeaders.capture(param.args)
                } catch (e: Exception) {
                    PatcherLog.error(e) { "Could not read the request headers" }
                }
            }
        }
    }
    // The auth handler, kept when it is created and whenever Tigon asks it for the headers of a request.
    runCatching {
        val authHandlerClass = classLoader.loadClass(AUTH_HANDLER_CLASS)
        authHandlerClass.declaredConstructors.forEach { constructor ->
            constructor.hookMethod { after { param -> param.thisObject?.let(ApiHeaders::setAuthHandler) } }
        }
        authHandlerClass.declaredMethods.filter { it.name == "getAllHeaders" }.forEach { method ->
            method.hookMethod { before { param -> param.thisObject?.let(ApiHeaders::setAuthHandler) } }
        }
    }.onFailure { PatcherLog.error(it) { "Could not hook $AUTH_HANDLER_CLASS" } }
}

private const val AUTH_HANDLER_CLASS = "com.instagram.service.tigon.IGTigonAuthHandler"
