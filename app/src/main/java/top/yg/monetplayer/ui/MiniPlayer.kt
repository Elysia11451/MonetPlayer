package top.yg.monetplayer.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.model.Track

/**
 * 迷你播放条的几何。
 *
 * From M3：CornerExtraLarge 28dp、标准图标按钮最小 48dp 触控。
 * 我的设计决定（M3 没有 mini player 组件）：高度 56dp 里放 40dp 封面、8dp 内距；
 * 底色用 surfaceContainerHigh 的半透明玻璃层，而不是把整条刷成 secondaryContainer。
 * 进度和切歌键都收进这条迷你条：切歌键组成右侧传输簇，进度做成贴底的细线，
 * 和胶囊底融在一起——不用再跳回播放页才能看进度、切歌。
 */
object MiniPlayerMetrics {
    val height = 56.dp
    val shape = Corner.xl
    val cover = 40.dp
    val padding = Space.x2
    val bottomGap = Space.x2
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
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    progress: () -> Float = { 0f },
    modifier: Modifier = Modifier,
    sharedScope: SharedTransitionScope? = null,
    avScope: AnimatedVisibilityScope? = null,
) {
    val shape = remember { smoothShape(MiniPlayerMetrics.shape) }
    val range = expandRangePx.coerceAtLeast(1f)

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
            .floatingShadow(shape, elevation = 12.dp)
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
            onPrev = onPrev,
            onNext = onNext,
            progress = progress,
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
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    progress: () -> Float = { 0f },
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
        val shape = remember { smoothShape(MiniPlayerMetrics.shape) }
        Box(
            modifier
                .clip(shape)
                // 面本身仍用 role 颜色；渐变和高光只增加厚度，不牺牲文字对比度。
                .background(floatingSurfaceBrush(surface), shape)
                .border(1.dp, floatingEdgeBrush(), shape)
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
                Spacer(Modifier.width(Space.x2))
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
                // 右侧传输簇：上一首 / 播放暂停 / 下一首，和进度线一起长在同一个胶囊里。
                // 次级键用无底图标按钮（视觉 40dp、触控仍由系统扩到 48dp）。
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
                    variant = Md3eVariant.FILLED,
                    size = 40.dp,
                    icon = { c ->
                        if (playing) PauseIcon(color = c, size = 21.dp)
                        else PlayIcon(color = c, size = 21.dp)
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
            MiniProgressHairline(
                progress = progress,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .height(3.dp),
            )
        }
    }
}

/**
 * 迷你条底边的进度细线。只在绘制阶段读 [progress]，
 * 播放心跳不会让整条迷你条重新组合。
 */
@Composable
private fun MiniProgressHairline(
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Canvas(modifier) {
        val f = progress().coerceIn(0f, 1f)
        val h = size.height
        val cy = h / 2f
        val corner = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(
            color = cs.onSurface.copy(alpha = 0.16f),
            topLeft = Offset(0f, cy - h / 2f),
            size = Size(size.width, h),
            cornerRadius = corner,
        )
        if (f > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(cs.primary, cs.tertiary),
                    startX = 0f,
                    endX = size.width,
                ),
                topLeft = Offset(0f, cy - h / 2f),
                size = Size(size.width * f, h),
                cornerRadius = corner,
            )
        }
    }
}
