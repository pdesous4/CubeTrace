package io.github.pdesous4.cubetrace.core.stats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistogramTest {
    @Test fun `empty input gives no bins`() {
        val h = histogram(emptyList())
        assertTrue(h.bins.isEmpty())
        assertEquals(0, h.dnfs)
        assertNull(h.meanMs)
        assertNull(h.medianMs)
    }

    @Test fun `counts every finite time once and counts DNFs apart`() {
        val values = listOf(10_200.0, 11_000.0, 11_900.0, 14_500.0, Double.POSITIVE_INFINITY)
        val h = histogram(values)
        assertEquals(4, h.total)
        assertEquals(1, h.dnfs)
        assertEquals(10_200.0 + 11_000.0 + 11_900.0 + 14_500.0, h.meanMs!! * 4, 1e-6)
    }

    @Test fun `picks a nice bin width that keeps the bins within the limit`() {
        val values = List(100) { 10_000.0 + it * 100.0 } // 10.0 s to 19.9 s
        val h = histogram(values, maxBins = 10)
        assertEquals(1_000.0, h.binWidthMs)
        assertTrue(h.bins.size <= 10)
        assertEquals(10_000.0, h.bins.first().fromMs)
    }

    @Test fun `bins are continuous and every time falls in the bin that contains it`() {
        val values = listOf(1_234.0, 5_678.0, 5_679.0, 9_999.0)
        val h = histogram(values, maxBins = 50)
        for (i in 1 until h.bins.size) assertEquals(h.bins[i - 1].toMs, h.bins[i].fromMs)
        for (v in values) assertTrue(h.bins.any { v >= it.fromMs && v < it.toMs }, "$v")
    }

    @Test fun `median is the middle time, or the mean of the two middle times`() {
        assertEquals(2_000.0, histogram(listOf(1_000.0, 2_000.0, 9_000.0)).medianMs)
        assertEquals(3_000.0, histogram(listOf(1_000.0, 2_000.0, 4_000.0, 9_000.0)).medianMs)
    }
}
