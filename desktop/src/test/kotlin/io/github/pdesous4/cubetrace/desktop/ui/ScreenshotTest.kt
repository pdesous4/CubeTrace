package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.pdesous4.cubetrace.core.model.ThemeMode
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.desktop.AppContainer
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.Screen
import io.github.pdesous4.cubetrace.desktop.data.Databases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Renders the README screenshots offscreen from the sample session. Skipped unless asked for:
 *
 *     ./gradlew :desktop:test --tests '*ScreenshotTest' -Pscreenshots=docs/screenshots
 */
class ScreenshotTest {
    private val outDir = System.getProperty("cubetrace.screenshots").orEmpty()

    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun `render README screenshots`() = runBlocking {
        if (outDir.isEmpty()) return@runBlocking
        val dir = File(outDir).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val state = withContext(Dispatchers.Main) { AppState(AppContainer(Databases.inMemory()), scope) }
        withTimeout(60_000) {
            while (state.sessions.value.isEmpty()) delay(20)
            state.addSampleSession()
            while (state.currentSession.value?.name != "Sample 3x3" || (state.stats.value?.summary?.count ?: 0) < 1500) delay(20)
            state.updateSettings { it.copy(theme = ThemeMode.DARK) }
            while (state.settings.value.theme != ThemeMode.DARK || state.timer.scramble == null) delay(20)
            // Some trainer progress so the Train shot shows every status.
            state.trainer.setStatuses(listOf(1, 2, 3, 17, 19).map { "oll:$it" }, CaseStatus.LEARNED)
            state.trainer.setStatuses(listOf(4, 18).map { "oll:$it" }, CaseStatus.LEARNING)
            while (state.trainer.caseStates.value.size < 7) delay(20)
        }

        val density = Density(1.25f)
        val scene = withContext(Dispatchers.Main) {
            ImageComposeScene(width = 1750, height = 1100, density = density) { AppShell(state) }
        }
        var t = 0L
        suspend fun shot(name: String, screen: Screen, hoverAt: Offset? = null, clickAt: Offset? = null) = withContext(Dispatchers.Main) {
            state.screen = screen
            repeat(10) { scene.render(t); t += 16_000_000 }
            delay(300) // let flows and layout settle
            clickAt?.let {
                scene.sendPointerEvent(PointerEventType.Press, it)
                scene.sendPointerEvent(PointerEventType.Release, it)
                repeat(5) { scene.render(t); t += 16_000_000 }
            }
            hoverAt?.let { scene.sendPointerEvent(PointerEventType.Move, it) }
            repeat(5) { scene.render(t); t += 16_000_000 }
            val image = scene.render(t)
            File(dir, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }

        shot("timer", Screen.TIMER)
        shot("train", Screen.TRAIN)
        shot("stats", Screen.STATS)
        shot("solves", Screen.SOLVES)
        shot("charts", Screen.CHARTS, hoverAt = Offset(1180f, 600f))
        shot("phases", Screen.CHARTS, hoverAt = Offset(1180f, 600f), clickAt = Offset(507f, 192f)) // the Phases toggle
        shot("patterns", Screen.CHARTS, hoverAt = Offset(900f, 420f), clickAt = Offset(610f, 192f)) // the Patterns toggle
        shot("journal", Screen.JOURNAL)
        withContext(Dispatchers.Main) { scene.close() }
        scope.cancel()
    }
}
