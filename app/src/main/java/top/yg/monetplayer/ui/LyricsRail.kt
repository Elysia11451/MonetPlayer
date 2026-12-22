package top.yg.monetplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yg.monetplayer.model.Lyric
import top.yg.monetplayer.model.LyricLine

/** 歌词视图状态。没有同步时间轴时整段退化显示，不做假的同步效果。 */
data class LyricUi(
    val lyric: Lyric = Lyric.EMPTY,
    val activeIndex: Int = -1,
    /** true = 用户手动滑开过，暂时不跟随播放 */
    val manual: Boolean = false,
) {
    val hasSynced: Boolean get() = lyric.synced && activeIndex >= 0 && lyric.lines.isNotEmpty()
}

/**
 * 歌词。
 *
 * **只有一种排布**：一条居中的滚动列表，当前行在正中间，上下逐级衰减。
 * 之前灵动档另有一套"上 / 中 / 下三个固定槽位"的排版，而且播放页把档位写死成
 * FULL，所以不管用户在设置里选哪档，看到的都是"上下中三行"——这一套整个删掉。
 * 三档的差别只在**幅度**（字号差多少、缩放多少、暗多少），排布完全一样。
 *
 * 三档的幅度：
 *   灵动 22sp ↔ 15sp，缩放 1 ↔ 0.90，透明度 1 ↔ 0.42（换行时弹得看得见）
 *   标准 19sp ↔ 16sp，缩放 1 ↔ 0.97，透明度 1 ↔ 0.58
 *   沉浸 19sp ↔ 16sp，不缩放、透明度只变一点（系统里"减少动画"的人要的就是这个）
 *
 * 滚动与换行都用 [M3Motion.beatSpec]——和整页律动、封面落位是同一支弹簧，
 * 所以同一屏里只有一种弹动节奏。
 *
 * 逐字：当前行叠两层完全一样的 Text，上层用绘制阶段读到的**字形坐标**横向裁剪，
 * 所以擦除的边界永远落在当前那个字上，不是一个按比例估算的像素位置。
 */
@Composable
fun LyricsRail(
    ui: LyricUi,
    tier: MotionTier,
    onSeekLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    positionMs: Long = 0L,
    playing: Boolean = false,
    /** true = 逐字歌词引擎（Accompanist Lyrics UI）；false = 旧版逐行渲染。 */
    karaoke: Boolean = false,
    /**
     * 律动模式专用：当前歌词要更醒目。
     *
     * 逐字库把当前行的"未唱部分"压到 20%，并把邻行虚化 + 压到 40%，在播放页的
     * 封面背景上会显得很淡。灵动档改用本文件的逐行引擎：字号/字重/透明度由
     * 我们控制，未唱部分也保持清晰；经典模式仍使用原逐字库。
     */
    prominent: Boolean = false,
) {
    val lines = ui.lyric.lines
    if (lines.isEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                "暂无歌词",
                fontSize = if (prominent) 16.sp else 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (prominent) 0.88f else 0.7f
                ),
            )
        }
        return
    }
    // 新引擎：行级/逐字时间轴都交给库的预排版 + 逐帧绘制渲染
    if (karaoke && ui.lyric.synced && !prominent) {
        Box(modifier) {
            KaraokeLyrics(
                lyric = ui.lyric,
                positionMs = positionMs,
                playing = playing,
                tier = tier,
                onSeekLine = onSeekLine,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }
    if (!ui.hasSynced) {
        PlainLyric(lines, modifier, prominent)
        return
    }

    val calm = tier == MotionTier.IMMERSIVE
    val state = rememberLazyListState()
    val active = ui.activeIndex.coerceIn(0, lines.lastIndex)
    // 灵动档的歌词直接使用正文主色，不再用弱化的 onSurfaceVariant。
    val dim = if (prominent) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    // 播放进度每 220ms 变一次。做成 State 往下一层传，真正读它的是绘制阶段的
    // lambda —— 这样心跳不会把整条歌词链重组一遍（之前就是这么卡住的）。
    val now = rememberUpdatedState(positionMs)
    val scrollSpec = LocalM3Motion.current.lyricSpec<Float>()

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val viewport = with(LocalDensity.current) { maxHeight.roundToPx() }
        // 自动跟随只在"用户没在拖"的时候跑，否则两边抢滚动
        LaunchedEffect(active, ui.manual) {
            if (ui.manual) return@LaunchedEffect
            if (state.isScrollInProgress) return@LaunchedEffect
            state.centerOn(active, viewport, scrollSpec)
        }
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(lines.size) { i ->
                val line = lines[i]
                LyricRow(
                    line = line,
                    active = i == active,
                    wave = kotlin.math.abs(i - active),
                    animate = !calm,
                    tier = tier,
                    dim = dim,
                    prominent = prominent,
                    now = now,
                    end = lines.getOrNull(i + 1)?.timeMs?.takeIf { it > (line.timeMs ?: 0L) }
                        ?: ((line.timeMs ?: 0L) + 4200L),
                    onClick = { line.timeMs?.let(onSeekLine) },
                )
            }
        }
    }
}

/**
 * 把第 [index] 行滚到视口正中。
 *
 * 目标行通常已经在可见区（相邻几行），直接量出它现在的 offset 再按差值滚，
 * 得到的是"滑一段"而不是"跳一格"；不在可见区时先跳过去再补一次居中。
 */
private suspend fun LazyListState.centerOn(
    index: Int,
    viewport: Int,
    spec: androidx.compose.animation.core.AnimationSpec<Float>,
) {
    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (info != null) {
        val target = (viewport - info.size) / 2
        animateScrollBy((info.offset - target).toFloat(), spec)
        return
    }
    scrollToItem(index)
    val after = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val target = (viewport - after.size) / 2
    animateScrollBy((after.offset - target).toFloat(), spec)
}

@Composable
private fun LyricRow(
    line: LyricLine,
    active: Boolean,
    /** 离当前行的距离：灵动档按距离逐级放慢弹簧刚度，形成一圈一圈传出去的"波动"。 */
    wave: Int,
    animate: Boolean,
    tier: MotionTier,
    dim: Color,
    prominent: Boolean,
    now: State<Long>,
    end: Long,
    onClick: () -> Unit,
) {
    val ms = LocalM3Motion.current
    val full = tier == MotionTier.FULL
    val big = when {
        prominent -> 26f
        full -> 24f
        else -> 21f
    }
    val small = when {
        prominent -> 17f
        full -> 15f
        else -> 16f
    }
    val idleScale = when (tier) {
        MotionTier.FULL -> if (prominent) 0.94f else 0.88f
        MotionTier.STANDARD -> 0.96f
        MotionTier.IMMERSIVE -> 1f
    }
    val idleAlpha = when (tier) {
        MotionTier.FULL -> if (prominent) 0.64f else 0.36f
        MotionTier.STANDARD -> if (prominent) 0.68f else 0.52f
        MotionTier.IMMERSIVE -> if (prominent) 0.74f else 0.62f
    }
    // 字号是"空间"：当前行是大字，换行时用同一支弹簧长过去。
    // 字重是离散量（十档），插值出来的中间值没有意义，所以只切不插。
    // 取自 Accompanist Lyrics UI（Apache-2.0）的 springPlacement 思路：
    // 每一行用弹簧落位，刚度随"离当前行的距离"逐级降低 —— 换行时像一圈波纹荡开。
    // 灵动档用带过冲的自定义弹簧；标准/沉浸档保持统一 token 的克制曲线。
    // 旧版回退渲染也只用官方 token：歌词行尺寸变化属于几何变化 → default spatial
    val waveSpec = ms.lyricSpec<Float>()
    val size by animateFloatAsState(
        targetValue = if (active) big else small,
        animationSpec = waveSpec,
        label = "lyric-size",
    )
    val scale by animateFloatAsState(
        targetValue = if (active || !animate) 1f else idleScale,
        animationSpec = waveSpec,
        label = "lyric-scale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else idleAlpha,
        animationSpec = ms.defaultEffectsSpec(),
        label = "lyric-alpha",
    )
    val progress: (() -> Float)? = if (active) {
        remember(line, end) { { lineProgress(line, now.value, end) } }
    } else {
        null
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.x4, vertical = 7.dp)
            .graphicsLayer {
                // scale 只走绘制阶段：父层尺寸由字号自己撑，缩放不参与布局
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (progress != null) {
            CharsLine(
                line = line,
                sizeSp = size,
                progress = progress,
                onClick = onClick,
                prominent = prominent,
            )
        } else {
            Text(
                text = line.text,
                fontSize = size.sp,
                lineHeight = (size * 1.34f).sp,
                fontWeight = FontWeight.Normal,
                color = dim,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(line.text, line.timeMs) { detectTapGestures { onClick() } },
            )
        }
        line.translation?.takeIf { it.isNotBlank() }?.let { tr ->
            Text(
                text = tr,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = dim.copy(
                    alpha = if (prominent) {
                        if (active) 0.86f else 0.58f
                    } else {
                        if (active) 0.72f else 0.42f
                    }
                ),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 长间奏呼吸点由新的逐字歌词引擎负责；旧版回退渲染不再自造 tween 循环动画。
    }
}

/** 只有纯文本歌词时的降级：正常滚动列表，不装同步。 */
@Composable
private fun PlainLyric(lines: List<LyricLine>, modifier: Modifier, prominent: Boolean) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = Space.x4, end = Space.x4, top = 8.dp, bottom = 8.dp),
    ) {
        items(lines.size) { i ->
            Column {
                Text(
                    lines[i].text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (prominent) cs.onSurface else cs.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 5.dp),
                )
                lines[i].translation?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant.copy(alpha = if (prominent) 0.8f else 0.6f),
                    )
                }
            }
        }
    }
}

/**
 * 当前行 → 0..1 的演唱进度（按**字数**折算，不是按像素）。
 *
 * 有逐字时间轴就按"第几个字"折算（词内按时间线性插值，所以字与字之间也不跳）；
 * 没有就按行时间到下一行时间线性折算。像素位置由 [CharsLine] 用字形坐标换算，
 * 这样中英混排、标点、空格都不会让擦除线跑到别的字上。
 */
private fun lineProgress(line: LyricLine, positionMs: Long, end: Long): Float {
    val start = line.timeMs ?: return 0f
    val words = line.words
    if (words.size > 1) {
        val total = words.sumOf { it.text.length }.coerceAtLeast(1)
        var acc = 0f
        words.forEachIndexed { i, w ->
            val nextAt = words.getOrNull(i + 1)?.timeMs ?: end
            if (positionMs >= nextAt) {
                acc += w.text.length
                return@forEachIndexed
            }
            val span = (nextAt - w.timeMs).coerceAtLeast(1L)
            val within = ((positionMs - w.timeMs).toFloat() / span).coerceIn(0f, 1f)
            return ((acc + within * w.text.length) / total).coerceIn(0f, 1f)
        }
        return 1f
    }
    if (positionMs <= start) return 0f
    val span = (end - start).coerceAtLeast(1L)
    return ((positionMs - start).toFloat() / span).coerceIn(0f, 1f)
}

/**
 * 当前那一行：一次横向擦除。
 *
 * 两个完全一样的 Text 叠着：底下一层压暗，上面一层是主色→第三色的横向渐变，
 * 用绘制阶段读进度做横向裁剪。**没有"光带"**——上一版在擦除线前面垫了一段
 * 30% 宽的半透明主色矩形，它不跟着字走、还画在字上面，看起来就是"一块一块
 * 往前推、把整个字盖住"。删掉之后只剩擦除线本身。
 *
 * 擦除边界取自**字形坐标**：用底层的 TextLayoutResult 把"第几个字"换算成
 * x 位置（getBoundingBox），所以中英混排、标点、空行都不会错位。多行时按
 * 每一行自己那一段裁剪。这些都是绘制阶段的事，一帧重组都不产生。
 */
@Composable
private fun CharsLine(
    line: LyricLine,
    sizeSp: Float,
    progress: () -> Float,
    onClick: () -> Unit,
    prominent: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.headlineSmallEmphasized.copy(
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * 1.34f).sp,
        fontWeight = if (prominent) FontWeight.Bold else FontWeight.SemiBold,
    )
    // 已唱那层是静态渐变，每帧只换裁剪位置，"流光"不花一帧布局
    val sung = remember(cs.primary, cs.tertiary) {
        Brush.horizontalGradient(
            0f to cs.primary,
            0.55f to lerp(cs.primary, cs.tertiary, 0.65f),
            1f to cs.tertiary,
        )
    }
    val layout = remember(line.text, sizeSp) { mutableStateOf<TextLayoutResult?>(null) }

    Column(
        Modifier
            .fillMaxWidth()
            .pointerInput(line.text) { detectTapGestures { onClick() } },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = line.text,
                style = style,
                // 未唱到的部分不再只留 26% 的残影；灵动档提高到 60%，
                // 这样没唱到整行也能看清，唱到的部分再用渐变覆盖上去。
                color = cs.onSurface.copy(alpha = if (prominent) 0.60f else 0.26f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = line.text,
                style = style.copy(brush = sung),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout.value = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        val lr = layout.value
                        val f = progress().coerceIn(0f, 1f)
                        if (f <= 0f) return@drawWithContent
                        if (f >= 1f || lr == null || lr.lineCount == 0) {
                            drawContent()
                            return@drawWithContent
                        }
                        val len = line.text.length
                        if (len == 0) {
                            drawContent()
                            return@drawWithContent
                        }
                        val lastChar = (lr.getLineEnd(lr.lineCount - 1) - 1).coerceAtLeast(0)
                        val charF = f * len
                        val idx = charF.toInt().coerceIn(0, lastChar.coerceAtMost(len - 1))
                        val within = (charF - idx).coerceIn(0f, 1f)
                        val box = runCatching { lr.getBoundingBox(idx) }.getOrNull()
                        if (box == null) {
                            drawContent()
                            return@drawWithContent
                        }
                        val nextLeft = runCatching { lr.getBoundingBox(idx + 1).left }
                            .getOrDefault(box.right)
                        val edge = box.left + (nextLeft - box.left) * within
                        val lineIdx = lr.getLineForOffset(idx)
                        for (i in 0 until lr.lineCount) {
                            val right = when {
                                i < lineIdx -> lr.size.width.toFloat()
                                i > lineIdx -> continue
                                else -> edge
                            }
                            if (right <= 0f) continue
                            clipRect(
                                left = 0f,
                                top = lr.getLineTop(i).toFloat(),
                                right = right,
                                bottom = lr.getLineBottom(i).toFloat(),
                            ) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    },
            )
        }
        line.translation?.takeIf { it.isNotBlank() }?.let { tr ->
            Text(
                text = tr,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = cs.onSurfaceVariant.copy(alpha = 0.62f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp),
            )
        }
    }
}
