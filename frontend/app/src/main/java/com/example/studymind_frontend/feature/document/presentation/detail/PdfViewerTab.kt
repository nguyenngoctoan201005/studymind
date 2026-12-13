package com.example.studymind_frontend.feature.document.presentation.detail

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

sealed interface PdfLoadUiState {
    data class Loading(val progress: Float = 0f) : PdfLoadUiState
    data class Ready(val file: File) : PdfLoadUiState
    data class Error(val message: String, val isFileMissing: Boolean = false) : PdfLoadUiState
}

/**
 * Tab 1 of S06: On-demand PDF Viewer powered by [PdfPageRenderer].
 * Supports vertical paging, zoom controls + double-tap zoom, floating page indicator,
 * quick jump to page, and `initialPage` deep-linking (1-based) from Stage 5 Citations.
 */
@Composable
fun PdfViewerTab(
    pdfState: PdfLoadUiState,
    initialPage: Int?,
    onRetryLoad: () -> Unit,
    modifier: Modifier = Modifier,
    jumpTrigger: Int = 0,
    bookmarkedPages: Set<Int> = emptySet(),
    onPageSettled: (Int) -> Unit = {},
    onToggleBookmark: (Int) -> Unit = {},
    onQuickNoteForPage: (Int) -> Unit = {}
) {
    val spacing = StudyMindThemeDefaults.spacing

    when (pdfState) {
        is PdfLoadUiState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(spacing.xl),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(0.75f)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(spacing.md))
                    val percent = (pdfState.progress * 100f).roundToInt().coerceIn(0, 100)
                    Text(
                        text = if (percent > 0) "Đang tải tệp PDF ($percent%)..." else "Đang tải tệp PDF...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (percent > 0) {
                        Spacer(modifier = Modifier.height(spacing.sm))
                        LinearProgressIndicator(
                            progress = { pdfState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }
            }
        }

        is PdfLoadUiState.Error -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                StateFeedbackView(
                    icon = if (pdfState.isFileMissing) Icons.Rounded.BrokenImage else Icons.Rounded.ErrorOutline,
                    title = if (pdfState.isFileMissing) "Không tìm thấy tệp PDF gốc" else "Không thể tải tệp PDF",
                    description = pdfState.message,
                    actionLabel = "Thử tải lại",
                    onActionClick = onRetryLoad,
                    isError = true
                )
            }
        }

        is PdfLoadUiState.Ready -> {
            PdfDocumentCanvas(
                pdfFile = pdfState.file,
                initialPage = initialPage,
                jumpTrigger = jumpTrigger,
                bookmarkedPages = bookmarkedPages,
                onPageSettled = onPageSettled,
                onToggleBookmark = onToggleBookmark,
                onQuickNoteForPage = onQuickNoteForPage,
                onRetryLoad = onRetryLoad,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun PdfDocumentCanvas(
    pdfFile: File,
    initialPage: Int?,
    jumpTrigger: Int,
    bookmarkedPages: Set<Int>,
    onPageSettled: (Int) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onQuickNoteForPage: (Int) -> Unit,
    onRetryLoad: () -> Unit,
    modifier: Modifier = Modifier
) {
    val openResult = remember(pdfFile.absolutePath, pdfFile.lastModified()) {
        PdfPageRenderer.open(pdfFile)
    }
    val renderer = openResult.getOrNull()

    DisposableEffect(renderer) {
        onDispose {
            renderer?.close()
        }
    }

    if (renderer == null || renderer.pageCount <= 0) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            StateFeedbackView(
                icon = Icons.Rounded.BrokenImage,
                title = "Không thể hiển thị tệp PDF",
                description = "Tệp PDF có thể bị hỏng hoặc không tương thích với trình xem hệ thống.",
                actionLabel = "Tải lại tệp",
                onActionClick = onRetryLoad,
                isError = true
            )
        }
        return
    }

    val totalPages = renderer.pageCount
    val initialIndex = ((initialPage ?: 1) - 1).coerceIn(0, totalPages - 1)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val coroutineScope = rememberCoroutineScope()
    val spacing = StudyMindThemeDefaults.spacing

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var showJumpDialog by remember { mutableStateOf(false) }

    // Scroll to initialPage if changed dynamically (e.g. re-navigated from a Citation, Bookmark, or Note)
    LaunchedEffect(initialPage, jumpTrigger, totalPages) {
        if (initialPage != null && initialPage in 1..totalPages) {
            listState.scrollToItem(initialPage - 1)
        }
    }

    val currentPageNumber by remember(totalPages) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages)
            } else {
                val viewportStart = layoutInfo.viewportStartOffset
                val viewportEnd = layoutInfo.viewportEndOffset
                val mostVisible = visibleItems.maxByOrNull { item ->
                    val itemStart = item.offset.coerceAtLeast(viewportStart)
                    val itemEnd = (item.offset + item.size).coerceAtMost(viewportEnd)
                    (itemEnd - itemStart).coerceAtLeast(0)
                }
                ((mostVisible?.index ?: listState.firstVisibleItemIndex) + 1).coerceIn(1, totalPages)
            }
        }
    }

    // Debounced background reading progress sync (1.5s after stopping scroll)
    LaunchedEffect(currentPageNumber) {
        delay(1500L)
        onPageSettled(currentPageNumber)
    }

    val isCurrentPageBookmarked = currentPageNumber in bookmarkedPages

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        val baseWidthDp = (maxWidth - 24.dp).coerceAtLeast(240.dp)
        val zoomedWidthDp = baseWidthDp * zoomScale
        val density = LocalDensity.current
        val renderWidthPx = with(density) { (baseWidthDp * zoomScale.coerceAtMost(2f)).roundToPx() }
        val horizontalScrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(horizontalScrollState, enabled = zoomScale > 1.01f)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            zoomScale = if (zoomScale < 1.75f) 2f else 1f
                        }
                    )
                }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .width(zoomedWidthDp + 24.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 12.dp,
                    bottom = 84.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(count = totalPages, key = { pageIndex -> "pdf_page_$pageIndex" }) { pageIndex ->
                    PdfPageItem(
                        renderer = renderer,
                        pageIndex = pageIndex,
                        renderWidthPx = renderWidthPx,
                        modifier = Modifier.width(zoomedWidthDp)
                    )
                }
            }
        }

        // Floating Bottom Controls: Page Indicator (Tap to jump) + Zoom + Bookmark + Quick Note
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = spacing.lg, start = spacing.md, end = spacing.md),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TextButton(
                    onClick = { showJumpDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "$currentPageNumber/$totalPages",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )

                IconButton(
                    onClick = { zoomScale = (zoomScale - 0.5f).coerceAtLeast(1f) },
                    enabled = zoomScale > 1f,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Thu nhỏ",
                        modifier = Modifier.size(17.dp)
                    )
                }

                Text(
                    text = "${(zoomScale * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                IconButton(
                    onClick = { zoomScale = (zoomScale + 0.5f).coerceAtMost(3f) },
                    enabled = zoomScale < 3f,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Phóng to",
                        modifier = Modifier.size(17.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )

                IconButton(
                    onClick = { onToggleBookmark(currentPageNumber) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isCurrentPageBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isCurrentPageBookmarked) "Bỏ đánh dấu trang" else "Đánh dấu trang này",
                        tint = if (isCurrentPageBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = { onQuickNoteForPage(currentPageNumber) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "Ghi chú trang này",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    if (showJumpDialog) {
        JumpToPageDialog(
            currentPage = currentPageNumber,
            totalPages = totalPages,
            onJump = { targetPage ->
                showJumpDialog = false
                coroutineScope.launch {
                    listState.scrollToItem((targetPage - 1).coerceIn(0, totalPages - 1))
                }
            },
            onDismiss = { showJumpDialog = false }
        )
    }
}

@Composable
private fun PdfPageItem(
    renderer: PdfPageRenderer,
    pageIndex: Int,
    renderWidthPx: Int,
    modifier: Modifier = Modifier
) {
    val aspectRatio by produceState(initialValue = 0.707f, renderer, pageIndex) {
        value = renderer.getPageAspectRatio(pageIndex)
    }
    val bitmap by produceState<Bitmap?>(initialValue = null, renderer, pageIndex, renderWidthPx) {
        value = renderer.renderPage(pageIndex, renderWidthPx)
    }

    Surface(
        modifier = modifier.aspectRatio(aspectRatio),
        shape = MaterialTheme.shapes.small,
        color = androidx.compose.ui.graphics.Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp
    ) {
        val rendered = bitmap
        if (rendered != null && !rendered.isRecycled) {
            Image(
                bitmap = rendered.asImageBitmap(),
                contentDescription = "Trang ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    }
}

@Composable
private fun JumpToPageDialog(
    currentPage: Int,
    totalPages: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var sliderPage by remember(currentPage) { mutableFloatStateOf(currentPage.toFloat()) }
    var textValue by remember(currentPage) { mutableStateOf(currentPage.toString()) }
    val parsedTarget = textValue.trim().toIntOrNull()?.coerceIn(1, totalPages)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Chuyển nhanh đến trang",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        textValue = digits
                        digits.toIntOrNull()?.coerceIn(1, totalPages)?.let {
                            sliderPage = it.toFloat()
                        }
                    },
                    label = { Text("Số trang (1 – $totalPages)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                if (totalPages > 1) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Slider(
                        value = sliderPage,
                        onValueChange = {
                            sliderPage = it
                            textValue = it.roundToInt().coerceIn(1, totalPages).toString()
                        },
                        valueRange = 1f..totalPages.toFloat()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onJump(parsedTarget ?: currentPage) },
                enabled = parsedTarget != null,
                shape = MaterialTheme.shapes.medium
            ) {
                Text("Đi tới trang")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}
