package io.github.pdesous4.cubetrace.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.pdesous4.cubetrace.desktop.ui.AppIcon
import io.github.pdesous4.cubetrace.desktop.ui.AppShell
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
            title = "CubeTrace",
            icon = AppIcon,
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
            onPreviewKeyEvent = state::onKey,
        ) {
            AppShell(state)
        }
    }
}
