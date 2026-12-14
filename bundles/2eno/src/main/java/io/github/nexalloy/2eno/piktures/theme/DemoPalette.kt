package io.github.nexalloy.`2eno`.piktures.theme

/**
 * The colors of one theme of the Piktures web demo (piktures.app/try), from its CSS variables.
 *
 * @param textSecondary Not in the demo: Piktures has one more text color, between [text] and [text2].
 */
internal class ThemeColors(
    val background: Int,
    val surface: Int,
    val surface2: Int,
    val surface3: Int,
    val outline: Int,
    val text: Int,
    val textSecondary: Int,
    val text2: Int,
    val text3: Int,
    val brand: Int,
    val danger: Int,
) {
    /** The colors of `PikturesColors`, in the order of its constructor. */
    val pikturesColors
        get() = intArrayOf(background, surface2, surface, outline, text, textSecondary, text2, text3, brand, danger)
}

/**
 * Applies the themes of the Piktures web demo to the colors of the app: the dark theme with deeper blacks, the light
 * theme with a white page and gray cards, both with the green of the demo.
 *
 * Colors are replaced by their role, not by their value, so applying a theme twice, e.g. when the app copies a color
 * scheme it already got from here, gives the same colors.
 */
internal object DemoPalette {
    val dark = ThemeColors(
        background = 0xFF0B0B0D.toInt(),
        surface = 0xFF141417.toInt(),
        surface2 = 0xFF1C1C20.toInt(),
        surface3 = 0xFF26262B.toInt(),
        outline = 0xFF2E2E34.toInt(),
        text = 0xFFF4F4F5.toInt(),
        textSecondary = 0xFFE4E4E7.toInt(),
        text2 = 0xFFA1A1AA.toInt(),
        text3 = 0xFF6B6B74.toInt(),
        brand = 0xFF0DC260.toInt(),
        danger = 0xFFFF6B6B.toInt(),
    )

    val light = ThemeColors(
        background = 0xFFFFFFFF.toInt(),
        surface = 0xFFF4F4F6.toInt(),
        surface2 = 0xFFECECEF.toInt(),
        surface3 = 0xFFE2E2E6.toInt(),
        outline = 0xFFD6D6DB.toInt(),
        text = 0xFF111113.toInt(),
        textSecondary = 0xFF27272A.toInt(),
        text2 = 0xFF55555E.toInt(),
        text3 = 0xFF8A8A93.toInt(),
        brand = 0xFF08964A.toInt(),
        danger = 0xFFD93636.toInt(),
    )

    fun theme(isDark: Boolean) = if (isDark) dark else light

    /** The accent greens of the dark and the light theme of the app. */
    private val appAccents = setOf(0x22C384, 0x0E7A52)

    // Indices of the Material 3 `ColorScheme` constructor parameters.
    const val BACKGROUND = 13
    private const val ON_BACKGROUND = 14
    private const val SURFACE = 15
    private const val ON_SURFACE = 16
    private const val ON_SURFACE_VARIANT = 18
    private const val ERROR = 22
    private const val OUTLINE = 26
    private const val OUTLINE_VARIANT = 27
    private const val SURFACE_BRIGHT = 29
    private const val SURFACE_DIM = 30
    private const val SURFACE_CONTAINER = 31
    private const val SURFACE_CONTAINER_HIGH = 32
    private const val SURFACE_CONTAINER_HIGHEST = 33
    private const val SURFACE_CONTAINER_LOW = 34
    private const val SURFACE_CONTAINER_LOWEST = 35

    /**
     * Replaces the colors of a `PikturesColors`, given as its constructor arguments, with those of the demo theme of
     * the same brightness.
     */
    fun applyToPikturesColors(colors: Array<Any?>) {
        val pageBackground = colors[0] as Long
        if (!pageBackground.isSrgbComposeColor()) return
        val demoColors = theme(isDark(pageBackground.argb)).pikturesColors
        for (i in demoColors.indices) colors[i] = composeColor(demoColors[i])
    }

    /**
     * Replaces the background, surface, text, outline and error colors of a Material 3 `ColorScheme`, given as its
     * constructor arguments, with those of the demo theme of the same brightness, and the green of the app with the
     * green of the demo.
     */
    fun applyToColorScheme(colors: Array<Any?>) {
        val background = colors[BACKGROUND] as Long
        if (!background.isSrgbComposeColor()) return
        val theme = theme(isDark(background.argb))

        for (i in colors.indices) colors[i] = mapAccent(colors[i] as Long, theme)

        fun set(index: Int, argb: Int) {
            colors[index] = composeColor(argb)
        }
        set(BACKGROUND, theme.background)
        set(ON_BACKGROUND, theme.text)
        set(SURFACE, theme.surface)
        set(ON_SURFACE, theme.text)
        set(ON_SURFACE_VARIANT, theme.text2)
        set(ERROR, theme.danger)
        set(OUTLINE, theme.text3)
        set(OUTLINE_VARIANT, theme.outline)
        set(SURFACE_BRIGHT, theme.surface3)
        set(SURFACE_DIM, theme.background)
        set(SURFACE_CONTAINER, theme.surface)
        set(SURFACE_CONTAINER_HIGH, theme.surface2)
        set(SURFACE_CONTAINER_HIGHEST, theme.surface3)
        set(SURFACE_CONTAINER_LOW, theme.surface)
        set(SURFACE_CONTAINER_LOWEST, theme.background)
    }

    /**
     * Replaces the colors of a Material 3 `NavigationBarItemColors` or `NavigationRailItemColors`, given as their
     * constructor arguments (selected icon, selected text, selected indicator, unselected icon, unselected text,
     * disabled icon, disabled text), with the tab bar of the demo: the selected tab in the text color on a pill of that
     * color at 16 %, the other tabs in the second text color.
     */
    fun applyToNavigationItemColors(colors: Array<Any?>) {
        val selectedText = colors[1] as Long
        if (!selectedText.isSrgbComposeColor()) return
        // Light text belongs to the dark theme.
        val theme = theme(!isDark(selectedText.argb))
        val selected = composeColor(theme.text)
        val unselected = composeColor(theme.text2)
        colors[0] = selected
        colors[1] = selected
        colors[2] = composeColor(withAlpha(theme.text, SELECTED_PILL_ALPHA))
        colors[3] = unselected
        colors[4] = unselected
        colors[5] = composeColor(withAlpha(theme.text2, DISABLED_ALPHA))
        colors[6] = colors[5]
    }

    private fun withAlpha(argb: Int, alpha: Float) =
        ((alpha * 255 + 0.5f).toInt() shl 24) or (argb and 0xFFFFFF)

    /** The selected tab of the demo, `rgb(var(--accent) / .16)`. */
    private const val SELECTED_PILL_ALPHA = 0.16f

    /** Material 3 shows disabled content at 38 %. */
    private const val DISABLED_ALPHA = 0.38f

    /** Replaces the green of the app with the green of the demo, keeping the alpha. */
    private fun mapAccent(color: Long, theme: ThemeColors): Long {
        if (!color.isSrgbComposeColor()) return color
        val argb = color.argb
        if (argb and 0xFFFFFF !in appAccents) return color
        return composeColor((argb and ALPHA_MASK) or (theme.brand and 0xFFFFFF))
    }

    /** Whether a color is dark enough to be the background of a dark theme. */
    fun isDark(argb: Int): Boolean {
        val red = argb shr 16 and 0xFF
        val green = argb shr 8 and 0xFF
        val blue = argb and 0xFF
        return red * 299 + green * 587 + blue * 114 < 128_000
    }

    /** A Compose sRGB `Color`, which holds the ARGB value in the upper 32 bits and zeros in the lower ones. */
    fun composeColor(argb: Int) = (argb.toLong() and 0xFFFFFFFFL) shl 32

    private val Long.argb get() = (this ushr 32).toInt()

    private fun Long.isSrgbComposeColor() = this and 0xFFFFFFFFL == 0L

    private const val ALPHA_MASK = 0xFF000000.toInt()
}
