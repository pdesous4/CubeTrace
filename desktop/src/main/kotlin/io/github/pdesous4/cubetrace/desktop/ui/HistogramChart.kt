package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.stats.histogram
import io.github.pdesous4.cubetrace.core.time.formatTime

/**
 * How often each time falls in a bin, with the mean and median marked. [values] are counted times
 * (DNFs are +Infinity and are listed in the summary, not drawn). Bars are at most 24 px wide with a
 * rounded top and 2 px gaps; the bins come from the core's nice widths.
 */
@Composable
fun HistogramChart(values: List<Double>, decimals: Int, modifier: Modifier = Modifier) {
    val colors = LocalChartColors.current
    val h = remember(values) { histogram(values) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    Column(modifier) {
        if (h.bins.isEmpty()) {
            Text("No finished solves to bin.", color = muted)
            return@Column
        }
        val first = h.bins.first().fromMs
        val span = h.bins.size * h.binWidthMs
        val maxCount = h.bins.maxOf { it.count }.coerceAtLeast(1)
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val gap = 2.dp.toPx()
            val maxBar = 24.dp.toPx()
            val n = h.bins.size
            val barWidth = ((size.width - gap * (n - 1)) / n).coerceAtMost(maxBar)
            val used = barWidth * n + gap * (n - 1)
            val left = (size.width - used) / 2
            val baseline = size.height
            val top = 4.dp.toPx()
            drawLine(colors.grid, Offset(0f, baseline), Offset(size.width, baseline), strokeWidth = 1f)
            h.bins.forEachIndexed { i, bin ->
                if (bin.count == 0) return@forEachIndexed
                val barHeight = (bin.count.toFloat() / maxCount) * (baseline - top)
                drawRoundRect(
                    color = colors.series1,
                    topLeft = Offset(left + i * (barWidth + gap), baseline - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
            }
            fun xOf(ms: Double) = left + ((ms - first) / span * used).toFloat()
            h.meanMs?.let { m -> drawLine(colors.series2, Offset(xOf(m), top), Offset(xOf(m), baseline), strokeWidth = 2.dp.toPx()) }
            h.medianMs?.let { m -> drawLine(colors.single, Offset(xOf(m), top), Offset(xOf(m), baseline), strokeWidth = 2.dp.toPx()) }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(first, decimals), style = MaterialTheme.typography.bodySmall, color = muted)
            Spacer(Modifier.weight(1f))
            Text(formatTime(first + span, decimals), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Text(
            buildString {
                append("${h.total} solves, ${binLabel(h.binWidthMs)} bins")
                if (h.dnfs > 0) append(" · ${h.dnfs} DNF")
                h.meanMs?.let { append(" · orange line: mean ${formatTime(it, decimals)}") }
                h.medianMs?.let { append(" · grey line: median ${formatTime(it, decimals)}") }
            },
            style = MaterialTheme.typography.bodySmall, color = muted,
        )
    }
}

/** A bin width as text: "200 ms", "1 s", "2.5 s". */
private fun binLabel(ms: Double): String = if (ms < 1000) "${ms.toInt()} ms" else {
    val s = ms / 1000
    if (s == s.toLong().toDouble()) "${s.toLong()} s" else "${"%.1f".format(s)} s"
}
