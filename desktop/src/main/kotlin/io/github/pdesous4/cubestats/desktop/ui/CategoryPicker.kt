package io.github.pdesous4.cubestats.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubestats.core.model.Categories
import io.github.pdesous4.cubestats.core.repo.SessionInfo

/** Explains what a category does; shown where sessions are created. */
const val CATEGORY_HINT = "“All” stats combine sessions with the same event and category, so training times never count toward full-solve averages."

/**
 * A dropdown of the built-in categories, the custom ones already used by [sessions], and
 * "Custom…" to type a new one. [category] is a stored key; [onChange] receives a key.
 */
@Composable
fun CategoryPicker(category: String, sessions: List<SessionInfo>, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val custom = (sessions.map { it.category } + category).filterNot(Categories::isBuiltIn).distinct().sorted()

    Box(modifier) {
        TextButton(onClick = { open = true }) { Text("${Categories.name(category)}  ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Categories.BUILT_IN.forEach { c ->
                DropdownMenuItem(
                    text = { Text(c.name) },
                    trailingIcon = if (c.key == Categories.FULL) {
                        { Text("not training", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else null,
                    onClick = { onChange(c.key); open = false },
                )
            }
            if (custom.isNotEmpty()) {
                HorizontalDivider()
                custom.forEach { name -> DropdownMenuItem(text = { Text(name) }, onClick = { onChange(name); open = false }) }
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Custom…") }, onClick = { open = false; typing = true })
        }
    }
    if (typing) CustomCategoryDialog(onDismiss = { typing = false }) { onChange(Categories.normalize(it)); typing = false }
}

@Composable
private fun CustomCategoryDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.take(Categories.MAX_NAME) }, singleLine = true,
                    label = { Text("Name") }, placeholder = { Text("e.g. ZBLL, Roux second block") },
                )
                Text("A custom category is training: it gets its own “All” stats and never counts toward full solves.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("Use") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
