package com.lumenscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumenscan.app.ui.theme.LumenCyan
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.ExcelDocumentConverter
import com.lumenscan.app.utils.StructuredWordDocument
import com.lumenscan.app.utils.WordBlock
import com.lumenscan.app.utils.WordDocumentConverter
import com.lumenscan.app.utils.WordTextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// In-App Live "Word View & Editor" Sheet (Exact Original Format + Clean Editable Mode):
// Renders scanned documents as authentic A4 Word paper preserving borderless form columns,
// real ruled tables, indentation/alignment, and embedded Official Seals & Signatures!
@Composable
fun WordViewDialog(
    loading: Boolean,
    progressText: String,
    wordDocument: StructuredWordDocument?,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onUpdateDocument: (StructuredWordDocument) -> Unit,
    onShareDocxFile: (File) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editMode by remember { mutableStateOf(false) }
    var originalLayoutMode by remember { mutableStateOf(true) }
    var exportingDocx by remember { mutableStateOf(false) }

    val chromeBg = if (darkTheme) Color(0xFF0E1624) else Color(0xFFF1F5F9)
    val barBorder = if (darkTheme) Color(0xFF23334A) else Color(0xFFD6E0EE)
    val textPrimary = if (darkTheme) Color(0xFFF3F7FF) else Color(0xFF0F172A)
    val textSecondary = if (darkTheme) Color(0xFF9FB0C7) else Color(0xFF566882)

    fun toComposeAlign(a: WordTextAlign): TextAlign = when (a) {
        WordTextAlign.CENTER -> TextAlign.Center
        WordTextAlign.RIGHT -> TextAlign.End
        WordTextAlign.LEFT -> TextAlign.Start
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.97f)
                    .fillMaxHeight(0.90f),
                shape = RoundedCornerShape(22.dp),
                color = chromeBg,
                border = BorderStroke(1.dp, barBorder),
                shadowElevation = 14.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Top Word Document Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(LumenSkyDeep.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Description,
                                contentDescription = null,
                                tint = LumenSky,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = wordDocument?.let { "${it.title}.docx" } ?: "Word View",
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = when {
                                loading -> progressText.ifEmpty { "AI analyzing layout, ink & stamps…" }
                                wordDocument == null -> "No text recognized"
                                else -> {
                                    val tblCount = wordDocument.blocks.count { it is WordBlock.Table }
                                    val sealCount = wordDocument.blocks.count { it is WordBlock.VisualGraphic }
                                    val extras = buildList {
                                        if (tblCount > 0) add("$tblCount table")
                                        if (sealCount > 0) add("$sealCount seal/sign")
                                    }.joinToString(" · ")
                                    val suffix = if (extras.isNotEmpty()) " · $extras" else ""
                                    "${wordDocument.pageCount} pg · ${wordDocument.detectedDocType}$suffix"
                                }
                            }
                            Text(
                                text = subtitle,
                                color = textSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Toggle View / Inline Edit Mode
                        if (wordDocument != null && !loading) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (editMode) LumenEmerald else LumenSky.copy(alpha = 0.16f),
                                modifier = Modifier.clickable { editMode = !editMode }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (editMode) Icons.Default.Visibility else Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = if (editMode) Color(0xFF062016) else LumenSky,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (editMode) "Read" else "Edit",
                                        color = if (editMode) Color(0xFF062016) else LumenSky,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }

                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = textSecondary)
                        }
                    }

                    // Secondary Mode Strip: Original Format (Exact Layout + Seals) vs Clean Editable
                    if (wordDocument != null && !loading) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (originalLayoutMode) LumenSkyDeep else Color.Transparent,
                                border = BorderStroke(1.dp, if (originalLayoutMode) LumenSkyDeep else barBorder),
                                modifier = Modifier.clickable { originalLayoutMode = true }
                            ) {
                                Text(
                                    text = "Original Format",
                                    color = if (originalLayoutMode) Color.White else textSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (!originalLayoutMode) LumenSkyDeep else Color.Transparent,
                                border = BorderStroke(1.dp, if (!originalLayoutMode) LumenSkyDeep else barBorder),
                                modifier = Modifier.clickable { originalLayoutMode = false }
                            ) {
                                Text(
                                    text = "Clean Text",
                                    color = if (!originalLayoutMode) Color.White else textSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(barBorder)
                    )

                    // White A4 Paper Canvas Viewport
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(if (darkTheme) Color(0xFF090F18) else Color(0xFFE2E8F0)),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            loading -> {
                                AiWordScanningPlaceholder(
                                    progressText = progressText.ifEmpty { "AI analyzing layout, ruled tables & official seals…" },
                                    textSecondary = textSecondary
                                )
                            }
                            wordDocument == null || wordDocument.blocks.isEmpty() -> {
                                Text(
                                    text = "No readable text found on this scan. Try applying Printer Pro or clear lighting.",
                                    color = textSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(24.dp)
                                )
                            }
                            else -> {
                                // White Word Paper Sheet inside scrollable viewport
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    item {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color.White,
                                            shadowElevation = 4.dp,
                                            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                wordDocument.blocks.forEachIndexed { bIdx, block ->
                                                    when (block) {
                                                        is WordBlock.Heading -> {
                                                            if (editMode) {
                                                                EditableWordField(
                                                                    value = block.text,
                                                                    fontSizeSp = if (block.level == 1) 15 else 13,
                                                                    bold = true,
                                                                    onValueChange = { newText ->
                                                                        val nextBlocks = wordDocument.blocks.toMutableList()
                                                                        nextBlocks[bIdx] = block.copy(text = newText)
                                                                        onUpdateDocument(wordDocument.copy(blocks = nextBlocks))
                                                                    }
                                                                )
                                                            } else {
                                                                Text(
                                                                    text = block.text,
                                                                    color = Color(0xFF0F172A),
                                                                    fontWeight = FontWeight.Bold,
                                                                    fontSize = if (block.level == 1) 14.5.sp else 13.sp,
                                                                    lineHeight = if (block.level == 1) 19.sp else 17.sp,
                                                                    textAlign = toComposeAlign(block.align),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                        is WordBlock.Paragraph -> {
                                                            val startIndentDp = if (originalLayoutMode && block.align == WordTextAlign.LEFT) {
                                                                (block.indentRatio * 96f).coerceIn(0f, 52f).dp
                                                            } else 0.dp
                                                            if (editMode) {
                                                                EditableWordField(
                                                                    value = block.text,
                                                                    fontSizeSp = 12,
                                                                    bold = false,
                                                                    onValueChange = { newText ->
                                                                        val nextBlocks = wordDocument.blocks.toMutableList()
                                                                        nextBlocks[bIdx] = block.copy(text = newText)
                                                                        onUpdateDocument(wordDocument.copy(blocks = nextBlocks))
                                                                    }
                                                                )
                                                            } else {
                                                                Text(
                                                                    text = block.text,
                                                                    color = Color(0xFF1E293B),
                                                                    fontSize = 12.sp,
                                                                    lineHeight = 17.5.sp,
                                                                    textAlign = if (originalLayoutMode) toComposeAlign(block.align) else TextAlign.Start,
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(start = startIndentDp)
                                                                )
                                                            }
                                                        }
                                                        is WordBlock.FormColumns -> {
                                                            // Clean BORDERLESS aligned columns (zero ugly gray table boxes!)
                                                            val colCount = (block.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                                                            Column(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                block.rows.forEachIndexed { rIdx, row ->
                                                                    Row(
                                                                        modifier = Modifier.fillMaxWidth(),
                                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                                    ) {
                                                                        for (cIdx in 0 until colCount) {
                                                                            val cellVal = row.getOrElse(cIdx) { "" }
                                                                            val wWeight = block.columnWeights.getOrElse(cIdx) { 1f / colCount }.coerceAtLeast(0.15f)
                                                                            Box(modifier = Modifier.weight(wWeight)) {
                                                                                if (editMode) {
                                                                                    BasicTextField(
                                                                                        value = cellVal,
                                                                                        onValueChange = { updatedCell ->
                                                                                            val nextRows = block.rows.map { it.toMutableList() }.toMutableList()
                                                                                            while (nextRows[rIdx].size < colCount) nextRows[rIdx].add("")
                                                                                            nextRows[rIdx][cIdx] = updatedCell
                                                                                            val nextBlocks = wordDocument.blocks.toMutableList()
                                                                                            nextBlocks[bIdx] = block.copy(rows = nextRows)
                                                                                            onUpdateDocument(wordDocument.copy(blocks = nextBlocks))
                                                                                        },
                                                                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                                                                            color = Color(0xFF0F172A),
                                                                                            fontSize = 11.5.sp
                                                                                        ),
                                                                                        cursorBrush = SolidColor(LumenSkyDeep),
                                                                                        modifier = Modifier
                                                                                            .fillMaxWidth()
                                                                                            .clip(RoundedCornerShape(4.dp))
                                                                                            .background(Color(0xFFF1F5F9))
                                                                                            .padding(horizontal = 5.dp, vertical = 3.dp)
                                                                                    )
                                                                                } else {
                                                                                    Text(
                                                                                        text = cellVal,
                                                                                        color = Color(0xFF0F172A),
                                                                                        fontSize = 11.5.sp,
                                                                                        lineHeight = 15.5.sp
                                                                                    )
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        is WordBlock.Table -> {
                                                            // Real Bordered Multi-Column Word Table (confirmed by C++ ruled lines / data grid)
                                                            val colCount = (block.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .horizontalScroll(rememberScrollState())
                                                            ) {
                                                                Column(
                                                                    modifier = Modifier.border(1.dp, Color(0xFF94A3B8))
                                                                ) {
                                                                    block.rows.forEachIndexed { rIdx, row ->
                                                                        val isHeader = rIdx == 0
                                                                        Row(
                                                                            modifier = Modifier
                                                                                .height(IntrinsicSize.Min)
                                                                                .background(
                                                                                    if (isHeader) Color(0xFFEFF4FA)
                                                                                    else if (rIdx % 2 == 1) Color(0xFFFFFFFF)
                                                                                    else Color(0xFFF8FAFC)
                                                                                )
                                                                        ) {
                                                                            for (cIdx in 0 until colCount) {
                                                                                val cellVal = row.getOrElse(cIdx) { "" }
                                                                                Box(
                                                                                    modifier = Modifier
                                                                                        .widthIn(min = 78.dp, max = 180.dp)
                                                                                        .fillMaxHeight()
                                                                                        .border(0.5.dp, Color(0xFFCBD5E1))
                                                                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                                                                    contentAlignment = Alignment.CenterStart
                                                                                ) {
                                                                                    if (editMode) {
                                                                                        BasicTextField(
                                                                                            value = cellVal,
                                                                                            onValueChange = { updatedCell ->
                                                                                                val nextRows = block.rows.map { it.toMutableList() }.toMutableList()
                                                                                                while (nextRows[rIdx].size < colCount) nextRows[rIdx].add("")
                                                                                                nextRows[rIdx][cIdx] = updatedCell
                                                                                                val nextBlocks = wordDocument.blocks.toMutableList()
                                                                                                nextBlocks[bIdx] = block.copy(rows = nextRows)
                                                                                                onUpdateDocument(wordDocument.copy(blocks = nextBlocks))
                                                                                            },
                                                                                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                                                                                color = Color(0xFF0F172A),
                                                                                                fontSize = 11.sp,
                                                                                                fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal
                                                                                            ),
                                                                                            cursorBrush = SolidColor(LumenSkyDeep)
                                                                                        )
                                                                                    } else {
                                                                                        Text(
                                                                                            text = cellVal,
                                                                                            color = Color(0xFF0F172A),
                                                                                            fontSize = 11.sp,
                                                                                            lineHeight = 14.sp,
                                                                                            fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal
                                                                                        )
                                                                                    }
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        is WordBlock.VisualGraphic -> {
                                                            if (originalLayoutMode && block.pngBytes.isNotEmpty()) {
                                                                val imgBmp = remember(block.id) {
                                                                    BitmapFactory.decodeByteArray(
                                                                        block.pngBytes,
                                                                        0,
                                                                        block.pngBytes.size
                                                                    )?.asImageBitmap()
                                                                }
                                                                if (imgBmp != null) {
                                                                    val boxAlign = when (block.align) {
                                                                        WordTextAlign.LEFT -> Alignment.CenterStart
                                                                        WordTextAlign.CENTER -> Alignment.Center
                                                                        WordTextAlign.RIGHT -> Alignment.CenterEnd
                                                                    }
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .padding(vertical = 3.dp),
                                                                        contentAlignment = boxAlign
                                                                    ) {
                                                                        Image(
                                                                            bitmap = imgBmp,
                                                                            contentDescription = block.label,
                                                                            contentScale = ContentScale.Fit,
                                                                            modifier = Modifier
                                                                                .fillMaxWidth(block.widthRatio.coerceIn(0.22f, 0.50f))
                                                                                .aspectRatio(block.aspectRatio.coerceIn(0.45f, 4.2f))
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        is WordBlock.PageBreak -> {
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(vertical = 6.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .height(1.dp)
                                                                        .background(Color(0xFFCBD5E1))
                                                                )
                                                                Text(
                                                                    text = "Page ${block.pageNumber}",
                                                                    color = Color(0xFF64748B),
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                                Box(
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .height(1.dp)
                                                                        .background(Color(0xFFCBD5E1))
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Action Bar: Copy Text · Save .docx · Share .docx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(BorderStroke(1.dp, barBorder))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        OutlinedButton(
                            enabled = wordDocument != null && wordDocument.blocks.isNotEmpty() && !loading,
                            onClick = {
                                val doc = wordDocument ?: return@OutlinedButton
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText(doc.title, doc.toPlainFormattedText()))
                                onFeedback("Copied formatted Word text")
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                            modifier = Modifier.weight(0.95f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(" Copy", maxLines = 1, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            enabled = wordDocument != null && wordDocument.blocks.isNotEmpty() && !loading && !exportingDocx,
                            onClick = {
                                val doc = wordDocument ?: return@OutlinedButton
                                exportingDocx = true
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        val docx = WordDocumentConverter.exportDocxFile(
                                            context = context,
                                            doc = doc,
                                            includeGraphics = originalLayoutMode
                                        )
                                        WordDocumentConverter.saveDocxToDownloads(context, docx, doc.title)
                                    }
                                    exportingDocx = false
                                    onFeedback(
                                        if (saved) "Saved ${doc.title}.docx to Downloads → LumenScan"
                                        else "Could not save .docx file"
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                            modifier = Modifier.weight(0.90f)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(" .docx", maxLines = 1, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            enabled = wordDocument != null && wordDocument.blocks.isNotEmpty() && !loading && !exportingDocx,
                            onClick = {
                                val doc = wordDocument ?: return@OutlinedButton
                                exportingDocx = true
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        val xlsx = ExcelDocumentConverter.exportXlsxFromDocument(
                                            context = context,
                                            doc = doc
                                        )
                                        ExcelDocumentConverter.saveXlsxToDownloads(context, xlsx, doc.title)
                                    }
                                    exportingDocx = false
                                    onFeedback(
                                        if (saved) "Saved ${doc.title}.xlsx to Downloads → LumenScan"
                                        else "Could not save .xlsx file"
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                            modifier = Modifier.weight(0.90f)
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(" .xlsx", maxLines = 1, fontSize = 12.sp)
                        }

                        Button(
                            enabled = wordDocument != null && wordDocument.blocks.isNotEmpty() && !loading && !exportingDocx,
                            onClick = {
                                val doc = wordDocument ?: return@Button
                                exportingDocx = true
                                scope.launch {
                                    val docxFile = withContext(Dispatchers.IO) {
                                        WordDocumentConverter.exportDocxFile(
                                            context = context,
                                            doc = doc,
                                            includeGraphics = originalLayoutMode
                                        )
                                    }
                                    exportingDocx = false
                                    onShareDocxFile(docxFile)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1.05f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(" Share", color = Color.White, maxLines = 1, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// CamScanner-style Animated AI Document Wireframe & Laser Sweep shown while converting Scan -> Exact Word (.docx)
@Composable
private fun AiWordScanningPlaceholder(
    progressText: String,
    textSecondary: Color
) {
    val transition = rememberInfiniteTransition(label = "wordAiScan")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wordLaserY"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(24.dp)
    ) {
        Box(
            modifier = Modifier
                .width(126.dp)
                .height(166.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0F1B2D))
                .border(1.5.dp, LumenCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
        ) {
            val scanAccent = LumenSky
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Wireframe document lines representing layout reconstruction
                val lineColor = Color.White.copy(alpha = 0.16f)
                drawRect(
                    color = scanAccent.copy(alpha = 0.25f),
                    topLeft = Offset(size.width * 0.20f, size.height * 0.12f),
                    size = Size(size.width * 0.60f, 6f)
                )
                val rows = floatArrayOf(0.26f, 0.36f, 0.46f, 0.56f, 0.66f, 0.78f)
                for ((i, rf) in rows.withIndex()) {
                    val wFrac = if (i == 0 || i == 5) 0.55f else 0.74f
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(size.width * 0.13f, size.height * rf),
                        size = Size(size.width * wFrac, 4.5f)
                    )
                }

                // Glowing scanning laser bar
                val beamY = size.height * sweep
                val trailH = size.height * 0.24f
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            LumenCyan.copy(alpha = 0.34f),
                            Color.Transparent
                        ),
                        startY = beamY - trailH * 0.5f,
                        endY = beamY + trailH * 0.5f
                    ),
                    topLeft = Offset(0f, beamY - trailH * 0.5f),
                    size = Size(size.width, trailH)
                )
                drawLine(
                    color = LumenCyan,
                    start = Offset(0f, beamY),
                    end = Offset(size.width, beamY),
                    strokeWidth = 4.5f
                )
            }
        }
        Text(
            text = progressText,
            color = textSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EditableWordField(
    value: String,
    fontSizeSp: Int,
    bold: Boolean,
    onValueChange: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFF1F5F9))
            .border(0.75.dp, LumenSky.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = Color(0xFF0F172A),
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 5).sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
            ),
            cursorBrush = SolidColor(LumenSkyDeep),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
