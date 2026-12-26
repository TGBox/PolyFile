package com.example.polyfile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.polyfile.data.document.DocumentFormat

/** Colored tile with the short name of a format, or a dash for unsupported file types. */
@Composable
internal fun FormatBadge(format: DocumentFormat?) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .background(badgeColor(format), RoundedCornerShape(10.dp)),
    ) {
        Text(
            text = format?.label ?: "–",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

private fun badgeColor(format: DocumentFormat?): Color = when (format) {
    DocumentFormat.PDF -> Color(0xFFB3261E)
    DocumentFormat.DOCX, DocumentFormat.ODT, DocumentFormat.RTF -> Color(0xFF1F5FBF)
    DocumentFormat.XLSX, DocumentFormat.ODS, DocumentFormat.CSV -> Color(0xFF1B7340)
    DocumentFormat.PPTX, DocumentFormat.ODP -> Color(0xFFB4481A)
    DocumentFormat.EPUB, DocumentFormat.IMAGE -> Color(0xFF7A4595)
    else -> Color(0xFF566069)
}
