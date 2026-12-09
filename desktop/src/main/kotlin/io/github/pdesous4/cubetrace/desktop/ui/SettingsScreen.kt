package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.model.ThemeMode
import kotlin.math.roundToLong

@Composable
fun SettingsScreen(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, onAddSample: () -> Unit) {
    Column(
        Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Section("Appearance") {
            Choice("Theme", ThemeMode.entries, settings.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) }) { t ->
                update { it.copy(theme = t) }
            }
        }

        Section("Timer") {
            // Local slider state so dragging doesn't write to the database every frame.
            var arm by remember(settings.armDelayMs) { mutableFloatStateOf(settings.armDelayMs.toFloat()) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Hold to arm", Modifier.weight(1f))
                Text("%.2f s".format(arm / 1000f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = arm,
                onValueChange = { arm = (it / 50).roundToLong() * 50f },
                valueRange = 300f..550f,
                steps = 4,
                onValueChangeFinished = { update { s -> s.copy(armDelayMs = arm.toLong()) } },
            )
            Choice("Precision", listOf(2, 3), settings.decimals, { if (it == 2) "0.01 s" else "0.001 s" }) { d ->
                update { it.copy(decimals = d) }
            }
            Toggle("Inspection in practice (always on in comp)", settings.practiceInspection) { v -> update { it.copy(practiceInspection = v) } }
            Toggle("Inspection cues at 8 s and 12 s", settings.inspectionCues) { v -> update { it.copy(inspectionCues = v) } }
            Toggle("Hide running time in practice", settings.hideTimePractice) { v -> update { it.copy(hideTimePractice = v) } }
            Toggle("Hide running time in comp", settings.hideTimeComp) { v -> update { it.copy(hideTimeComp = v) } }
        }

        Section("Stats") {
            Toggle("Include retries in practice stats", settings.includeRetries) { v -> update { it.copy(includeRetries = v) } }
        }

        Section("Sample data") {
            Text(
                "Adds a \"Sample 3x3\" session with 1,500 made-up solves (about 30 s improving to 15 s) to try out the stats and charts. Delete it from the session list (⋯ → Delete…) when you're done.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onAddSample) { Text("Add sample session") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
        Spacer(Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
private fun <T> Choice(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow {
            options.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(name(option)) }
            }
        }
    }
}
