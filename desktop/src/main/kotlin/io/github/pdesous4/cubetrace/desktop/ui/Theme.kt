package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.pdesous4.cubetrace.core.model.ThemeMode

/**
 * Chart series colors, validated for color-blind safety and contrast (see PLAN §5.7).
 * [phases] is the categorical order for solve phases (up to 8, assigned by position, never cycled):
 * series 1 and 2 first, then aqua, yellow, magenta, green, violet, red. Validated in both modes
 * (worst adjacent CVD ΔE 9.1 light / 8.4 dark). In light mode orange, aqua, yellow and magenta are
 * under 3:1 on white, so phase colors always come with visible labels or a table.
 */
@Immutable
data class ChartColors(val series1: Color, val series2: Color, val single: Color, val grid: Color, val phases: List<Color>)

private val LightChart = ChartColors(
    Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF9AA0A6), Color(0xFFE3E3E3),
    listOf(0xFF257DE0, 0xFFF47230, 0xFF1BAF7A, 0xFFEDA100, 0xFFE87BA4, 0xFF008300, 0xFF6250D6, 0xFFE34948).map { Color(it) },
)
private val DarkChart = ChartColors(
    Color(0xFF338CED), Color(0xFFE76624), Color(0xFF6F7378), Color(0xFF2E2E2E),
    listOf(0xFF338CED, 0xFFE76624, 0xFF199E70, 0xFFC98500, 0xFFD55181, 0xFF008300, 0xFF9085E9, 0xFFE66767).map { Color(it) },
)

/** The color of phase [index] (0-based). */
fun ChartColors.phase(index: Int): Color = phases[index.coerceIn(0, phases.lastIndex)]

val LocalChartColors = staticCompositionLocalOf { LightChart }

private val Light = lightColorScheme(
    primary = Color(0xFF1F6FCC),
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7AB4F5),
    background = Color(0xFF191919),
    surface = Color(0xFF191919),
    surfaceContainer = Color(0xFF222222),
)

@Composable
fun CubeTraceTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    CompositionLocalProvider(LocalChartColors provides if (dark) DarkChart else LightChart) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
