package top.yg.monetplayer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.model.Track
import kotlin.math.abs

/**
 * 播放页里"属于某一首歌"的那一块：只有封面。
 *
 * 曲名、艺人、歌词、控制键都不在这里——它们属于播放器，不跟着页翻。
 * 之前把曲名放进页里，和固定层各写一份，翻页时两次动画时序对不上，
 * 就会出现"封面已经过去了，标题还停在原地"的观感。
 *
 * 封面外形全应用只有一条规则：圆角跟随设置里的「形状」，
 * 且不超过图片半边长（[coverRadiusFor]）。不再给每首歌随机换几何形状。
 */
@Composable
fun SongCoverPage(
    track: Track,
    /** 相对屏幕中轴的页偏移：0 = 正中，±1 = 整整一页之外。在绘制阶段读，不触发重组。 */
    rel: () -> Float,
    coverSide: Dp,
    /** 这一页已经停稳（翻页结束）。共享元素只在停稳的那一页登记。 */
    settled: Boolean,
    /** 正在播放当前这首：封面放大一点，暂停时缩回去（状态驱动的呼吸，不是循环动画）。 */
    playing: Boolean = false,
    tier: MotionTier,
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    /** 点封面：进入全屏歌词。 */
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val full = tier == MotionTier.FULL
    val ms = LocalM3Motion.current
    // 播放态封面轻轻放大一点：和用户在按播放键之间建立反馈，不是循环动画。
    val playingBoost by animateFloatAsState(
        targetValue = if (playing) 1.018f else 1f,
        animationSpec = ms.defaultSpatialSpec(),
        label = "cover-playing-boost",
    )
    Box(
        modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .graphicsLayer {
                val r = rel()
                val d = abs(r).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                // 离轴的页只缩一点、淡一点，不歪：歪着转的封面在 720p 屏上
                // 边缘会露出锯齿，而且和"整页滑走"的位移打架。
                val s = 1f - 0.06f * d
                scaleX = s * playingBoost
                scaleY = s * playingBoost
                alpha = if (full) 1f - 0.35f * d else 1f
            },
        contentAlignment = Alignment.Center,
    ) {
        CoverArt(
            track = track,
            side = coverSide,
            settled = settled,
            sharedScope = sharedScope,
            avScope = avScope,
        )
    }
}

/**
 * 封面本身。
 *
 * 缓存命中立刻出图；没有就给这块几何占位（中性容器色 + 细线），
 * 不用 primary 占位——亮色板里那会闪一下白影，看起来像"切歌闪白"。
 */
@Composable
private fun CoverArt(
    track: Track,
    side: Dp,
    settled: Boolean,
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = TrackCovers.peekAny(track.id),
        track.id,
    ) {
        value = TrackCovers.peekAny(track.id)
        if (value == null) value = TrackCovers.loadLarge(context, track)
    }
    val cs = MaterialTheme.colorScheme
    val tier = LocalMotionTier.current
    val radius = currentCoverRadius(side)
    val shape = remember(radius) { smoothShape(radius) }
    val elevation = when (tier) {
        MotionTier.FULL -> 10.dp
        MotionTier.STANDARD -> 4.dp
        MotionTier.IMMERSIVE -> 0.dp
    }
    Box(
        modifier = Modifier
            .size(side)
            // 官方容器变换的终点：和曲库里的封面用同一个 key。
            // 只在**停稳的那一页**登记，pager 预组合的相邻页不参与，
            // 否则三个页面同时抢一个共享元素，退场时封面会乱闪。
            .then(
                if (sharedScope != null && avScope != null && settled) {
                    with(sharedScope) {
                        Modifier.sharedBounds(
                            rememberSharedContentState("cover-${track.id}"),
                            animatedVisibilityScope = avScope,
                            boundsTransform = rememberM3BoundsTransform(),
                            resizeMode = androidx.compose.animation.SharedTransitionScope
                                .ResizeMode.scaleToBounds(ContentScale.Crop, Alignment.Center),
                        )
                    }
                } else Modifier
            )
            .then(
                if (elevation > 0.dp) Modifier.shadow(elevation, shape, clip = false)
                else Modifier
            )
            .clip(shape)
            .background(cs.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            MonetPlaceholder(
                seed = track.title.hashCode(),
                fillColor = cs.surfaceContainerHigh,
                lineColor = cs.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 封面圆角：跟随全局「形状」设置；小图夹在自身半边长以内，避免圆角超过图形。
 *
 * From M3：shape scale 走官方圆角档位（设置滑杆只允许官方档）。
 * 应用决定（M3 未规定全局形状开关）：专辑封面也使用同一个设置值，不再按尺寸另定一套。
 */
fun coverRadiusFor(side: Dp, radius: Dp): Dp = radius.coerceIn(0.dp, side / 2)

@Composable
fun currentCoverRadius(side: Dp): Dp = coverRadiusFor(side, LocalCardRadius.current)

/** 播放页的固定尺寸。页里的封面和固定层的留白必须严格对上，所以量一次两边都用。 */
object PlayerMetrics {
    /** 官方 toolbar 默认高 64dp（bars.md：所有 toolbar 默认 64dp 高） */
    val header = 64.dp
    val titleSlot = 52.dp
}
