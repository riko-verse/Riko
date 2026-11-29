package com.rikodev.sync.nexmesh.feature.explorer.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.feature.explorer.backend.SharedExplorerBackend
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerBreadcrumb
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerClipboard
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerFileCategory
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerFileClassifier
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerSortBy
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerSource
import com.rikodev.sync.nexmesh.feature.ui.components.GlassCard
import com.rikodev.sync.nexmesh.feature.ui.components.GlassIcon
import com.rikodev.sync.nexmesh.feature.ui.components.LiquidGlassPillButton
import com.rikodev.sync.nexmesh.feature.ui.components.NexMeshAnimatedLogo
import com.rikodev.sync.nexmesh.feature.ui.theme.LiquidGlassBackdrop
import com.rikodev.sync.nexmesh.feature.ui.theme.LocalNexMeshPalette
import com.rikodev.sync.nexmesh.feature.ui.theme.liquidGlassSurface
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface ActiveViewerRoute {
    data class Image(val item: RemoteVaultFileItem) : ActiveViewerRoute
    data class Video(val item: RemoteVaultFileItem) : ActiveViewerRoute
    data class Pdf(val item: RemoteVaultFileItem) : ActiveViewerRoute
    data class CodeOrText(val item: RemoteVaultFileItem) : ActiveViewerRoute
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExplorerScreen(
    backend: SharedExplorerBackend,
    connectedPhoneName: String?,
    initialSource: ExplorerSource = if (connectedPhoneName != null) ExplorerSource.REMOTE_STORAGE else ExplorerSource.LOCAL_SHARED,
    onAuthorizeLocalFolder: () -> Unit,
    onCloseExplorer: () -> Unit
) {
    val p = LocalNexMeshPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf(initialSource) }
    val breadcrumbs = remember {
        mutableStateListOf(ExplorerBreadcrumb(null, initialSource.label))
    }
    var items by remember { mutableStateOf<List<RemoteVaultFileItem>>(emptyList()) }
    var currentFolderWritable by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var isGridView by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf(ExplorerSortBy.NAME) }
    var sortAscending by remember { mutableStateOf(true) }

    val selectedIds = remember { mutableStateListOf<String>() }
    var clipboard by remember { mutableStateOf<ExplorerClipboard?>(null) }
    var activeViewer by remember { mutableStateOf<ActiveViewerRoute?>(null) }

    // Dialog states
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RemoteVaultFileItem?>(null) }
    var detailsTarget by remember { mutableStateOf<RemoteVaultFileItem?>(null) }
    var deleteTargets by remember { mutableStateOf<List<RemoteVaultFileItem>>(emptyList()) }

    val currentParentId = breadcrumbs.lastOrNull()?.id

    fun refreshListing() {
        scope.launch {
            isLoading = true
            errorMessage = null
            backend.list(source, currentParentId)
                .onSuccess { resp ->
                    items = resp.files
                    currentFolderWritable = resp.canWrite
                    if (!resp.mounted && resp.files.isEmpty()) {
                        errorMessage = if (source == ExplorerSource.REMOTE_STORAGE) {
                            "No folders or files are shared on ${connectedPhoneName ?: "the Storage Phone"} yet."
                        } else {
                            "No local shared folders authorized yet. Tap 'Authorize Folder' to pick a folder via SAF."
                        }
                    }
                }
                .onFailure { err ->
                    items = emptyList()
                    currentFolderWritable = false
                    errorMessage = err.message ?: "Unable to browse shared storage."
                }
            isLoading = false
        }
    }

    fun switchSource(nextSource: ExplorerSource) {
        if (source == nextSource) return
        source = nextSource
        selectedIds.clear()
        breadcrumbs.clear()
        breadcrumbs.add(ExplorerBreadcrumb(null, nextSource.label))
        refreshListing()
    }

    fun openExternal(item: RemoteVaultFileItem, shareInstead: Boolean = false) {
        val uri = backend.resolveContentUri(source, item)
        if (uri == null) {
            Toast.makeText(context, "Unable to resolve URI for ${item.name}", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = if (shareInstead) {
            Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, if (shareInstead) "Share ${item.name}" else "Open ${item.name}"))
        }.onFailure {
            Toast.makeText(context, "No compatible app found for ${item.name}", Toast.LENGTH_SHORT).show()
        }
    }

    fun openItem(item: RemoteVaultFileItem, forceEditor: Boolean = false) {
        if (item.isDirectory) {
            selectedIds.clear()
            breadcrumbs.add(ExplorerBreadcrumb(item.fileId, item.name))
            refreshListing()
            return
        }
        val cat = ExplorerFileClassifier.classify(item)
        activeViewer = when {
            forceEditor -> ActiveViewerRoute.CodeOrText(item)
            cat == ExplorerFileCategory.IMAGE -> ActiveViewerRoute.Image(item)
            cat == ExplorerFileCategory.VIDEO -> ActiveViewerRoute.Video(item)
            cat == ExplorerFileCategory.PDF -> ActiveViewerRoute.Pdf(item)
            else -> ActiveViewerRoute.CodeOrText(item)
        }
    }

    fun navigateUpOrClose() {
        when {
            activeViewer != null -> activeViewer = null
            selectedIds.isNotEmpty() -> selectedIds.clear()
            breadcrumbs.size > 1 -> {
                breadcrumbs.removeAt(breadcrumbs.lastIndex)
                refreshListing()
            }
            else -> onCloseExplorer()
        }
    }

    BackHandler(enabled = true) { navigateUpOrClose() }

    LaunchedEffect(source, currentParentId) {
        refreshListing()
    }

    // Active built-in viewer / editor overlay
    val viewer = activeViewer
    if (viewer != null) {
        when (viewer) {
            is ActiveViewerRoute.Image -> ImageViewerScreen(
                source = source,
                item = viewer.item,
                backend = backend,
                onOpenWithExternal = { openExternal(viewer.item) },
                onBack = { activeViewer = null }
            )
            is ActiveViewerRoute.Video -> VideoViewerScreen(
                source = source,
                item = viewer.item,
                backend = backend,
                onOpenWithExternal = { openExternal(viewer.item) },
                onBack = { activeViewer = null }
            )
            is ActiveViewerRoute.Pdf -> PdfViewerScreen(
                source = source,
                item = viewer.item,
                backend = backend,
                onOpenWithExternal = { openExternal(viewer.item) },
                onBack = { activeViewer = null }
            )
            is ActiveViewerRoute.CodeOrText -> CodeTextEditorScreen(
                source = source,
                item = viewer.item,
                backend = backend,
                onOpenWithExternal = { openExternal(viewer.item) },
                onSaved = { refreshListing() },
                onBack = { activeViewer = null }
            )
        }
        return
    }

    val displayedItems = remember(items, searchQuery, sortBy, sortAscending) {
        val filtered = if (searchQuery.isBlank()) items
        else items.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }

        val cmp: Comparator<RemoteVaultFileItem> = when (sortBy) {
            ExplorerSortBy.NAME -> compareBy { it.name.lowercase() }
            ExplorerSortBy.TYPE -> compareBy<RemoteVaultFileItem> { ExplorerFileClassifier.extensionOf(it.name) }.thenBy { it.name.lowercase() }
            ExplorerSortBy.SIZE -> compareBy { it.sizeBytes }
            ExplorerSortBy.DATE -> compareBy { it.lastModifiedMs }
        }
        val ordered = filtered.sortedWith(
            compareByDescending<RemoteVaultFileItem> { it.isDirectory }
                .then(if (sortAscending) cmp else cmp.reversed())
        )
        ordered
    }

    val selectedItems = remember(selectedIds.toList(), items) {
        items.filter { it.fileId in selectedIds }
    }

    LiquidGlassBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Top NexMesh File Manager Header (matches 1000395717.png)
                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, elevated = true) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NexMeshAnimatedLogo(size = 34.dp, animate = isLoading)
                            Column {
                                Text(
                                    text = "NexMesh",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.inkPrimary
                                )
                                Text(
                                    text = "Shared Storage Explorer",
                                    fontSize = 11.sp,
                                    color = p.inkSecondary
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showSearchBar = !showSearchBar }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search", tint = p.inkPrimary)
                            }
                            IconButton(onClick = { refreshListing() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = p.inkPrimary)
                            }
                            Box {
                                IconButton(onClick = { showMoreMenu = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = p.inkPrimary)
                                }
                                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(if (selectedIds.size == displayedItems.size && displayedItems.isNotEmpty()) "Deselect All" else "Select All") },
                                        onClick = {
                                            showMoreMenu = false
                                            if (selectedIds.size == displayedItems.size) {
                                                selectedIds.clear()
                                            } else {
                                                selectedIds.clear()
                                                selectedIds.addAll(displayedItems.map { it.fileId })
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Authorize Local Folder (SAF)") },
                                        onClick = {
                                            showMoreMenu = false
                                            onAuthorizeLocalFolder()
                                        }
                                    )
                                    if (clipboard != null) {
                                        DropdownMenuItem(
                                            text = { Text("Clear Clipboard (${clipboard!!.items.size})") },
                                            onClick = {
                                                showMoreMenu = false
                                                clipboard = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Main Explorer Sheet Card
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    cornerRadius = 24.dp,
                    elevated = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Sub-header: Back + Title + Grid/List Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                IconButton(
                                    onClick = { navigateUpOrClose() },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = p.inkPrimary)
                                }
                                Column {
                                    Text(
                                        text = "File Viewer & Editor",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.inkPrimary
                                    )
                                    Text(
                                        text = if (selectedIds.isNotEmpty()) "${selectedIds.size} selected" else "Browse, view and edit shared files",
                                        fontSize = 11.sp,
                                        color = p.inkSecondary
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { isGridView = true },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isGridView) p.accentPillTop else androidx.compose.ui.graphics.Color.Transparent)
                                ) {
                                    Icon(Icons.Rounded.GridView, contentDescription = "Grid View", tint = if (isGridView) p.inkAccent else p.inkSecondary)
                                }
                                IconButton(
                                    onClick = { isGridView = false },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (!isGridView) p.accentPillTop else androidx.compose.ui.graphics.Color.Transparent)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "List View", tint = if (!isGridView) p.inkAccent else p.inkSecondary)
                                }
                            }
                        }

                        // Source Switcher Pills (Remote Storage vs Shared on This Phone)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassPillButton(
                                text = connectedPhoneName?.let { "Remote ($it)" } ?: "Remote Storage",
                                onClick = { switchSource(ExplorerSource.REMOTE_STORAGE) },
                                isPrimary = source == ExplorerSource.REMOTE_STORAGE,
                                modifier = Modifier.weight(1f)
                            )
                            LiquidGlassPillButton(
                                text = "Local Shared",
                                onClick = { switchSource(ExplorerSource.LOCAL_SHARED) },
                                isPrimary = source == ExplorerSource.LOCAL_SHARED,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Breadcrumb Path Pill
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.glassSurfaceBottom.copy(alpha = 0.65f))
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = "Root", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                            breadcrumbs.forEachIndexed { idx, crumb ->
                                if (idx > 0) Text("/", fontSize = 12.sp, color = p.inkSecondary)
                                Text(
                                    text = crumb.title,
                                    fontSize = 12.sp,
                                    fontWeight = if (idx == breadcrumbs.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (idx == breadcrumbs.lastIndex) p.inkAccent else p.inkPrimary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            while (breadcrumbs.size > idx + 1) {
                                                breadcrumbs.removeAt(breadcrumbs.lastIndex)
                                            }
                                            selectedIds.clear()
                                            refreshListing()
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }

                        // 5-Action Pill Bar (matches 1000395717.png: New Folder, New File, Sort, Search, Paste/More)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ExplorerActionChip(
                                icon = Icons.Rounded.CreateNewFolder,
                                label = "New Folder",
                                onClick = { showNewFolderDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                            ExplorerActionChip(
                                icon = Icons.Rounded.NoteAdd,
                                label = "New File",
                                onClick = { showNewFileDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                            ExplorerActionChip(
                                icon = Icons.Rounded.SwapVert,
                                label = "Sort",
                                onClick = { showSortDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                            ExplorerActionChip(
                                icon = Icons.Rounded.Search,
                                label = "Search",
                                onClick = { showSearchBar = !showSearchBar },
                                modifier = Modifier.weight(1f)
                            )
                            if (clipboard != null && currentParentId != null) {
                                ExplorerActionChip(
                                    icon = Icons.Rounded.ContentPaste,
                                    label = "Paste",
                                    onClick = {
                                        val clip = clipboard ?: return@ExplorerActionChip
                                        val dstId = currentParentId
                                        if (clip.source != source) {
                                            statusMessage = "Paste is supported within the same storage backend."
                                        } else {
                                            scope.launch {
                                                var lastMsg = ""
                                                for (srcItem in clip.items) {
                                                    val res = backend.copyOrMove(source, srcItem.fileId, dstId, clip.isMove)
                                                    lastMsg = res.message
                                                }
                                                clipboard = null
                                                statusMessage = lastMsg
                                                refreshListing()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                ExplorerActionChip(
                                    icon = Icons.Rounded.MoreHoriz,
                                    label = "More",
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (showSearchBar) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = { Text("Filter files by name...", fontSize = 12.sp) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (!statusMessage.isNullOrBlank()) {
                            Text(
                                text = statusMessage!!,
                                fontSize = 11.sp,
                                color = p.inkAccent,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }

                        // File Listing / Loading / Empty / Error States
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                isLoading -> {
                                    Column(
                                        modifier = Modifier.align(Alignment.Center),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        NexMeshAnimatedLogo(size = 52.dp, animate = true)
                                        Text("Loading shared files...", fontSize = 12.sp, color = p.inkSecondary)
                                    }
                                }
                                errorMessage != null && displayedItems.isEmpty() -> {
                                    Column(
                                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(errorMessage!!, fontSize = 12.sp, color = p.inkSecondary)
                                        if (source == ExplorerSource.LOCAL_SHARED) {
                                            LiquidGlassPillButton(
                                                text = "Authorize Folder (SAF)",
                                                onClick = onAuthorizeLocalFolder,
                                                isPrimary = true
                                            )
                                        }
                                    }
                                }
                                displayedItems.isEmpty() -> {
                                    Text(
                                        text = if (searchQuery.isNotBlank()) "No files match '$searchQuery'." else "This folder is empty.",
                                        fontSize = 12.sp,
                                        color = p.inkSecondary,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                                isGridView -> {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(2),
                                        contentPadding = PaddingValues(bottom = 84.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(displayedItems, key = { it.fileId }) { item ->
                                            val isSelected = item.fileId in selectedIds
                                            ExplorerGridTile(
                                                item = item,
                                                isSelected = isSelected,
                                                onClick = {
                                                    if (selectedIds.isNotEmpty()) {
                                                        if (isSelected) selectedIds.remove(item.fileId) else selectedIds.add(item.fileId)
                                                    } else {
                                                        openItem(item)
                                                    }
                                                },
                                                onLongClick = {
                                                    if (isSelected) selectedIds.remove(item.fileId) else selectedIds.add(item.fileId)
                                                }
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    LazyColumn(
                                        contentPadding = PaddingValues(bottom = 84.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(displayedItems, key = { it.fileId }) { item ->
                                            val isSelected = item.fileId in selectedIds
                                            ExplorerListRow(
                                                item = item,
                                                isSelected = isSelected,
                                                onToggleSelect = {
                                                    if (isSelected) selectedIds.remove(item.fileId) else selectedIds.add(item.fileId)
                                                },
                                                onClick = {
                                                    if (selectedIds.isNotEmpty()) {
                                                        if (isSelected) selectedIds.remove(item.fileId) else selectedIds.add(item.fileId)
                                                    } else {
                                                        openItem(item)
                                                    }
                                                },
                                                onEdit = { openItem(item, forceEditor = true) },
                                                onRename = { renameTarget = item },
                                                onCopy = {
                                                    clipboard = ExplorerClipboard(source, listOf(item), isMove = false)
                                                    statusMessage = "Copied '${item.name}' — open a destination folder and tap Paste."
                                                },
                                                onMove = {
                                                    clipboard = ExplorerClipboard(source, listOf(item), isMove = true)
                                                    statusMessage = "Cut '${item.name}' — open a destination folder and tap Paste."
                                                },
                                                onShare = { openExternal(item, shareInstead = true) },
                                                onOpenWith = { openExternal(item, shareInstead = false) },
                                                onDetails = { detailsTarget = item },
                                                onDelete = { deleteTargets = listOf(item) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Contextual Bottom Action Bar (Open, Edit, Share, Delete, More — matches 1000395717.png)
            val singleSelected = selectedItems.singleOrNull()
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .liquidGlassSurface(
                        shape = RoundedCornerShape(28.dp),
                        topColor = p.glassElevatedTop,
                        bottomColor = p.glassElevatedBottom,
                        rimTop = p.glassRimTop,
                        rimBottom = p.glassRimBottom,
                        shadowColor = p.glassShadow,
                        elevation = 10.dp
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExplorerBottomAction(
                    icon = Icons.Rounded.Visibility,
                    label = "Open",
                    enabled = singleSelected != null,
                    onClick = { singleSelected?.let { openItem(it) } }
                )
                ExplorerBottomAction(
                    icon = Icons.Rounded.Edit,
                    label = "Edit",
                    enabled = singleSelected != null && !singleSelected.isDirectory,
                    highlighted = singleSelected != null && !singleSelected.isDirectory,
                    onClick = { singleSelected?.let { openItem(it, forceEditor = true) } }
                )
                ExplorerBottomAction(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    enabled = singleSelected != null && !singleSelected.isDirectory,
                    onClick = { singleSelected?.let { openExternal(it, shareInstead = true) } }
                )
                ExplorerBottomAction(
                    icon = Icons.Rounded.Delete,
                    label = "Delete",
                    enabled = selectedItems.isNotEmpty(),
                    onClick = { deleteTargets = selectedItems.toList() }
                )
                ExplorerBottomAction(
                    icon = Icons.Rounded.MoreHoriz,
                    label = "More",
                    enabled = selectedItems.isNotEmpty(),
                    onClick = {
                        if (singleSelected != null) {
                            detailsTarget = singleSelected
                        } else if (selectedItems.isNotEmpty()) {
                            clipboard = ExplorerClipboard(source, selectedItems.toList(), isMove = false)
                            statusMessage = "Copied ${selectedItems.size} items — open destination folder and tap Paste."
                            selectedIds.clear()
                        }
                    }
                )
            }
        }
    }

    // Dialog: New Folder
    if (showNewFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = folderName,
                        onValueChange = { folderName = it },
                        singleLine = true,
                        label = { Text("Folder name") }
                    )
                    if (!currentFolderWritable && currentParentId != null) {
                        Text("Note: This folder may be read-only.", fontSize = 11.sp, color = p.statusOffline)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = folderName.isNotBlank(),
                    onClick = {
                        val name = folderName.trim()
                        showNewFolderDialog = false
                        scope.launch {
                            val res = backend.createFolder(source, currentParentId, name)
                            statusMessage = res.message
                            if (res.success) refreshListing()
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Dialog: New File with quick text/code extensions
    if (showNewFileDialog) {
        var fileName by remember { mutableStateOf("untitled") }
        var selectedExt by remember { mutableStateOf(".txt") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("New File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        singleLine = true,
                        label = { Text("File name (with or without extension)") }
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExplorerFileClassifier.quickNewFileExtensions.forEach { extChip ->
                            FilterChip(
                                selected = selectedExt == extChip,
                                onClick = { selectedExt = extChip },
                                label = { Text(extChip, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = fileName.isNotBlank(),
                    onClick = {
                        val raw = fileName.trim()
                        val finalName = if (raw.contains('.')) raw else raw + selectedExt
                        showNewFileDialog = false
                        scope.launch {
                            val res = backend.createFile(source, currentParentId, finalName)
                            statusMessage = res.message
                            if (res.success) {
                                refreshListing()
                                res.item?.let { created -> openItem(created, forceEditor = true) }
                            }
                        }
                    }
                ) { Text("Create & Edit") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Dialog: Sort
    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text("Sort Files") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExplorerSortBy.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (sortBy == option) sortAscending = !sortAscending
                                    else {
                                        sortBy = option
                                        sortAscending = true
                                    }
                                    showSortDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(option.label, fontWeight = if (sortBy == option) FontWeight.Bold else FontWeight.Normal)
                            if (sortBy == option) Text(if (sortAscending) "Ascending" else "Descending", fontSize = 12.sp, color = p.inkAccent)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) { Text("Close") }
            }
        )
    }

    // Dialog: Rename
    renameTarget?.let { target ->
        var newName by remember(target.fileId) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("New name") }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank() && newName.trim() != target.name,
                    onClick = {
                        val trimmed = newName.trim()
                        renameTarget = null
                        scope.launch {
                            val res = backend.rename(source, target.fileId, trimmed)
                            statusMessage = res.message
                            if (res.success) refreshListing()
                        }
                    }
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Dialog: Delete Confirmation
    if (deleteTargets.isNotEmpty()) {
        val targets = deleteTargets
        AlertDialog(
            onDismissRequest = { deleteTargets = emptyList() },
            title = { Text("Delete ${if (targets.size == 1) targets.first().name else "${targets.size} items"}?") },
            text = { Text("This permanently deletes the selected item(s) from ${source.label}.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTargets = emptyList()
                        scope.launch {
                            var lastMsg = ""
                            for (t in targets) {
                                val res = backend.delete(source, t.fileId)
                                lastMsg = res.message
                            }
                            selectedIds.clear()
                            statusMessage = lastMsg
                            refreshListing()
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = emptyList() }) { Text("Cancel") }
            }
        )
    }

    // Dialog: File Details
    detailsTarget?.let { item ->
        val dateStr = remember(item.lastModifiedMs) {
            if (item.lastModifiedMs > 0L) SimpleDateFormat("MMM d, yyyy HH:mm", Locale.US).format(Date(item.lastModifiedMs))
            else "Unknown"
        }
        AlertDialog(
            onDismissRequest = { detailsTarget = null },
            title = { Text("Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${item.name}", fontSize = 13.sp)
                    Text("Type: ${if (item.isDirectory) "Folder" else item.mimeType}", fontSize = 13.sp)
                    if (!item.isDirectory) Text("Size: ${ExplorerFileClassifier.formatSize(item.sizeBytes)}", fontSize = 13.sp)
                    Text("Modified: $dateStr", fontSize = 13.sp)
                    Text("Permissions: ${if (item.canWrite) "Read & Write" else "Read-Only"}", fontSize = 13.sp)
                    Text("Storage: ${source.label}", fontSize = 13.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ExplorerActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalNexMeshPalette.current
    Column(
        modifier = modifier
            .liquidGlassSurface(
                shape = RoundedCornerShape(14.dp),
                topColor = p.glassSurfaceTop,
                bottomColor = p.glassSurfaceBottom,
                rimTop = p.glassRimTop,
                rimBottom = p.glassRimBottom,
                shadowColor = p.glassShadow,
                elevation = 2.dp
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = label, tint = p.inkAccent, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = p.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExplorerListRow(
    item: RemoteVaultFileItem,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalNexMeshPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val subtitle = remember(item) {
        val parts = mutableListOf<String>()
        if (item.isDirectory) {
            parts.add("Folder")
        } else {
            parts.add(ExplorerFileClassifier.formatSize(item.sizeBytes))
        }
        if (item.lastModifiedMs > 0L) {
            parts.add(SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(item.lastModifiedMs)))
        }
        parts.joinToString(" • ")
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 16.dp,
        topColor = if (isSelected) p.accentPillTop else null,
        bottomColor = if (isSelected) p.accentPillBottom else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onToggleSelect, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = "Select",
                        tint = if (isSelected) p.inkAccent else p.inkSecondary.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                GlassIcon(type = ExplorerFileClassifier.iconFor(item), size = 32.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = p.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Actions", tint = p.inkSecondary)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Open") }, onClick = { menuOpen = false; onClick() })
                    if (!item.isDirectory) {
                        DropdownMenuItem(text = { Text("Edit as Text/Code") }, onClick = { menuOpen = false; onEdit() })
                        DropdownMenuItem(text = { Text("Copy") }, onClick = { menuOpen = false; onCopy() })
                        DropdownMenuItem(text = { Text("Move") }, onClick = { menuOpen = false; onMove() })
                        DropdownMenuItem(text = { Text("Share") }, onClick = { menuOpen = false; onShare() })
                        DropdownMenuItem(text = { Text("Open With") }, onClick = { menuOpen = false; onOpenWith() })
                    }
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Details") }, onClick = { menuOpen = false; onDetails() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExplorerGridTile(
    item: RemoteVaultFileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val p = LocalNexMeshPalette.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        cornerRadius = 18.dp,
        topColor = if (isSelected) p.accentPillTop else null,
        bottomColor = if (isSelected) p.accentPillBottom else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassIcon(type = ExplorerFileClassifier.iconFor(item), size = 40.dp)
            Text(
                text = item.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.isDirectory) "Folder" else ExplorerFileClassifier.formatSize(item.sizeBytes),
                fontSize = 11.sp,
                color = p.inkSecondary
            )
        }
    }
}

@Composable
private fun ExplorerBottomAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalNexMeshPalette.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (highlighted) p.accentPillTop else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = when {
                !enabled -> p.inkSecondary.copy(alpha = 0.38f)
                highlighted -> p.inkAccent
                else -> p.inkPrimary
            },
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = when {
                !enabled -> p.inkSecondary.copy(alpha = 0.38f)
                highlighted -> p.inkAccent
                else -> p.inkSecondary
            }
        )
    }
}
