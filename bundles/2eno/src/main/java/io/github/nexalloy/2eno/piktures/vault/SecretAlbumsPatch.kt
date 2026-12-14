package io.github.nexalloy.`2eno`.piktures.vault

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import io.github.nexalloy.PatcherLog
import io.github.nexalloy.callMethod
import io.github.nexalloy.patch
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicReference

/** The type of the Secret Space source, whose id is 2. */
private const val SECRET_SOURCE_TYPE = 1

/** The Secret box, the default album of the Secret Space. */
private const val SECRET_BOX_TYPE = 16

/** The albums the user creates in the Secret Space. */
private const val USER_ALBUM_TYPE = 15

private class ShownAlbum(val source: Any, val album: Any)

/** `getId()` of a source. */
private val Any.connectorId get() = callMethod("getId") as Long

/** `getType()` of a source or an album. */
private val Any.connectorType get() = callMethod("getType") as Int

/** Finds and creates albums of the Secret Space with the app's own code. */
private class SecretAlbumStore(
    private val context: Context,
    private val create: Method,
    private val load: Method,
) {
    private val albums by lazy {
        create.declaringClass.constructors.single { it.parameterTypes.size == 1 }.newInstance(context)
    }

    private val groups by lazy {
        val authority = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PROVIDERS)
            .providers?.firstOrNull { it.name.endsWith(".AppProvider") }?.authority?.substringBefore(';')
        Uri.parse("content://${authority ?: context.packageName}/groups")
    }

    /** The Secret Space album named [name], created in [sourceId] next to [secretBox] when there is none. */
    fun findOrCreate(sourceId: Long, secretBox: Any, name: String): Any? {
        find(sourceId, name)?.let { id -> load.invoke(null, context.contentResolver, id)?.let { return it } }
        return create.invoke(albums, sourceId, secretBox, VaultAlbumName.creationArgument(name), null)
    }

    private fun find(sourceId: Long, name: String): Long? = context.contentResolver.query(
        groups,
        arrayOf("_id", "_displayname"),
        "_sourceid=? AND _type=?",
        arrayOf(sourceId.toString(), USER_ALBUM_TYPE.toString()),
        "_id ASC",
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            if (VaultAlbumName.matches(cursor.getString(1), name)) return@use cursor.getLong(0)
        }
        null
    }
}

val SecretSpaceAlbums = patch(
    name = "Secret Space albums",
    description = "Photos moved to the Secret Space go into a Secret Space album named after the album they come " +
        "from, created when needed, instead of the Secret box. To move a whole album, select all of its photos " +
        "and move them to the Secret Space.",
) {
    val sourceClass = classLoader.loadClass(SOURCE_CLASS)
    val albumClass = classLoader.loadClass(ALBUM_CLASS)

    // Remember the album the gallery shows when a selection action starts.
    val containers = Collections.synchronizedMap(WeakHashMap<Any, ShownAlbum>())
    val shown = AtomicReference<ShownAlbum?>()
    ::albumContainerConstructor.hookMethod {
        after { param ->
            val source = param.args.firstOrNull { sourceClass.isInstance(it) } ?: return@after
            val album = param.args.firstOrNull { albumClass.isInstance(it) } ?: return@after
            containers[param.thisObject] = ShownAlbum(source, album)
        }
    }
    ::shownAlbumContainerGetter.hookMethod {
        after { param -> param.result?.let { shown.set(containers[it]) } }
    }

    val secretAlbums = SecretAlbumStore(appContext, ::createSecretAlbumMethod.method, ::loadAlbumMethod.method)
    ::moveItemsMethod.hookMethod {
        before { param ->
            val from = param.args[0] ?: return@before
            val to = param.args[1] ?: return@before
            val destination = param.args[2] ?: return@before
            // Only "Move to Secret", which moves into the Secret box. A move the user aims at an album stays as it is.
            if (to.connectorType != SECRET_SOURCE_TYPE || destination.connectorType != SECRET_BOX_TYPE) return@before
            // Only photos of the album the gallery shows, which is no album of the Secret Space.
            val origin = shown.get() ?: return@before
            if (origin.source.connectorType == SECRET_SOURCE_TYPE) return@before
            if (origin.source.connectorId != from.connectorId) return@before
            val name = VaultAlbumName.of(origin.album.connectorType, origin.album.callMethod("getName") as String?)
                ?: return@before
            runCatching { secretAlbums.findOrCreate(to.connectorId, destination, name) }
                .onFailure { PatcherLog.error(it) { "Piktures: no Secret Space album \"$name\"" } }
                .getOrNull()?.let { param.args[2] = it }
        }
    }
}
