package io.github.nexalloy.`2eno`.piktures.theme

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DemoPaletteTest {
    private fun composeColors(vararg argb: Long): Array<Any?> =
        argb.map { DemoPalette.composeColor(it.toInt()) }.toTypedArray()

    private fun Array<Any?>.argb(index: Int) = ((this[index] as Long) ushr 32).toInt()

    // The PikturesColors of Piktures 2.27.
    private val darkPikturesColors = longArrayOf(
        0xFF121212, 0xFF26262B, 0xFF1E1E23, 0xFF3A3A40, 0xFFFFFFFF,
        0xFFE6E6EA, 0xFFB8B6C0, 0xFF828189, 0xFF22C384, 0xFFE2574C,
    )
    private val lightPikturesColors = longArrayOf(
        0xFFF7F6FB, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFDCDBE2, 0xFF1E1E23,
        0xFF3A3A40, 0xFF66646E, 0xFF6B6A72, 0xFF0E7A52, 0xFFC62828,
    )

    /** A 48 color scheme with the given background, the app's green as secondary color and gray elsewhere. */
    private fun colorScheme(background: Long): Array<Any?> = composeColors(*LongArray(48) { 0xFF808080 }).also {
        it[DemoPalette.BACKGROUND] = DemoPalette.composeColor(background.toInt())
        it[5] = DemoPalette.composeColor(0xFF22C384.toInt())
        it[6] = DemoPalette.composeColor(0x3322C384)
    }

    @Test
    fun appliesThemeByBrightness() {
        val dark = composeColors(*darkPikturesColors).also(DemoPalette::applyToPikturesColors)
        val light = composeColors(*lightPikturesColors).also(DemoPalette::applyToPikturesColors)
        assertArrayEquals(composeColors(*DemoPalette.dark.pikturesColors.map { it.toLong() }.toLongArray()), dark)
        assertArrayEquals(composeColors(*DemoPalette.light.pikturesColors.map { it.toLong() }.toLongArray()), light)
        assertEquals(0xFF0B0B0D.toInt(), dark.argb(0))
        assertEquals(0xFFFFFFFF.toInt(), light.argb(0))
    }

    @Test
    fun colorSchemeGetsDemoRolesAndGreen() {
        val dark = colorScheme(0xFF121212).also(DemoPalette::applyToColorScheme)
        assertEquals(DemoPalette.dark.background, dark.argb(DemoPalette.BACKGROUND))
        assertEquals(DemoPalette.dark.brand, dark.argb(5))
        // The alpha of a green is kept.
        assertEquals(0x33000000 or (DemoPalette.dark.brand and 0xFFFFFF), dark.argb(6))
        // Other colors are kept.
        assertEquals(0xFF808080.toInt(), dark.argb(0))

        val light = colorScheme(0xFFF7F6FB).also(DemoPalette::applyToColorScheme)
        assertEquals(DemoPalette.light.background, light.argb(DemoPalette.BACKGROUND))
        assertEquals(DemoPalette.light.brand, light.argb(5))
    }

    @Test
    fun applyingTwiceKeepsTheColors() {
        for (background in longArrayOf(0xFF121212, 0xFFF7F6FB)) {
            val once = colorScheme(background).also(DemoPalette::applyToColorScheme)
            val twice = once.copyOf().also(DemoPalette::applyToColorScheme)
            assertArrayEquals(once, twice)
        }
        val once = composeColors(*darkPikturesColors).also(DemoPalette::applyToPikturesColors)
        assertArrayEquals(once, once.copyOf().also(DemoPalette::applyToPikturesColors))
    }

    @Test
    fun keepsColorsInOtherColorSpaces() {
        // Color.Unspecified as background.
        val colors = colorScheme(0xFF121212).also { it[DemoPalette.BACKGROUND] = 0x10L }
        val before = colors.copyOf()
        DemoPalette.applyToColorScheme(colors)
        assertArrayEquals(before, colors)
    }

    @Test
    fun detectsDarkColors() {
        assertTrue(DemoPalette.isDark(0xFF121212.toInt()))
        assertTrue(DemoPalette.isDark(DemoPalette.dark.background))
        assertFalse(DemoPalette.isDark(0xFFF7F6FB.toInt()))
        assertFalse(DemoPalette.isDark(DemoPalette.light.background))
    }

    @Test
    fun tabBarGetsTheSubtlePillOfTheDemo() {
        // The app's tab colors after the demo palette: page background, text, text and muted text.
        val dark = composeColors(0xFF0B0B0D, 0xFFF4F4F5, 0xFFF4F4F5, 0xFFA1A1AA, 0xFFA1A1AA, 0x61A1A1AA, 0x61A1A1AA)
        val light = composeColors(0xFFFFFFFF, 0xFF111113, 0xFF111113, 0xFF55555E, 0xFF55555E, 0x6155555E, 0x6155555E)
        DemoPalette.applyToNavigationItemColors(dark)
        DemoPalette.applyToNavigationItemColors(light)

        assertEquals(0xFFF4F4F5.toInt(), dark.argb(0))
        assertEquals(0x29F4F4F5, dark.argb(2))
        assertEquals(0xFFA1A1AA.toInt(), dark.argb(3))
        assertEquals(0x61A1A1AA, dark.argb(6))
        assertEquals(0xFF111113.toInt(), light.argb(0))
        assertEquals(0x29111113, light.argb(2))
        assertEquals(0xFF55555E.toInt(), light.argb(4))

        val again = dark.copyOf().also(DemoPalette::applyToNavigationItemColors)
        assertArrayEquals(dark, again)
    }
}
