package com.jpishimwe.syncplayer.ui.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.jpishimwe.syncplayer.ui.player.PANEL_SCALE
import com.jpishimwe.syncplayer.ui.theme.onSurfaceDark
import com.jpishimwe.syncplayer.ui.theme.onSurfaceVariantDark
import com.jpishimwe.syncplayer.ui.theme.outlineDark
import com.jpishimwe.syncplayer.ui.theme.surfaceContainerDark
import com.jpishimwe.syncplayer.ui.theme.surfaceContainerHighestDark
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * `widgetSkin` is pure, which is the point of it living apart from the composables: the ground the
 * widget paints can be asserted without a device, and it cannot drift from Now Playing's without
 * one of these failing.
 */
class WidgetSkinTest {
    @Test
    @DisplayName("no swatch falls back to the theme's neutral surfaces, to the byte")
    fun neutralFallback() {
        val skin = widgetSkin(null)

        assertEquals(surfaceContainerDark, skin.panel)
        assertEquals(onSurfaceDark, skin.title)
        assertEquals(onSurfaceVariantDark, skin.secondary)
        assertEquals(outlineDark, skin.muted)
        assertEquals(surfaceContainerHighestDark, skin.artBox)
    }

    @Test
    @DisplayName("the panel is the swatch multiplied down, holding its hue")
    fun panelIsScaledSwatch() {
        // A saturated orange, so a multiply and a blend toward black are distinguishable.
        val argb = Color(0xFFEEB36B).toArgb()
        val swatch = Color(argb)
        val skin = widgetSkin(argb)

        // Each channel scaled by the same factor: a multiply drops value while holding the
        // ratios between channels, which is what keeps the ground the cover's own hue rather
        // than tinting it.
        //
        // ONE 8-BIT STEP of tolerance, and that is the real precision available rather than a
        // hedge: Compose packs an sRGB Color at 8 bits per channel, so the Float constructor
        // inside `scaled` quantizes on the way out. 0.9333 * 0.15 = 0.1400 stores as 36/255 =
        // 0.1412. Asserting tighter would be asserting about Compose's packing, not this recipe.
        val step = 1f / 255f
        assertEquals(PANEL_SCALE * swatch.red, skin.panel.red, step)
        assertEquals(PANEL_SCALE * swatch.green, skin.panel.green, step)
        assertEquals(PANEL_SCALE * swatch.blue, skin.panel.blue, step)
        assertEquals(1f, skin.panel.alpha)
    }

    @Test
    @DisplayName("a derived skin is warmer than the neutral one and never equal to it")
    fun derivedDiffersFromNeutral() {
        val skin = widgetSkin(Color(0xFFEEB36B).toArgb())
        val neutral = widgetSkin(null)

        assertNotEquals(neutral.panel, skin.panel)
        assertNotEquals(neutral.secondary, skin.secondary)
        assertNotEquals(neutral.muted, skin.muted)
        // The headline stays theme onSurface in both modes -- only the ground is sampled.
        assertEquals(neutral.title, skin.title)
    }

    @Test
    @DisplayName("the art box sits above the panel, so a missing cover still reads as a box")
    fun artBoxIsLighterThanPanel() {
        val skin = widgetSkin(Color(0xFFEEB36B).toArgb())

        // CELL_SCALE 0.21 against PANEL_SCALE 0.15 -- the placeholder box must not vanish into
        // the ground behind it.
        assertTrue(skin.artBox.luminance() > skin.panel.luminance())
    }

    @Test
    @DisplayName("a black swatch collapses the panel without producing a transparent colour")
    fun blackSwatchStaysOpaque() {
        val skin = widgetSkin(Color(0xFF000000).toArgb())

        assertEquals(1f, skin.panel.alpha)
        assertEquals(1f, skin.artBox.alpha)
        assertEquals(0f, skin.panel.red, 1f / 255f)
    }
}
