package top.yg.monetplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsLazyListState
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLyricsView
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsAnchor
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsFade
import top.yg.monetplayer.model.Lyric

/**
 * 逐字歌词，基于 Accompanist Lyrics UI 2.0.2（Apache-2.0，6xingyv）。
 *
 * 之前自己写的逐行渲染每行每帧都在组合阶段改 fontSize，整条列表跟着重新排版，
 * 换行滚动又是一次 animateScrollBy —— 在低端机上就是一顿一顿的。
 * 这个库的做法是：字形在进入前就排好，播放时只在绘制层按帧推进裁剪/缩放/发光，
 * 列表滚动跟随始终跟着"当前行"的锚点，手动拖动后自动恢复。
 *
 * 我们做的事：
 * 1) 把应用自己的 Lyric 转成库的 SyncedLyrics（有逐字时间轴用 KaraokeLine，否则 SyncedLine）；
 * 2) 在 220ms 的播放心跳之间用帧时钟插值，让字形填充是 60fps 而不是一跳一跳；
 * 3) 字号/动效幅度跟本应用的三档（灵动/标准/沉浸）与 M3 色彩角色走。
 */
@Composable
fun KaraokeLyrics(
    lyric: Lyric,
    positionMs: Long,
    playing: Boolean,
    tier: MotionTier,
    onSeekLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val model = remember(lyric) { runCatching { lyric.toSyncedModel() }.getOrNull() }
    if (model == null || model.lines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize())
        return
    }
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val full = tier == MotionTier.FULL
    val listState = remember(model) { LyricsLazyListState() }

    // 播放位置 220ms 才来一次；这里按帧向前插值，最多领先 900ms，
    // 下一次心跳到来时重新对齐。读取只在绘制阶段发生，不触发重组。
    val smooth = remember(model) { mutableLongStateOf(positionMs) }
    LaunchedEffect(model, positionMs, playing) {
        smooth.longValue = positionMs
        if (!playing) return@LaunchedEffect
        val base = positionMs
        val startedAt = withFrameMillis { it }
        while (true) {
            val elapsed = withFrameMillis { it } - startedAt
            smooth.longValue = base + elapsed.coerceAtMost(900L)
            if (elapsed >= 900L) break
        }
    }

    val baseSize = when (tier) {
        MotionTier.FULL -> 26f
        MotionTier.STANDARD -> 22f
        MotionTier.IMMERSIVE -> 20f
    }
    val normalStyle = MaterialTheme.typography.headlineSmallEmphasized.copy(
        fontSize = baseSize.sp,
        lineHeight = (baseSize * 1.32f).sp,
        fontWeight = FontWeight.SemiBold,
    )
    val translationStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = (baseSize * 0.62f).sp,
        lineHeight = (baseSize * 0.95f).sp,
        fontWeight = FontWeight.Normal,
    )

    // 库内部把非当前行固定压到 40% 透明度、当前行未唱到的部分只有 20%，
    // 这些常量没有暴露成参数。在整层上乘一个 alpha 矩阵，把两类歌词一起提亮：
    // 颜色仍是同一个 onSurface，只是不再被压得那么暗。只在绘制合成时生效，不触发重组。
    val brighten = remember {
        ColorMatrix().apply { setToScale(1f, 1f, 1f, 1.5f) }
    }
    val boostFilter = remember(brighten) { ColorFilter.colorMatrix(brighten) }
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { colorFilter = boostFilter }
    ) {
    KaraokeLyricsView(
        listState = listState,
        lyrics = model,
        currentPosition = { smooth.longValue.toInt() },
        onLineClicked = { line: ISyncedLine -> onSeekLine(line.start.toLong()) },
        onLinePressed = {},
        modifier = Modifier.fillMaxSize(),
        normalLineTextStyle = normalStyle,
        translationTextStyle = translationStyle,
        textColor = cs.onSurface,
        breathingDotsDefaults = KaraokeBreathingDotsDefaults(
            number = 3,
            size = 8.dp,
            margin = 6.dp,
            breathingDotsColor = cs.onSurfaceVariant,
        ),
        useBlurEffect = full,
        showTranslation = true,
        showPhonetic = false,
        anchor = LyricsAnchor.Fraction(0.42f),
        topFade = LyricsFade.ToAnchor(12.dp),
        bottomFade = LyricsFade.Fraction(0.42f),
        keepAliveZone = 120.dp,
        // 当前行更大、邻行离焦更远：模糊和行距一起把视线收在正在唱的那一句。
        blurDelta = 3f,
        itemSpacing = 16.dp,
        // 换行滚动也用本应用统一的 M3 spatial spring
        scrollAnimationSpec = ms.defaultSpatialSpec(),
        autoScrollResumeDelayMillis = 3000,
    )
    }
}

/**
 * Lyric → SyncedLyrics。
 *
 * 行结束时间 = 下一行开始时间（最后一行给 4.2 秒余量）；
 * 逐字时间轴的每个词结束于下一个词开始，并夹在本行的起止范围内，
 * 保证库里的 require(end >= start) 永远满足。
 */
private fun Lyric.toSyncedModel(): SyncedLyrics? {
    val timed = lines.filter { it.timeMs != null }.sortedBy { it.timeMs }
    if (timed.isEmpty()) return null
    val out = ArrayList<ISyncedLine>(timed.size)
    for (i in timed.indices) {
        val line = timed[i]
        val rawStart = line.timeMs ?: continue
        val start = rawStart.coerceIn(0L, 2_000_000_000L).toInt()
        val next = timed.getOrNull(i + 1)?.timeMs
        val end = (next ?: (start.toLong() + 4200L))
            .coerceAtLeast(start.toLong() + 1L)
            .coerceAtMost(2_000_000_000L)
            .toInt()
        val translation = line.translation?.takeIf { it.isNotBlank() }
        val words = line.words
        if (words.size > 1) {
            val syllables = ArrayList<KaraokeSyllable>(words.size)
            words.forEachIndexed { j, w ->
                val ws = w.timeMs.coerceIn(start.toLong(), end.toLong()).toInt()
                val nextWord = words.getOrNull(j + 1)?.timeMs ?: end.toLong()
                val we = nextWord.coerceIn(ws.toLong(), end.toLong()).toInt()
                if (w.text.isNotEmpty()) syllables.add(KaraokeSyllable(w.text, ws, we))
            }
            if (syllables.isNotEmpty()) {
                out.add(
                    KaraokeLine.MainKaraokeLine(
                        syllables = syllables,
                        translation = translation,
                        alignment = KaraokeAlignment.Start,
                        start = start,
                        end = end,
                    )
                )
                continue
            }
        }
        out.add(SyncedLine(content = line.text, translation = translation, start = start, end = end))
    }
    if (out.isEmpty()) return null
    return SyncedLyrics(lines = out)
}
