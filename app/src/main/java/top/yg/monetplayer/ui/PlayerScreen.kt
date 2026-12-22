package top.yg.monetplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import android.content.res.Configuration
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.MonetTrace
import top.yg.monetplayer.playback.PlaybackUi
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * 播放页。
 *
 * 两个状态，用 [AnimatedContent] 互切：
 * - **播放态**：顶上是"歌名 + 艺人"，中间是一张大封面，下面进度、传输键、模式条。
 *   点封面进入歌词态。
 * - **歌词态**：全屏沉浸歌词。顶部缩成一行（小封面 + 歌名），中间是歌词，
 *   下面保留进度和传输键——听的时候还要能暂停、能拖。
 *
 * 切歌的动效走 M3E 的 spatial spring（不是椒盐那种匀速平滑）：翻页是弹簧，
 * 曲名是一颗 spring 滚上去，封面落位时再回弹一下。三处用的是同一支弹簧。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerScreen(
    ui: PlaybackUi,
    lyricUi: LyricUi,
    queue: List<Track>,
    useCoverSeed: Boolean,
    spec2025: Boolean,
    tier: MotionTier,
    lyricKaraoke: Boolean = true,
    playerAnimation: PlayerAnimationStyle = PlayerAnimationStyle.CLASSIC,
    seekBarStyle: SeekBarStyle = SeekBarStyle.STANDARD,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onSetPlayMode: (Int) -> Unit,
    onSelectIndex: (Int) -> Unit,
    onBack: () -> Unit,
    onBackFromCover: () -> Unit = onBack,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onRemoveQueue: (Int) -> Unit = {},
    onMoveQueue: (Int, Int) -> Unit = { _, _ -> },
    landscapeMode: Boolean = false,
    onToggleLandscape: () -> Unit = {},
    origin: Rect? = null,
    visible: Boolean = true,
    sharedScope: SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val t: Track? = ui.current
    val lively = playerAnimation == PlayerAnimationStyle.LIVELY
    val config = LocalConfiguration.current
    // 600dp 是 M3 的 medium 断点：平板用左右分栏。
    // 律动模式下手机横屏走紧凑左右栏；经典模式仍保持 v0.9.4 的宽度判断。
    val wide = config.screenWidthDp >= 600
    val shortLandscape = lively &&
        config.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        config.screenHeightDp < 480
    val tablet = if (lively) wide && config.screenHeightDp >= 480 else wide
    val full = tier == MotionTier.FULL
    // 沉浸模式：页面只留 封面 / 进度条 / 上一首-播放-下一首
    val immersive = tier == MotionTier.IMMERSIVE
    val total = queue.size.coerceAtLeast(1)
    val loop = total > 1
    val pageCount = if (loop) Int.MAX_VALUE else 1
    val startPage = queue.indexOfFirst { it.id == (t?.id ?: -1L) }.let { if (it < 0) 0 else it }
    val idxOf: (Int) -> Int = { page -> Math.floorMod(page, total) }
    val ms = LocalM3Motion.current
    // 播放页底栏的高斯模糊：Haze 采样下面的全屏背景。
    val hazeState = rememberHazeState()
    // 经典设计保留仓库原有的空间弹簧（带一点回弹）；律动设计的整页翻页
    // 用临界阻尼，手指松开后稳稳落在目标页。
    val pagerSpec = if (lively) ms.pagerSpec() else ms.defaultSpatialSpec()

    // 沉浸模式默认随机播放；进入播放页时再确保一次（冷启动时控制器可能还没连上）
    LaunchedEffect(immersive) {
        if (immersive) onSetPlayMode(1)
    }

    var lyricsMode by remember { mutableStateOf(false) }
    // 歌词态里单击歌词：只留下歌词，进度/传输键/顶栏淡出。
    var lyricsMinimal by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    // 放不出来的提示只在界面上停 3.5 秒：控制器那边一切歌就会清掉，不留着吓人
    var errorMsg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ui.error) {
        val e = ui.error ?: return@LaunchedEffect
        errorMsg = e
        delay(3500)
        errorMsg = null
    }
    val anchor = Int.MAX_VALUE / 2
    val pager = rememberPagerState(
        initialPage = if (loop) anchor - anchor % total + startPage % total else 0,
    ) { pageCount }
    // 切歌键和手动滑封面共用同一支 M3 spatial 弹簧：按钮走 animateScrollToPage，
    // 手动松手后 Pager 的 snap 也用同一参数，两个入口不会一个快一个慢。
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pager,
        snapAnimationSpec = pagerSpec,
    )
    val latestStart by rememberUpdatedState(startPage)
    val latestSelect by rememberUpdatedState(onSelectIndex)

    val step: (Int) -> Unit = { dir ->
        MonetTrace.log("player:step dir=$dir total=$total")
        if (total <= 1) Unit
        else if (ui.shuffle) { if (dir > 0) onNext() else onPrev() }
        else latestSelect(Math.floorMod(latestStart + dir, total))
    }

    // 播放器换歌（自动下一首 / 通知栏 / 蓝牙键）→ 页跟着翻，走 M3E 弹簧
    LaunchedEffect(startPage, total) {
        if (!loop) return@LaunchedEffect
        val cur = Math.floorMod(pager.currentPage, total)
        if (cur == startPage) return@LaunchedEffect
        var delta = Math.floorMod(startPage - cur, total)
        if (delta > total / 2) delta -= total
        if (!pager.isScrollInProgress) {
            pager.animateScrollToPage(pager.currentPage + delta, animationSpec = pagerSpec)
        }
    }

    // 用户翻页 → 播放器跟过去。两边互相推，必须去重
    var reported by remember { mutableIntStateOf(-1) }
    LaunchedEffect(pager, total) {
        snapshotFlow { Math.floorMod(pager.settledPage, total) }
            .distinctUntilChanged()
            .collect { i ->
                if (i != reported) {
                    reported = i
                    MonetTrace.log("player:pagerSettle idx=$i start=$latestStart")
                    if (i != latestStart) latestSelect(i)
                }
            }
    }

    val rawProgress = if (ui.durationMs > 0L) {
        (ui.positionMs.toFloat() / ui.durationMs).coerceIn(0f, 1f)
    } else 0f
    val animProgress by animateFloatAsState(
        targetValue = rawProgress,
        // 进度是事实，不是装饰：临界阻尼，快，不过冲
        animationSpec = LocalM3Motion.current.progressSpec(),
        label = "progress",
    )
    val progress: () -> Float = remember { { animProgress } }

    // 颜色 / 标题 / 背景的权威 = 播放器当前曲目（t），不是 pager 的动画中间页：
    // 以前取 pager.currentPage，翻页动画没到位之前还在用上一首，于是"点了新歌还是上一首的颜色"。
    // 封面翻页动画仍由 pager 负责。
    val shown = t ?: queue.getOrNull(idxOf(pager.currentPage))
    val scheme = rememberSongScheme(shown, useCoverSeed, spec2025)
    val cs = scheme
    val outerDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val glassStyle = remember(cs.surfaceContainerLowest, outerDark) {
        HazeBlurStyle {
            // 律动底栏要的是"磨砂玻璃"：先把下面的封面/背景糊掉，再盖一层足够不透明的
            // 表面色。之前的 56% 透明度会让人一眼看见底图，按钮和文字反而看不清。
            blurRadius(24.dp)
            backgroundColor(
                cs.surfaceContainerLowest.copy(alpha = if (outerDark) 0.82f else 0.80f)
            )
        }
    }

    // 律动设计：黑胶进入页面时从封面后滑出，播放时匀速旋转。
    // 角度只写进 graphicsLayer，不触发重组；经典设计完全不创建这些动画。
    val vinylOut = remember { Animatable(0f) }
    val vinylAngle = remember { mutableFloatStateOf(0f) }
    // 封面呼吸（播放时轻微放大）与切歌落位回弹。读在 graphicsLayer 里，不触发整页重组。
    val coverBreath = remember { Animatable(1f) }
    val coverBounce = remember { Animatable(1f) }
    LaunchedEffect(ui.isPlaying) {
        coverBreath.animateTo(
            targetValue = if (ui.isPlaying) 1.018f else 1f,
            animationSpec = ms.defaultSpatialSpec(),
        )
    }
    var bounceSettled by remember { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        val page = pager.settledPage
        if (page == bounceSettled) return@LaunchedEffect
        bounceSettled = page
        // 无论是切歌键翻页还是手指滑动落位，都在 settledPage 变化时走同一支弹簧。
        coverBounce.snapTo(if (full) 0.94f else 0.97f)
        coverBounce.animateTo(1f, animationSpec = ms.defaultSpatialSpec())
    }
    LaunchedEffect(visible, shown?.id, lively) {
        if (visible && lively) {
            vinylOut.animateTo(1f, animationSpec = ms.slowSpatialSpec())
        } else {
            vinylOut.snapTo(0f)
        }
    }
    LaunchedEffect(ui.isPlaying, shown?.id, lively) {
        if (!ui.isPlaying || !lively) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            vinylAngle.floatValue = (vinylAngle.floatValue + (now - last) * 0.030f) % 360f
            last = now
        }
    }

    // 背景：唯一权威是"正在显示的这首歌"。换歌即取消旧任务；
    // 结果不属于当前曲目就当没有（绝不沿用上一张）。
    val ctx = LocalContext.current
    // 重新展开播放页时，先从内存缓存摆上当前曲目的背景，避免新组合第一帧
    // 只有 surfaceContainerLowest 的深底——用户看到的就是“闪黑一下再恢复”。
    var backdrop by remember {
        val id = shown?.id
        mutableStateOf(
            if (id != null) Backdrop(id, Backdrops.peek(id)) else Backdrop.NONE
        )
    }
    LaunchedEffect(shown?.id) {
        val track = shown ?: return@LaunchedEffect
        // 缓存命中先同步摆上，覆盖展开首帧；取图完成后再确认一次。
        Backdrops.peek(track.id)?.let { backdrop = Backdrop(track.id, it) }
        val img = Backdrops.get(ctx, track)
        // LaunchedEffect 以 shown?.id 为 key：换歌时旧协程被取消，
        // 这里直接写入当前曲目的结果（不再读 pager 的中间页做校验）。
        backdrop = Backdrop(track.id, img)
    }
    // 注意：**不要**在换歌瞬间把 backdrop 置空。
    // 旧写法 `backdrop.takeIf { it.trackId == shown?.id } ?: NONE` 会让背景在解码期间变成
    // 空位图，Canvas 只剩浅色底 —— 切歌那一下就是一道白光。旧图留着，让 SongBackdrop 交叉溶解。
    val shownBg = backdrop

    LaunchedEffect(pager.settledPage, total) {
        val i = idxOf(pager.settledPage)
        listOf(1, -1, 2).forEach { d ->
            queue.getOrNull(Math.floorMod(i + d, total))?.let { n ->
                Backdrops.prefetch(ctx, n)
                SchemeCache.warm(ctx, n, outerDark, spec2025)
            }
        }
    }

    // 打开播放页只保留封面容器变换和整页淡入，内部控件不再错峰飞入，避免和转场打架。
    val enterP: () -> Float = remember { { 1f } }

    // 换歌的统一运动只剩一处：pager 的翻页（官方 spatial spring）。
    // 这里以前有"整页缩放 pulse"和"封面随歌词行鼓一下"两层额外动画，
    // 触发时机各不相同（播放器切换 / 歌词行变化），所以有的歌中途弹、有的顺着弹。
    // 按官方 M3 的方案：一次状态变化只有一条主导运动，不叠加装饰性反弹。

    var showBuffering by remember { mutableStateOf(false) }
    LaunchedEffect(ui.buffering) {
        if (!ui.buffering) {
            showBuffering = false
            return@LaunchedEffect
        }
        delay(700)
        showBuffering = true
    }

    val haptics = LocalHapticFeedback.current
    val prevTrack: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (ui.positionMs > 2000L) onPrev() else step(-1)
    }
    val nextTrack: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        step(1)
    }
    val playPause: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onPlayPause()
    }

    // 收起不再拖整页。手指拿的是大封面：封面跟着手指向下走，松手过阈值后
    // 专辑页飞回迷你条，并在飞行中转一圈。松手未到阈值用 M3 spatial 弹簧回位。
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissThreshold = with(density) { 72.dp.toPx() }
    var coverDrag by remember { mutableFloatStateOf(0f) }
    var coverSettleJob by remember { mutableStateOf<Job?>(null) }
    var coverBoxBounds by remember { mutableStateOf(Rect.Zero) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var flying by remember { mutableStateOf<CoverFlight?>(null) }
    val flightAnim = remember { Animatable(0f) }
    var flightStartDrag by remember { mutableFloatStateOf(0f) }
    val currentDismiss by rememberUpdatedState(onBackFromCover)
    // 只要播放页可见，返回就由这一支统一接管：
    // 歌词态先退回封面页，封面页再关播放页，绝不把返回漏给 Activity 直接退出应用。
    // 单独放在封面手势状态之后，是因为收起飞行中要忽略返回，避免和收起动画打架。
    BackHandler(enabled = visible) {
        MonetTrace.log("player:back lyrics=$lyricsMode flying=${flying != null}")
        when {
            lyricsMode && !tablet -> {
                lyricsMinimal = false
                lyricsMode = false
            }
            landscapeMode -> onToggleLandscape()
            flying == null -> onBack()
        }
    }
    val springCoverBack: () -> Unit = {
        coverSettleJob?.cancel()
        coverSettleJob = scope.launch {
            val spec: FiniteAnimationSpec<Float> = when (tier) {
                MotionTier.FULL -> ms.slowSpatialSpec()
                MotionTier.STANDARD -> ms.defaultSpatialSpec()
                MotionTier.IMMERSIVE -> ms.fastSpatialSpec()
            }
            animate(
                initialValue = coverDrag,
                targetValue = 0f,
                animationSpec = spec,
            ) { value, _ -> coverDrag = value }
            coverDrag = 0f
        }
    }
    // 每次重新打开都回到"干净"状态。之前灵动档出现过：专辑飞回后再打开，
    // 播放页仍带着上次的向下偏移——原因就是拖动状态跨显示周期活了。
    LaunchedEffect(visible) {
        if (visible) {
            lyricsMode = false
            lyricsMinimal = false
            coverDrag = 0f
            flying = null
            flightAnim.snapTo(0f)
            errorMsg = null
        }
    }
    LaunchedEffect(tablet) {
        if (tablet) {
            lyricsMode = false
            lyricsMinimal = false
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOrigin = it.positionInRoot() }
    ) {
        // 沉浸模式：底部不再放播放列表/模式键，横向留白收窄，把画面让给封面
        val hPad = if (immersive) Space.x3 else Page.horizontal
        val inner = maxWidth - hPad * 2
        // ColorOS 17 的系统返回手势会抢走靠近屏幕左右边缘的横滑；把灵动档的
        // 封面 Pager 收进封面本体，并在两侧留 20dp 安全沟，横滑切歌就不再从
        // 系统返回边缘起手。标准/沉浸档不在这里横滑，保持原尺寸。
        val coverGutter = if (full) Space.x5 else 0.dp
        val tabletPaneWidth = if (tablet) (inner - Space.x6) * 0.46f else inner
        val landscapeLeftWidth = (inner - Space.x6) * 0.40f
        val coverMax = maxHeight * when {
            shortLandscape -> 0.66f
            tablet -> 0.46f
            immersive -> 0.50f
            else -> 0.42f
        }
        // 律动设计的黑胶要从封面右侧滑出，组合宽度约为封面的 1.28 倍。
        val coverSide = if (lively) {
            val paneWidth = if (shortLandscape) landscapeLeftWidth else tabletPaneWidth
            minOf((paneWidth - coverGutter * 2) / 1.28f, coverMax).coerceAtLeast(96.dp)
        } else {
            minOf(tabletPaneWidth - coverGutter * 2, coverMax)
        }
        val coverShiftPx = with(density) { coverSide.toPx() } * 0.14f
        val vinylSlidePx = with(density) { coverSide.toPx() } * 0.22f
        val vinylDiameter = coverSide * 0.84f
        val coverRadius = currentCoverRadius(coverSide)
        val thumbSide = 40.dp

        // 迷你条的封面落点（本页 root 的局部坐标）。Home 里迷你条的几何与这里共用
        // MiniPlayerMetrics；页面在 root 全屏铺满，所以可以直接从屏幕底边算。
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val miniCardTop = maxHeight - MiniPlayerMetrics.navBarHeight - navBottom -
            MiniPlayerMetrics.bottomGap - MiniPlayerMetrics.height
        val targetSide = with(density) { MiniPlayerMetrics.cover.toPx() }
        val targetLeft = with(density) {
            (Page.horizontal + MiniPlayerMetrics.padding).toPx()
        }
        val targetTop = with(density) {
            (miniCardTop + MiniPlayerMetrics.padding).toPx()
        }
        val targetCoverRect = Rect(
            targetLeft,
            targetTop,
            targetLeft + targetSide,
            targetTop + targetSide,
        )
        // 收起时不仅封面飞回去，整张专辑色页也一起收缩成迷你条那张卡片。
        val cardLeftPx = with(density) { Page.horizontal.toPx() }
        val cardTopPx = with(density) { miniCardTop.toPx() }
        val cardWidthPx = with(density) { maxWidth.toPx() } - cardLeftPx * 2
        val cardHeightPx = with(density) { MiniPlayerMetrics.height.toPx() }
        val maxDragPx = with(density) { maxHeight.toPx() }

        val startCoverFlight: () -> Unit = {
            val track = shown
            if (track != null && flying == null) {
                val local = coverBoxBounds.translate(-rootOrigin.x, -rootOrigin.y)
                val sidePx = with(density) { coverSide.toPx() }
                val fromLeft = local.left + (local.width - sidePx) / 2f
                val fromTop = local.top + (local.height - sidePx) / 2f + coverDrag
                flying = CoverFlight(
                    track = track,
                    from = Rect(fromLeft, fromTop, fromLeft + sidePx, fromTop + sidePx),
                    to = targetCoverRect,
                )
                flightStartDrag = coverDrag
                coverDrag = 0f
            }
        }
        val coverGesture = if (flying == null) {
            Modifier.pointerInput(shown?.id, targetCoverRect, coverSide) {
                detectVerticalDragGestures(
                    onDragStart = { coverSettleJob?.cancel() },
                    onVerticalDrag = { change, amount ->
                        if (amount > 0f || coverDrag > 0f) {
                            change.consume()
                            coverDrag = (coverDrag + amount).coerceIn(0f, maxDragPx)
                        }
                    },
                    onDragEnd = {
                        if (coverDrag >= dismissThreshold) startCoverFlight()
                        else springCoverBack()
                    },
                    onDragCancel = { springCoverBack() },
                )
            }
        } else Modifier

        LaunchedEffect(flying) {
            if (flying == null) return@LaunchedEffect
            flightAnim.snapTo(0f)
            // 整页级别的收回：临界阻尼慢弹簧，收向迷你条时不起波浪、不硬切。
            flightAnim.animateTo(1f, ms.softRevealSpec())
            currentDismiss()
        }

        MaterialTheme(colorScheme = scheme, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(scheme.surfaceContainerLowest)
            )
            // 收起是官方 Container Transform 的整容器版本：
            // 背景不是原地消失，而是从整屏圆角 0 的专辑色面，连续收缩、圆角收到 28dp，
            // 落到迷你条的位置；同时末尾混入迷你条的 secondaryContainer，
            // 这样切回首页时颜色与迷你条无缝对接。几何用 spatial，颜色用 effects。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 外层的裁剪窗口在屏幕坐标里变化，圆角不会被非等比缩放压扁；
                        // 内层再缩放背景色面，让内容跟着窗口一起收拢。
                        val raw = flightAnim.value
                        clip = raw > 0f
                        shape = CollapseWindowShape(
                            progress = raw,
                            targetLeft = cardLeftPx,
                            targetTop = cardTopPx,
                            targetRight = cardLeftPx + cardWidthPx,
                            targetBottom = cardTopPx + cardHeightPx,
                            radius = MiniPlayerMetrics.shape.toPx(),
                        )
                    }
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val raw = flightAnim.value
                            scaleX = 1f + (cardWidthPx / size.width - 1f) * raw
                            scaleY = 1f + (cardHeightPx / size.height - 1f) * raw
                            translationX = cardLeftPx * raw
                            translationY = cardTopPx * raw
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .then(if (lively) Modifier.hazeSource(hazeState) else Modifier)
                ) {
                    SongBackdrop(
                        backdrop = shownBg,
                        revealKey = shown?.id,
                        coverCenter = { coverBoxBounds.center - rootOrigin },
                        modifier = Modifier.fillMaxSize(),
                    )
                    PlayerFlowAura(
                        active = ui.isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = smoothStep01(0.52f, 1f, flightAnim.value)
                            }
                            .background(scheme.secondaryContainer)
                    )
                }
            }
        }

            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                    // 内容先退场，容器和封面留下完成变换（M3：交叉淡化放在最快的一段）。
                    alpha = 1f - smoothStep01(0f, 0.36f, flightAnim.value)
                }
        ) {
        AnimatedContent(
            // 平板始终是左右两栏：左封面、右歌词；手机才在专辑页/歌词页之间切换。
            targetState = !tablet && lyricsMode,
            transitionSpec = {
                if (targetState) {
                    // 进歌词：透明度走 effects，位移走 spatial；同屏进出不做缩放
                    (fadeIn(ms.defaultEffectsSpec()) +
                        slideInVertically(ms.defaultSpatialSpec()) { it / 6 })
                        .togetherWith(fadeOut(ms.fastEffectsSpec()))
                } else {
                    fadeIn(ms.defaultEffectsSpec()).togetherWith(
                        fadeOut(ms.fastEffectsSpec()) +
                            slideOutVertically(ms.fastSpatialSpec()) { it / 8 }
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "player-mode",
        ) { wantLyrics ->
            if (!wantLyrics) {
                /* ---------------- 播放态 ---------------- */
                MaterialTheme(
                    colorScheme = animatedSongScheme(cs),
                    shapes = MaterialTheme.shapes,
                    typography = MaterialTheme.typography,
                ) {
                    val albumPane: @Composable (Modifier) -> Unit = { paneModifier ->
                    // 律动模式的全部按钮已经收进底部玻璃导航条，顶栏只保留歌名/艺人；
                    // 经典模式继续保留原来的收藏与歌词按钮。
                    val trackHeader: @Composable () -> Unit = {
                        if (!immersive) {
                            TrackHeader(
                                track = shown,
                                buffering = showBuffering,
                                error = errorMsg,
                                enterP = enterP,
                                trailing = {
                                    if (!lively) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Md3eIconButton(
                                                onClick = onToggleFavorite,
                                                contentDescription = if (favorite) "取消收藏" else "收藏",
                                                size = 40.dp,
                                                contentColor = if (favorite) cs.primary else cs.onSurfaceVariant,
                                                icon = { c ->
                                                    FavoriteIcon(favorite, color = c, size = 24.dp)
                                                },
                                            )
                                            if (!tablet) {
                                                Md3eIconButton(
                                                    onClick = { lyricsMode = true },
                                                    contentDescription = "歌词",
                                                    size = 40.dp,
                                                    icon = { c -> LyricsIcon(color = c, size = 24.dp) },
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                        } else {
                            // 沉浸模式不显示标题栏：返回用系统返回手势，歌词点封面进入
                            Spacer(Modifier.height(Space.x2))
                        }
                    }
                    // 封面层：pager 只覆盖封面本体，不再铺满整屏边缘。
                    // 两侧留白让系统返回手势留在屏幕边缘，不抢封面的横滑。
                    val coverStage: @Composable (Modifier) -> Unit = { stageModifier ->
                        Box(
                            stageModifier
                                .fillMaxWidth()
                                .height(coverSide),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (lively) {
                                // 黑胶在封面后面：先画唱片，封面再盖住它的左半边。
                                // 唱片按 Pager 的“页坐标”平移：当前页随手指走，相邻页从
                                // 另一侧滑进来。只读取 dragFraction / page 的图层属性，
                                // 不把每帧偏移写进组合状态。
                                val pageTrack = queue.getOrNull(idxOf(pager.currentPage)) ?: shown
                                val neighborPage by remember(pager) {
                                    derivedStateOf {
                                        if (pager.currentPageOffsetFraction >= 0f) {
                                            pager.currentPage + 1
                                        } else {
                                            pager.currentPage - 1
                                        }
                                    }
                                }
                                val neighborTrack = queue.getOrNull(idxOf(neighborPage))
                                // 停稳时不组合第二张唱片，省掉一层 Canvas / 图片绘制；
                                // 只有 Pager 真的在动时才补上相邻页的唱片。
                                val showNeighbor by remember(pager) {
                                    derivedStateOf {
                                        pager.isScrollInProgress ||
                                            pager.currentPageOffsetFraction != 0f
                                    }
                                }
                                VinylDisc(
                                    track = pageTrack,
                                    diameter = vinylDiameter,
                                    reveal = { vinylOut.value },
                                    slidePx = vinylSlidePx,
                                    rotation = { vinylAngle.floatValue },
                                    dragFraction = { -pager.currentPageOffsetFraction },
                                    pagePx = with(density) { coverSide.toPx() },
                                    modifier = Modifier.graphicsLayer {
                                        alpha = if (flying == null) 1f else 0f
                                    },
                                )
                                if (neighborTrack != null && showNeighbor) {
                                    VinylDisc(
                                        track = neighborTrack,
                                        diameter = vinylDiameter,
                                        reveal = { vinylOut.value },
                                        slidePx = vinylSlidePx,
                                        rotation = { vinylAngle.floatValue },
                                        dragFraction = {
                                            val offset = pager.currentPageOffsetFraction
                                            (if (offset >= 0f) 1f else -1f) - offset
                                        },
                                        pagePx = with(density) { coverSide.toPx() },
                                        modifier = Modifier.graphicsLayer {
                                            alpha = if (flying == null) {
                                                (kotlin.math.abs(pager.currentPageOffsetFraction) * 2f)
                                                    .coerceIn(0f, 1f)
                                            } else 0f
                                        },
                                    )
                                }
                            }
                            Box(
                                Modifier
                                    .size(coverSide)
                                    .onGloballyPositioned { coverBoxBounds = it.boundsInRoot() }
                                    .then(coverGesture)
                                    .zIndex(1f)
                                    .graphicsLayer {
                                        alpha = if (flying == null) 1f else 0f
                                        // 下滑只拖封面本身：封面跟手向下，背景和控件留在原位；
                                        // 过阈值后再由整页容器变换收起。不要整页一起平移。
                                        translationY = if (flying == null) coverDrag else 0f
                                        translationX = -coverShiftPx * vinylOut.value
                                        // 呼吸和落位回弹放在 Pager 外层：Pager 会裁自己的方形边界，
                                        // 在里面放大或画阴影会被切成一个方框。
                                        val s = coverBreath.value * coverBounce.value
                                        scaleX = s
                                        scaleY = s
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                // 封面本体只由 Pager 的每一页画：不再垫一块固定的背景/阴影底板，
                                // 否则滑动切歌时底板留在原地，看起来像一张白方框、专辑在上面换。
                                HorizontalPager(
                                    state = pager,
                                    modifier = Modifier.fillMaxSize(),
                                    flingBehavior = pagerFlingBehavior,
                                    beyondViewportPageCount = 1,
                                    userScrollEnabled = total > 1,
                                    key = { idxOf(it) },
                                ) { page ->
                                    val track = queue.getOrNull(idxOf(page)) ?: return@HorizontalPager
                                    SongCoverPage(
                                        track = track,
                                        rel = {
                                            if (full) (page - pager.currentPage) - pager.currentPageOffsetFraction
                                            else 0f
                                        },
                                        coverSide = coverSide,
                                        settled = pager.settledPage == page,
                                        tier = tier,
                                        sharedScope = if (flying == null) sharedScope else null,
                                        avScope = if (flying == null) avScope else null,
                                        onClick = {
                                            if (!tablet && !shortLandscape) {
                                                lyricsMinimal = false
                                                lyricsMode = true
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    if (shortLandscape) {
                        // 律动模式手机横屏：左边封面 + 黑胶 + 律动波形，右边标题、歌词、
                        // 进度和玻璃底栏。横屏按钮只是切 Activity 方向，内容按真实宽度重排。
                        Row(paneModifier, verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                Modifier.weight(0.40f).fillMaxHeight(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                coverStage(Modifier)
                                Spacer(Modifier.height(Space.x3))
                                PlayingWaveform(
                                    active = ui.isPlaying,
                                    modifier = Modifier.fillMaxWidth(0.9f).height(20.dp),
                                )
                            }
                            Spacer(Modifier.width(Space.x6))
                            Column(Modifier.weight(0.60f).fillMaxHeight()) {
                                trackHeader()
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .lyricsScrim(lively)
                                ) {
                                    LyricsRail(
                                        ui = lyricUi,
                                        tier = tier,
                                        positionMs = ui.positionMs,
                                        playing = ui.isPlaying,
                                        karaoke = lyricKaraoke,
                                        prominent = lively,
                                        onSeekLine = onSeek,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                SeekBlock(
                                    progress = progress,
                                    ui = ui,
                                    onSeek = onSeek,
                                    enterP = enterP,
                                    delay = 0.34f,
                                    lively = lively,
                                    seekBarStyle = seekBarStyle,
                                )
                                Spacer(Modifier.height(Space.x2))
                                PlayerGlassDock(
                                    ui = ui,
                                    showExtras = !immersive,
                                    landscape = true,
                                    onToggleLandscape = onToggleLandscape,
                                    onPrev = prevTrack,
                                    onNext = nextTrack,
                                    onPlayPause = playPause,
                                    onOpenQueue = { showQueue = true },
                                    onSetMode = onSetPlayMode,
                                    favorite = favorite,
                                    onToggleFavorite = onToggleFavorite,
                                    onLyrics = {
                                        lyricsMinimal = false
                                        lyricsMode = true
                                    },
                                    lyricsActive = false,
                                    enterP = enterP,
                                    delay = 0.50f,
                                    hazeState = hazeState,
                                    glassStyle = glassStyle,
                                )
                                Spacer(Modifier.height(Space.x1))
                            }
                        }
                    } else {
                        Column(paneModifier) {
                            trackHeader()

                            Spacer(Modifier.weight(1f))

                            coverStage(Modifier)

                            if (lively) {
                                // “律动条”整体向下调一点：和封面之间留出呼吸距离。
                                Spacer(Modifier.height(Space.x3))
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    PlayingWaveform(
                                        active = ui.isPlaying,
                                        modifier = Modifier.fillMaxWidth(0.86f).height(24.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            SeekBlock(
                                progress = progress,
                                ui = ui,
                                onSeek = onSeek,
                                enterP = enterP,
                                delay = 0.34f,
                                lively = lively,
                                seekBarStyle = seekBarStyle,
                            )

                            if (lively) {
                                Spacer(Modifier.height(Space.x2))
                                PlayerGlassDock(
                                    ui = ui,
                                    showExtras = !immersive,
                                    landscape = landscapeMode,
                                    onToggleLandscape = onToggleLandscape,
                                    onPrev = prevTrack,
                                    onNext = nextTrack,
                                    onPlayPause = playPause,
                                    onOpenQueue = { showQueue = true },
                                    onSetMode = onSetPlayMode,
                                    favorite = favorite,
                                    onToggleFavorite = onToggleFavorite,
                                    onLyrics = if (tablet) null else {
                                        {
                                            lyricsMinimal = false
                                            lyricsMode = true
                                        }
                                    },
                                    lyricsActive = false,
                                    enterP = enterP,
                                    delay = 0.50f,
                                    hazeState = hazeState,
                                    glassStyle = glassStyle,
                                )
                                // 底栏整体再往下靠一点，留白比经典模式更小。
                                Spacer(Modifier.height(Space.x1))
                            } else {
                                Spacer(Modifier.height(Space.x3))
                                TransportRow(
                                    ui = ui,
                                    full = full,
                                    enterP = enterP,
                                    onPrev = prevTrack,
                                    onNext = nextTrack,
                                    onPlayPause = playPause,
                                    compact = false,
                                    delay = 0.44f,
                                )
                                Spacer(Modifier.height(Space.x4))
                                if (!immersive) {
                                    PlayerBottomBar(
                                        ui = ui,
                                        onOpenQueue = { showQueue = true },
                                        onSetMode = onSetPlayMode,
                                        enterP = enterP,
                                        delay = 0.50f,
                                    )
                                }
                                Spacer(Modifier.height(Space.x4))
                            }
                        }
                    }
                    }
                    if (tablet) {
                        Row(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(horizontal = hPad),
                        ) {
                            albumPane(Modifier.weight(0.46f).fillMaxHeight())
                            Spacer(Modifier.width(Space.x6))
                            Box(
                                Modifier
                                    .weight(0.54f)
                                    .fillMaxHeight()
                                    .lyricsScrim(lively)
                            ) {
                                LyricsRail(
                                    ui = lyricUi,
                                    tier = tier,
                                    positionMs = ui.positionMs,
                                    playing = ui.isPlaying,
                                    karaoke = lyricKaraoke,
                                    prominent = lively,
                                    onSeekLine = onSeek,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    } else {
                        albumPane(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(horizontal = hPad)
                        )
                    }
                }
            } else {
                /* ---------------- 歌词态（全屏沉浸） ---------------- */
                MaterialTheme(
                    colorScheme = animatedSongScheme(cs),
                    shapes = MaterialTheme.shapes,
                    typography = MaterialTheme.typography,
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(horizontal = hPad),
                    ) {
                        // 顶栏：不再有返回键。系统返回 / 歌词区双击回到专辑页。
                        AnimatedVisibility(
                            visible = !lyricsMinimal,
                            enter = fadeIn(ms.defaultEffectsSpec()) +
                                expandVertically(ms.defaultSpatialSpec(), expandFrom = Alignment.Top),
                            exit = fadeOut(ms.fastEffectsSpec()) +
                                shrinkVertically(ms.fastSpatialSpec(), shrinkTowards = Alignment.Top),
                        ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ThumbCover(track = shown, side = thumbSide)
                            Spacer(Modifier.width(Space.x3))
                            Column(Modifier.weight(1f)) {
                                // 歌名切换：和翻页同一个方向——新名字从右边推进来，旧的往左让开。
                                // 之前是上下滚，和"切歌=左右翻"不是同一个语言，所以改掉。
                                AnimatedContent(
                                    targetState = shown?.id ?: -1L,
                                    transitionSpec = {
                                        (slideInHorizontally(ms.defaultSpatialSpec()) { it / 3 } +
                                            fadeIn(ms.fastEffectsSpec()))
                                            .togetherWith(
                                                slideOutHorizontally(ms.defaultSpatialSpec()) { -it / 3 } +
                                                    fadeOut(ms.fastEffectsSpec())
                                            )
                                    },
                                    label = "lyric-title",
                                ) { _ ->
                                    Column {
                                        Text(
                                            shown?.title ?: "",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = cs.onSurface,
                                        )
                                        Text(
                                            shown?.artist ?: "",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                                        )
                                    }
                                }
                            }
                        }
                        }

                        // 歌词区：单击只留歌词，双击回到专辑封面页。
                        // 手势只观察、不消费，点击歌词行跳转和上下滑动都不受影响。
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .lyricsScrim(lively)
                                .onLyricsTap(
                                    scope = scope,
                                    onSingleTap = { lyricsMinimal = !lyricsMinimal },
                                    onDoubleTap = {
                                        lyricsMinimal = false
                                        lyricsMode = false
                                    },
                                )
                        ) {
                            LyricsRail(
                                ui = lyricUi,
                                tier = tier,
                                positionMs = ui.positionMs,
                                playing = ui.isPlaying,
                                karaoke = lyricKaraoke,
                                prominent = lively,
                                onSeekLine = onSeek,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        // 单击歌词后只留歌词：进度条、播放键、顶栏一起淡出并让出高度。
                        AnimatedVisibility(
                            visible = !lyricsMinimal,
                            enter = fadeIn(ms.defaultEffectsSpec()) +
                                expandVertically(ms.defaultSpatialSpec(), expandFrom = Alignment.Bottom),
                            exit = fadeOut(ms.fastEffectsSpec()) +
                                shrinkVertically(ms.fastSpatialSpec(), shrinkTowards = Alignment.Bottom),
                        ) {
                            Column {
                                SeekBlock(
                                    progress = progress,
                                    ui = ui,
                                    onSeek = onSeek,
                                    enterP = { 1f },
                                    delay = 0f,
                                    lively = lively,
                                    seekBarStyle = seekBarStyle,
                                )

                                Spacer(Modifier.height(Space.x2))

                                if (lively) {
                                    PlayerGlassDock(
                                        ui = ui,
                                        showExtras = !immersive,
                                        landscape = landscapeMode,
                                        onToggleLandscape = onToggleLandscape,
                                        onPrev = prevTrack,
                                        onNext = nextTrack,
                                        onPlayPause = playPause,
                                        onOpenQueue = { showQueue = true },
                                        onSetMode = onSetPlayMode,
                                        favorite = favorite,
                                        onToggleFavorite = onToggleFavorite,
                                        onLyrics = {
                                            lyricsMinimal = false
                                            lyricsMode = false
                                        },
                                        lyricsActive = true,
                                        enterP = { 1f },
                                        delay = 0f,
                                        hazeState = hazeState,
                                        glassStyle = glassStyle,
                                    )
                                    Spacer(Modifier.height(Space.x1))
                                } else {
                                    TransportRow(
                                        ui = ui,
                                        full = full,
                                        enterP = { 1f },
                                        onPrev = prevTrack,
                                        onNext = nextTrack,
                                        onPlayPause = playPause,
                                        compact = true,
                                        delay = 0f,
                                    )
                                    Spacer(Modifier.height(Space.x4))
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        flying?.let { flight ->
            FlyingCover(flight = flight, progress = { flightAnim.value })
        }
    }

    if (showQueue) {
        QueueSheet(
            queue = queue,
            currentIndex = ui.index,
            onPick = { i ->
                showQueue = false
                onSelectIndex(i)
            },
            onRemove = onRemoveQueue,
            onMove = onMoveQueue,
            onDismiss = { showQueue = false },
        )
    }
}

/** 专辑页飞回迷你条时，需要把这张封面作为独立图元画在最上层。 */
private data class CoverFlight(
    val track: Track,
    val from: Rect,
    val to: Rect,
)

/** 只给效果类（透明度/颜色）用的 0..1 缓动；几何类直接跟 spatial 弹簧走。 */
private fun smoothStep01(start: Float, stop: Float, value: Float): Float {
    val t = ((value - start) / (stop - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * 收起时把整屏裁成一个移动到迷你条位置的圆角窗口。
 * 半径在屏幕坐标里插值，所以不会出现“横向 28dp、纵向只剩 1dp”的压扁圆角。
 */
private class CollapseWindowShape(
    private val progress: Float,
    private val targetLeft: Float,
    private val targetTop: Float,
    private val targetRight: Float,
    private val targetBottom: Float,
    private val radius: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val raw = progress
        val p = raw.coerceIn(0f, 1f)
        val left = targetLeft * raw
        val top = targetTop * raw
        val right = size.width + (targetRight - size.width) * raw
        val bottom = size.height + (targetBottom - size.height) * raw
        val r = radius * p
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                radiusX = r,
                radiusY = r,
            )
        )
    }
}

/**
 * 飞回迷你条的封面。
 *
 * 位置/尺寸/圆角走手指松手后的 M3 spatial slow 弹簧；飞行中转一整圈。
 * 旋转不是持续装饰动画：只在这一次收起里发生一次，落进迷你条就停。
 */
@Composable
private fun FlyingCover(
    flight: CoverFlight,
    progress: () -> Float,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = TrackCovers.peekAny(flight.track.id),
        flight.track.id,
    ) {
        if (value == null) value = TrackCovers.loadLarge(context, flight.track)
    }
    val startSide = flight.from.width.coerceAtLeast(1f)
    val targetSide = flight.to.width.coerceAtLeast(1f)
    val startSize = with(density) { startSide.toDp() }
    val startSideDp = with(density) { startSide.toDp() }
    val targetSideDp = with(density) { targetSide.toDp() }
    val startRadiusDp = currentCoverRadius(startSideDp)
    val targetRadiusDp = currentCoverRadius(targetSideDp)
    val startRadius = with(density) { startRadiusDp.toPx() }
    val targetRadius = with(density) { targetRadiusDp.toPx() }
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh

    Box(
        Modifier
            .offset {
                IntOffset(flight.from.left.roundToInt(), flight.from.top.roundToInt())
            }
            .size(startSize)
            .graphicsLayer {
                val t = progress().coerceIn(0f, 1f)
                val scale = 1f + (targetSide / startSide - 1f) * t
                val visualRadius = startRadius + (targetRadius - startRadius) * t
                // clip 的形状在层的局部坐标里，之后会被 scale 缩放；
                // 所以要倒推出局部半径，视觉圆角才始终等于全局「形状」设置。
                val localRadius = (visualRadius / scale).coerceAtLeast(0f)
                scaleX = scale
                scaleY = scale
                translationX = (flight.to.center.x - flight.from.center.x) * t
                translationY = (flight.to.center.y - flight.from.center.y) * t
                rotationZ = 360f * t
                clip = true
                shape = FlightCoverShape(localRadius)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(surface),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = flight.track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

private class FlightCoverShape(private val radius: Float) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rounded(
        RoundRect(0f, 0f, size.width, size.height, radius, radius)
    )
}

/**
 * 顶栏：歌名（艺人） + 右侧插槽。
 *
 * 上一版这里写的是"正在播放 / 专辑名"，两行都是状态外壳，不承载信息；
 * 用户要的是直接看到歌名。所以现在第一行就是歌名本身（titleSmall、单行），
 * 第二行是艺人。换歌时歌名整块用 M3E spring 从下面滚上来，先出的淡出往上走，
 * 两颗 spring 同一节奏，看起来是"名字换上去了"，不是"文字闪了一下"。
 */
@Composable
private fun TrackHeader(
    track: Track?,
    buffering: Boolean,
    error: String? = null,
    enterP: () -> Float,
    trailing: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(PlayerMetrics.header)
            .flyIn(enterP, delay = 0.02f, dy = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // 歌名：M3E 弹簧 + 左右方向（与翻页一致）。新名字从右推进来，旧的往左让开。
            AnimatedContent(
                targetState = track?.id ?: -1L,
                transitionSpec = {
                    (slideInHorizontally(ms.defaultSpatialSpec()) { it / 3 } + fadeIn(ms.fastEffectsSpec()))
                        .togetherWith(
                            slideOutHorizontally(ms.defaultSpatialSpec()) { -it / 3 } +
                                fadeOut(ms.fastEffectsSpec())
                        )
                },
                label = "header-title",
            ) { _ ->
                // 歌名是这一屏的标题：M3E emphasized headline small，
                // 像椒盐那样把名字放在最上面、最大、最重的字重上。
                Text(
                    track?.title ?: "",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = cs.onSurface,
                )
            }
            // 第二行只放艺人；缓冲时借这一行显示状态，不再单独占一块
            AnimatedContent(
                targetState = when {
                    error != null -> error
                    buffering -> "正在缓冲"
                    else -> track?.artist ?: ""
                },
                transitionSpec = {
                    fadeIn(ms.fastEffectsSpec()).togetherWith(fadeOut(ms.fastEffectsSpec()))
                },
                label = "header-artist",
            ) { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (error != null) cs.tertiary else cs.onSurfaceVariant,
                )
            }
        }
        trailing()
    }
}

/** 进度条 + 两头时间。播放态和歌词态共用，所以抽出来。 */
@Composable
private fun SeekBlock(
    progress: () -> Float,
    ui: PlaybackUi,
    onSeek: (Long) -> Unit,
    enterP: () -> Float,
    delay: Float,
    lively: Boolean,
    seekBarStyle: SeekBarStyle,
) {
    val cs = MaterialTheme.colorScheme
    if (lively) {
        val duration = ui.durationMs
        val enabled = duration > 0L
        var drag by remember { mutableStateOf<Float?>(null) }
        var pending by remember { mutableStateOf<Float?>(null) }
        val actual = progress().coerceIn(0f, 1f)
        LaunchedEffect(actual, pending) {
            val p = pending ?: return@LaunchedEffect
            if (abs(actual - p) < 0.01f) {
                pending = null
            } else {
                delay(700)
                pending = null
            }
        }
        val value = (drag ?: pending ?: actual).coerceIn(0f, 1f)
        val shownPosition = if (drag != null || pending != null) {
            (value * duration).roundToLong()
        } else {
            ui.positionMs
        }
        Column(
            Modifier
                .fillMaxWidth()
                .flyIn(enterP, delay = delay, dy = 64.dp),
        ) {
            PlayerSeekTrack(
                value = value,
                enabled = enabled,
                dragging = drag != null,
                onDrag = { f ->
                    drag = f
                    pending = null
                },
                onSeekFinished = { f ->
                    drag = null
                    pending = f
                    if (enabled) onSeek((f.coerceIn(0f, 1f) * duration).roundToLong())
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Space.x1))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.x1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    mmss(shownPosition),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    mmss(duration),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                )
            }
        }
        return
    }
    val seekBarModifier = Modifier
        .fillMaxWidth()
        .flyIn(enterP, delay = delay, dy = 64.dp)
    if (seekBarStyle == SeekBarStyle.WAVY) {
        Md3eWavySeekBar(
            progress = progress,
            onSeek = { fraction ->
                if (ui.durationMs > 0L) onSeek((fraction * ui.durationMs).roundToLong())
            },
            modifier = seekBarModifier,
        )
    } else {
        Md3eSeekBar(
            progress = progress,
            onSeek = { fraction ->
                if (ui.durationMs > 0L) onSeek((fraction * ui.durationMs).roundToLong())
            },
            modifier = seekBarModifier,
        )
    }
    // 官方 typography：Music player timecode → label（labelMedium 12sp / 16sp / Medium）
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.x1)) {
        Text(
            mmss(ui.positionMs),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            mmss(ui.durationMs),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = cs.onSurfaceVariant,
        )
    }
}

/**
 * 经典播放页的波浪进度条：M3 官方 LinearWavyProgressIndicator + 与直线滑块相同的
 * 拖动/回读逻辑（松手后等播放器进度追上来，避免滑块先跳回旧位置）。
 * 只有经典设计会用到；律动设计有自己的进度条。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Md3eWavySeekBar(
    progress: () -> Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    var drag by remember { mutableStateOf<Float?>(null) }
    var pending by remember { mutableStateOf<Float?>(null) }
    val actual = progress().coerceIn(0f, 1f)
    LaunchedEffect(actual, pending) {
        val p = pending ?: return@LaunchedEffect
        if (abs(actual - p) < 0.01f) pending = null
        else {
            delay(700)
            pending = null
        }
    }
    val value = (drag ?: pending ?: actual).coerceIn(0f, 1f)
    val dragLatest = rememberUpdatedState<(Float) -> Unit> { f ->
        drag = f
        pending = null
    }
    val finishLatest = rememberUpdatedState<(Float) -> Unit> { f ->
        drag = null
        pending = f
        onSeek(f.coerceIn(0f, 1f))
    }
    Box(
        modifier
            .height(44.dp)
            .semantics {
                contentDescription = "播放进度"
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { target ->
                    val f = target.coerceIn(0f, 1f)
                    finishLatest.value(f)
                    true
                }
            }
            .pointerInput(Unit) {
                val inset = 8.dp.toPx()
                awaitEachGesture {
                    val width = size.width.toFloat()
                    val usable = (width - inset * 2f).coerceAtLeast(1f)
                    fun fraction(x: Float) = ((x - inset) / usable).coerceIn(0f, 1f)
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var f = fraction(down.position.x)
                    dragLatest.value(f)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.position != change.previousPosition) {
                            f = fraction(change.position.x)
                            dragLatest.value(f)
                            change.consume()
                        }
                    }
                    finishLatest.value(f)
                }
            },
    ) {
        LinearWavyProgressIndicator(
            progress = { value },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            color = cs.primary,
            trackColor = cs.onSurface.copy(alpha = if (dark) 0.22f else 0.14f),
        )
    }
}

/**
 * 律动设计的可拖动进度轨道：细轨、按住变粗、浅色滑块带描边与光晕。
 * 尺寸变化走官方空间弹簧（不用 tween），拖动的读数由外层 [SeekBlock] 负责。
 */
@Composable
private fun PlayerSeekTrack(
    value: Float,
    enabled: Boolean,
    dragging: Boolean,
    onDrag: (Float) -> Unit,
    onSeekFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val motion = LocalM3Motion.current
    val dragLatest = rememberUpdatedState(onDrag)
    val finishLatest = rememberUpdatedState(onSeekFinished)
    val trackHeight by animateFloatAsState(
        targetValue = if (dragging) 7f else 4f,
        animationSpec = motion.fastSpatialSpec(),
        label = "seek-track",
    )
    val thumbRadius by animateFloatAsState(
        targetValue = if (dragging) 10f else 7f,
        animationSpec = motion.fastSpatialSpec(),
        label = "seek-thumb",
    )
    Box(
        modifier
            .height(44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics {
                contentDescription = "播放进度"
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { target ->
                    if (enabled) {
                        finishLatest.value(target.coerceIn(0f, 1f))
                        true
                    } else {
                        false
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = 8.dp.toPx()
                awaitEachGesture {
                    val width = size.width.toFloat()
                    val usable = (width - inset * 2f).coerceAtLeast(1f)
                    fun fraction(x: Float) = ((x - inset) / usable).coerceIn(0f, 1f)
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var f = fraction(down.position.x)
                    dragLatest.value(f)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.position != change.previousPosition) {
                            f = fraction(change.position.x)
                            dragLatest.value(f)
                            change.consume()
                        }
                    }
                    finishLatest.value(f)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 8.dp.toPx()
            val usable = (size.width - inset * 2f).coerceAtLeast(1f)
            val cy = size.height / 2f
            val h = trackHeight.dp.toPx()
            val corner = CornerRadius(h / 2f, h / 2f)
            val x = inset + usable * value.coerceIn(0f, 1f)
            drawRoundRect(
                color = cs.onSurface.copy(alpha = if (dark) 0.22f else 0.14f),
                topLeft = Offset(inset, cy - h / 2f),
                size = Size(usable, h),
                cornerRadius = corner,
            )
            clipRect(left = inset, top = 0f, right = x, bottom = size.height) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(cs.primary, cs.tertiary),
                        startX = inset,
                        endX = inset + usable,
                    ),
                    topLeft = Offset(inset, cy - h / 2f),
                    size = Size(usable, h),
                    cornerRadius = corner,
                )
            }
            val r = thumbRadius.dp.toPx()
            if (dragging) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(cs.primary.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(x, cy),
                        radius = r * 2.6f,
                    ),
                    radius = r * 2.6f,
                    center = Offset(x, cy),
                )
            }
            drawCircle(
                color = Color.Black.copy(alpha = if (dark) 0.34f else 0.18f),
                radius = r * 1.02f,
                center = Offset(x, cy + 1.dp.toPx()),
            )
            drawCircle(
                color = cs.surfaceBright,
                radius = r,
                center = Offset(x, cy),
            )
            drawCircle(
                color = cs.primary.copy(alpha = if (dragging) 0.95f else 0.35f),
                radius = r,
                center = Offset(x, cy),
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun PlayerGlassDock(
    ui: PlaybackUi,
    showExtras: Boolean,
    landscape: Boolean,
    onToggleLandscape: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    onOpenQueue: () -> Unit,
    onSetMode: (Int) -> Unit,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onLyrics: (() -> Unit)?,
    lyricsActive: Boolean,
    enterP: () -> Float,
    delay: Float,
    hazeState: HazeState,
    glassStyle: HazeBlurStyle,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val mode = ui.playMode
    val modeLabel = when (mode) {
        1 -> "随机播放"
        2 -> "单曲循环"
        else -> "顺序播放"
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .flyIn(enterP, delay = delay, dy = 80.dp)
    ) {
        val narrow = maxWidth < 300.dp
        val dense = narrow || maxWidth < 350.dp
        // Md3eIconButton 按 size 选择 M3E 的容器档，这里给最紧凑档留出
        // 8 个按钮并排的空间；横屏 / 平板空间足够时再放大。
        val side = if (dense) 34.dp else 40.dp
        val playSide = if (dense) 48.dp else 56.dp
        val shape = capsuleShape()

        val favoriteButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = onToggleFavorite,
                contentDescription = if (favorite) "取消收藏" else "收藏",
                variant = Md3eVariant.TEXT,
                size = side,
                contentColor = if (favorite) cs.primary else cs.onSurface,
                icon = { c -> FavoriteIcon(favorite, color = c, size = 24.dp) },
            )
        }
        val lyricsButton: @Composable () -> Unit = {
            if (onLyrics != null) {
                Md3eIconButton(
                    onClick = onLyrics,
                    contentDescription = if (lyricsActive) "返回封面" else "歌词",
                    variant = Md3eVariant.TEXT,
                    size = side,
                    contentColor = if (lyricsActive) cs.primary else cs.onSurface,
                    icon = { c -> LyricsIcon(color = c, size = 24.dp) },
                )
            }
        }
        val modeButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = { onSetMode((mode + 1) % 3) },
                contentDescription = "播放方式：$modeLabel",
                variant = Md3eVariant.TEXT,
                size = side,
                contentColor = cs.onSurface,
                icon = { c ->
                    when (mode) {
                        1 -> ShuffleIcon(color = c, size = 24.dp)
                        2 -> RepeatIcon(one = true, color = c, size = 24.dp)
                        else -> SequentialIcon(color = c, size = 24.dp)
                    }
                },
            )
        }
        val queueButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = onOpenQueue,
                contentDescription = "播放队列",
                variant = Md3eVariant.TEXT,
                size = side,
                contentColor = cs.onSurface,
                icon = { c -> QueueIcon(color = c, size = 24.dp) },
            )
        }
        val landscapeButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = onToggleLandscape,
                contentDescription = if (landscape) "退出横屏" else "横屏播放",
                variant = Md3eVariant.TEXT,
                size = side,
                contentColor = if (landscape) cs.primary else cs.onSurface,
                icon = { c -> ScreenRotationIcon(color = c, size = 24.dp) },
            )
        }
        val playButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = onPlayPause,
                contentDescription = if (ui.isPlaying) "暂停" else "播放",
                variant = Md3eVariant.FILLED,
                size = playSide,
                icon = { c ->
                    AnimatedContent(
                        targetState = ui.isPlaying,
                        transitionSpec = {
                            (scaleIn(ms.defaultSpatialSpec(), initialScale = 0.55f) +
                                fadeIn(ms.fastEffectsSpec()))
                                .togetherWith(
                                    scaleOut(ms.defaultSpatialSpec(), targetScale = 0.55f) +
                                        fadeOut(ms.fastEffectsSpec())
                                )
                        },
                        label = "dock-playpause",
                    ) { playing ->
                        if (playing) PauseIcon(color = c, size = if (dense) 24.dp else 28.dp)
                        else PlayIcon(color = c, size = if (dense) 26.dp else 30.dp)
                    }
                },
            )
        }
        val prevButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = onPrev,
                contentDescription = "上一首",
                variant = Md3eVariant.TEXT,
                size = side,
                contentColor = cs.onSurface,
                icon = { c -> PrevIcon(color = c, size = 24.dp) },
            )
        }
        val nextButton: @Composable () -> Unit = {
            Md3eIconButton(
                onClick = onNext,
                contentDescription = "下一首",
                variant = Md3eVariant.TEXT,
                size = side,
                contentColor = cs.onSurface,
                icon = { c -> NextIcon(color = c, size = 24.dp) },
            )
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .hazeBlur(input = HazeInput.Sources(hazeState), style = glassStyle)
                .drawWithContent {
                    val dark = cs.surface.luminance() < 0.5f
                    // 磨砂材质：模糊之后叠一层薄薄的受光面和颗粒，避免一整块死板的
                    // 半透明色。只画在按钮下面，不影响图标与文字的对比度。
                    drawRect(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (dark) 0.13f else 0.30f),
                                Color.White.copy(alpha = if (dark) 0.03f else 0.10f),
                                Color.Black.copy(alpha = if (dark) 0.12f else 0.03f),
                            )
                        )
                    )
                    drawRect(MonetMaterial.grainBrush(1f), alpha = 0.3f)
                    drawContent()
                }
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.04f),
                        )
                    ),
                    shape = shape,
                )
                .padding(horizontal = Space.x1, vertical = Space.x2),
        ) {
            if (narrow && showExtras) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.x1),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Space.x2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        favoriteButton()
                        lyricsButton()
                        modeButton()
                        queueButton()
                        landscapeButton()
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Space.x2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        prevButton()
                        playButton()
                        nextButton()
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showExtras) {
                        favoriteButton()
                        lyricsButton()
                        modeButton()
                    }
                    prevButton()
                    playButton()
                    nextButton()
                    if (showExtras) {
                        queueButton()
                        landscapeButton()
                    }
                }
            }
        }
    }
}

/**
 * 律动模式歌词区的对比衬底。
 *
 * 不画成一块边缘生硬的卡片，而是只在歌词所在的中段压一层很薄的表面色、
 * 上下渐隐。这样封面背景仍能透出来，当前歌词周围的对比度却明显提高。
 */
@Composable
private fun Modifier.lyricsScrim(enabled: Boolean): Modifier {
    if (!enabled) return this
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val middle = cs.surface.copy(alpha = if (dark) 0.58f else 0.48f)
    return this.background(
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.18f to middle,
            0.82f to middle,
            1f to Color.Transparent,
        )
    )
}

/**
 * 传输区：三颗，居中 —— 官方的 standard button group（M3 文档里的示例正是 Back / Pause / Next）。
 *
 * 尺寸全按 component-tokens：主键 LargeIconButton（96dp 容器 / 32dp 图标 / filled），
 * 两侧 MediumIconButton（56dp / 24dp / tonal），中间按压时圆↔方互换由 Md3eIconButton 负责。
 * 之前的"呼吸"（每帧正弦缩放）删掉：M3 的动效是响应用户操作或状态变化，不持续的装饰动画；
 * 它也是"播放时播放键一直震"的直接原因。现在形状只在按下 / 播放暂停切换时变一次。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransportRow(
    ui: PlaybackUi,
    full: Boolean,
    enterP: () -> Float,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    compact: Boolean,
    delay: Float,
) {
    val ms = LocalM3Motion.current
    val cs = MaterialTheme.colorScheme

    Row(
        Modifier
            .fillMaxWidth()
            .flyIn(enterP, delay = delay, dy = 80.dp, scaleFrom = if (full && !compact) 0.94f else 1f),
        horizontalArrangement = Arrangement.spacedBy(Space.x3, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Md3eIconButton(
            onClick = onPrev,
            contentDescription = "上一首",
            variant = Md3eVariant.TEXT,
            size = 56.dp,
            icon = { c -> PrevIcon(color = c, size = 24.dp) },
        )
        // 播放键保持无容器纯线条图标：不要大圆底、不要填充色，和上一首/下一首视觉一致。
        Md3eIconButton(
            onClick = onPlayPause,
            contentDescription = if (ui.isPlaying) "暂停" else "播放",
            variant = Md3eVariant.TEXT,
            size = 96.dp,
            icon = { c ->
                AnimatedContent(
                    targetState = ui.isPlaying,
                    transitionSpec = {
                        (scaleIn(ms.defaultSpatialSpec(), initialScale = 0.55f) +
                            fadeIn(ms.fastEffectsSpec()))
                            .togetherWith(
                                scaleOut(ms.defaultSpatialSpec(), targetScale = 0.55f) +
                                    fadeOut(ms.fastEffectsSpec())
                            )
                    },
                    label = "playpause",
                ) { playing ->
                    if (playing) PauseIcon(color = c, size = 32.dp)
                    else PlayIcon(color = c, size = 32.dp)
                }
            },
        )
        Md3eIconButton(
            onClick = onNext,
            contentDescription = "下一首",
            variant = Md3eVariant.TEXT,
            size = 56.dp,
            icon = { c -> NextIcon(color = c, size = 24.dp) },
        )
    }
}

/**
 * 播放页底栏：左 = 播放列表（三条杠），右 = 播放方式（顺序 / 随机 / 单曲循环）。
 *
 * 尺寸取官方 SmallIconButton：容器 40dp、图标 24dp、触控区至少 48dp。
 * 右侧三颗是一个 **connected button group**（M3E 用它替代 segmented button）：
 * 2dp 间距、单选、选中圆↔方互换、容器色走 secondaryContainer；不另做一条"自定义胶囊"底。
 */
@Composable
private fun PlayerBottomBar(
    ui: PlaybackUi,
    onOpenQueue: () -> Unit,
    onSetMode: (Int) -> Unit,
    enterP: () -> Float,
    delay: Float,
) {
    val cs = MaterialTheme.colorScheme
    val mode = ui.playMode
    val modeLabel = when (mode) {
        1 -> "随机播放"
        2 -> "单曲循环"
        else -> "顺序播放"
    }
    // 播放方式不做弹窗：每点一次右下角图标，在 顺序 → 随机 → 单曲循环 → 顺序
    // 之间直接切换，图标和 contentDescription 跟着当前状态走。
    // 只留图标（官方 standard icon button：Small 40dp 容器 / 24dp 图标，无底色）。
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .flyIn(enterP, delay = delay, dy = 96.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Md3eIconButton(
                onClick = onOpenQueue,
                contentDescription = "播放队列",
                variant = Md3eVariant.TEXT,
                size = 40.dp,
                icon = { c -> QueueIcon(color = c, size = 24.dp) },
            )
        }
        Md3eIconButton(
            onClick = {
                onSetMode((mode + 1) % 3)
            },
            contentDescription = "播放方式：$modeLabel",
            variant = Md3eVariant.TEXT,
            size = 40.dp,
            icon = { c ->
                when (mode) {
                    1 -> ShuffleIcon(color = c, size = 24.dp)
                    2 -> RepeatIcon(one = true, color = c, size = 24.dp)
                    else -> SequentialIcon(color = c, size = 24.dp)
                }
            },
        )
    }
}

/** 歌词态顶部的小封面。点一下回播放态。 */
@Composable
private fun ThumbCover(track: Track?, side: Dp) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(
        initialValue = track?.let { TrackCovers.peekAny(it.id) },
        track?.id,
    ) {
        val tr = track ?: return@produceState
        value = TrackCovers.peekAny(tr.id)
        if (value == null) value = TrackCovers.loadLarge(context, tr)
        if (value == null) {
            kotlinx.coroutines.delay(1200)
            TrackCovers.forget(tr.id)
            value = TrackCovers.loadLarge(context, tr)
        }
    }
    val cs = MaterialTheme.colorScheme
    val radius = currentCoverRadius(side)
    Box(
        Modifier
            .size(side)
            .clip(smoothShape(radius))
            .background(cs.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val img = bmp
        if (img != null && track != null) {
            Image(
                bitmap = img,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 模式条里的一段。只在"开/关"切换时重组一次，颜色走 fast effects 化过去。 */
@Composable
private fun ModeSegment(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val bg by androidx.compose.animation.animateColorAsState(
        targetValue = if (on) cs.secondaryContainer else Color.Transparent,
        animationSpec = ms.fastEffectsSpec(),
        label = "mode-bg",
    )
    val fg by androidx.compose.animation.animateColorAsState(
        targetValue = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant,
        animationSpec = ms.fastEffectsSpec(),
        label = "mode-fg",
    )
    Row(
        modifier
            .fillMaxSize()
            .clip(capsuleShape())
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(fg)
        Spacer(Modifier.width(Space.x2))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            color = fg,
        )
    }
}

/**
 * 进场：按 [delay] 错开，从 [dy] 之外朝上飞进来，同时从 [scaleFrom] 长到原尺寸。
 * 值必须在绘制阶段读（graphicsLayer 的 lambda），在组合阶段读会把整页每帧重组。
 */
private fun Modifier.flyIn(
    progress: () -> Float,
    delay: Float,
    dy: Dp,
    scaleFrom: Float = 1f,
): Modifier = graphicsLayer {
    val p = ((progress() - delay) / (1f - delay)).coerceIn(0f, 1f)
    alpha = p
    translationY = (1f - p) * dy.toPx()
    val s = scaleFrom + (1f - scaleFrom) * p
    scaleX = s
    scaleY = s
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}


/**
 * 只观察、不消费的歌词区手势：单击显隐控件，双击回到专辑页。
 *
 * 歌词行本身有点击跳转，LazyColumn 也要滚动手势；如果用 detectTapGestures，
 * 父层会先吃掉事件、还会让单击等待超时。所以这里在 Final pass 读取指针，
 * 不改动子控件的点击与滑动。单击要等双击超时后才能确认，属正常双击消歧。
 */
private fun Modifier.onLyricsTap(
    scope: CoroutineScope,
    onSingleTap: () -> Unit,
    onDoubleTap: () -> Unit,
): Modifier = pointerInput(Unit) {
    val timeout = viewConfiguration.doubleTapTimeoutMillis
    val slop = viewConfiguration.touchSlop
    var lastTapUp = 0L
    var lastTapPosition = Offset.Zero
    var pendingSingle: Job? = null
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
        var moved = false
        var upTime: Long? = null
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            if (event.changes.size > 1) moved = true
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > slop) moved = true
            if (!change.pressed) {
                upTime = change.uptimeMillis
                break
            }
        }
        val up = upTime
        if (up != null && !moved && up - down.uptimeMillis <= viewConfiguration.longPressTimeoutMillis) {
            val isDouble = lastTapUp != 0L &&
                down.uptimeMillis - lastTapUp <= timeout &&
                (down.position - lastTapPosition).getDistance() <= slop * 2f
            if (isDouble) {
                pendingSingle?.cancel()
                pendingSingle = null
                lastTapUp = 0L
                onDoubleTap()
            } else {
                lastTapUp = up
                lastTapPosition = down.position
                pendingSingle?.cancel()
                pendingSingle = scope.launch {
                    delay(timeout.toLong())
                    pendingSingle = null
                    lastTapUp = 0L
                    onSingleTap()
                }
            }
        }
    }
}
