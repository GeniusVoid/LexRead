package com.example.ui.reader

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.reader.PdfParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private object PdfPageBitmapCache {
    // 24 MB bounded LRU cache for instant page display in Original PDF mode
    private const val MAX_KB = 24 * 1024
    private val lru = object : LruCache<String, Bitmap>(MAX_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun key(filePath: String, pageIndex: Int, widthPx: Int): String = "$filePath#$pageIndex#$widthPx"

    fun get(filePath: String, pageIndex: Int, widthPx: Int): Bitmap? =
        lru.get(key(filePath, pageIndex, widthPx))

    fun put(filePath: String, pageIndex: Int, widthPx: Int, bitmap: Bitmap) {
        lru.put(key(filePath, pageIndex, widthPx), bitmap)
    }
}

@Composable
fun PdfOriginalViewer(
    filePath: String,
    pageIndex: Int,
    backgroundColor: Color,
    mutedColor: Color,
    onSingleTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetWidthPx = with(LocalDensity.current) { 1080.dp.roundToPx().coerceIn(800, 1800) }
    val cachedNow = remember(filePath, pageIndex, targetWidthPx) {
        PdfPageBitmapCache.get(filePath, pageIndex, targetWidthPx)
    }
    var bitmap by remember(filePath, pageIndex, targetWidthPx) { mutableStateOf(cachedNow) }
    var isRendering by remember(filePath, pageIndex, targetWidthPx) { mutableStateOf(cachedNow == null) }
    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(filePath, pageIndex, targetWidthPx) {
        val currentCached = PdfPageBitmapCache.get(filePath, pageIndex, targetWidthPx)
        if (currentCached != null) {
            bitmap = currentCached
            isRendering = false
        } else {
            isRendering = true
            val rendered = withContext(Dispatchers.IO) {
                PdfParser.renderPageBitmap(File(filePath), pageIndex, targetWidthPx)
            }
            if (rendered != null) {
                PdfPageBitmapCache.put(filePath, pageIndex, targetWidthPx, rendered)
            }
            bitmap = rendered
            isRendering = false
        }

        // Gently pre-render the next page in background for instant turning
        val nextIdx = pageIndex + 1
        if (PdfPageBitmapCache.get(filePath, nextIdx, targetWidthPx) == null) {
            launch(Dispatchers.IO) {
                val nextBmp = PdfParser.renderPageBitmap(File(filePath), nextIdx, targetWidthPx)
                if (nextBmp != null) {
                    PdfPageBitmapCache.put(filePath, nextIdx, targetWidthPx, nextBmp)
                }
            }
        }
    }

    val transformableState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale > 1.02f) {
            Offset(
                x = (offset.x + panChange.x).coerceIn(-900f * nextScale, 900f * nextScale),
                y = (offset.y + panChange.y).coerceIn(-1200f * nextScale, 1200f * nextScale)
            )
        } else {
            Offset.Zero
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.2f
                        }
                    }
                )
            }
            .transformable(state = transformableState),
        contentAlignment = Alignment.Center
    ) {
        when {
            isRendering -> {
                CircularProgressIndicator(modifier = Modifier.size(32.dp), color = mutedColor)
            }
            bitmap != null -> {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "PDF page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 16.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
            else -> {
                Text(
                    text = "Unable to render page ${pageIndex + 1}.",
                    color = mutedColor
                )
            }
        }
    }
}
