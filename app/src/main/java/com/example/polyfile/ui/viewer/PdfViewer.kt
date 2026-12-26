package com.example.polyfile.ui.viewer

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.polyfile.R
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val RENDER_DELAY_MILLIS = 150L

/** Scrollable PDF pages with pinch and double tap zoom. */
@Composable
internal fun PdfViewer(file: File, onFailed: () -> Unit, modifier: Modifier = Modifier) {
    val currentOnFailed by rememberUpdatedState(onFailed)
    var pages by remember(file) { mutableStateOf<PdfPages?>(null) }
    LaunchedEffect(file) {
        try {
            withContext(Dispatchers.IO) { PdfPages(file) }.let { pages = it }
        } catch (_: IOException) {
            currentOnFailed()
        }
    }
    DisposableEffect(file) {
        // Closing waits for a page that is still being drawn, so it must not block the main thread.
        onDispose { pages?.let { thread { it.close() } } }
    }

    val current = pages
    if (current == null) {
        Box(modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    } else {
        PdfPageList(current, modifier)
    }
}

@Composable
private fun PdfPageList(pages: PdfPages, modifier: Modifier) {
    val listState = rememberLazyListState()
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clipToBounds(),
    ) {
        val viewportWidth = constraints.maxWidth.toFloat()
        val zoomState = remember(viewportWidth) { PdfZoomState(listState, viewportWidth) }
        val horizontal = rememberScrollableState { zoomState.scrollHorizontally(it) }
        val density = LocalDensity.current

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(zoomState) { detectTapGestures(onDoubleTap = zoomState::toggle) }
                .pointerInput(zoomState) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val isPinch = event.changes.count { it.pressed } >= 2
                            val centroid = event.calculateCentroid()
                            if (isPinch && centroid.isSpecified) {
                                zoomState.zoomBy(event.calculateZoom(), centroid, event.calculatePan())
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .scrollable(horizontal, Orientation.Horizontal),
        ) {
            val pageWidth = viewportWidth * zoomState.zoom
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxHeight()
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .offset { IntOffset(-zoomState.panX.roundToInt(), 0) }
                    .width(with(density) { pageWidth.toDp() }),
            ) {
                items(pages.count) { index -> PdfPage(pages, index, pageWidth.roundToInt()) }
            }
        }
        PageIndicator(listState, pages.count, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun PdfPage(pages: PdfPages, index: Int, width: Int) {
    var bitmap by remember(pages, index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pages, index, width) {
        // While zooming the old bitmap is stretched. It is drawn sharply once the size settles.
        if (bitmap != null) delay(RENDER_DELAY_MILLIS)
        withContext(Dispatchers.IO) { pages.render(index, width) }?.let { bitmap = it }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .aspectRatio(pages.aspectRatios[index])
            .background(Color.White),
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = stringResource(R.string.pdf_page, index + 1),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PageIndicator(listState: LazyListState, pageCount: Int, modifier: Modifier) {
    val page by remember(listState) {
        derivedStateOf {
            // The page that covers the middle of the screen counts as the current one.
            val layout = listState.layoutInfo
            val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.lastOrNull { it.offset <= middle }?.index ?: 0
        }
    }
    Text(
        text = stringResource(R.string.position, page + 1, pageCount),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = modifier
            .padding(16.dp)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/** Keeps the point under the fingers in place while the page size changes. */
private class PdfZoomState(private val listState: LazyListState, private val viewportWidth: Float) {
    var zoom by mutableFloatStateOf(1f)
        private set
    var panX by mutableFloatStateOf(0f)
        private set

    fun toggle(position: Offset) = zoomBy(if (zoom > 1.05f) 1f / zoom else DOUBLE_TAP_ZOOM, position, Offset.Zero)

    fun zoomBy(factor: Float, center: Offset, pan: Offset) {
        val target = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        val ratio = target / zoom
        zoom = target
        panX = ((panX + center.x) * ratio - center.x - pan.x).coerceIn(0f, viewportWidth * (target - 1f))
        val offset = (listState.firstVisibleItemScrollOffset + center.y) * ratio - center.y - pan.y
        listState.requestScrollToItem(listState.firstVisibleItemIndex, offset.roundToInt())
    }

    /** Returns the consumed part of [delta], as [rememberScrollableState] expects it. */
    fun scrollHorizontally(delta: Float): Float {
        val previous = panX
        panX = (panX - delta).coerceIn(0f, viewportWidth * (zoom - 1f))
        return previous - panX
    }
}

/** Thread-safe access to the platform renderer, which can only open one page at a time. */
private class PdfPages(file: File) : Closeable {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(descriptor)
    private var isClosed = false

    val count: Int = renderer.pageCount
    val aspectRatios: List<Float> = List(count) { index ->
        renderer.openPage(index).use { it.width.toFloat() / it.height.coerceAtLeast(1) }.coerceIn(0.05f, 20f)
    }

    @Synchronized
    fun render(index: Int, requestedWidth: Int): Bitmap? {
        if (isClosed) return null
        val ratio = aspectRatios[index]
        val maxWidth = sqrt(MAX_PIXELS * ratio).toInt()
        val width = requestedWidth.coerceIn(1, maxWidth.coerceAtLeast(1))
        val bitmap = Bitmap.createBitmap(width, (width / ratio).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        renderer.openPage(index).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        return bitmap
    }

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true
        renderer.close()
        descriptor.close()
    }

    private companion object {
        /** Limits one page to 32 MB of memory. */
        const val MAX_PIXELS = 8_000_000f
    }
}
