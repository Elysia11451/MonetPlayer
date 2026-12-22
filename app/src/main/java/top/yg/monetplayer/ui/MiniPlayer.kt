package top.yg.monetplayer.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.model.Track

/**
 * 迷你播放条的几何。
 *
 * From M3：工具栏高度 64dp、CornerExtraLarge 28dp、标准图标按钮最小 48dp 触控。
 * 我的设计决定（M3 没有 mini player 组件）：高度 64dp 里放 48dp 封面、8dp 内距；
 * 底色用 surfaceContainerHigh 的半透明玻璃层，而不是把整条刷成 secondaryContainer；
 * 不放进度条——进度属于播放页，迷你条只承担"当前曲目 + 继续/暂停 + 上拖展开"。
 */
object MiniPlayerMetrics {
    val height = 64.dp
    val shape = Corner.xl
    val cover = 48.dp
    val padding = Space.x2
    val bottomGap = Space.x1
    val navBarHeight = NavBarMetrics.margin + NavBarMetrics.height
}

/**
 * 退出播放页后悬在导航栏上方的迷你播放条。
 *
 * 玻璃底 + 封面取色：页面底部已经有渐进模糊，迷你条只盖一层 86% 的
 * surfaceContainerHigh，让下面的模糊内容透出来。右上角是标准 48dp 图标按钮，
 * 不使用大块 filled 圆形。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniPlayer(
    track: Track,
    playing: Boolean,
    scheme: ColorScheme,
    expandProgress: MutableFloatState,
    expandRangePx: Float,
    onExpandStart: () -> Unit,
    onExpandDrag: (Float) -> Unit,
    onExpandEnd: (Float) -> Unit,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    lively: Boolean = false,
    progress: () -> Float = { 0f },
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    modifier: Modifier = Modifier,
    sharedScope: SharedTransitionScope? = null,
    avScope: AnimatedVisibilityScope? = null,
) {
    val shape = remember { smoothShape(MiniPlayerMetrics.shape) }
    val range = expandRangePx.coerceAtLeast(1f)
    val tier = LocalMotionTier.current

    val coverShared = if (sharedScope != null && avScope != null) {
        with(sharedScope) {
            Modifier.sharedBounds(
                rememberSharedContentState("cover-${track.id}"),
                animatedVisibilityScope = avScope,
                boundsTransform = rememberM3BoundsTransform(),
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    ContentScale.Crop, Alignment.Center
                ),
            )
        }
    } else Modifier

    Box(
        modifier
            .fillMaxWidth()
            .height(MiniPlayerMetrics.height)
            .padding(horizontal = Page.horizontal)
            .then(
                if (tier == MotionTier.IMMERSIVE) Modifier else Modifier.shadow(
                    elevation = if (tier == MotionTier.FULL) 3.dp else 1.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.18f),
                    spotColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f),
                )
            )
            .clip(shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onOpen,
            )
            .expandDragGesture(
                range = range,
                progress = { expandProgress.floatValue },
                requireUp = true,
                onStart = onExpandStart,
                onDrag = onExpandDrag,
                onEnd = onExpandEnd,
            )
    ) {
        MiniPlayerSurface(
            track = track,
            playing = playing,
            scheme = scheme,
            onPlayPause = onPlayPause,
            lively = lively,
            progress = progress,
            onPrev = onPrev,
            onNext = onNext,
            coverModifier = coverShared,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 迷你条和展开层共用的竖向手势。
 *
 * 手势只上报进度增量（归一化）和松手速度（每秒进度），真正的“打开 / 回弹”由 Home 的
 * 单一状态机决定。这样展开层出现后下一根手指从任意位置接住也能继续，不会因为
 * 两份 pointerInput 各管各的而出现“第一次没成功，第二次没反应”。
 */
internal fun Modifier.expandDragGesture(
    range: Float,
    progress: () -> Float,
    requireUp: Boolean,
    onStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onEnd: (Float) -> Unit,
): Modifier = pointerInput(range) {
    val tracker = VelocityTracker()
    var active = false
    val safeRange = range.coerceAtLeast(1f)
    detectVerticalDragGestures(
        onDragStart = { tracker.resetTracking() },
        onVerticalDrag = { change, amount ->
            val up = -amount
            if (!requireUp || up > 0f || progress() > 0f) {
                if (!active) {
                    active = true
                    onStart()
                }
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                onDrag(up / safeRange)
            }
        },
        onDragEnd = {
            if (active) {
                onEnd(tracker.calculateVelocity().y / safeRange)
            }
            active = false
        },
        onDragCancel = {
            if (active) onEnd(0f)
            active = false
        },
    )
}

/**
 * 迷你播放条的内容。独立抽出来，手指上拖时 Home 的展开 overlay 也要画同一份，
 * 否则第一帧会从"真实迷你条"跳成"另一张迷你条"。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniPlayerSurface(
    track: Track,
    playing: Boolean,
    scheme: ColorScheme,
    onPlayPause: () -> Unit,
    lively: Boolean = false,
    progress: () -> Float = { 0f },
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
) {
    MaterialTheme(
        colorScheme = scheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        val cs = MaterialTheme.colorScheme
        val tier = LocalMotionTier.current
        val surface = when (tier) {
            MotionTier.FULL -> cs.surfaceContainerHigh
            MotionTier.STANDARD -> cs.surfaceContainer
            MotionTier.IMMERSIVE -> cs.surfaceContainerLow
        }
        Box(
            modifier
                .clip(smoothShape(MiniPlayerMetrics.shape))
                // 层级用表面色调表达，不靠半透明玻璃；文字对比度由角色配对保证。
                .background(surface)
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(MiniPlayerMetrics.padding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackCover(
                    track = track,
                    size = MiniPlayerMetrics.cover,
                    modifier = coverModifier,
                )
                Spacer(Modifier.width(Space.x3))
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (lively) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Md3eIconButton(
                            onClick = onPrev,
                            contentDescription = "上一首",
                            variant = Md3eVariant.TEXT,
                            size = 40.dp,
                            contentColor = cs.onSurface,
                            icon = { c -> PrevIcon(color = c, size = 22.dp) },
                        )
                        Md3eIconButton(
                            onClick = onPlayPause,
                            contentDescription = if (playing) "暂停" else "播放",
                            variant = Md3eVariant.TEXT,
                            size = 48.dp,
                            contentColor = cs.onSurface,
                            icon = { c ->
                                if (playing) PauseIcon(color = c, size = 24.dp)
                                else PlayIcon(color = c, size = 24.dp)
                            },
                        )
                        Md3eIconButton(
                            onClick = onNext,
                            contentDescription = "下一首",
                            variant = Md3eVariant.TEXT,
                            size = 40.dp,
                            contentColor = cs.onSurface,
                            icon = { c -> NextIcon(color = c, size = 22.dp) },
                        )
                    }
                } else {
                    // 标准图标按钮（非 filled）：48dp 触控，图标 24dp。
                    Md3eIconButton(
                        onClick = onPlayPause,
                        contentDescription = if (playing) "暂停" else "播放",
                        variant = Md3eVariant.TEXT,
                        size = 48.dp,
                        contentColor = cs.onSurface,
                        icon = { c ->
                            if (playing) PauseIcon(color = c, size = 24.dp)
                            else PlayIcon(color = c, size = 24.dp)
                        },
                    )
                }
            }
            if (lively) {
                // 进度在绘制阶段读 lambda，220ms 一次的播放心跳只重画这条细轨，
                // 不重组整个首页。
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .drawBehind {
                            drawRect(color = cs.primary.copy(alpha = 0.22f))
                            drawRect(
                                color = cs.primary,
                                size = Size(
                                    width = size.width * progress().coerceIn(0f, 1f),
                                    height = size.height,
                                ),
                            )
                        }
                )
            }
        }
    }
}
