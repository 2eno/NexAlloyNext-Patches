package io.github.nexalloy.`2eno`.instagram

import io.github.nexalloy.morphe.Opcode
import io.github.nexalloy.morphe.findClassDirect
import io.github.nexalloy.morphe.findFieldDirect
import io.github.nexalloy.morphe.findMethodDirect
import io.github.nexalloy.morphe.findMethodListDirect
import io.github.nexalloy.morphe.opcodeEnum
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.result.FieldData
import java.lang.reflect.Modifier

// Fingerprints for the stealth follow and collection export patches, checked against Instagram 447.0.0.55.81.

internal const val USER_SESSION_CLASS = "com.instagram.common.session.UserSession"
internal const val REEL_RESPONSE_ITEM = "com.instagram.model.reels.ReelResponseItem"

/**
 * Adds the reels of a story tray response to the reel store, the reels the story tray shows. It logs the systrace
 * section "ReelStore.maybeAddNewTrayReelResponseItemIntfs".
 */
val reelStoreAddTrayReelsMethod = findMethodDirect {
    findMethod {
        matcher { usingStrings(listOf("ReelStore.maybeAddNewTrayReelResponseItemIntfs"), StringMatchType.Equals) }
    }.single()
}

/**
 * Parses a reel (`ReelResponseItem`) from JSON. The parser class also writes a reel to JSON with a
 * `(JsonGenerator, ReelResponseItem)` method, so it is found by that method.
 */
val reelResponseParserMethod = findMethodDirect {
    findMethod {
        matcher {
            returnType = "void"
            paramTypes(null, REEL_RESPONSE_ITEM)
        }
    }.mapNotNull { it.declaredClass }.distinctBy { it.name }
        .flatMap { it.methods }
        .single { it.name == "unsafeParseFromJson" }
}

/**
 * Static methods creating the JSON parser `unsafeParseFromJson` reads, from a string. There may be a few, the patch
 * uses whichever one works.
 */
val jsonParserFromStringMethods = findMethodListDirect {
    val parserClass = findMethod {
        matcher {
            returnType = "void"
            paramTypes(null, REEL_RESPONSE_ITEM)
        }
    }.mapNotNull { it.declaredClass }.distinctBy { it.name }
        .flatMap { it.methods }
        .single { it.name == "unsafeParseFromJson" }
        .paramTypeNames.single()
    findMethod {
        matcher {
            returnType = parserClass
            paramTypes("java.lang.String")
        }
    }.filter { Modifier.isStatic(it.modifiers) }
}

/**
 * Maps a user's friendship status to a `Map<String, Boolean>` with the keys "following", "followed_by",
 * "blocking" and "incoming_request", like Piko's user friendship status decoder. Used to hide the stealth follow
 * button when the user already follows the account normally.
 */
val friendshipStatusMapMethod = findMethodDirect {
    findMethod {
        matcher {
            returnType = "java.util.Map"
            usingStrings(listOf("blocking", "followed_by", "following", "incoming_request"), StringMatchType.Equals)
        }
    }.single { Modifier.isStatic(it.modifiers) }
}

/**
 * Whether a user is private, the no-argument `Boolean` getter of `User` reading the "is_private" column of the live
 * tree. It is found by the hash of that column (`"is_private".hashCode()`), so the obfuscated name does not matter.
 * Used to show the stealth follow button only for public accounts, whose stories can be fetched.
 */
val userIsPrivateMethod = findMethodDirect {
    findMethod {
        matcher {
            declaredClass("com.instagram.user.model.User")
            returnType = "java.lang.Boolean"
            paramCount = 0
            usingNumbers(1185812334)
        }
    }.single()
}

/**
 * The no-argument `String` getters of `User` that read a numeric id column of the live tree, found by the hash of
 * the column name ("pk", "id" or "strong_id__") like [userIsPrivateMethod]. The reliable source of the numeric user
 * id (pk). This is a list rather than a single method, so it never fails the patch when a build matches none of the
 * hashes or several getters; the stealth follow patch validates and falls back to a heuristic.
 */
val userIdGetterMethods = findMethodListDirect {
    listOf("pk".hashCode(), "id".hashCode(), "strong_id__".hashCode()).flatMap { hash ->
        findMethod {
            matcher {
                declaredClass("com.instagram.user.model.User")
                returnType = "java.lang.String"
                paramCount = 0
                usingNumbers(hash)
            }
        }
    }.distinctBy { it.descriptor }
}

/**
 * The request dispatcher of Instagram, so the patch can read the headers of the app's own API requests.
 */
val tigonStartRequestMethods = findMethodListDirect {
    findMethod {
        matcher {
            declaredClass("com.instagram.api.tigon.TigonServiceLayer")
            name = "startRequest"
        }
    }
}

/**
 * Adds the buttons below the expanded profile picture (Follow, Share profile, Copy link, QR code):
 * `(ViewGroup bar, UserSession, List actions, boolean, boolean)`, inflating a view for each action between spaces.
 */
val profilePictureActionsMethod = findMethodDirect {
    findMethod {
        matcher {
            returnType = "void"
            paramTypes("android.view.ViewGroup", USER_SESSION_CLASS, "java.util.List", "boolean", "boolean")
            addInvoke {
                declaredClass("android.view.LayoutInflater")
                name = "inflate"
            }
            addInvoke {
                declaredClass("android.widget.Space")
                name = "<init>"
            }
        }
    }.single()
}

/**
 * A button below the expanded profile picture, created with `(String label, Function0 onClick, int icon, boolean)`.
 */
val profilePictureActionConstructor = findMethodDirect {
    findMethod {
        matcher {
            returnType = "void"
            paramTypes("android.view.ViewGroup", USER_SESSION_CLASS, "java.util.List", "boolean", "boolean")
            addInvoke {
                declaredClass("android.view.LayoutInflater")
                name = "inflate"
            }
            addInvoke {
                declaredClass("android.widget.Space")
                name = "<init>"
            }
        }
    }.single().instructions.mapNotNull { it.classRef }.distinctBy { it.name }
        .flatMap { it.methods }
        .single {
            it.isConstructor && it.paramTypeNames ==
                listOf("java.lang.String", "kotlin.jvm.functions.Function0", "int", "boolean")
        }
}

internal const val SAVED_COLLECTION_CLASS = "com.instagram.save.model.SavedCollection"

/** The module name of the "⋯" menu of a saved collection. */
internal const val COLLECTION_OPTIONS_MODULE = "SavedCollectionOptionsActionSheet"

private fun DexKitBridge.collectionOptionsMethodData() = findMethod {
    matcher { usingStrings(listOf(COLLECTION_OPTIONS_MODULE), StringMatchType.Equals) }
}.single()

/**
 * Shows the "⋯" menu of a saved collection (Edit collection, Select, Delete collection, ...), a bottom sheet with
 * the module name [COLLECTION_OPTIONS_MODULE].
 */
val collectionOptionsMethod = findMethodDirect { collectionOptionsMethodData() }

/**
 * The builder of that bottom sheet, the class created right after the module name. It is created with
 * `(Context, session, String moduleName)`.
 */
val collectionOptionsBuilderClass = findClassDirect {
    val instructions = collectionOptionsMethodData().instructions
    val module = instructions.indexOfFirst { it.string == COLLECTION_OPTIONS_MODULE }
    instructions.drop(module + 1).first { it.opcodeEnum == Opcode.NEW_INSTANCE }.classRef!!
}

/**
 * The `String` field of `SavedCollection` the JSON writer of a collection writes as [key], the field read last
 * before the key.
 */
private fun DexKitBridge.savedCollectionStringField(key: String): FieldData {
    val writer = findMethod {
        matcher {
            returnType = "void"
            paramTypes(null, SAVED_COLLECTION_CLASS)
            usingStrings(listOf("collection_id", "collection_name"), StringMatchType.Equals)
        }
    }.single()
    val instructions = writer.instructions
    val keyIndex = instructions.indexOfFirst { it.string == key }
    return instructions.take(keyIndex).last { instruction ->
        instruction.fieldRef?.let { it.declaredClassName == SAVED_COLLECTION_CLASS && it.typeName == "java.lang.String" } == true
    }.fieldRef!!
}

/** The id of a saved collection. */
val savedCollectionIdField = findFieldDirect { savedCollectionStringField("collection_id") }

/** The name of a saved collection. */
val savedCollectionNameField = findFieldDirect { savedCollectionStringField("collection_name") }

/**
 * Builds Instagram's user agent, `Instagram <version> Android (<sdk>/<release>; <dpi>dpi; <w>x<h>; ...)`, from a
 * `Context`. Tigon adds it natively, so the patches add it to their own requests.
 */
val userAgentMethod = findMethodDirect {
    findMethod {
        matcher {
            returnType = "java.lang.String"
            paramTypes("android.content.Context")
            usingStrings(listOf("%sdpi; %sx%s", "%s %s Android %s"), StringMatchType.Equals)
        }
    }.single()
}
