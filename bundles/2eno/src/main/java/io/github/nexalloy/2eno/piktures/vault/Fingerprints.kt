package io.github.nexalloy.`2eno`.piktures.vault

import io.github.nexalloy.morphe.findMethodDirect
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.result.MethodData

// Fingerprints for the Secret Space patch, checked against Piktures 2.27 (build 1062).

internal const val SOURCE_CLASS = "com.diune.common.connector.source.Source"
internal const val ALBUM_CLASS = "com.diune.common.connector.album.Album"
private const val GROUP_CLASS = "com.diune.common.connector.impl.filesystem.request.objects.Group"

/** `AlbumContainer(mediaSource, source, album, rootAlbum, filter, actionMode)`: what a gallery screen shows. */
private fun DexKitBridge.albumContainerClass() = findClass {
    matcher { usingStrings(listOf("AlbumContainer(mediaSource="), StringMatchType.Equals) }
}.single()

/** The gallery creates an album container whenever it opens an album. */
val albumContainerConstructor = findMethodDirect {
    albumContainerClass().methods.single { it.isConstructor }
}

/**
 * The getter of the album container that the gallery shows. The actions on the selected photos, such as moving them
 * to the Secret Space, read it when they start.
 */
private fun DexKitBridge.shownAlbumContainerGetterData(): MethodData {
    val containerClass = albumContainerClass().name
    return findMethod {
        matcher {
            returnType = containerClass
            paramCount = 0
        }
    }.single()
}

val shownAlbumContainerGetter = findMethodDirect { shownAlbumContainerGetterData() }

/**
 * The action mode of the photo selection, which keeps the gallery's view model. Its menu has "Move to Secret" in the
 * "More" submenu.
 */
private fun DexKitBridge.selectionActionModeClass() = findClass {
    matcher {
        addInterface("android.view.ActionMode\$Callback")
        addFieldForType(shownAlbumContainerGetterData().declaredClassName)
    }
}.single()

val selectionActionModeCreate = findMethodDirect {
    selectionActionModeClass().methods.single { it.name == "onCreateActionMode" }
}

val selectionActionClicked = findMethodDirect {
    selectionActionModeClass().methods.single { it.name == "onActionItemClicked" }
}

/**
 * Starts moving items: `(Source from, Source to, Album destination, List<String> items, Boolean copy, callback)`.
 * "Move to Secret" calls it with the Secret box, the default album of the Secret Space, as destination.
 */
val moveItemsMethod = findMethodDirect {
    findMethod {
        matcher { paramTypes(SOURCE_CLASS, SOURCE_CLASS, ALBUM_CLASS, "java.util.List", "java.lang.Boolean", null) }
    }.single()
}

/**
 * Creates an album of the Secret Space, `(long sourceId, Album parent, String name, Continuation)`. It inserts a
 * `Group(15, 0)`, the type of the albums the user creates, and does not suspend.
 */
val createSecretAlbumMethod = findMethodDirect {
    findMethod {
        matcher {
            paramTypes("long", ALBUM_CLASS, "java.lang.String", null)
            usingNumbers(15)
            addInvoke {
                declaredClass(GROUP_CLASS)
                name = "<init>"
                paramTypes("int", "long")
            }
        }
    }.single()
}

/** Loads an album of the database by its id: `static Group (ContentResolver, long id)`. */
val loadAlbumMethod = findMethodDirect {
    findMethod {
        matcher {
            usingStrings("loadGroup")
            paramTypes("android.content.ContentResolver", "long")
            returnType = GROUP_CLASS
        }
    }.single()
}
