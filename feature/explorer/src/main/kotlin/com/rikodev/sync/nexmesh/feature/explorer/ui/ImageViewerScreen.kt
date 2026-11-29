package com.rikodev.sync.nexmesh.feature.explorer.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.feature.explorer.backend.SharedExplorerBackend
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerFileClassifier
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerSource
import com.rikodev.sync.nexmesh.feature.ui.components.LiquidGlassPillButton
import com.rikodev.sync.nexmesh.feature.ui.components.NexMeshAnimatedLogo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ImageViewerScreen(
    source: ExplorerSource,
    item: RemoteVaultFileItem,
    backend: SharedExplorerBackend,
    onOpenWithExternal: () -> Unit,
    onBack: () -> Unit
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var imageDims by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showInfo by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var rotation by remember { mutableFloatStateOf(0f) }

    DisposableEffect(item.fileId) {
        onDispose {
            bitmap?.recycle()
            backend.clearViewerCache()
        }
    }

    LaunchedEffect(item.fileId, source) {
        isLoading = true
        errorMsg = null
        val fileRes = backend.prepareTempViewerFile(source, item)
        fileRes.onSuccess { file ->
            val decoded = withContext(Dispatchers.IO) { decodeSampledBitmap(file, 2048) }
            if (decoded != null) {
                bitmap = decoded.first
                imageDims = decoded.second
            } else {
                errorMsg = "Unsupported or corrupted image format."
            }
        }.onFailure { err ->
            errorMsg = err.message ?: "Could not load image."
        }
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D18))
    ) {
        when {
            isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NexMeshAnimatedLogo(size = 56.dp, animate = true)
                    Text("Loading image...", color = Color.White, fontSize = 13.sp)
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
                    Text(errorMsg!!, color = Color(0xFFFFB4A8), fontSize = 14.sp)
                    LiquidGlassPillButton(
                        text = "Open With External App",
                        onClick = onOpenWithExternal,
                        isPrimary = true
                    )
                }
            }
            bitmap != null -> {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 6f)
                                scale = newScale
                                offset = if (newScale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                            rotationZ = rotation
                        }
                )
            }
        }

        // Top overlay toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x990A0D18))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = item.name,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                    Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate", tint = Color.White)
                }
                IconButton(onClick = { showInfo = true }) {
                    Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White)
                }
                IconButton(onClick = onOpenWithExternal) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = "Open With", tint = Color.White)
                }
            }
        }

        // Bottom zoom hint
        if (bitmap != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
                    .background(Color(0x880A0D18), shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Pinch to zoom (${String.format("%.1fx", scale)}) • Drag to pan",
                    color = Color(0xFFD6E0F5),
                    fontSize = 11.sp
                )
            }
        }

        if (showInfo) {
            AlertDialog(
                onDismissRequest = { showInfo = false },
                title = { Text("Image Details") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Name: ${item.name}", fontSize = 13.sp)
                        Text("Size: ${ExplorerFileClassifier.formatSize(item.sizeBytes)}", fontSize = 13.sp)
                        Text("MIME: ${item.mimeType}", fontSize = 13.sp)
                        imageDims?.let { (w, h) ->
                            Text("Resolution: ${w} × ${h} px", fontSize = 13.sp)
                        }
                        Text("Source: ${source.label}", fontSize = 13.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showInfo = false }) { Text("Close") }
                }
            )
        }
    }
}

private fun decodeSampledBitmap(file: File, maxDim: Int): Pair<Bitmap, Pair<Int, Int>>? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    val origW = opts.outWidth
    val origH = opts.outHeight
    if (origW <= 0 || origH <= 0) return null
    var sample = 1
    while (origW / sample > maxDim || origH / sample > maxDim) {
        sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
    return bmp to (origW to origH)
}
