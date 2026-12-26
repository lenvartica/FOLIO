package com.example.ui.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AnnotationEntity
import com.example.engine.PdfToolsEngine

enum class AnnotationTool(val label: String, val typeKey: String) {
    PEN("Pen", "DRAW"),
    HIGHLIGHT("Highlight", "HIGHLIGHT"),
    UNDERLINE("Underline", "UNDERLINE"),
    STRIKE("Strike", "STRIKE"),
    NOTE("Note", "NOTE"),
    RECT("Box", "SHAPE_RECT"),
    ARROW("Arrow", "SHAPE_ARROW"),
    SIGNATURE("Sign", "SIGNATURE"),
    REDACT("Redact", "REDACT")
}

private val ANNOTATION_PALETTE = listOf(
    "#FDE047" to "Yellow",
    "#3B82F6" to "Blue",
    "#EF4444" to "Red",
    "#10B981" to "Green",
    "#8B5CF6" to "Violet",
    "#111827" to "Ink"
)

@Composable
fun AnnotationToolbar(
    activeTool: AnnotationTool,
    activeColorHex: String,
    canUndo: Boolean,
    canRedo: Boolean,
    annotationCount: Int,
    onSelectTool: (AnnotationTool) -> Unit,
    onSelectColor: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenSignature: () -> Unit,
    onClearPage: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnnotationTool.entries.forEach { tool ->
                    val icon = when (tool) {
                        AnnotationTool.PEN -> Icons.Filled.Brush
                        AnnotationTool.HIGHLIGHT -> Icons.Filled.Highlight
                        AnnotationTool.UNDERLINE -> Icons.Filled.FormatUnderlined
                        AnnotationTool.STRIKE -> Icons.Filled.FormatStrikethrough
                        AnnotationTool.NOTE -> Icons.Filled.StickyNote2
                        AnnotationTool.RECT -> Icons.Filled.CropSquare
                        AnnotationTool.ARROW -> Icons.Filled.NorthEast
                        AnnotationTool.SIGNATURE -> Icons.Filled.Draw
                        AnnotationTool.REDACT -> Icons.Filled.Block
                    }
                    FilterChip(
                        selected = activeTool == tool,
                        onClick = {
                            if (tool == AnnotationTool.SIGNATURE) onOpenSignature()
                            else onSelectTool(tool)
                        },
                        label = { Text(tool.label, style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("ann_tool_${tool.name.lowercase()}")
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ANNOTATION_PALETTE.forEach { (hex, label) ->
                        val color = parseComposeColor(hex)
                        val selected = activeColorHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable { onSelectColor(hex) }
                                .testTag("ann_color_${label.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = label,
                                    tint = if (hex == "#FDE047") Color.Black else Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag("ann_undo_btn")) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo annotation")
                    }
                    IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag("ann_redo_btn")) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo annotation")
                    }
                    if (annotationCount > 0) {
                        IconButton(onClick = onClearPage, modifier = Modifier.testTag("ann_clear_btn")) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear annotations")
                        }
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("ann_done_btn")) {
                        Icon(Icons.Filled.Close, contentDescription = "Done annotating")
                    }
                }
            }
        }
    }
}

@Composable
fun PageAnnotationOverlay(
    documentId: String,
    pageIndex: Int,
    annotations: List<AnnotationEntity>,
    isEditMode: Boolean,
    activeTool: AnnotationTool,
    activeColorHex: String,
    onAddAnnotation: (AnnotationEntity) -> Unit,
    onDeleteAnnotation: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeStroke = remember { mutableStateListOf<Offset>() }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    var pendingNotePos by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var noteInputText by remember { mutableStateOf("") }
    var selectedNote by remember { mutableStateOf<AnnotationEntity?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isEditMode && activeTool == AnnotationTool.NOTE) {
                        Modifier.pointerInput(pageIndex, activeTool) {
                            detectTapGestures { offset ->
                                val w = size.width.coerceAtLeast(1)
                                val h = size.height.coerceAtLeast(1)
                                pendingNotePos = (offset.x / w).coerceIn(0f, 0.85f) to (offset.y / h).coerceIn(0f, 0.9f)
                                noteInputText = ""
                            }
                        }
                    } else if (isEditMode) {
                        Modifier.pointerInput(pageIndex, activeTool, activeColorHex) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    if (activeTool == AnnotationTool.PEN) {
                                        activeStroke.clear()
                                        activeStroke.add(start)
                                    } else {
                                        dragStart = start
                                        dragCurrent = start
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (activeTool == AnnotationTool.PEN) {
                                        activeStroke.add(change.position)
                                    } else {
                                        dragCurrent = change.position
                                    }
                                },
                                onDragEnd = {
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    if (activeTool == AnnotationTool.PEN && activeStroke.size >= 2) {
                                        val serialized = activeStroke.joinToString(";") {
                                            "%.4f,%.4f".format((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f))
                                        }
                                        onAddAnnotation(
                                            AnnotationEntity(
                                                documentId = documentId,
                                                pageIndex = pageIndex,
                                                type = "DRAW",
                                                colorHex = activeColorHex,
                                                pathData = serialized
                                            )
                                        )
                                        activeStroke.clear()
                                    } else if (dragStart != null && dragCurrent != null) {
                                        val s = dragStart!!
                                        val e = dragCurrent!!
                                        val x = (minOf(s.x, e.x) / w).coerceIn(0f, 1f)
                                        val y = (minOf(s.y, e.y) / h).coerceIn(0f, 1f)
                                        val fw = (kotlin.math.abs(e.x - s.x) / w).coerceAtLeast(0.03f)
                                        val fh = (kotlin.math.abs(e.y - s.y) / h).coerceAtLeast(0.025f)
                                        val (ax, ay, aw, ah) = if (activeTool == AnnotationTool.ARROW) {
                                            listOf(s.x / w, s.y / h, (e.x - s.x) / w, (e.y - s.y) / h)
                                        } else {
                                            listOf(x, y, fw, fh)
                                        }
                                        onAddAnnotation(
                                            AnnotationEntity(
                                                documentId = documentId,
                                                pageIndex = pageIndex,
                                                type = activeTool.typeKey,
                                                colorHex = if (activeTool == AnnotationTool.REDACT) "#000000" else activeColorHex,
                                                xFrac = ax,
                                                yFrac = ay,
                                                wFrac = aw,
                                                hFrac = ah
                                            )
                                        )
                                        dragStart = null
                                        dragCurrent = null
                                    }
                                },
                                onDragCancel = {
                                    activeStroke.clear()
                                    dragStart = null
                                    dragCurrent = null
                                }
                            )
                        }
                    } else Modifier
                )
        ) {
            val w = size.width
            val h = size.height

            for (ann in annotations) {
                val c = parseComposeColor(ann.colorHex)
                val left = ann.xFrac * w
                val top = ann.yFrac * h
                val rw = ann.wFrac * w
                val rh = ann.hFrac * h
                when (ann.type) {
                    "HIGHLIGHT" -> drawRect(c.copy(alpha = 0.36f), Offset(left, top), Size(rw, rh))
                    "UNDERLINE" -> drawLine(c, Offset(left, top + rh), Offset(left + rw, top + rh), strokeWidth = 4f)
                    "STRIKE" -> drawLine(c, Offset(left, top + rh / 2f), Offset(left + rw, top + rh / 2f), strokeWidth = 4f)
                    "REDACT" -> drawRect(Color.Black, Offset(left, top), Size(rw, rh))
                    "SHAPE_RECT" -> drawRect(c, Offset(left, top), Size(rw, rh), style = Stroke(width = 4f))
                    "SHAPE_ARROW" -> {
                        val end = Offset(left + rw, top + rh)
                        drawLine(c, Offset(left, top), end, strokeWidth = 5f, cap = StrokeCap.Round)
                        drawCircle(c, radius = 8f, center = end)
                    }
                    "DRAW", "SIGNATURE" -> {
                        val pts = PdfToolsEngine.parsePathPoints(ann.pathData)
                        if (pts.size >= 2) {
                            val p = Path().apply {
                                moveTo(pts.first().first * w, pts.first().second * h)
                                for (k in 1 until pts.size) {
                                    lineTo(pts[k].first * w, pts[k].second * h)
                                }
                            }
                            drawPath(
                                p,
                                color = if (ann.type == "SIGNATURE") Color(0xFF0F172A) else c,
                                style = Stroke(
                                    width = if (ann.type == "SIGNATURE") 4.5f else 5f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                }
            }

            // Live preview of active drag
            if (activeStroke.size >= 2) {
                val p = Path().apply {
                    moveTo(activeStroke.first().x, activeStroke.first().y)
                    for (k in 1 until activeStroke.size) lineTo(activeStroke[k].x, activeStroke[k].y)
                }
                drawPath(p, color = parseComposeColor(activeColorHex), style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (dragStart != null && dragCurrent != null) {
                val s = dragStart!!
                val e = dragCurrent!!
                val c = if (activeTool == AnnotationTool.REDACT) Color.Black else parseComposeColor(activeColorHex)
                if (activeTool == AnnotationTool.ARROW) {
                    drawLine(c, s, e, strokeWidth = 4f, cap = StrokeCap.Round)
                } else {
                    drawRect(
                        color = c.copy(alpha = if (activeTool == AnnotationTool.REDACT) 0.85f else 0.3f),
                        topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                        size = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y))
                    )
                }
            }
        }

        // Sticky note chips positioned on page
        annotations.filter { it.type == "NOTE" }.forEach { note ->
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val xOff = maxWidth * note.xFrac
                val yOff = maxHeight * note.yFrac
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFEF08A),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .padding(start = xOff.coerceAtLeast(0.dp), top = yOff.coerceAtLeast(0.dp))
                        .minimumInteractiveComponentSize()
                        .clickable { selectedNote = note }
                        .testTag("sticky_note_${note.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.StickyNote2, contentDescription = "Sticky note", tint = Color(0xFF854D0E), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(note.text.take(20), style = MaterialTheme.typography.labelSmall, color = Color(0xFF422006))
                    }
                }
            }
        }
    }

    pendingNotePos?.let { (nx, ny) ->
        AlertDialog(
            onDismissRequest = { pendingNotePos = null },
            title = { Text("Add Sticky Note") },
            text = {
                OutlinedTextField(
                    value = noteInputText,
                    onValueChange = { noteInputText = it },
                    label = { Text("Note comment") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("sticky_note_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (noteInputText.isNotBlank()) {
                            onAddAnnotation(
                                AnnotationEntity(
                                    documentId = documentId,
                                    pageIndex = pageIndex,
                                    type = "NOTE",
                                    colorHex = "#FEF08A",
                                    text = noteInputText.trim(),
                                    xFrac = nx,
                                    yFrac = ny
                                )
                            )
                        }
                        pendingNotePos = null
                    },
                    modifier = Modifier.testTag("sticky_note_save_btn")
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { pendingNotePos = null }) { Text("Cancel") }
            }
        )
    }

    selectedNote?.let { note ->
        AlertDialog(
            onDismissRequest = { selectedNote = null },
            title = { Text("Sticky Note • Page ${note.pageIndex + 1}") },
            text = { Text(note.text) },
            confirmButton = {
                TextButton(onClick = { selectedNote = null }) { Text("Close") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onDeleteAnnotation(note.id)
                        selectedNote = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSaveSignature: (pathData: String) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val current = remember { mutableStateListOf<Offset>() }
    var canvasW by remember { mutableStateOf(1f) }
    var canvasH by remember { mutableStateOf(1f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.BorderColor, contentDescription = null)
                Text("Insert Signature")
            }
        },
        text = {
            Column {
                Text(
                    "Draw your signature below. It will be placed on the current page.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    canvasW = size.width.toFloat().coerceAtLeast(1f)
                                    canvasH = size.height.toFloat().coerceAtLeast(1f)
                                    current.clear()
                                    current.add(start)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    current.add(change.position)
                                },
                                onDragEnd = {
                                    if (current.size >= 2) strokes.add(current.toList())
                                    current.clear()
                                }
                            )
                        }
                        .testTag("signature_pad_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        canvasW = size.width.coerceAtLeast(1f)
                        canvasH = size.height.coerceAtLeast(1f)
                        val all = strokes + listOf(current.toList())
                        for (s in all) {
                            if (s.size >= 2) {
                                val path = Path().apply {
                                    moveTo(s.first().x, s.first().y)
                                    for (i in 1 until s.size) lineTo(s[i].x, s[i].y)
                                }
                                drawPath(path, Color(0xFF0F172A), style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        // Baseline
                        drawLine(Color(0xFFCBD5E1), Offset(24f, size.height * 0.78f), Offset(size.width - 24f, size.height * 0.78f), strokeWidth = 2f)
                    }
                }
                TextButton(onClick = { strokes.clear(); current.clear() }) { Text("Clear Pad") }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val primary = strokes.firstOrNull().orEmpty()
                    if (primary.size >= 2) {
                        // Place signature in lower-right quadrant neatly
                        val serialized = primary.joinToString(";") { pt ->
                            val sx = 0.50f + (pt.x / canvasW).coerceIn(0f, 1f) * 0.40f
                            val sy = 0.76f + (pt.y / canvasH).coerceIn(0f, 1f) * 0.16f
                            "%.4f,%.4f".format(sx, sy)
                        }
                        onSaveSignature(serialized)
                    }
                    onDismiss()
                },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.testTag("signature_save_btn")
            ) { Text("Insert") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun parseComposeColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(Color(0xFFFDE047))
