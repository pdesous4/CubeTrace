package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.timer.SolvePhotos
import io.github.pdesous4.cubetrace.desktop.vision.CameraRecorder
import kotlinx.coroutines.delay
import org.jetbrains.skia.Image as SkiaImage

/** A JPEG as an image, decoded once per byte array. Null if it can't be read. */
@Composable
private fun rememberJpeg(bytes: ByteArray?): ImageBitmap? = remember(bytes) {
    bytes?.let { runCatching { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
}

/** The camera's live picture, refreshed ~15 times a second, the same way round as the photos. */
@Composable
fun CameraPreview(camera: CameraRecorder, modifier: Modifier = Modifier, guide: Boolean = false) {
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(camera) {
        var last: Any? = null
        while (true) {
            val image = camera.latest
            if (image != null && image !== last) {
                last = image
                frame = image.toComposeImageBitmap()
            }
            delay(66)
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(modifier.aspectRatio(4f / 3f).clip(RoundedCornerShape(8.dp)).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
        val f = frame
        if (f == null) {
            Text("Waiting for the camera…", color = colors.onSurfaceVariant)
        } else {
            Image(f, "Camera", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (guide) {
            // A dashed box in the middle: where the cube should sit.
            Canvas(Modifier.fillMaxSize()) {
                val side = size.height * 0.6f
                drawRect(
                    colors.primary, Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side),
                    style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                )
            }
        }
    }
}

/**
 * "Verify splits" on the timer page of a split session: the switch, and while on a small live
 * picture (click to align again). Turning it on opens the camera and the align dialog.
 */
@Composable
fun VerifySplitsToggle(state: AppState) {
    val timer = state.timer
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(timer.verifySplits || state.cameraOpening, { on -> state.setVerifySplits(on) }, enabled = !state.cameraOpening)
            Text(if (state.cameraOpening) "Opening the camera…" else "Verify splits with photos")
        }
        if (timer.verifySplits && !state.aligningCamera) {
            CameraPreview(state.camera, Modifier.width(160.dp).clickable { state.aligningCamera = true })
            Text("Click the picture to align again", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        state.cameraError?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(420.dp)) }
    }
    if (state.aligningCamera && timer.verifySplits) AlignCameraDialog(state)
}

/** Shown whenever photos are turned on: a large live picture to put the cube in view, and a camera choice. */
@Composable
private fun AlignCameraDialog(state: AppState) {
    // The dialog shares the window's key handler: space must not start the timer behind it.
    DisposableEffect(Unit) {
        state.timer.keysEnabled = false
        onDispose { state.timer.keysEnabled = true }
    }
    AlertDialog(
        onDismissRequest = { state.aligningCamera = false },
        title = { Text("Align the camera") },
        text = {
            Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Place the camera so the cube stays inside the box while you solve. A photo is taken at each split and at the " +
                        "stop, so you can check when each phase really ended. Only the last solve's photos are kept, and only until you close CubeTrace.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CameraPreview(state.camera, Modifier.fillMaxWidth(), guide = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Camera")
                    (0 until 3).forEach { i ->
                        FilterChip(
                            selected = state.camera.index == i,
                            onClick = { if (state.camera.index != i) state.setVerifySplits(true, i) },
                            enabled = !state.cameraOpening,
                            label = { Text("${i + 1}") },
                        )
                    }
                    if (state.cameraOpening) Text("Opening…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.cameraError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { state.aligningCamera = false }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { state.setVerifySplits(false) }) { Text("Turn off") } },
    )
}

/** One photo of a solve: what it shows ("End of Cross") and when. */
private class Shot(val label: String, val offsetMs: Long, val jpeg: ByteArray?)

/**
 * "Check splits": the last solve's photo at each split and at the stop. One photo large, the rest
 * as thumbnails to pick from; ←/→ buttons step through. [onEdit] opens the split editor, where the
 * photo follows the dragged marker.
 */
@Composable
fun CheckSplitsDialog(solve: Solve, names: List<String>, photos: SolvePhotos, decimals: Int, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val splits = solve.splits.sortedBy { it.offsetMs }
    val shots = splits.mapIndexed { i, s -> Shot("End of ${names.getOrNull(i) ?: s.phase}", s.offsetMs, photos.at(s.offsetMs)) } +
        Shot("Stop", solve.timeMs, photos.at(solve.timeMs))
    var open by remember(solve.id) { mutableStateOf(0) }
    val shot = shots[open.coerceIn(shots.indices)]
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Check splits · ${shot.label} at ${formatTime(shot.offsetMs, decimals)}") },
        text = {
            Column(Modifier.width(600.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (splits.isEmpty()) {
                    Text(
                        "This solve has no splits, so only the stop has a photo. Add splits with Edit splits.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
                Photo(shot.jpeg, 600.dp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    shots.forEachIndexed { i, s ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                .background(if (i == open) colors.primaryContainer else colors.surface)
                                .clickable { open = i }.padding(4.dp),
                        ) {
                            Photo(s.jpeg, 104.dp)
                            Text(s.label, style = MaterialTheme.typography.labelSmall)
                            Text(formatTime(s.offsetMs, decimals), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                Text(
                    "Does each photo show that phase just finished? If not, fix the split in Edit splits: the photo there follows the marker as you drag it.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { open-- }, enabled = open > 0) { Text("‹ Previous") }
                TextButton(onClick = { open++ }, enabled = open < shots.lastIndex) { Text("Next ›") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = { TextButton(onClick = onEdit) { Text("Edit splits…") } },
    )
}

/** A recorded photo at [width] (4:3), or a placeholder when there's no frame for that moment. */
@Composable
fun Photo(jpeg: ByteArray?, width: Dp) {
    val image = rememberJpeg(jpeg)
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, colors.outlineVariant), modifier = Modifier.width(width).aspectRatio(4f / 3f)) {
        if (image != null) {
            Image(image, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                Text("No photo", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
