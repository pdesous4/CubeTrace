package io.github.pdesous4.cubetrace.desktop.ui

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    @Test fun `axis labels pad seconds after a minute`() {
        assertEquals("15", formatAxisTime(15_000.0))
        assertEquals("12.5", formatAxisTime(12_500.0))
        assertEquals("1:05", formatAxisTime(65_000.0))
        assertEquals("1:02.5", formatAxisTime(62_500.0))
        assertEquals("1:30", formatAxisTime(90_000.0))
    }

    @Test fun `axis labels use a dot whatever the locale`() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertEquals("15", formatAxisTime(15_000.0))
            assertEquals("12.5", formatAxisTime(12_500.0))
        } finally {
            Locale.setDefault(old)
        }
    }
}
