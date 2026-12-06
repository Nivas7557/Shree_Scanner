package com.lumenscan.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumenscan.app.ui.theme.LumenEmerald
import com.lumenscan.app.ui.theme.LumenSky
import com.lumenscan.app.ui.theme.LumenSkyDeep
import com.lumenscan.app.utils.StructuredWordDocument
import com.lumenscan.app.utils.WordBlock
import com.lumenscan.app.utils.WordDocumentConverter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// In-App Live "Word View & Editor" Sheet:
// Renders scanned PDFs/pages as crisp A4 Word Paper (Headings, Paragraphs, Bordered Multi-Column Tables),
// allows inline editing of every heading/paragraph/table cell, Copy Text, Save .docx, and Share .docx!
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
    var exportingDocx by remember { mutableStateOf(false) }

    val chromeBg = if (darkTheme) Color(0xFF0E1624) else Color(0xFFF1F5F9)
    val barBorder = if (darkTheme) Color(0xFF23334A) else Color(0xFFD6E0EE)
    val textPrimary = if (darkTheme) Color(0xFFF3F7FF) else Color(0xFF0F172A)
    val textSecondary = if (darkTheme) Color(0xFF9FB0C7) else Color(0xFF566882)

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
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = when {
                                loading -> progressText.ifEmpty { "Analyzing layout & tables…" }
                                wordDocument == null -> "No text recognized"
                                else -> {
                                    val tblCount = wordDocument.blocks.count { it is WordBlock.Table }
                                    val tblSuffix = if (tblCount > 0) " · $tblCount table(s)" else ""
                                    "${wordDocument.pageCount} pg · Word (.docx)$tblSuffix"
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
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    CircularProgressIndicator(color = LumenSky)
                                    Text(
                                        text = progressText.ifEmpty { "Detecting tables, headings & paragraphs…" },
                                        color = textSecondary,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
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
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                wordDocument.blocks.forEachIndexed { bIdx, block ->
                                                    when (block) {
                                                        is WordBlock.Heading -> {
                                                            if (editMode) {
                                                                EditableWordField(
                                                                    value = block.text,
                                                                    fontSizeSp = if (block.level == 1) 16 else 14,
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
                                                                    fontSize = if (block.level == 1) 16.sp else 13.5.sp,
                                                                    lineHeight = if (block.level == 1) 21.sp else 18.sp,
                                                                    textAlign = if (block.level == 1) TextAlign.Center else TextAlign.Start,
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                        is WordBlock.Paragraph -> {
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
                                                                    fontSize = 12.5.sp,
                                                                    lineHeight = 18.sp,
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                        is WordBlock.Table -> {
                                                            // Real Bordered Multi-Column Word Table (horizontally scrollable for wide invoices)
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
                                        val docx = WordDocumentConverter.exportDocxFile(context, doc)
                                        WordDocumentConverter.saveDocxToDownloads(context, docx, doc.title)
                                    }
                                    exportingDocx = false
                                    onFeedback(
                                        if (saved) "Saved ${doc.title}.docx to Downloads → LumenScan"
                                        else "Could not save .docx file"
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1.05f)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(" .docx", maxLines = 1, fontSize = 12.sp)
                        }

                        Button(
                            enabled = wordDocument != null && wordDocument.blocks.isNotEmpty() && !loading && !exportingDocx,
                            onClick = {
                                val doc = wordDocument ?: return@Button
                                exportingDocx = true
                                scope.launch {
                                    val docxFile = withContext(Dispatchers.IO) {
                                        WordDocumentConverter.exportDocxFile(context, doc)
                                    }
                                    exportingDocx = false
                                    onShareDocxFile(docxFile)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LumenSkyDeep),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1.1f)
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
