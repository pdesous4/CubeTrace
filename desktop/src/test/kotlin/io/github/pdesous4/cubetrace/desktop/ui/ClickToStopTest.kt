package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.pdesous4.cubetrace.core.timer.TimerState
import io.github.pdesous4.cubetrace.desktop.AppContainer
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.Screen
import io.github.pdesous4.cubetrace.desktop.data.Databases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A click during a running solve stops and saves it instead of acting on what's under the pointer. */
class ClickToStopTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun `a click while running stops the solve and doesn't switch tabs`() = runBlocking {
        val container = AppContainer(Databases.inMemory())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val state = withContext(Dispatchers.Main) { AppState(container, scope) }
        withTimeout(60_000) { while (state.timer.scramble == null) delay(20) }

        val scene = withContext(Dispatchers.Main) {
            ImageComposeScene(width = 1750, height = 1100, density = Density(1.25f)) { AppShell(state) }
        }
        var t = 0L
        suspend fun frames() = withContext(Dispatchers.Main) { repeat(5) { scene.render(t); t += 16_000_000 } }
        suspend fun click(at: Offset) = withContext(Dispatchers.Main) {
            scene.sendPointerEvent(PointerEventType.Press, at)
            scene.render(t); t += 16_000_000
            scene.sendPointerEvent(PointerEventType.Release, at)
        }
        val statsTab = Offset(457f, 34f)

        frames()
        // Control: while idle, the click reaches the tab.
        click(statsTab); frames()
        assertEquals(Screen.STATS, state.screen)
        state.screen = Screen.TIMER; frames()

        // Start a solve.
        withContext(Dispatchers.Main) {
            val t0 = System.nanoTime() - 1_000_000_000L
            state.timer.spaceDown(t0)
            state.timer.onFrame(t0 + 400_000_000L)
            state.timer.spaceUp(t0 + 400_000_000L)
        }
        assertTrue(state.timer.state is TimerState.Running)
        frames()

        click(statsTab); frames()
        assertTrue(state.timer.state is TimerState.Stopped, "the click stopped the solve, was ${state.timer.state}")
        assertEquals(Screen.TIMER, state.screen, "and didn't switch tabs")
        val session = state.currentSession.value!!
        withTimeout(5_000) { while (container.solves.observeSession(session.id).first().isEmpty()) delay(20) }

        withContext(Dispatchers.Main) { scene.close() }
        scope.cancel()
    }
}
