package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.DocumentRecordEntity
import com.example.engine.DocumentCategory
import com.example.engine.DocumentFormat
import com.example.ui.formatByteSize
import com.example.ui.theme.ArchiveTeal
import com.example.ui.theme.CodeCyan
import com.example.ui.theme.EbookViolet
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GraphiteInk
import com.example.ui.theme.ImageRose
import com.example.ui.theme.PdfRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SheetGreen
import com.example.ui.theme.SlideAmber
import com.example.ui.theme.WordBlue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Original Folio minimalist folded-page symbol with electric-blue corner accent.
 */
@Composable
fun FolioLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    darkTile: Boolean = true
) {
    val tileBg = if (darkTile) Color(0xFF1F2328) else PureWhite
    val borderCol = if (darkTile) Color(0xFF3F3F46) else Color(0xFFDCDFE4)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.26f))
            .background(tileBg)
            .border(1.dp, borderCol, RoundedCornerShape(size * 0.26f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            val fold = w * 0.30f
            val left = w * 0.12f
            val right = w * 0.88f
            val top = h * 0.06f
            val bottom = h * 0.94f

            val pagePath = Path().apply {
                moveTo(left, top)
                lineTo(right - fold, top)
                lineTo(right, top + fold)
                lineTo(right, bottom)
                lineTo(left, bottom)
                close()
            }
            drawPath(pagePath, color = if (darkTile) PureWhite else Color(0xFFF3F4F6))

            val cornerPath = Path().apply {
                moveTo(right - fold, top)
                lineTo(right, top + fold)
                lineTo(right - fold, top + fold)
                close()
            }
            drawPath(cornerPath, color = if (darkTile) Color(0xFFA1A1AA) else Color(0xFF52525B))

            val lineColor = GraphiteInk.copy(alpha = 0.72f)
            val stroke = h * 0.065f
            drawLine(
                color = lineColor,
                start = Offset(left + w * 0.14f, h * 0.56f),
                end = Offset(right - w * 0.14f, h * 0.56f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = lineColor,
                start = Offset(left + w * 0.14f, h * 0.72f),
                end = Offset(right - w * 0.24f, h * 0.72f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

fun categoryVisuals(category: DocumentCategory): Pair<Color, ImageVector> = when (category) {
    DocumentCategory.PDF -> PdfRed to Icons.Filled.PictureAsPdf
    DocumentCategory.WORD -> WordBlue to Icons.Filled.Description
    DocumentCategory.SPREADSHEET -> SheetGreen to Icons.Filled.TableChart
    DocumentCategory.PRESENTATION -> SlideAmber to Icons.Filled.Slideshow
    DocumentCategory.EBOOK -> EbookViolet to Icons.Filled.MenuBook
    DocumentCategory.OPENDOCUMENT -> WordBlue to Icons.Filled.Description
    DocumentCategory.TEXT -> CodeCyan to Icons.Filled.Code
    DocumentCategory.WEB_DATA -> CodeCyan to Icons.Filled.Code
    DocumentCategory.IMAGE -> ImageRose to Icons.Filled.Image
    DocumentCategory.ARCHIVE -> ArchiveTeal to Icons.Filled.Archive
    DocumentCategory.PROPRIETARY -> Color(0xFF64748B) to Icons.Filled.Description
}

@Composable
fun FormatBadge(extension: String, category: DocumentCategory, modifier: Modifier = Modifier) {
    val (accent, icon) = categoryVisuals(category)
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.24f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = category.displayName,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = extension.uppercase().take(5).ifBlank { "DOC" },
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DocumentRowCard(
    record: DocumentRecordEntity,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    onRemoveRecent: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    onMoveToFolder: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val format = remember(record.formatId) { DocumentFormat.fromId(record.formatId) }
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("document_card_${record.id}")
            .clickable(onClick = { if (selectionMode && onToggleSelect != null) onToggleSelect() else onOpen() }),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode && onToggleSelect != null) {
                androidx.compose.material3.Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
            FormatBadge(extension = record.extension, category = format.category)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val dateStr = remember(record.lastOpenedAt, record.addedAt) {
                    val ts = if (record.lastOpenedAt > 0) record.lastOpenedAt else record.addedAt
                    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ts))
                }
                val folderSuffix = if (record.folderName.isNotBlank() && record.folderName != "General") " • ${record.folderName}" else ""
                Text(
                    text = "${format.displayName} • ${formatByteSize(record.sizeBytes)} • $dateStr$folderSuffix",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (record.readingProgress > 0f && record.totalPages > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { record.readingProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ElectricBlue,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
            if (!selectionMode) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("fav_button_${record.id}")
                ) {
                    Icon(
                        imageVector = if (record.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (record.isFavorite) "Remove from favorites" else "Add to favorites",
                        tint = if (record.isFavorite) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Document options"
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("File Information") },
                            leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                            onClick = { menuExpanded = false; onInfo() }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            onClick = { menuExpanded = false; onShare() }
                        )
                        if (onRename != null) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                onClick = { menuExpanded = false; onRename() }
                            )
                        }
                        if (onDuplicate != null) {
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                onClick = { menuExpanded = false; onDuplicate() }
                            )
                        }
                        if (onMoveToFolder != null) {
                            DropdownMenuItem(
                                text = { Text("Move to Folder") },
                                onClick = { menuExpanded = false; onMoveToFolder() }
                            )
                        }
                        if (onRemoveRecent != null) {
                            DropdownMenuItem(
                                text = { Text("Remove from Recent") },
                                onClick = { menuExpanded = false; onRemoveRecent() }
                            )
                        }
                        if (onDelete != null) {
                            DropdownMenuItem(
                                text = { Text("Remove from Library", color = MaterialTheme.colorScheme.error) },
                                onClick = { menuExpanded = false; onDelete() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DecanKonnectFooter(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Transparent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Made by Decan Konnect",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Building Technology for the World",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
}
