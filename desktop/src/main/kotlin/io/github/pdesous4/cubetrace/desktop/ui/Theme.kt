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

/** Chart series colors, validated for color-blind safety and contrast (see PLAN §5.7). */
@Immutable
data class ChartColors(val series1: Color, val series2: Color, val single: Color, val grid: Color)

private val LightChart = ChartColors(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF9AA0A6), Color(0xFFE3E3E3))
private val DarkChart = ChartColors(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF6F7378), Color(0xFF2E2E2E))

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
