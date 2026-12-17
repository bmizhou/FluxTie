package com.huanchengfly.tieba.post.ui.common.anim

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.huanchengfly.tieba.post.utils.appPreferences

/**
 * 全局共享元素转场 Scope，由 MainActivityV2 顶层 SharedTransitionLayout 提供。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * 当前导航页面的 AnimatedVisibilityScope，由各 @Destination 页面注入提供。
 */
val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 当前列表容器的共享元素来源前缀（如 "explore_personalized"、"forum_xxx_0"），
 * 用于隔离多 Tab / 多页面里可能同时存在的相同 threadId，避免同 Scope 内共享键冲突。
 */
val LocalSharedTransitionSource = compositionLocalOf<String?> { null }

@Composable
fun ProvideAnimatedVisibilityScope(
    scope: AnimatedVisibilityScope,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAnimatedVisibilityScope provides scope) {
        content()
    }
}

@Composable
fun ProvideSharedTransitionSource(
    source: String,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSharedTransitionSource provides source) {
        content()
    }
}

/**
 * 记录“点击卡片 → 进入帖子页”的共享键栈，支持多层嵌套跳转与逐层精准收回。
 */
object SharedThreadTransitionTracker {
    private data class Entry(
        val threadId: Long,
        val key: String,
    )

    private val entries = ArrayList<Entry>()

    fun buildKey(source: String, threadId: Long): String = "thread_card:$source:$threadId"

    @Synchronized
    fun markOpened(threadId: Long, key: String) {
        if (threadId <= 0L || key.isBlank()) return
        entries.add(Entry(threadId, key))
        if (entries.size > 16) {
            entries.removeAt(0)
        }
    }

    @Synchronized
    fun latestKeyFor(threadId: Long): String? {
        for (i in entries.lastIndex downTo 0) {
            if (entries[i].threadId == threadId) {
                return entries[i].key
            }
        }
        return null
    }

    @Synchronized
    fun hasAnyActive(): Boolean = entries.isNotEmpty()

    @Synchronized
    fun release(threadId: Long, key: String) {
        for (i in entries.lastIndex downTo 0) {
            val e = entries[i]
            if (e.threadId == threadId && e.key == key) {
                entries.removeAt(i)
                return
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val SharedBoundsTransform = BoundsTransform { _, _ ->
    MotionTokens.springSharedBounds()
}

/**
 * 列表帖子卡片（源端）一镜到底共享边界修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedThreadCardBounds(
    threadId: Long,
    cornerRadius: Dp,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    val source = LocalSharedTransitionSource.current
    if (sharedScope == null || visibilityScope == null || source.isNullOrEmpty() || threadId <= 0L) {
        return@composed this
    }
    val key = SharedThreadTransitionTracker.buildKey(source, threadId)
    with(sharedScope) {
        this@composed.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = SharedBoundsTransform,
            enter = fadeIn(
                tween(
                    durationMillis = MotionTokens.DurationSharedFadeIn,
                    delayMillis = MotionTokens.DurationSharedFadeDelay,
                    easing = MotionTokens.EasingEnter
                )
            ),
            exit = fadeOut(
                tween(
                    durationMillis = MotionTokens.DurationSharedFadeOut,
                    easing = MotionTokens.EasingExit
                )
            ),
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            ),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius)),
        )
    }
}

/**
 * 帖子详情页（目标端）一镜到底共享边界修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedThreadDetailBounds(
    sharedKey: String?,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    if (sharedScope == null || visibilityScope == null || sharedKey.isNullOrEmpty()) {
        return@composed this
    }
    val compact = LocalContext.current.appPreferences.compactFeedCard
    val cardCorner = if (compact) 16.dp else 20.dp
    with(sharedScope) {
        this@composed.sharedBounds(
            sharedContentState = rememberSharedContentState(key = sharedKey),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = SharedBoundsTransform,
            enter = fadeIn(
                tween(
                    durationMillis = MotionTokens.DurationSharedFadeIn,
                    delayMillis = MotionTokens.DurationSharedFadeDelay,
                    easing = MotionTokens.EasingEnter
                )
            ),
            exit = fadeOut(
                tween(
                    durationMillis = MotionTokens.DurationSharedFadeOut,
                    easing = MotionTokens.EasingExit
                )
            ),
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            ),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cardCorner)),
        )
    }
}

/**
 * 记录“点击贴吧卡片 → 进入贴吧主页”的共享键栈，支持多层嵌套返回逐层收回。
 */
object SharedForumTransitionTracker {
    private data class Entry(
        val forumName: String,
        val key: String,
    )

    private val entries = ArrayList<Entry>()

    fun buildKey(source: String, forumName: String): String = "forum_card:$source:$forumName"

    @Synchronized
    fun markOpened(forumName: String, key: String) {
        if (forumName.isBlank() || key.isBlank()) return
        entries.add(Entry(forumName, key))
        if (entries.size > 16) {
            entries.removeAt(0)
        }
    }

    @Synchronized
    fun latestKeyFor(forumName: String): String? {
        for (i in entries.lastIndex downTo 0) {
            if (entries[i].forumName == forumName) {
                return entries[i].key
            }
        }
        return null
    }

    @Synchronized
    fun hasAnyActive(): Boolean = entries.isNotEmpty()

    @Synchronized
    fun release(forumName: String, key: String) {
        for (i in entries.lastIndex downTo 0) {
            val e = entries[i]
            if (e.forumName == forumName && e.key == key) {
                entries.removeAt(i)
                return
            }
        }
    }
}

/**
 * 贴吧入口卡片（源端）一镜到底共享边界修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedForumCardBounds(
    forumName: String,
    source: String,
    cornerRadius: Dp = 12.dp,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    if (sharedScope == null || visibilityScope == null || forumName.isBlank() || source.isBlank()) {
        return@composed this
    }
    val key = SharedForumTransitionTracker.buildKey(source, forumName)
    with(sharedScope) {
        this@composed.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = SharedBoundsTransform,
            enter = fadeIn(
                tween(
                    durationMillis = 120,
                    delayMillis = 40,
                    easing = MotionTokens.EasingEnter
                )
            ),
            exit = fadeOut(
                tween(
                    durationMillis = 65,
                    easing = MotionTokens.EasingExit
                )
            ),
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            ),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius)),
        )
    }
}

/**
 * 贴吧主页（目标端）一镜到底共享边界修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedForumDetailBounds(
    sharedKey: String?,
    cornerRadius: Dp = 12.dp,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    if (sharedScope == null || visibilityScope == null || sharedKey.isNullOrEmpty()) {
        return@composed this
    }
    with(sharedScope) {
        this@composed.sharedBounds(
            sharedContentState = rememberSharedContentState(key = sharedKey),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = SharedBoundsTransform,
            enter = fadeIn(
                tween(
                    durationMillis = 150,
                    delayMillis = 45,
                    easing = MotionTokens.EasingEnter
                )
            ),
            exit = fadeOut(
                tween(
                    durationMillis = 75,
                    easing = MotionTokens.EasingExit
                )
            ),
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            ),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius)),
        )
    }
}

/**
 * 记录“点击首页搜索框 → 进入搜索页”的共享键栈，支持多层返回后仍精准缩回首页搜索框。
 */
object SharedSearchTransitionTracker {
    private val entries = ArrayList<String>()

    fun buildKey(source: String): String = "search_box:$source"

    @Synchronized
    fun markOpened(source: String) {
        if (source.isBlank()) return
        entries.add(buildKey(source))
        if (entries.size > 8) {
            entries.removeAt(0)
        }
    }

    @Synchronized
    fun latestKey(): String? = entries.lastOrNull()

    @Synchronized
    fun hasAnyActive(): Boolean = entries.isNotEmpty()

    @Synchronized
    fun release(key: String) {
        val idx = entries.lastIndexOf(key)
        if (idx >= 0) {
            entries.removeAt(idx)
        }
    }
}

/**
 * 首页搜索框（源端）一镜到底共享边界修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedSearchBarBounds(
    source: String,
    cornerRadius: Dp = 6.dp,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    if (sharedScope == null || visibilityScope == null || source.isBlank()) {
        return@composed this
    }
    val key = SharedSearchTransitionTracker.buildKey(source)
    with(sharedScope) {
        this@composed.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = SharedBoundsTransform,
            enter = fadeIn(
                tween(
                    durationMillis = 120,
                    delayMillis = 40,
                    easing = MotionTokens.EasingEnter
                )
            ),
            exit = fadeOut(
                tween(
                    durationMillis = 70,
                    easing = MotionTokens.EasingExit
                )
            ),
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            ),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius)),
        )
    }
}

/**
 * 搜索页（目标端）一镜到底共享边界修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedSearchPageBounds(
    sharedKey: String?,
    cornerRadius: Dp = 8.dp,
): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    if (sharedScope == null || visibilityScope == null || sharedKey.isNullOrEmpty()) {
        return@composed this
    }
    with(sharedScope) {
        this@composed.sharedBounds(
            sharedContentState = rememberSharedContentState(key = sharedKey),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = SharedBoundsTransform,
            enter = fadeIn(
                tween(
                    durationMillis = MotionTokens.DurationSharedFadeIn,
                    delayMillis = MotionTokens.DurationSharedFadeDelay,
                    easing = MotionTokens.EasingEnter
                )
            ),
            exit = fadeOut(
                tween(
                    durationMillis = MotionTokens.DurationSharedFadeOut,
                    easing = MotionTokens.EasingExit
                )
            ),
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            ),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius)),
        )
    }
}
