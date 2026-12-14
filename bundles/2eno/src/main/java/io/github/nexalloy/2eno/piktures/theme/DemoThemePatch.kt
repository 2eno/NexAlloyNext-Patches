package io.github.nexalloy.`2eno`.piktures.theme

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.TypedArray
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import io.github.nexalloy.`2eno`.piktures.colorSchemeConstructor
import io.github.nexalloy.`2eno`.piktures.navigationItemColorsConstructors
import io.github.nexalloy.`2eno`.piktures.pikturesColorsConstructor
import io.github.nexalloy.hookMethod
import io.github.nexalloy.patch

private val Resources.demoTheme
    get() = DemoPalette.theme(
        configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    )

/**
 * The color resources of the screens built with views. They hold the same colors as `PikturesColors`, with
 * values for the light and the night theme.
 */
private val colorResources = mapOf<String, (ThemeColors) -> Int>(
    "page_background" to { it.background },
    "surface_raised" to { it.surface2 },
    "surface_container" to { it.surface },
    "outline_subtle" to { it.outline },
    "on_page" to { it.text },
    "on_page_secondary" to { it.textSecondary },
    "on_page_muted" to { it.text2 },
    "on_page_tertiary" to { it.text3 },
    "accent_on_page" to { it.brand },
    "error_on_page" to { it.danger },
    "theme_status_bar" to { it.background },
    "theme_surface" to { it.background },
    "color_22c384" to { it.brand },
)

val DemoTheme = patch(
    name = "Demo theme",
    description = "Gives the light and the dark theme the colors of the Piktures web demo: " +
        "deeper blacks or a white page, gray cards and the green of the demo.",
) {
    // The palette of the Compose screens, one for the light and one for the dark theme.
    ::pikturesColorsConstructor.hookMethod {
        before { DemoPalette.applyToPikturesColors(it.args) }
    }

    // The Material 3 color scheme of the Compose screens, used by components such as dialogs, menus and switches.
    ::colorSchemeConstructor.hookMethod {
        before { DemoPalette.applyToColorScheme(it.args) }
    }

    // The tabs of the bottom bar, and of the side bar in landscape: a subtle pill for the selected tab, as in the demo.
    ::navigationItemColorsConstructors.dexMethodList.forEach {
        it.hookMethod {
            before { param -> DemoPalette.applyToNavigationItemColors(param.args) }
        }
    }

    // The color resources, used by the screens built with views, such as the settings, and by colorResource().
    val resourceColors = HashMap<Int, (ThemeColors) -> Int>()
    colorResources.forEach { (name, color) ->
        val id = appContext.resources.getIdentifier(name, "color", appContext.packageName)
        if (id != 0) resourceColors[id] = color
    }

    fun Resources.demoColor(id: Int) = resourceColors[id]?.invoke(demoTheme)

    fun TypedArray.demoColor(index: Int) = resourceColors[getResourceId(index, 0)]?.invoke(resources.demoTheme)

    Resources::class.java.getMethod("getColor", Int::class.java, Resources.Theme::class.java).hookMethod {
        after { param ->
            (param.thisObject as Resources).demoColor(param.args[0] as Int)?.let { param.result = it }
        }
    }
    Resources::class.java.getMethod("getColorStateList", Int::class.java, Resources.Theme::class.java).hookMethod {
        after { param ->
            (param.thisObject as Resources).demoColor(param.args[0] as Int)?.let {
                param.result = ColorStateList.valueOf(it)
            }
        }
    }
    // Window and view backgrounds that are a color resource.
    Resources::class.java.getMethod("getDrawable", Int::class.java, Resources.Theme::class.java).hookMethod {
        after { param ->
            if (param.result !is ColorDrawable) return@after
            (param.thisObject as Resources).demoColor(param.args[0] as Int)?.let { param.result = ColorDrawable(it) }
        }
    }
    TypedArray::class.java.getMethod("getColor", Int::class.java, Int::class.java).hookMethod {
        after { param ->
            (param.thisObject as TypedArray).demoColor(param.args[0] as Int)?.let { param.result = it }
        }
    }
    TypedArray::class.java.getMethod("getColorStateList", Int::class.java).hookMethod {
        after { param ->
            (param.thisObject as TypedArray).demoColor(param.args[0] as Int)?.let {
                param.result = ColorStateList.valueOf(it)
            }
        }
    }
    TypedArray::class.java.getMethod("getDrawable", Int::class.java).hookMethod {
        after { param ->
            if (param.result as Drawable? !is ColorDrawable) return@after
            (param.thisObject as TypedArray).demoColor(param.args[0] as Int)?.let { param.result = ColorDrawable(it) }
        }
    }
}
