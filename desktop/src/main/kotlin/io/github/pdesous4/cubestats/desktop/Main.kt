package io.github.pdesous4.cubestats.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.pdesous4.cubestats.desktop.ui.AppShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

fun main() {
    val container = AppContainer()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    application {
        val state = remember { AppState(container, scope) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "CubeStats",
            state = rememberWindowState(width = 1100.dp, height = 720.dp),
            onPreviewKeyEvent = state::onKey,
        ) {
            AppShell(state)
        }
    }
}
