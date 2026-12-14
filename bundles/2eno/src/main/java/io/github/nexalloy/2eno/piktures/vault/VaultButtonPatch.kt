package io.github.nexalloy.`2eno`.piktures.vault

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import io.github.nexalloy.hookMethod
import io.github.nexalloy.patch
import java.util.Collections
import java.util.WeakHashMap

/** Whether the Secret Space is hidden from the menu: Settings, Secret Space, "Hide from menu". */
private fun Context.isSecretSpaceHidden() =
    getSharedPreferences("${packageName}_preferences", Context.MODE_PRIVATE).getBoolean("pref_secret_hidden", false)

val VaultButton = patch(
    name = "Vault button",
    description = "Puts a Vault button with a lock in the bar of the photo selection, as in the web demo. It moves " +
        "the selected photos to the Secret Space, like \"Move to Secret\" in the \"More\" menu, and is not shown " +
        "while the Secret Space is hidden from the menu.",
) {
    val context = appContext
    fun resource(name: String, type: String) = context.resources.getIdentifier(name, type, context.packageName)
        .also { if (it == 0) throw IllegalStateException("Piktures has no $type $name") }
    val moveToSecretId = resource("action_secure_unsecure", "id")
    val moveToSecretTitle = context.getString(resource("menu_secure_file", "string"))
    val lockIcon = resource("ic_ms_lock", "drawable")
    val vaultButtonId = View.generateViewId()

    // The Vault button of each "Move to Secret" item. The button shows when the app shows the item as
    // "Move to Secret": not for photos of the Secret Space itself, where the item moves them within it.
    val buttons = Collections.synchronizedMap(WeakHashMap<MenuItem, MenuItem>())
    fun update(moveToSecret: MenuItem) {
        val button = buttons[moveToSecret] ?: return
        button.isVisible = moveToSecret.isVisible &&
            moveToSecret.title?.toString() == moveToSecretTitle &&
            !context.isSecretSpaceHidden()
    }

    // The app shows "Move to Secret" once it knows the Secret Space is set up, and renames it in the Secret Space.
    val hookedItemClasses = Collections.synchronizedSet(HashSet<Class<*>>())
    fun followChanges(itemClass: Class<*>) {
        if (!hookedItemClasses.add(itemClass)) return
        listOf(
            itemClass.getMethod("setVisible", Boolean::class.javaPrimitiveType),
            itemClass.getMethod("setTitle", CharSequence::class.java),
            itemClass.getMethod("setTitle", Int::class.javaPrimitiveType),
        ).forEach { method ->
            method.hookMethod {
                after { param -> (param.thisObject as? MenuItem)?.let(::update) }
            }
        }
    }

    ::selectionActionModeCreate.hookMethod {
        after { param ->
            if (param.result != true) return@after
            val menu = param.args[1] as? Menu ?: return@after
            val moveToSecret = menu.findItem(moveToSecretId) ?: return@after
            val button = menu.add(Menu.NONE, vaultButtonId, Menu.NONE, moveToSecretTitle).apply {
                setIcon(lockIcon)
                // Like the other icons of the bar, which the app tints white.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) iconTintList = ColorStateList.valueOf(Color.WHITE)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            buttons[moveToSecret] = button
            followChanges(moveToSecret.javaClass)
            update(moveToSecret)
        }
    }

    // The button runs "Move to Secret": the app gets its item, with the PIN and the Secret Space checks it does.
    ::selectionActionClicked.hookMethod {
        before { param ->
            val item = param.args[1] as? MenuItem ?: return@before
            if (item.itemId != vaultButtonId) return@before
            val moveToSecret = (param.args[0] as? ActionMode)?.menu?.findItem(moveToSecretId)
            if (moveToSecret == null || !item.isVisible) {
                param.result = true
                return@before
            }
            param.args[1] = moveToSecret
        }
    }
}
