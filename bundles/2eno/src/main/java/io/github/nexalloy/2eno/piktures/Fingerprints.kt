package io.github.nexalloy.`2eno`.piktures

import io.github.nexalloy.morphe.findMethodDirect
import io.github.nexalloy.morphe.findMethodListDirect
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Modifier

// Fingerprints for the theme patches, checked against Piktures 2.27 (build 1062).

private fun MethodData.isColorConstructor(minColors: Int) =
    isConstructor && paramTypeNames.size >= minColors && paramTypeNames.all { it == "long" }

/**
 * The palette of the app's Compose screens, `PikturesColors(pageBackground, surfaceRaised, surfaceContainer,
 * outlineSubtle, onPage, onPageSecondary, onPageMuted, onPageTertiary, accentOnPage, errorOnPage)`. The app creates
 * one for the light and one for the dark theme.
 */
val pikturesColorsConstructor = findMethodDirect {
    findClass {
        matcher { usingStrings(listOf("PikturesColors(pageBackground="), StringMatchType.Equals) }
    }.single().methods.single { it.isColorConstructor(minColors = 10) }
}

/**
 * The Material 3 `ColorScheme` constructor, which takes every color of the scheme. Its first 36 colors, `primary` up
 * to `surfaceContainerLowest`, are in the same order in all Material 3 versions that have them.
 */
private fun DexKitBridge.colorSchemeClass() = findClass {
    matcher { usingStrings(listOf("ColorScheme(primary="), StringMatchType.Equals) }
}.single()

val colorSchemeConstructor = findMethodDirect {
    colorSchemeClass().methods.single { it.isColorConstructor(minColors = 36) }
}

/**
 * The constructors of the Material 3 `NavigationBarItemColors` and `NavigationRailItemColors`: selected icon, selected
 * text, selected indicator, unselected icon, unselected text, disabled icon and disabled text. Their defaults are
 * made from the color scheme alone, and they hold exactly these seven colors.
 */
val navigationItemColorsConstructors = findMethodListDirect {
    val colorScheme = colorSchemeClass().name
    findMethod { matcher { paramTypes(colorScheme) } }
        .mapNotNull { it.returnType }
        .distinctBy { it.name }
        .filter { colors ->
            val fields = colors.fields.filterNot { Modifier.isStatic(it.modifiers) }
            fields.size == 7 && fields.all { it.typeName == "long" }
        }
        .flatMap { colors ->
            colors.methods.filter { it.isColorConstructor(minColors = 7) && it.paramTypeNames.size == 7 }
        }
}
