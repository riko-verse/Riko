package com.rikodev.sync.nexmesh.feature.explorer.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.feature.explorer.backend.SharedExplorerBackend
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerSource
import com.rikodev.sync.nexmesh.feature.ui.components.LiquidGlassPillButton
import com.rikodev.sync.nexmesh.feature.ui.components.NexMeshAnimatedLogo
import com.rikodev.sync.nexmesh.feature.ui.theme.LocalNexMeshPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Native Android PdfRenderer (API 21+) In-App PDF Viewer — zero heavy PDFium APK bloat.
 * Supports smooth page scrolling, zoom in/out, fit-width/fit-page toggle, and error fallback.
 */
@Composable
fun PdfViewerScreen(
    source: ExplorerSource,
    item: RemoteVaultFileItem,
    backend: SharedExplorerBackend,
    onOpenWithExternal: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalNexMeshPalette.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    var pdfFile by remember { mutableStateOf<File?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var fitWidth by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    DisposableEffect(item.fileId) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            backend.clearViewerCache()
        }
    }

    LaunchedEffect(item.fileId, source) {
        isLoading = true
        errorMsg = null
        backend.prepareTempViewerFile(source, item)
            .onSuccess { file ->
                pdfFile = file
                runCatching {
                    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val r = PdfRenderer(descriptor)
                    pfd = descriptor
                    renderer = r
                    pageCount = r.pageCount
                }.onFailure { err ->
                    errorMsg = "Could not render PDF (it may be password-protected or corrupted): ${err.message}"
                }
            }
            .onFailure { err ->
                errorMsg = err.message ?: "Unable to load PDF."
            }
        isLoading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgMid)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.glassElevatedTop)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = p.inkPrimary)
                }
                Column {
                    Text(
                        text = item.name,
                        color = p.inkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (pageCount > 0) {
                        Text(
                            text = "Page ${(listState.firstVisibleItemIndex + 1).coerceAtMost(pageCount)} of $pageCount",
                            color = p.inkSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            Row {
                IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }) {
                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom Out", tint = p.inkPrimary)
                }
                IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(2.5f) }) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom In", tint = p.inkPrimary)
                }
                IconButton(onClick = { fitWidth = !fitWidth; zoom = 1f }) {
                    Icon(Icons.Rounded.FitScreen, contentDescription = "Fit Mode", tint = p.inkPrimary)
                }
                IconButton(onClick = onOpenWithExternal) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = "Open With", tint = p.inkPrimary)
                }
            }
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
                        Text("Opening PDF document...", color = p.inkSecondary, fontSize = 13.sp)
                    }
                }
                errorMsg != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(errorMsg!!, color = p.statusOffline, fontSize = 13.sp)
                        LiquidGlassPillButton(
                            text = "Open With External PDF Reader",
                            onClick = onOpenWithExternal,
                            isPrimary = true
                        )
                    }
                }
                renderer != null && pageCount > 0 -> {
                    val activeRenderer = renderer!!
                    val targetWidthDp = ((screenWidthDp - 24) * zoom * if (fitWidth) 1f else 0.82f).dp
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(pageCount) { pageIdx ->
                            PdfPageCard(
                                renderer = activeRenderer,
                                pageIndex = pageIdx,
                                pageCount = pageCount,
                                targetWidthDp = targetWidthDp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    renderer: PdfRenderer,
    pageIndex: Int,
    pageCount: Int,
    targetWidthDp: androidx.compose.ui.unit.Dp
) {
    var pageBitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pageIndex, renderer) {
        pageBitmap = withContext(Dispatchers.IO) {
            synchronized(renderer) {
                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        val scale = 2
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).coerceIn(320, 1800),
                            (page.height * scale).coerceIn(320, 2400),
                            Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }.getOrNull()
            }
        }
    }

    DisposableEffect(pageIndex) {
        onDispose { pageBitmap?.recycle() }
    }

    Box(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1} of $pageCount",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.width(targetWidthDp)
            )
        } else {
            Box(
                modifier = Modifier.width(targetWidthDp).padding(vertical = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Rendering page ${pageIndex + 1}...", color = Color.Gray, fontSize = 12.sp)
            }
        }
    }
}
