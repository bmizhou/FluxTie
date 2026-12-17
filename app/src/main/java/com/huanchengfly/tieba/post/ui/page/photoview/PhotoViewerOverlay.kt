package com.huanchengfly.tieba.post.ui.page.photoview

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.github.panpf.sketch.compose.AsyncImage
import com.github.panpf.sketch.compose.rememberAsyncImageState
import com.github.panpf.sketch.request.DisplayRequest
import com.github.panpf.sketch.request.LoadState
import com.github.panpf.sketch.stateimage.ThumbnailMemoryCacheStateImage
import com.github.panpf.zoomimage.SketchZoomAsyncImage
import com.huanchengfly.tieba.post.R
import com.huanchengfly.tieba.post.api.retrofit.exception.getErrorMessage
import com.huanchengfly.tieba.post.arch.GlobalEvent
import com.huanchengfly.tieba.post.arch.emitGlobalEventSuspend
import com.huanchengfly.tieba.post.models.PhotoViewData
import com.huanchengfly.tieba.post.repository.MemeRepository
import com.huanchengfly.tieba.post.toastShort
import com.huanchengfly.tieba.post.ui.common.theme.compose.ExtendedTheme
import com.huanchengfly.tieba.post.ui.widgets.compose.ProvideContentColor
import com.huanchengfly.tieba.post.utils.AccountUtil
import com.huanchengfly.tieba.post.utils.ImageUtil
import com.huanchengfly.tieba.post.utils.download
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class PhotoViewRequest(
    val data: PhotoViewData,
    val previewImageUri: String? = null,
    val sourceRect: Rect? = null,
    val sourceCornerRadiusPx: Float = 0f,
    val sourceAspectRatio: Float = 0f,
)

@Stable
class PhotoViewerController {
    var activeRequest by mutableStateOf<PhotoViewRequest?>(null)
        private set

    fun open(
        data: PhotoViewData,
        previewImageUri: String? = null,
        sourceRect: Rect? = null,
        sourceCornerRadiusPx: Float = 0f,
        sourceAspectRatio: Float = 0f,
    ) {
        activeRequest = PhotoViewRequest(
            data = data,
            previewImageUri = previewImageUri,
            sourceRect = sourceRect,
            sourceCornerRadiusPx = sourceCornerRadiusPx,
            sourceAspectRatio = sourceAspectRatio,
        )
    }

    fun close() {
        activeRequest = null
    }
}

val LocalPhotoViewerController = compositionLocalOf<PhotoViewerController?> { null }

private val PhotoOpenSpring = spring<Float>(
    dampingRatio = 0.88f,
    stiffness = 560f,
)

private val PhotoCloseSpring = spring<Float>(
    dampingRatio = 0.92f,
    stiffness = 600f,
)

@Composable
private fun OverlayViewPhoto(
    imageUri: String,
    previewImageUri: String?,
    modifier: Modifier = Modifier,
    onTap: (offset: Offset) -> Unit = {},
) {
    val context = LocalContext.current
    val request = remember(imageUri, previewImageUri) {
        DisplayRequest(context, imageUri) {
            if (!previewImageUri.isNullOrBlank()) {
                placeholder(ThumbnailMemoryCacheStateImage(previewImageUri))
            } else {
                placeholder(ThumbnailMemoryCacheStateImage())
            }
        }
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val state = rememberAsyncImageState()
        val progress by remember {
            derivedStateOf {
                (state.progress?.completedLength?.toFloat() ?: 0f) / (state.progress?.totalLength ?: 1)
            }
        }
        val showProgress by remember {
            derivedStateOf {
                state.loadState is LoadState.Started
            }
        }
        SketchZoomAsyncImage(
            request = request,
            contentDescription = stringResource(id = R.string.desc_image),
            modifier = Modifier.fillMaxSize(),
            onTap = onTap,
            imageState = state,
        )
        if (showProgress) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = progress,
                    color = ExtendedTheme.colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "${(progress * 100).roundToInt()}%",
                    color = ExtendedTheme.colors.accent,
                    fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * 基于精确屏幕坐标与物理弹簧的全屏看图层：
 * - 打开第 0 帧即从源缩略图精确矩形无延迟放大至屏幕居中，后台静默拉取图集与原图；
 * - 点击图片或侧滑返回时从当前全屏居中位置无缝缩回原缩略图精确位置（若已翻到其它图则原地微缩淡出）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoViewerOverlay(
    controller: PhotoViewerController,
    modifier: Modifier = Modifier,
) {
    val request = controller.activeRequest ?: return
    PhotoViewerOverlayContent(
        request = request,
        onFinishedDismiss = { controller.close() },
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoViewerOverlayContent(
    request: PhotoViewRequest,
    onFinishedDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val viewModel = remember(request) { PhotoViewViewModel() }

    // 0f = 贴合源缩略图位置；1f = 全屏居中展示
    val animProgress = remember(request) { Animatable(0f) }
    var isDismissing by remember(request) { mutableStateOf(false) }
    var dismissToSource by remember(request) { mutableStateOf(true) }

    LaunchedEffect(request) {
        if (!viewModel.initialized) {
            viewModel.send(PhotoViewUiIntent.Init(request.data))
            viewModel.initialized = true
        }
    }

    LaunchedEffect(request) {
        animProgress.animateTo(1f, animationSpec = PhotoOpenSpring)
    }

    val uiState by viewModel.uiState.collectAsState()
    val items by remember { derivedStateOf { uiState.data } }
    val initialIndex by remember { derivedStateOf { uiState.initialIndex } }
    val totalAmount by remember { derivedStateOf { uiState.totalAmount } }
    val hasPrev by remember { derivedStateOf { uiState.hasPrev } }
    val hasNext by remember { derivedStateOf { uiState.hasNext } }
    val loadPicPageData by remember { derivedStateOf { uiState.loadPicPageData } }
    val loaded by remember { derivedStateOf { uiState.data.isNotEmpty() } }

    val pageCount by remember { derivedStateOf { items.size.coerceAtLeast(1) } }
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, pageCount - 1)) {
        if (loaded) items.size else 1
    }

    LaunchedEffect(loaded, initialIndex) {
        if (loaded && initialIndex in items.indices && pagerState.currentPage != initialIndex) {
            pagerState.scrollToPage(initialIndex)
        }
    }

    LaunchedEffect(loaded, pagerState.currentPage, items.size, loadPicPageData) {
        if (!loaded) return@LaunchedEffect
        loadPicPageData?.let {
            if (pagerState.currentPage !in items.indices) return@let
            val item = items[pagerState.currentPage]
            if (pagerState.currentPage == 0 && hasPrev) {
                viewModel.send(
                    PhotoViewUiIntent.LoadPrev(
                        item.picId,
                        item.overallIndex,
                        it
                    )
                )
            } else if (pagerState.currentPage == items.size - 1 && hasNext) {
                viewModel.send(
                    PhotoViewUiIntent.LoadMore(
                        item.picId,
                        item.overallIndex,
                        it
                    )
                )
            }
        }
    }

    fun triggerDismiss() {
        if (isDismissing) return
        isDismissing = true
        val stillOnSourceImage = !loaded || pagerState.currentPage == initialIndex
        dismissToSource = stillOnSourceImage && request.sourceRect != null
        coroutineScope.launch {
            animProgress.animateTo(0f, animationSpec = PhotoCloseSpring)
            onFinishedDismiss()
        }
    }

    BackHandler(enabled = true) {
        triggerDismiss()
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val screenWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val screenHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val p = animProgress.value.coerceIn(0f, 1f)

        // 背景黑幕随展开/收回进度同步淡入淡出
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = p))
        )

        val isTransitioning = isDismissing || p < 0.995f
        val showInteractivePager = loaded && !isTransitioning

        // 交互式看图 Pager（加载完即组合，仅在过渡完成后显现，避免交接闪烁）
        if (loaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (showInteractivePager) 1f else if (!dismissToSource && isDismissing) p else 0f
                        if (!dismissToSource && isDismissing) {
                            val s = lerp(0.90f, 1f, p)
                            scaleX = s
                            scaleY = s
                        }
                    }
            ) {
                HorizontalPager(
                    state = pagerState,
                    key = { "${items[it].picId}_${items[it].postId}_$it" },
                    userScrollEnabled = showInteractivePager,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                    val item = items[pageIndex]
                    OverlayViewPhoto(
                        imageUri = item.originUrl.ifBlank { item.url ?: request.previewImageUri.orEmpty() },
                        previewImageUri = if (pageIndex == initialIndex) request.previewImageUri else item.url,
                        modifier = Modifier.fillMaxSize(),
                        onTap = { triggerDismiss() },
                    )
                }
            }
        }

        // 过渡动画层：打开第 0 帧立即从 sourceRect 丝滑放大，返回时精准缩回 sourceRect
        val shouldShowTransitionLayer = (!showInteractivePager) && (dismissToSource || !isDismissing)
        if (shouldShowTransitionLayer) {
            val sourceRect = request.sourceRect
            val currentItem = if (loaded && pagerState.currentPage in items.indices) items[pagerState.currentPage] else null
            val imageRatio = when {
                currentItem != null && currentItem.width > 0 && currentItem.height > 0 ->
                    currentItem.width.toFloat() / currentItem.height.toFloat()
                request.sourceAspectRatio > 0f -> request.sourceAspectRatio
                sourceRect != null && sourceRect.height > 0f -> sourceRect.width / sourceRect.height
                else -> 1f
            }.coerceIn(0.2f, 5f)

            val screenRatio = screenWidthPx / screenHeightPx
            val targetWidthPx: Float
            val targetHeightPx: Float
            if (imageRatio >= screenRatio) {
                targetWidthPx = screenWidthPx
                targetHeightPx = screenWidthPx / imageRatio
            } else {
                targetHeightPx = screenHeightPx
                targetWidthPx = screenHeightPx * imageRatio
            }
            val targetLeftPx = (screenWidthPx - targetWidthPx) / 2f
            val targetTopPx = (screenHeightPx - targetHeightPx) / 2f

            val startLeftPx = sourceRect?.left ?: targetLeftPx
            val startTopPx = sourceRect?.top ?: targetTopPx
            val startWidthPx = sourceRect?.width ?: (targetWidthPx * 0.85f)
            val startHeightPx = sourceRect?.height ?: (targetHeightPx * 0.85f)

            val curLeftPx = lerp(startLeftPx, targetLeftPx, p)
            val curTopPx = lerp(startTopPx, targetTopPx, p)
            val curWidthPx = lerp(startWidthPx, targetWidthPx, p).coerceAtLeast(1f)
            val curHeightPx = lerp(startHeightPx, targetHeightPx, p).coerceAtLeast(1f)
            val curCornerDp = with(density) { lerp(request.sourceCornerRadiusPx, 0f, p).coerceAtLeast(0f).toDp() }

            val transitionUri = request.previewImageUri?.takeIf { it.isNotBlank() }
                ?: currentItem?.url?.takeIf { it.isNotBlank() }
                ?: currentItem?.originUrl.orEmpty()

            val transitionRequest = remember(transitionUri) {
                DisplayRequest(context, transitionUri) {
                    placeholder(ThumbnailMemoryCacheStateImage(transitionUri))
                }
            }

            AsyncImage(
                request = transitionRequest,
                contentDescription = stringResource(id = R.string.desc_image),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset { IntOffset(curLeftPx.roundToInt(), curTopPx.roundToInt()) }
                    .width(with(density) { curWidthPx.toDp() })
                    .height(with(density) { curHeightPx.toDp() })
                    .clip(RoundedCornerShape(curCornerDp))
            )
        }

        // 底部工具栏：随展开后半段柔和淡入，关闭时立即隐去
        if (loaded) {
            val barAlpha = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { alpha = barAlpha }
            ) {
                ProvideContentColor(color = Color.White) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.0f),
                                        Color.Black.copy(alpha = 0.5f)
                                    )
                                )
                            )
                            .padding(horizontal = 16.dp)
                            .navigationBarsPadding(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val index = pagerState.currentPage.coerceIn(0, items.lastIndex)
                        val currentItem = items[index]
                        if (loadPicPageData?.objType == "pb" &&
                            currentItem.postId != null && currentItem.postId != 0L
                        ) {
                            IconButton(onClick = {
                                val threadId = loadPicPageData?.threadId ?: return@IconButton
                                val postId = currentItem.postId ?: return@IconButton
                                coroutineScope.launch {
                                    emitGlobalEventSuspend(
                                        GlobalEvent.ScrollToPost(
                                            threadId = threadId,
                                            postId = postId
                                        )
                                    )
                                    triggerDismiss()
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = stringResource(id = R.string.title_view_floor)
                                )
                            }
                        }
                        if (totalAmount > 1) {
                            val picIndex = currentItem.overallIndex
                            Text(
                                text = "$picIndex / $totalAmount",
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        IconButton(onClick = {
                            val uid = AccountUtil.getUid()
                            if (uid == null) {
                                context.toastShort(R.string.tip_login_first)
                            } else {
                                coroutineScope.launch {
                                    MemeRepository.addMeme(
                                        uid = uid,
                                        picUrl = currentItem.originUrl,
                                        thumbnail = null,
                                        width = currentItem.width,
                                        height = currentItem.height,
                                    ).onSuccess {
                                        context.toastShort(R.string.toast_add_meme_success)
                                    }.onFailure {
                                        context.toastShort(
                                            context.getString(
                                                R.string.toast_add_meme_failed,
                                                it.getErrorMessage()
                                            )
                                        )
                                    }
                                }
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.EmojiEmotions,
                                contentDescription = stringResource(id = R.string.title_add_to_meme)
                            )
                        }
                        IconButton(onClick = {
                            context.toastShort(R.string.toast_preparing_share_pic)
                            ImageUtil.download(
                                context,
                                currentItem.originUrl,
                                true
                            ) { uri: Uri ->
                                val chooser = Intent(Intent.ACTION_SEND).apply {
                                    type = Intent.normalizeMimeType("image/jpeg")
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    } else {
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                    }
                                }.let {
                                    Intent.createChooser(
                                        it,
                                        context.getString(R.string.title_share_pic)
                                    )
                                }
                                runCatching {
                                    context.startActivity(chooser)
                                }
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(id = R.string.title_share_pic)
                            )
                        }
                        IconButton(onClick = {
                            ImageUtil.downloadAll(
                                context,
                                items.map { it.originUrl }
                            )
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = stringResource(id = R.string.title_save_all_pics)
                            )
                        }
                        IconButton(onClick = {
                            ImageUtil.download(
                                context,
                                currentItem.originUrl
                            )
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = stringResource(id = R.string.desc_download_pic)
                            )
                        }
                    }
                }
            }
        }
    }
}
