package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.pdesous4.cubetrace.core.model.ThemeMode
import io.github.pdesous4.cubetrace.core.model.TrainerKind
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.F2lSlot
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
            // The toggle row moves up or down with the legend, so the click tries both heights.
            clickAt?.let { p ->
                for (at in listOf(p, Offset(p.x, p.y + 34f))) {
                    scene.sendPointerEvent(PointerEventType.Press, at)
                    scene.sendPointerEvent(PointerEventType.Release, at)
                    repeat(5) { scene.render(t); t += 16_000_000 }
                }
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
        shot("pbs", Screen.CHARTS, hoverAt = Offset(900f, 420f), clickAt = Offset(552f, 191f)) // the PBs toggle
        shot("histogram", Screen.CHARTS, hoverAt = Offset(900f, 420f), clickAt = Offset(699f, 191f)) // the Histogram toggle
        shot("phases", Screen.CHARTS, hoverAt = Offset(1180f, 600f), clickAt = Offset(845f, 191f)) // the Phases toggle
        shot("patterns", Screen.CHARTS, hoverAt = Offset(900f, 420f), clickAt = Offset(992f, 191f)) // the Patterns toggle
        // The F2L trainer in the front-left slot: the site's own setup for that slot, as a diagram.
        withContext(Dispatchers.Main) { state.trainer.updateTrainer { it.copy(kind = TrainerKind.F2L, f2lCases = true, f2lSlots = setOf(F2lSlot.FL)) } }
        withTimeout(10_000) { while (state.settings.value.trainer.kind != TrainerKind.F2L) delay(20) }
        shot("train_f2l_fl", Screen.TRAIN)
        shot("journal", Screen.JOURNAL)
        withContext(Dispatchers.Main) { scene.close() }
        scope.cancel()
    }
}
