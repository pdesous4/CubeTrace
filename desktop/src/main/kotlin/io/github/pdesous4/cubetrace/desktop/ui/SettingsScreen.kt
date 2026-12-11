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
import io.github.pdesous4.cubetrace.core.time.parseClock
import androidx.compose.material3.OutlinedTextField
import io.github.pdesous4.cubetrace.desktop.audio.AudioCalibration
import io.github.pdesous4.cubetrace.desktop.audio.MicRecorder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

@Composable
fun SettingsScreen(
    settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, onAddSample: () -> Unit,
    calibration: AudioCalibration,
) {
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
            SubXTargetField(settings.subXTargetMs) { v -> update { it.copy(subXTargetMs = v) } }
        }

        Section("Audio splits") { AudioSection(settings, update, calibration) }

        Section("Sample data") {
            Text(
                "Adds a \"Sample 3x3\" session with 1,500 made-up solves (about 30 s improving to 15 s) to try out the stats and charts. Delete it from the session list (⋯ → Delete…) when you're done.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onAddSample) { Text("Add sample session") }
        }
    }
}

/** Microphone choice and the two calibration steps for clap/click and whistle splits (plan §5.9). */
@Composable
private fun AudioSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, cal: AudioCalibration) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val audio = settings.audio
    var devices by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) { devices = withContext(Dispatchers.IO) { MicRecorder.devices() } }
    var open by remember { mutableStateOf(false) }

    Text(
        "Sessions with phases can mark each phase end with a clap, click or whistle instead of the stop key (edit the " +
            "session: Mark with). Calibrate once per microphone and room.",
        color = muted,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Microphone", Modifier.weight(1f))
        Box {
            TextButton(onClick = { open = true }, enabled = cal.step == AudioCalibration.Step.IDLE) {
                Text("${audio.device ?: "System default"}  ▾", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 320.dp))
            }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem(text = { Text("System default") }, onClick = { update { it.copy(audio = it.audio.copy(device = null)) }; open = false })
                devices.orEmpty().forEach { d ->
                    DropdownMenuItem(text = { Text(d) }, onClick = { update { it.copy(audio = it.audio.copy(device = d)) }; open = false })
                }
            }
        }
    }
    Text(
        buildString {
            append(if (audio.clickLevel == null) "Turning noise: not measured" else "Turning noise: measured")
            append("  ·  Latency: ${audio.latencyMs} ms")
        },
        color = muted,
    )

    when (cal.step) {
        AudioCalibration.Step.TEST -> MicTest(cal)
        AudioCalibration.Step.IDLE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = cal::startTest) { Text("Test microphone") }
            OutlinedButton(onClick = cal::measureNoise) { Text("1. Measure turning noise") }
            OutlinedButton(onClick = cal::measureLatency) { Text("2. Measure latency") }
        }
        AudioCalibration.Step.NOISE -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Turn the cube normally, no claps or whistles… ${cal.secondsLeft} s", fontWeight = FontWeight.Medium)
            TextButton(onClick = cal::cancel) { Text("Cancel") }
        }
        AudioCalibration.Step.LATENCY -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Press space and clap at the same moment, about once a second… ${cal.secondsLeft} s  (${cal.presses} presses)",
                fontWeight = FontWeight.Medium,
            )
            TextButton(onClick = cal::cancel) { Text("Cancel") }
        }
    }
    cal.message?.let { Text(it, color = muted) }
}

/** Live microphone check: a level meter with the clap floor marked, and each clap or whistle as it's heard. */
@Composable
private fun MicTest(cal: AudioCalibration) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Listening. Clap, click or whistle and watch the meter.", fontWeight = FontWeight.Medium)
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(colors.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(cal.meter).fillMaxHeight().background(if (cal.meter >= cal.clapMark) colors.primary else colors.outline))
            // The clap floor: claps must reach past this line.
            Box(Modifier.fillMaxWidth(cal.clapMark).fillMaxHeight()) {
                Box(Modifier.align(Alignment.CenterEnd).width(2.dp).fillMaxHeight().background(colors.error))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sounds heard: ${cal.soundsHeard}")
            val last = cal.lastHeard
            // Highlighted for a second after each detection; the meter's recompositions refresh it.
            if (last != null && System.nanoTime() - last.second < 1_000_000_000L) {
                Text(last.first, color = colors.primary, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = cal::stopTest) { Text("Stop") }
        }
        val hint = when {
            cal.testSeconds >= 3 && cal.loudest < 0.003f ->
                "Almost no sound is coming in. The microphone may be muted, its volume near zero, or blocked in Windows " +
                    "(Settings → Privacy & security → Microphone → Let desktop apps access your microphone). Or pick another microphone above."
            cal.testSeconds >= 3 && cal.loudest < 0.02f ->
                "The input is very quiet. Raise the microphone volume in Windows (Settings → System → Sound → Input), " +
                    "and turn off noise suppression or audio enhancements, which can filter claps out."
            else -> "The red line is the clap floor: claps must go past it, turning the cube shouldn't. Measure the turning noise to set it."
        }
        Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

/** The sub-X target: a time like "12" or "1:15", saved as soon as it parses. Empty clears it. */
@Composable
private fun SubXTargetField(targetMs: Long?, onChange: (Long?) -> Unit) {
    // Not keyed on targetMs: saving "1:0" would otherwise rewrite the text to "1:00" mid-typing.
    var text by remember { mutableStateOf(targetMs?.let { formatAxisTime(it.toDouble()) }.orEmpty()) }
    val parsed = parseClock(text)?.takeIf { it > 0 }
    val error = text.isNotBlank() && parsed == null
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Sub-X target")
            Text(
                if (error) "Type a time like 12 or 1:15." else "Shown on the Stats screen: your share of solves under it, and where it sits among your percentiles.",
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { v ->
                text = v
                val ms = parseClock(v)?.takeIf { it > 0 }
                if (v.isBlank()) onChange(null) else if (ms != null && ms != targetMs) onChange(ms)
            },
            placeholder = { Text("none") },
            isError = error,
            singleLine = true,
            modifier = Modifier.width(120.dp).padding(start = 16.dp),
        )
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
