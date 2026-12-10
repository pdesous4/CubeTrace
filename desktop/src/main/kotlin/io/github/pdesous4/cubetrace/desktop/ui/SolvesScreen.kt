package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.model.ModeRules
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.stats.PenaltyFilter
import io.github.pdesous4.cubetrace.core.stats.SolveRow
import io.github.pdesous4.cubetrace.core.stats.SolveSort
import io.github.pdesous4.cubetrace.core.stats.queryRows
import io.github.pdesous4.cubetrace.core.time.formatSolve
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.desktop.AppState

private val SORT_LABELS = mapOf(
    SolveSort.NEWEST to "Newest first", SolveSort.OLDEST to "Oldest first",
    SolveSort.FASTEST to "Fastest first", SolveSort.SLOWEST to "Slowest first",
)
private val PENALTY_LABELS = mapOf(PenaltyFilter.ALL to "All", PenaltyFilter.OK to "OK", PenaltyFilter.PLUS2 to "+2", PenaltyFilter.DNF to "DNF")

@Composable
fun SolvesScreen(state: AppState) {
    val settings by state.settings.collectAsState()
    val stats by state.stats.collectAsState()
    val rounds by state.scopeRounds.collectAsState()
    val current by state.currentSession.collectAsState()
    val mode = settings.currentMode
    val decimals = settings.decimals

    var sort by remember { mutableStateOf(SolveSort.NEWEST) }
    var penalty by remember { mutableStateOf(PenaltyFilter.ALL) }
    var search by remember { mutableStateOf("") }
    var commentedOnly by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(-1) }
    var openId by remember { mutableStateOf<String?>(null) }
    var deleted by remember { mutableStateOf<Solve?>(null) }

    val allRows = stats?.rows.orEmpty()
    val rows = remember(allRows, sort, penalty, search, commentedOnly) { queryRows(allRows, sort, penalty, search, commentedOnly) }
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }

    LaunchedEffect(sort, penalty, search, commentedOnly) { selected = -1; listState.scrollToItem(0) }
    LaunchedEffect(selected) {
        if (selected >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.none { it.index == selected } || visible.first().index == selected || visible.last().index == selected) {
                listState.scrollToItem((selected - 3).coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Solves", mode, state.statsView.collectAsState().value?.subtitle)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(search, { search = it }, placeholder = { Text("Search comments and scrambles") }, singleLine = true, modifier = Modifier.width(300.dp))
            SingleChoiceSegmentedButtonRow {
                PenaltyFilter.entries.forEachIndexed { i, p ->
                    SegmentedButton(selected = penalty == p, onClick = { penalty = p }, shape = SegmentedButtonDefaults.itemShape(i, PenaltyFilter.entries.size)) {
                        Text(PENALTY_LABELS.getValue(p))
                    }
                }
            }
            FilterChip(selected = commentedOnly, onClick = { commentedOnly = !commentedOnly }, label = { Text("Has comment") })
            SortMenu(sort) { sort = it }
            Spacer(Modifier.weight(1f))
            Text(
                if (rows.size == allRows.size) "${rows.size} solves" else "${rows.size} of ${allRows.size} solves",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        deleted?.let { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Deleted a ${formatSolve(d.timeMs, d.penalty, decimals)} solve.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { state.restoreSolve(d); deleted = null }) { Text("Undo") }
            }
        }

        if (allRows.isEmpty()) {
            EmptyState(state, mode)
            return@Column
        }

        TableHeader()
        HorizontalDivider()
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || rows.isEmpty()) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> { selected = (selected + 1).coerceAtMost(rows.lastIndex); true }
                        Key.DirectionUp -> { selected = (selected - 1).coerceAtLeast(0); true }
                        Key.MoveHome -> { selected = 0; true }
                        Key.MoveEnd -> { selected = rows.lastIndex; true }
                        Key.PageDown -> { selected = (selected + 20).coerceAtMost(rows.lastIndex); true }
                        Key.PageUp -> { selected = (selected - 20).coerceAtLeast(0); true }
                        Key.Enter, Key.NumPadEnter -> { rows.getOrNull(selected)?.let { openId = it.solve.id }; true }
                        else -> false
                    }
                },
        ) {
            if (rows.isEmpty()) {
                Text("No solves match.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(rows, key = { _, r -> r.solve.id }) { i, row ->
                    SolveRowView(row, i == selected, decimals) { selected = i; openId = row.solve.id; focus.requestFocus() }
                }
            }
        }
        Text(
            "↑/↓ to move, Enter to open. Retries (↻) aren't numbered and don't count in averages unless turned on in Settings.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // Look the solve up again so the dialog shows edits as soon as they're saved.
    val open = openId?.let { id -> allRows.firstOrNull { it.solve.id == id } }
    if (open != null) {
        SolveDialog(
            row = open,
            decimals = decimals,
            phases = current?.phases.orEmpty(),
            onSplits = { state.setSplits(open.solve, it) },
            canRetry = ModeRules.canRetry(mode) && open.solve.mode == SolveMode.PRACTICE && open.solve.scramble.isNotBlank(),
            canDelete = ModeRules.canDelete(open.solve, rounds),
            onPenalty = { state.setPenalty(open.solve, it) },
            onComment = { state.setComment(open.solve, it) },
            onDelete = { if (state.deleteSolve(open.solve)) deleted = open.solve; openId = null },
            onRetry = { openId = null; state.retryScramble(open.solve) },
            onDismiss = { openId = null; focus.requestFocus() },
        )
    }
}

@Composable
private fun SortMenu(sort: SolveSort, onSort: (SolveSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("${SORT_LABELS.getValue(sort)}  ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SolveSort.entries.forEach { s ->
                DropdownMenuItem(text = { Text(SORT_LABELS.getValue(s)) }, onClick = { onSort(s); open = false })
            }
        }
    }
}

private const val W_NUM = 64
private const val W_TIME = 120
private const val W_AVG = 96
private const val W_DATE = 150

@Composable
private fun TableHeader() {
    Row(Modifier.padding(horizontal = 12.dp)) {
        @Composable fun h(text: String, w: Int?, end: Boolean = true) = Text(
            text, if (w != null) Modifier.width(w.dp) else Modifier,
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = if (end) TextAlign.End else TextAlign.Start,
        )
        h("#", W_NUM); h("Time", W_TIME); h("ao5", W_AVG); h("ao12", W_AVG)
        Spacer(Modifier.width(24.dp)); h("Date", W_DATE, end = false); h("Comment", null, end = false)
    }
}

@Composable
private fun SolveRowView(row: SolveRow, selected: Boolean, decimals: Int, onClick: () -> Unit) {
    val s = row.solve
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(row.number?.toString() ?: "↻", Modifier.width(W_NUM.dp), textAlign = TextAlign.End, color = muted)
        Text(formatSolve(s.timeMs, s.penalty, decimals), Modifier.width(W_TIME.dp), textAlign = TextAlign.End, fontFamily = FontFamily.Monospace)
        Text(formatTime(row.ao5, decimals).takeIf { row.ao5 != null } ?: "", Modifier.width(W_AVG.dp), textAlign = TextAlign.End, fontFamily = FontFamily.Monospace, color = muted)
        Text(formatTime(row.ao12, decimals).takeIf { row.ao12 != null } ?: "", Modifier.width(W_AVG.dp), textAlign = TextAlign.End, fontFamily = FontFamily.Monospace, color = muted)
        Spacer(Modifier.width(24.dp))
        Text(formatDateTime(s.solvedAt), Modifier.width(W_DATE.dp), color = muted)
        Text(s.comment, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SolveDialog(
    row: SolveRow,
    decimals: Int,
    phases: List<String>,
    onSplits: (List<Split>) -> Unit,
    canRetry: Boolean,
    canDelete: Boolean,
    onPenalty: (Penalty) -> Unit,
    onComment: (String) -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = row.solve
    var comment by remember(s.id) { mutableStateOf(s.comment) }
    var editingSplits by remember(s.id) { mutableStateOf(false) }
    val phaseNames = phaseNamesFor(s, phases)
    val close = { if (comment.trim() != s.comment) onComment(comment.trim()); onDismiss() }
    AlertDialog(
        onDismissRequest = close,
        title = {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatSolve(s.timeMs, s.penalty, decimals), fontFamily = FontFamily.Monospace)
                Text(
                    (row.number?.let { "Solve #$it" } ?: "Retry ↻") + " · " + formatDateTime(s.solvedAt),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (s.scramble.isNotBlank()) {
                    SelectionContainer { Text(s.scramble, fontFamily = FontFamily.Monospace) }
                }
                SingleChoiceSegmentedButtonRow {
                    listOf(Penalty.OK to "OK", Penalty.PLUS2 to "+2", Penalty.DNF to "DNF").forEachIndexed { i, (p, label) ->
                        SegmentedButton(selected = s.penalty == p, onClick = { onPenalty(p) }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                    }
                }
                phaseNames?.let { PhaseBreakdown(s, it, decimals) }
                OutlinedTextField(comment, { comment = it }, label = { Text("Comment") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canRetry) OutlinedButton(onClick = onRetry) { Text("Retry this scramble") }
                    if (canDelete) OutlinedButton(onClick = onDelete) { Text("Delete") }
                    if (phaseNames != null) OutlinedButton(onClick = { editingSplits = true }) {
                        Text(if (s.splits.isEmpty()) "Add splits…" else "Edit splits…")
                    }
                }
                if (s.mode == SolveMode.COMP) {
                    Text(
                        if (canDelete) "Comp solves can't be retried. Deleting this one frees its slot in the current round."
                        else "Comp solves can't be retried, and only the current round's solves can be deleted.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Done") } },
    )
    if (editingSplits && phaseNames != null) {
        SplitEditorDialog(s, phaseNames, decimals, onSave = onSplits, onDismiss = { editingSplits = false })
    }
}
