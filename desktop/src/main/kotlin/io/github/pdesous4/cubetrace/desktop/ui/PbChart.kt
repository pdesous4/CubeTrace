package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.stats.pbProgression
import io.github.pdesous4.cubetrace.core.time.formatTime

/**
 * The personal bests of a single-solve series as a step chart: each new best steps the line down
 * (faster is higher), with a dot on each PB. [values] are counted times in solve order (DNFs are
 * +Infinity and never a PB); the chart shows the PBs from index [start] on, starting from the best
 * before that point.
 */
@Composable
fun PbChart(values: List<Double>, start: Int, decimals: Int, modifier: Modifier = Modifier) {
    val colors = LocalChartColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val all = pbProgression(values)
    val before = all.lastOrNull { it.index < start }
    val inView = all.filter { it.index >= start }
    Column(modifier) {
        if (inView.isEmpty()) {
            Text(if (before == null) "No personal bests in this range yet." else "No new personal bests in this range.", color = muted)
            return@Column
        }
        val points = (listOfNotNull(before?.let { start to it.value }) + inView.map { it.index to it.value })
        val lastIndex = (values.size - 1).coerceAtLeast(start + 1)
        val lo = points.minOf { it.second }
        val hi = points.maxOf { it.second }
        val pad = ((hi - lo) * 0.08).takeIf { it > 0 } ?: (lo * 0.02).coerceAtLeast(1.0)
        val yMin = lo - pad
        val yMax = hi + pad
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val top = 6.dp.toPx()
            val bottom = size.height - 6.dp.toPx()
            fun xOf(i: Int) = ((i - start).toFloat() / (lastIndex - start)) * size.width
            fun yOf(v: Double) = (top + (v - yMin) / (yMax - yMin) * (bottom - top)).toFloat()

            val path = Path()
            var px = xOf(points.first().first)
            var py = yOf(points.first().second)
            path.moveTo(px, py)
            for ((i, v) in points.drop(1)) {
                val x = xOf(i)
                path.lineTo(x, py) // the old best holds until the new one
                py = yOf(v)
                path.lineTo(x, py)
                px = x
            }
            path.lineTo(size.width, py) // the last best stands to the end
            drawPath(path, colors.series1, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            for ((i, v) in inView.map { it.index to it.value }) {
                drawCircle(colors.series1, radius = 3.dp.toPx(), center = Offset(xOf(i), yOf(v)))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("Best ${formatTime(points.first().second, decimals)} at solve ${points.first().first + 1}", style = MaterialTheme.typography.bodySmall, color = muted)
            Spacer(Modifier.weight(1f))
            Text("Now ${formatTime(points.last().second, decimals)}", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Text(
            "${inView.size} personal best${if (inView.size == 1) "" else "s"} in this range. Lower times sit higher on the chart.",
            style = MaterialTheme.typography.bodySmall, color = muted,
        )
    }
}
