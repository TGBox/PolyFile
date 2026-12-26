package com.example.polyfile.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.polyfile.R
import com.example.polyfile.data.document.DocumentFormat
import com.example.polyfile.data.repository.RecentFile
import com.example.polyfile.ui.theme.PolyFileTheme

/** Start screen with the recently opened documents and one button to open a file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    recentFiles: List<RecentFile>,
    onPickClick: () -> Unit,
    onRecentClick: (RecentFile) -> Unit,
    onRemoveClick: (RecentFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onPickClick,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.open_file)) },
            )
        },
    ) { innerPadding ->
        if (recentFiles.isEmpty()) {
            EmptyHint(Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding(),
                    // Leaves room to scroll the last entry above the button.
                    bottom = innerPadding.calculateBottomPadding() + 88.dp,
                ),
            ) {
                item {
                    Text(
                        text = stringResource(R.string.recent_files),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(recentFiles, key = { it.uri }) { file ->
                    RecentFileItem(file, { onRecentClick(file) }, { onRemoveClick(file) })
                }
            }
        }
    }
}

@Composable
private fun RecentFileItem(file: RecentFile, onClick: () -> Unit, onRemoveClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { FormatBadge(file.format) },
        headlineContent = { Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(DateUtils.getRelativeTimeSpanString(file.openedAt).toString()) },
        trailingContent = {
            IconButton(onClick = onRemoveClick) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.remove_recent, file.name),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun FormatBadge(format: DocumentFormat) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .background(badgeColor(format), RoundedCornerShape(10.dp)),
    ) {
        Text(
            text = format.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

private fun badgeColor(format: DocumentFormat): Color = when (format) {
    DocumentFormat.PDF -> Color(0xFFB3261E)
    DocumentFormat.DOCX, DocumentFormat.ODT, DocumentFormat.RTF -> Color(0xFF1F5FBF)
    DocumentFormat.XLSX, DocumentFormat.ODS, DocumentFormat.CSV -> Color(0xFF1B7340)
    DocumentFormat.PPTX, DocumentFormat.ODP -> Color(0xFFB4481A)
    DocumentFormat.EPUB, DocumentFormat.IMAGE -> Color(0xFF7A4595)
    else -> Color(0xFF566069)
}

@Composable
private fun EmptyHint(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            text = stringResource(R.string.empty_text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    PolyFileTheme {
        HomeScreen(
            recentFiles = listOf(
                RecentFile("1", "Rechnung.pdf", DocumentFormat.PDF, System.currentTimeMillis()),
                RecentFile("2", "Haushalt 2026.xlsx", DocumentFormat.XLSX, System.currentTimeMillis()),
            ),
            onPickClick = {},
            onRecentClick = {},
            onRemoveClick = {},
        )
    }
}
