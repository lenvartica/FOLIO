package com.example.ui.viewer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.DocumentRecordEntity
import com.example.engine.DocumentStats

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsSheet(
    isPdf: Boolean,
    pageCount: Int,
    currentPageIndex: Int,
    stats: DocumentStats,
    annotationCount: Int,
    otherPdfDocs: List<DocumentRecordEntity>,
    onExportToText: () -> Unit,
    onExportToHtml: () -> Unit,
    onExportPagePng: () -> Unit,
    onConvertDocToPdf: () -> Unit,
    onExportAnnotatedPdf: () -> Unit,
    onRotateSavePdf: (Int) -> Unit,
    onCompressPdf: () -> Unit,
    onExtractPages: (String) -> Unit,
    onMergeWithDocs: (List<DocumentRecordEntity>) -> Unit,
    onApplyWatermark: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var addPageNumbers by remember { mutableStateOf(true) }
    var pageRangeInput by remember { mutableStateOf("1-${minOf(pageCount, 3)}") }
    val selectedMergeIds = remember { mutableStateListOf<String>() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("pdf_tools_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Studio & Export Tools", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close tools")
                }
            }

            // Document Intelligence Summary Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Document Intelligence", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "${stats.wordCount} words • ${stats.characterCount} chars • ~${stats.estimatedReadingMinutes} min read • ${stats.detectedLanguage}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Pages: ${stats.pageCount} • Tables: ${stats.tableCount} • Images: ${stats.imageCount}" +
                            if (stats.embeddedFonts.isNotEmpty()) " • Fonts: ${stats.embeddedFonts.size}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (stats.sha256Checksum.isNotBlank()) {
                        Text(
                            "SHA-256: ${stats.sha256Checksum.take(18)}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    stats.healthWarnings.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Text("Export & Convert", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { onExportToText(); onDismiss() }, modifier = Modifier.testTag("tool_export_txt")) {
                    Icon(Icons.Filled.TextSnippet, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  To TXT")
                }
                OutlinedButton(onClick = { onExportToHtml(); onDismiss() }, modifier = Modifier.testTag("tool_export_html")) {
                    Icon(Icons.Filled.Web, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  To HTML")
                }
                if (!isPdf) {
                    Button(onClick = { onConvertDocToPdf(); onDismiss() }, modifier = Modifier.testTag("tool_convert_pdf")) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Save as PDF")
                    }
                } else {
                    OutlinedButton(onClick = { onExportPagePng(); onDismiss() }, modifier = Modifier.testTag("tool_export_png")) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Page ${currentPageIndex + 1} PNG")
                    }
                    if (annotationCount > 0) {
                        Button(onClick = { onExportAnnotatedPdf(); onDismiss() }, modifier = Modifier.testTag("tool_export_annotated")) {
                            Icon(Icons.Filled.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Export Annotated PDF ($annotationCount)")
                        }
                    }
                }
            }

            if (isPdf) {
                HorizontalDivider()
                Text("PDF Page Operations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onRotateSavePdf(90); onDismiss() }, modifier = Modifier.testTag("tool_rotate_pdf")) {
                        Icon(Icons.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Rotate 90° & Save")
                    }
                    OutlinedButton(onClick = { onCompressPdf(); onDismiss() }, modifier = Modifier.testTag("tool_compress_pdf")) {
                        Icon(Icons.Filled.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Compress PDF")
                    }
                }

                // Split / Extract / Reorder
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pageRangeInput,
                        onValueChange = { pageRangeInput = it },
                        label = { Text("Pages (e.g. 1-2,4)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("tool_page_range_input")
                    )
                    Button(
                        onClick = { onExtractPages(pageRangeInput); onDismiss() },
                        modifier = Modifier.testTag("tool_extract_pages_btn")
                    ) {
                        Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Extract")
                    }
                }

                HorizontalDivider()
                Text("Watermark & Page Numbers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = watermarkText,
                    onValueChange = { watermarkText = it },
                    label = { Text("Watermark text (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tool_watermark_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = addPageNumbers, onCheckedChange = { addPageNumbers = it })
                        Text("Add page numbers", style = MaterialTheme.typography.bodyMedium)
                    }
                    Button(
                        onClick = { onApplyWatermark(watermarkText, addPageNumbers); onDismiss() },
                        enabled = watermarkText.isNotBlank() || addPageNumbers,
                        modifier = Modifier.testTag("tool_apply_watermark_btn")
                    ) {
                        Icon(Icons.Filled.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Apply & Save")
                    }
                }

                if (otherPdfDocs.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Merge with Other PDFs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        otherPdfDocs.take(12).forEach { doc ->
                            val selected = doc.id in selectedMergeIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) selectedMergeIds.remove(doc.id)
                                    else selectedMergeIds.add(doc.id)
                                },
                                label = { Text(doc.displayName, maxLines = 1) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val chosen = otherPdfDocs.filter { it.id in selectedMergeIds }
                            onMergeWithDocs(chosen)
                            onDismiss()
                        },
                        enabled = selectedMergeIds.isNotEmpty(),
                        modifier = Modifier.testTag("tool_merge_pdfs_btn")
                    ) {
                        Icon(Icons.Filled.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Merge Selected (${selectedMergeIds.size + 1} PDFs)")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
