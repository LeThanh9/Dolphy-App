package com.droid.dolphy

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorUiThemeMappingTest {
    @Test
    fun darkMaterialSchemePreservesMaterialColorsInCouiMapping() {
        val material = darkColorScheme(
            primary = Color(0xFFFF9800),
            background = Color(0xFF141312),
            surfaceContainerHigh = Color(0xFF282522),
        )
        val coui = couiColorsFromMaterialScheme(material, darkTheme = true)

        assertTrue(coui.isDark)
        assertEquals(material.primary, coui.primary)
        assertEquals(material.background, coui.background)
        assertEquals(material.surfaceContainerHigh, coui.cardBackground)
    }

    @Test
    fun lightMaterialSchemePreservesMaterialColorsInCouiMapping() {
        val material = lightColorScheme(
            primary = Color(0xFFFF6600),
            background = Color(0xFFFFF8F5),
            surfaceContainerHigh = Color(0xFFF3ECE7),
        )
        val coui = couiColorsFromMaterialScheme(material, darkTheme = false)

        assertFalse(coui.isDark)
        assertEquals(material.primary, coui.primary)
        assertEquals(material.background, coui.background)
        assertEquals(material.surfaceContainerHigh, coui.cardBackground)
    }
}
