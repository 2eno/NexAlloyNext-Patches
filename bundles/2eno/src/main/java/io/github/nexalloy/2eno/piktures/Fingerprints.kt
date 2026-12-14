package io.github.nexalloy.`2eno`.piktures

import io.github.nexalloy.morphe.findMethodDirect
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.result.MethodData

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
val colorSchemeConstructor = findMethodDirect {
    findClass {
        matcher { usingStrings(listOf("ColorScheme(primary="), StringMatchType.Equals) }
    }.single().methods.single { it.isColorConstructor(minColors = 36) }
}
