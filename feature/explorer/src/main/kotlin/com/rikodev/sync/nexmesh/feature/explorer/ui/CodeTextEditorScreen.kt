package com.rikodev.sync.nexmesh.feature.explorer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.feature.explorer.backend.SharedExplorerBackend
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerFileClassifier
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerSource
import com.rikodev.sync.nexmesh.feature.ui.components.LiquidGlassPillButton
import com.rikodev.sync.nexmesh.feature.ui.components.NexMeshAnimatedLogo
import com.rikodev.sync.nexmesh.feature.ui.theme.LocalNexMeshPalette
import kotlinx.coroutines.launch

private const val MAX_EDITABLE_BYTES = 2 * 1024 * 1024 // 2 MB ARMv7 OOM guard

@Composable
fun CodeTextEditorScreen(
    source: ExplorerSource,
    item: RemoteVaultFileItem,
    backend: SharedExplorerBackend,
    onOpenWithExternal: () -> Unit,
    onSaved: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalNexMeshPalette.current
    val scope = rememberCoroutineScope()
    val ext = remember(item.name) { ExplorerFileClassifier.extensionOf(item.name) }

    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var isBinaryFile by remember { mutableStateOf(false) }
    var isLargeReadOnly by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var originalText by remember { mutableStateOf("") }
    var fieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var showUnsavedDialog by remember { mutableStateOf(false) }

    val canEdit = item.canWrite && !isLargeReadOnly && !isBinaryFile
    val hasUnsavedChanges = canEdit && fieldValue.text != originalText

    fun attemptBack() {
        if (hasUnsavedChanges) {
            showUnsavedDialog = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = true) { attemptBack() }

    LaunchedEffect(item.fileId, source) {
        isLoading = true
        errorMsg = null
        isBinaryFile = false
        isLargeReadOnly = item.sizeBytes > MAX_EDITABLE_BYTES
        val maxRead = if (isLargeReadOnly) 256 * 1024 else MAX_EDITABLE_BYTES
        backend.readBytes(source, item, maxBytes = maxRead)
            .onSuccess { bytes ->
                if (ExplorerFileClassifier.isLikelyBinary(bytes)) {
                    isBinaryFile = true
                } else {
                    val text = bytes.toString(Charsets.UTF_8)
                    originalText = text
                    fieldValue = TextFieldValue(text)
                    undoStack.clear()
                    redoStack.clear()
                    if (isLargeReadOnly) {
                        statusBanner = "Large file (${ExplorerFileClassifier.formatSize(item.sizeBytes)}) opened in Read-Only preview (first 256 KB)."
                    } else if (!item.canWrite) {
                        statusBanner = "Read-Only mode — write permission is not granted for this file."
                    }
                }
            }
            .onFailure { err ->
                errorMsg = err.message ?: "Unable to read file."
            }
        isLoading = false
    }

    fun performSave(closeAfter: Boolean = false) {
        if (!canEdit || isSaving) return
        scope.launch {
            isSaving = true
            val res = backend.writeBytes(source, item.fileId, fieldValue.text.toByteArray(Charsets.UTF_8))
            isSaving = false
            statusBanner = res.message
            if (res.success) {
                originalText = fieldValue.text
                onSaved()
                if (closeAfter) onBack()
            }
        }
    }

    val syntaxTransformation = remember(ext, p.isDark) {
        VisualTransformation { text ->
            TransformedText(
                text = SyntaxHighlighter.highlight(text.text, ext, p.isDark),
                offsetMapping = OffsetMapping.Identity
            )
        }
    }

    val matchCount = remember(fieldValue.text, findQuery) {
        if (findQuery.isBlank()) 0
        else Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE).findAll(fieldValue.text).count()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgMid)
            .imePadding()
    ) {
        // Editor Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.glassElevatedTop)
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { attemptBack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = p.inkPrimary)
                }
                Column {
                    Text(
                        text = if (hasUnsavedChanges) "${item.name} •" else item.name,
                        color = p.inkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(if (ext.isBlank()) "TEXT" else ext.uppercase())
                            append(" • UTF-8 • ")
                            append(if (canEdit) "Editable" else "Read-Only")
                        },
                        color = p.inkSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            Row {
                if (!isBinaryFile && errorMsg == null) {
                    IconButton(onClick = { showFindBar = !showFindBar }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Find", tint = p.inkPrimary)
                    }
                    IconButton(
                        onClick = {
                            fieldValue = fieldValue.copy(selection = TextRange(0, fieldValue.text.length))
                        }
                    ) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "Select All", tint = p.inkPrimary)
                    }
                    if (canEdit) {
                        IconButton(
                            enabled = undoStack.isNotEmpty(),
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    redoStack.add(fieldValue.text)
                                    val prev = undoStack.removeAt(undoStack.lastIndex)
                                    fieldValue = TextFieldValue(prev, TextRange(prev.length))
                                }
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                                tint = if (undoStack.isNotEmpty()) p.inkPrimary else p.inkSecondary.copy(alpha = 0.4f)
                            )
                        }
                        IconButton(
                            enabled = redoStack.isNotEmpty(),
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    undoStack.add(fieldValue.text)
                                    val next = redoStack.removeAt(redoStack.lastIndex)
                                    fieldValue = TextFieldValue(next, TextRange(next.length))
                                }
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo",
                                tint = if (redoStack.isNotEmpty()) p.inkPrimary else p.inkSecondary.copy(alpha = 0.4f)
                            )
                        }
                        IconButton(
                            enabled = hasUnsavedChanges && !isSaving,
                            onClick = { performSave(closeAfter = false) }
                        ) {
                            Icon(
                                Icons.Rounded.Save,
                                contentDescription = "Save",
                                tint = if (hasUnsavedChanges) p.accentPrimary else p.inkSecondary.copy(alpha = 0.4f)
                            )
                        }
                    }
                }
                IconButton(onClick = onOpenWithExternal) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = "Open With", tint = p.inkPrimary)
                }
            }
        }

        if (showFindBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.glassSurfaceTop)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = { findQuery = it },
                    singleLine = true,
                    placeholder = { Text("Find in file...", fontSize = 12.sp) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (findQuery.isBlank()) "" else "$matchCount matches",
                    fontSize = 11.sp,
                    color = p.inkAccent
                )
                IconButton(onClick = { showFindBar = false; findQuery = "" }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Find", tint = p.inkSecondary)
                }
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            Text(
                text = statusBanner!!,
                fontSize = 11.sp,
                color = p.inkAccent,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.accentPillTop.copy(alpha = 0.45f))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NexMeshAnimatedLogo(size = 56.dp, animate = true)
                        Text("Loading file...", color = p.inkSecondary, fontSize = 13.sp)
                    }
                }
                errorMsg != null -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(errorMsg!!, color = p.statusOffline, fontSize = 13.sp)
                        LiquidGlassPillButton(text = "Open With External App", onClick = onOpenWithExternal)
                    }
                }
                isBinaryFile -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Binary File Detected",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.inkPrimary
                        )
                        Text(
                            text = "${item.name} (${ExplorerFileClassifier.formatSize(item.sizeBytes)} • ${item.mimeType}) is a binary file and cannot be edited as plain text.",
                            fontSize = 12.sp,
                            color = p.inkSecondary
                        )
                        LiquidGlassPillButton(
                            text = "Open With External App",
                            onClick = onOpenWithExternal,
                            isPrimary = true
                        )
                    }
                }
                else -> {
                    val vScroll = rememberScrollState()
                    val hScroll = rememberScrollState()
                    val lineCount = remember(fieldValue.text) {
                        maxOf(1, fieldValue.text.count { it == '\n' } + 1)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                            .navigationBarsPadding()
                            .padding(vertical = 8.dp)
                    ) {
                        // Line numbers gutter
                        Column(
                            modifier = Modifier
                                .widthIn(min = 42.dp)
                                .fillMaxHeight()
                                .background(p.glassSurfaceBottom.copy(alpha = 0.55f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            val gutterText = remember(lineCount) {
                                (1..lineCount).joinToString("\n")
                            }
                            Text(
                                text = gutterText,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    color = p.inkSecondary.copy(alpha = 0.65f)
                                )
                            )
                        }

                        // Syntax-highlighted editor surface
                        BasicTextField(
                            value = fieldValue,
                            onValueChange = { updated ->
                                if (canEdit) {
                                    if (updated.text != fieldValue.text) {
                                        if (undoStack.size >= 40) undoStack.removeAt(0)
                                        undoStack.add(fieldValue.text)
                                        redoStack.clear()
                                    }
                                    fieldValue = updated
                                }
                            },
                            readOnly = !canEdit,
                            visualTransformation = syntaxTransformation,
                            cursorBrush = SolidColor(p.accentPrimary),
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = p.inkPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(hScroll)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text("Unsaved Changes") },
            text = { Text("Save your changes to '${item.name}' before closing?") },
            confirmButton = {
                TextButton(onClick = { showUnsavedDialog = false; performSave(closeAfter = true) }) {
                    Text("Save & Close")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedDialog = false; onBack() }) {
                    Text("Discard")
                }
            }
        )
    }
}
