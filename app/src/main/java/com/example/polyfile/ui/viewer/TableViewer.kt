package com.example.polyfile.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.polyfile.R
import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.Sheet
import com.example.polyfile.ui.screens.TruncatedNotice
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WIDTH_SAMPLE_ROWS = 200
private const val MAX_CELL_CHARACTERS = 32
private val NUMBER = Regex("[-+]?\\d[\\d.,\\s\u00A0\u202F]*\\s?[%€$£]?")

/** Position of a search match. */
private data class CellPosition(val row: Int, val column: Int)

/** Spreadsheet grid with one tab per sheet. */
@Composable
internal fun TableViewer(
    content: DocumentContent.Table,
    find: FindController,
    textScale: Float,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier.fillMaxSize()) {
        if (content.sheets.size > 1) {
            ScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
                content.sheets.forEachIndexed { index, sheet ->
                    Tab(
                        selected = index == selected,
                        onClick = { selected = index },
                        text = { Text(sheet.name, maxLines = 1) },
                    )
                }
            }
        }
        val sheet = content.sheets.getOrNull(selected)
        if (sheet == null || sheet.rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.empty_sheet)) }
        } else {
            if (sheet.isTruncated) TruncatedNotice()
            key(selected) { SheetGrid(sheet, find, textScale) }
        }
    }
}

@Composable
private fun SheetGrid(sheet: Sheet, find: FindController, textScale: Float) {
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val characterWidth = with(density) { (9.sp * textScale).toPx() }
    val cellPadding = with(density) { 20.dp.toPx() }
    // Left edge of every column in pixels, followed by the total width.
    val edges = remember(sheet, characterWidth) { columnEdges(sheet, characterWidth, cellPadding) }
    val rowHeight = with(density) { (22.sp * textScale).toDp() } + 12.dp
    val numberWidth = with(density) {
        (characterWidth * sheet.rows.last().number.toString().length + cellPadding).toDp()
    }

    var scrollX by remember { mutableFloatStateOf(0f) }
    var viewport by remember { mutableIntStateOf(0) }
    val maxScroll = (edges.last() - viewport).coerceAtLeast(0f)
    val horizontal = rememberScrollableState { delta ->
        val previous = scrollX
        scrollX = (scrollX - delta).coerceIn(0f, maxScroll)
        previous - scrollX
    }
    // Only the columns on screen are composed, which keeps wide sheets fast.
    val visible by remember(edges) {
        derivedStateOf {
            val last = edges.size - 2
            val from = (0..last).firstOrNull { edges[it + 1] > scrollX } ?: last
            val to = (from..last).lastOrNull { edges[it] < scrollX + viewport } ?: from
            from..to
        }
    }

    var match by remember { mutableStateOf<CellPosition?>(null) }
    var openCell by remember { mutableStateOf<String?>(null) }
    SheetSearch(sheet, find) { position ->
        match = position
        if (position != null) {
            listState.scrollToItem((position.row - 2).coerceAtLeast(0))
            val isHidden = edges[position.column] < scrollX || edges[position.column + 1] > scrollX + viewport
            if (isHidden) scrollX = (edges[position.column] - cellPadding).coerceIn(0f, maxScroll)
        }
    }

    val columns: @Composable RowScope.(@Composable (Int, Dp) -> Unit) -> Unit = { cell ->
        Box(Modifier.weight(1f).clipToBounds()) {
            Row(
                Modifier
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .offset { IntOffset((edges[visible.first] - scrollX).roundToInt(), 0) },
            ) {
                for (column in visible) {
                    cell(column, with(density) { (edges[column + 1] - edges[column]).toDp() })
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().scrollable(horizontal, Orientation.Horizontal)) {
        val headerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        Row(Modifier.fillMaxWidth().background(headerColor)) {
            Cell("", numberWidth, rowHeight, textScale)
            Box(Modifier.weight(1f).onSizeChanged { viewport = it.width }) {
                Row { columns { column, width -> Cell(columnName(column), width, rowHeight, textScale, isHeader = true) } }
            }
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            items(sheet.rows.size) { index ->
                val row = sheet.rows[index]
                Row(Modifier.fillMaxWidth()) {
                    Cell(row.number.toString(), numberWidth, rowHeight, textScale, headerColor, isHeader = true)
                    columns { column, width ->
                        val text = row.cells.getOrElse(column) { "" }
                        val isMatch = match == CellPosition(index, column)
                        Cell(
                            text = text,
                            width = width,
                            height = rowHeight,
                            textScale = textScale,
                            background = if (isMatch) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent,
                            onClick = { openCell = text }.takeIf { text.isNotEmpty() },
                        )
                    }
                }
            }
        }
    }

    openCell?.let { text -> CellDialog(text) { openCell = null } }
}

@Composable
private fun Cell(
    text: String,
    width: Dp,
    height: Dp,
    textScale: Float,
    background: Color = Color.Transparent,
    isHeader: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .width(width)
            .height(height)
            .background(background)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp),
    ) {
        Text(
            text = text,
            fontSize = 14.sp * textScale,
            lineHeight = 20.sp * textScale,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textAlign = when {
                isHeader -> TextAlign.Center
                NUMBER.matches(text) -> TextAlign.End
                else -> TextAlign.Start
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Shows the full text of a cell that may be cut off in the grid. */
@Composable
private fun CellDialog(text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        text = {
            SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        },
    )
}

/** Runs searches in the background and reports the current match to [onMatch]. */
@Composable
private fun SheetSearch(sheet: Sheet, find: FindController, onMatch: suspend (CellPosition?) -> Unit) {
    val scope = rememberCoroutineScope()
    DisposableEffect(sheet, find) {
        var matches = emptyList<CellPosition>()
        var current = 0
        var job: Job? = null

        fun show() {
            find.report(current, matches.size)
            scope.launch(Dispatchers.Main.immediate) { onMatch(matches.getOrNull(current)) }
        }

        find.onSearch = { query ->
            job?.cancel()
            // Scrolling to a match measures the list, which is only allowed on the main thread.
            job = scope.launch(Dispatchers.Main.immediate) {
                matches = withContext(Dispatchers.Default) { findCells(sheet, query) }
                current = 0
                show()
            }
        }
        find.onStep = { forward ->
            if (matches.isNotEmpty()) {
                current = (current + if (forward) 1 else -1).mod(matches.size)
                show()
            }
        }
        // Repeats an active search when the sheet changes.
        if (find.query.isNotEmpty()) find.onSearch(find.query)
        onDispose {
            find.onSearch = {}
            find.onStep = {}
        }
    }
}

private fun findCells(sheet: Sheet, query: String): List<CellPosition> {
    if (query.isEmpty()) return emptyList()
    return sheet.rows.flatMapIndexed { row, content ->
        content.cells.indices
            .filter { content.cells[it].contains(query, ignoreCase = true) }
            .map { CellPosition(row, it) }
    }
}

private fun columnEdges(sheet: Sheet, characterWidth: Float, padding: Float): FloatArray {
    val lengths = IntArray(sheet.columnCount) { 3 }
    for (row in sheet.rows.take(WIDTH_SAMPLE_ROWS)) {
        row.cells.forEachIndexed { column, text ->
            lengths[column] = maxOf(lengths[column], text.length.coerceAtMost(MAX_CELL_CHARACTERS))
        }
    }
    val edges = FloatArray(lengths.size + 1)
    lengths.forEachIndexed { column, length ->
        edges[column + 1] = edges[column] + length * characterWidth + padding
    }
    return edges
}

/** Spreadsheet column name: A, B, ..., Z, AA, AB. */
private fun columnName(index: Int): String {
    var rest = index
    var name = ""
    while (rest >= 0) {
        name = ('A' + rest % 26) + name
        rest = rest / 26 - 1
    }
    return name
}
