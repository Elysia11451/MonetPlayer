package top.yg.monetplayer.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import top.yg.monetplayer.source.ImportStore
import top.yg.monetplayer.source.LibraryCache
import top.yg.monetplayer.data.ShelfStore
import top.yg.monetplayer.data.LibrarySort
import top.yg.monetplayer.data.UserStore
import top.yg.monetplayer.data.sortTracks
import com.materialkolor.ktx.themeColorOrNull
import top.yg.monetplayer.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import top.yg.monetplayer.data.Appearance
import top.yg.monetplayer.data.BackdropMode
import top.yg.monetplayer.data.SettingsStore
import top.yg.monetplayer.fill.MetadataFiller
import top.yg.monetplayer.model.Lyric
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.netease.NeteaseClient
import top.yg.monetplayer.netease.NeteaseQuality
import top.yg.monetplayer.playback.PlaybackController
import top.yg.monetplayer.source.LibraryRepository
import top.yg.monetplayer.ui.HomeTab
import top.yg.monetplayer.ui.LibraryScreen
import top.yg.monetplayer.ui.LyricUi
import top.yg.monetplayer.ui.MonetBottomBar
import top.yg.monetplayer.ui.MonetTheme
import top.yg.monetplayer.ui.MotionTier
import top.yg.monetplayer.ui.PlayerScreen
import top.yg.monetplayer.ui.SearchScreen
import top.yg.monetplayer.ui.SettingsScreen
import top.yg.monetplayer.ui.SplashOverlay
import top.yg.monetplayer.update.AppUpdate
import top.yg.monetplayer.update.InstallResult
import top.yg.monetplayer.update.UpdateInfo
import top.yg.monetplayer.update.UpdateUiState

private val DEFAULT_APPEARANCE = Appearance(
    cardRadius = 12,
    spec2025 = true,
    useWallpaperMonet = false,
    coverAsSeed = true,
    dark = true,
    motionTier = MotionTier.FULL,
    lyricKaraoke = true,
    quality = NeteaseQuality.default,
    playerAnimation = PlayerAnimationStyle.CLASSIC,
    seekBarStyle = SeekBarStyle.STANDARD,
    backdropMode = BackdropMode.ROTATION,
)

@Composable
fun HomeView(
    settings: SettingsStore,
    library: LibraryRepository,
    player: PlaybackController,
    filler: MetadataFiller,
    permissionGranted: () -> Boolean,
    readEmbeddedCover: (String?) -> Bitmap?,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val appearance by settings.appearance.collectAsState(DEFAULT_APPEARANCE)
    val lively = appearance.playerAnimation == PlayerAnimationStyle.LIVELY
    val librarySort by settings.librarySort.collectAsState(initial = LibrarySort.TITLE)
    // 只订阅"真正影响首页结构"的两项。以前直接 val ui by player.ui.collectAsState()，
    // 播放时每 220ms 一次 positionMs 心跳都会让整个 HomeView（含曲库列表/网格）重组一遍，
    // 这就是滑动卡顿的主因之一。位置数据交给小作用域自己读。
    val uiState = player.ui.collectAsState()
    val current by remember { derivedStateOf { uiState.value.current } }
    val isPlaying by remember { derivedStateOf { uiState.value.isPlaying } }
    val miniProgress: () -> Float = {
        val u = uiState.value
        if (u.durationMs > 0L) {
            (u.positionMs.toFloat() / u.durationMs).coerceIn(0f, 1f)
        } else 0f
    }

    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    val orderedTracks = remember(tracks, librarySort) { sortTracks(tracks, librarySort) }
    var showPlayer by remember { mutableStateOf(false) }
    // 律动模式播放页的横屏按钮：通过 Activity 请求传感器横屏，退出播放页时恢复。
    var landscapeMode by remember { mutableStateOf(false) }
    // 点歌时那一行在屏幕上的位置：播放页从这里长开
    var playOrigin by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // 灵动条拖到整屏才打开：这次打开不做淡入，直接与手指展开的最后一帧对接。
    var playerInstant by remember { mutableStateOf(false) }
    // 系统返回退出播放页时，用统一的「返回」横向转场，而不是直接消失。
    var playerExitSlide by remember { mutableStateOf(false) }
    // 从专辑页飞回迷你条后收起：迷你条只淡入、不从底部再滑一次。
    var coverDismissed by remember { mutableStateOf(false) }
    // 这次播放页没有走共享元素（手指展开的路径自己已经做了容器形变）。
    var playerNoShared by remember { mutableStateOf(false) }
    // 迷你条上拖的进度，0=胶囊，1=播放页。只在 draw/layout 阶段读，不逐帧重组整页。
    val expandProgress = remember { mutableFloatStateOf(0f) }
    var expanding by remember { mutableStateOf(false) }
    val expandScope = rememberCoroutineScope()
    var expandJob by remember { mutableStateOf<Job?>(null) }
    // 每次开始/结束一次手势都换 session；被取消的回弹任务不会误清理下一轮的手势。
    var expandSession by remember { mutableIntStateOf(0) }
    // 每次打开播放页换一个 session；即使动画还在退场、马上又点同一首，
    // 也不会复用上一次带拖动状态的 composition（灵动档曾出现过残留的向下偏移）。
    var playerSession by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf(HomeTab.HOME) }
    // 播放页/一级页被返回关掉后的 420ms 内吞掉重复的返回事件：
    // ColorOS 的返回手势偶尔一划发两次，第二次落到空的 Dispatcher 上会把 App 直接收掉。
    var backGuard by remember { mutableStateOf(false) }
    // 网易云首页的推荐数据放在 HomeView 这一层：打开播放页时首页分支会暂时离开组合，
    // 数据跟着 NeteaseHomeScreen 被销毁，回来就会重新请求一遍、整页闪一下"加载中"。
    val neteaseHomeState = remember { NeteaseHomeState() }
    // 从首页搜索胶囊进来时，搜索页直接停在「网易云」音源上
    var searchOnline by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var booted by remember { mutableStateOf(false) }
    // 更新只由设置里的“检查更新”触发：没有启动自动检查，也没有自动检查开关。
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    val updateScope = rememberCoroutineScope()
    var lyricUi by remember { mutableStateOf(LyricUi()) }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val toggleLandscape: () -> Unit = {
        // 按当前屏幕实际方向切换，物理横屏时按一下也能真正回到竖屏。
        val inLandscape = activity?.resources?.configuration?.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        if (inLandscape) {
            landscapeMode = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            landscapeMode = true
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
    // 播放页关闭时别把横屏留在外面；下次打开按系统自动旋转。
    LaunchedEffect(showPlayer) {
        if (!showPlayer && landscapeMode) {
            landscapeMode = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    var backdropRevision by remember { mutableIntStateOf(0) }

    // 当前歌曲的背景与色板在首页阶段就预热，迷你条拉满时直接命中缓存，
    // 不会在播放页切入那一帧露出深色底。
    LaunchedEffect(current?.id) {
        val t = current ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                Backdrops.prefetch(context, t)
            } catch (_: Throwable) {
            }
            try {
                SchemeCache.warm(context, t, appearance.dark, appearance.spec2025)
            } catch (_: Throwable) {
            }
        }
    }
    var favoriteIds by remember { mutableStateOf(UserStore.favorites(context)) }
    var shelfVersion by remember { mutableIntStateOf(0) }
    val toggleTrackFavorite: (Long) -> Unit = { id ->
        UserStore.toggleFavorite(context, id)
        favoriteIds = UserStore.favorites(context)
    }
    // 长按多选时一次写入整批收藏状态，界面只刷新一次。
    val setFavoriteBatch: (List<Long>, Boolean) -> Unit = { ids, favorite ->
        if (ids.isNotEmpty()) {
            UserStore.setFavorite(context, ids, favorite)
            favoriteIds = UserStore.favorites(context)
        }
    }
    // “从曲库移除”只隐藏曲目记录，不删手机里的音频文件；之后重新扫描也不会再进来。
    val removeFromLibrary: (List<Long>) -> Unit = { ids ->
        if (ids.isNotEmpty()) {
            ShelfStore.hide(context, ids)
            val remaining = tracks.filterNot { it.id in ids }
            tracks = remaining
            scope.launch(Dispatchers.IO) { LibraryCache.save(context, remaining) }
        }
    }
    val toggleFavorite: () -> Unit = {
        current?.let { t ->
            val nowFavorite = UserStore.toggleFavorite(context, t.id)
            favoriteIds = UserStore.favorites(context)
            Toast.makeText(
                context,
                if (nowFavorite) "已收藏 ${t.title}" else "已取消收藏 ${t.title}",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // 冷启动只读上次的快照，不动 MediaStore。
    // 曲目攒到两百首以后，开机就地扫一遍能把启动拖到好几秒——那不该绑在冷启动上，
    // 想更新曲库时按曲库页右上角的扫描键。
    LaunchedEffect(Unit) {
        val started = System.currentTimeMillis()
        var tries = 0
        while (tries < 10 && !permissionGranted()) {
            delay(200)
            tries++
        }
        if (permissionGranted()) {
            tracks = withContext(Dispatchers.IO) { LibraryCache.load(context) }
        }
        scanning = false
        // 读缓存是一瞬间的事，留一点点时间让形变指示器看得见
        val spent = System.currentTimeMillis() - started
        if (spent < 420) delay(420 - spent)
        booted = true
    }

    // 手动扫描：扫完立刻落盘，下次冷启动直接读
    val rescan: () -> Unit = {
        if (!scanning) {
            scope.launch {
                scanning = true
                val list = withContext(Dispatchers.IO) { library.allTracks() }
                tracks = list
                LibraryCache.save(context, list)
                scanning = false
            }
        }
    }

    // 当前歌词行：用 derivedStateOf 只在"行真的换了"的时候通知下游。
    //
    // 之前是 remember(lyricUi, ui.positionMs) —— 心跳每 220ms 换一次 positionMs，
    // 就造一个新的 LyricUi，整条歌词链（含逐字）跟着重组一次。
    // 有歌词的歌一切换，这套重组叠在换歌动画上，就是"切歌卡一下"。
    // 现在 positionMs 变了只重算下标，下标没变就不发新值，下游一次都不用重组。
    val activeLine by remember(lyricUi.lyric) {
        derivedStateOf {
            val ls = lyricUi.lyric.lines
            if (ls.isEmpty()) -1
            else ls.indexOfLast { (it.timeMs ?: Long.MIN_VALUE) <= uiState.value.positionMs }
        }
    }
    val shownLyric = remember(lyricUi, activeLine) {
        if (lyricUi.activeIndex == activeLine) lyricUi
        else lyricUi.copy(activeIndex = activeLine)
    }

    // 手动导入：系统文件选择器挑音频，选完重扫曲库。
    // 由 Home 持有 launcher，曲库页只负责那个加号的样子。
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val added = ImportStore.import(context, uris)
            val list = withContext(Dispatchers.IO) { library.allTracks() }
            tracks = list
            LibraryCache.save(context, list)
            Toast.makeText(
                context,
                if (added > 0) "已导入 $added 首歌曲" else "没有新导入的歌曲",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // 自选背景：图库选图后复制到 App 私有目录，不依赖临时 Uri 权限。
    val backdropPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = AppBackdrop.import(context, uri)
            if (ok) {
                settings.setBackdropMode(BackdropMode.CUSTOM)
                backdropRevision++
                Toast.makeText(context, "已设置背景图片", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "背景图片读取失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val checkUpdate: () -> Unit = {
        // 请求和下载进行中忽略重复点击；已经发现版本时弹窗本身会占住界面。
        if (updateState !is UpdateUiState.Checking &&
            updateState !is UpdateUiState.Downloading
        ) {
            updateState = UpdateUiState.Checking
            scope.launch {
                AppUpdate.fetchLatest().fold(
                    onSuccess = { info ->
                        if (AppUpdate.isNewerVersion(info.version, BuildConfig.VERSION_NAME)) {
                            updateState = UpdateUiState.Available(info, manual = true)
                        } else {
                            updateState = UpdateUiState.Idle
                            Toast.makeText(
                                context,
                                "已是最新版本 v${BuildConfig.VERSION_NAME}",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    onFailure = { error ->
                        updateState = UpdateUiState.Idle
                        Toast.makeText(
                            context,
                            "检查更新失败：${error.message ?: "请检查网络"}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }

    val downloadUpdate: (UpdateInfo) -> Unit = { info ->
        if (updateState !is UpdateUiState.Downloading) {
            updateState = UpdateUiState.Downloading(info, 0f)
            scope.launch {
                AppUpdate.download(context, info) { fraction ->
                    // 下载在 IO 线程回调进度；Compose 状态只能切回主线程写。
                    updateScope.launch(Dispatchers.Main.immediate) {
                        if (updateState is UpdateUiState.Downloading) {
                            updateState = UpdateUiState.Downloading(info, fraction)
                        }
                    }
                }.fold(
                    onSuccess = { file ->
                        updateState = UpdateUiState.Ready(info, file)
                    },
                    onFailure = { error ->
                        updateState = UpdateUiState.Idle
                        Toast.makeText(
                            context,
                            "下载失败：${error.message ?: "请稍后重试"}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }

    val installUpdate: () -> Unit = {
        val ready = updateState as? UpdateUiState.Ready
        if (ready != null) {
            when (val result = AppUpdate.install(context, ready.file)) {
                InstallResult.Started -> updateState = UpdateUiState.Idle
                InstallResult.NeedsPermission -> Toast.makeText(
                    context,
                    "请允许 MonetPlayer 安装应用，返回后再点安装",
                    Toast.LENGTH_LONG,
                ).show()
                is InstallResult.Failed -> Toast.makeText(
                    context,
                    "无法打开安装器：${result.message}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val openReleasePage: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdate.RELEASES_PAGE))
            )
        }.onFailure {
            Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    // 普通打开：从曲库行或迷你条点开，保留 sharedBounds 容器变换。
    val openPlayer: (androidx.compose.ui.geometry.Rect?) -> Unit = { rect ->
        playOrigin = rect
        playerNoShared = false
        playerInstant = false
        playerExitSlide = false
        coverDismissed = false
        expanding = false
        expandJob?.cancel()
        expandJob = null
        expandSession++
        expandProgress.floatValue = 0f
        playerSession++
        showPlayer = true
    }
    // 手指把迷你条拉满：最后一帧已经是整屏播放页，不能再淡入/滑入一次。
    val openPlayerFromExpand: () -> Unit = {
        playOrigin = null
        playerNoShared = true
        playerInstant = true
        playerExitSlide = false
        coverDismissed = false
        expanding = false
        expandJob?.cancel()
        expandJob = null
        expandSession++
        expandProgress.floatValue = 0f
        playerSession++
        showPlayer = true
    }
    // 普通关闭（系统返回、将来其它入口）。清干净所有拖动状态，避免下次打开带偏移。
    val closePlayer: () -> Unit = {
        playOrigin = null
        playerInstant = false
        playerExitSlide = true
        coverDismissed = false
        expanding = false
        expandJob?.cancel()
        expandJob = null
        expandSession++
        expandProgress.floatValue = 0f
        showPlayer = false
        backGuard = true
    }
    // 专辑页飞回迷你条后关闭：mini 只淡入，不再滑一次。
    val closePlayerFromCover: () -> Unit = {
        playOrigin = null
        // 背景容器已经缩到迷你条的位置：切回首页不再叠一层淡入淡出，直接对接落点。
        playerInstant = true
        playerExitSlide = false
        coverDismissed = true
        expanding = false
        expandJob?.cancel()
        expandJob = null
        expandSession++
        expandProgress.floatValue = 0f
        showPlayer = false
        backGuard = true
    }
    // 歌单详情只给曲目 id 顺序和起始下标；用当前曲库快照还原成完整 Track 后交给播放器。
    val playTracks: (List<Long>, Int) -> Unit = { ids, startIndex ->
        val byId = tracks.associateBy { it.id }
        val picked = ids.mapNotNull { byId[it] }
        if (picked.isNotEmpty()) {
            player.playAll(picked, startIndex.coerceIn(0, picked.lastIndex))
            openPlayer(null)
        }
    }

    // 系统返回只从这里走一条路：播放页 → 一级页 → 首页。播放页歌词态的返回由
    // PlayerScreen 先接住；这里负责关播放页和切 tab。backGuard 保证一次手势只生效一次。
    BackHandler(enabled = showPlayer || tab != HomeTab.HOME || backGuard) {
        if (backGuard) return@BackHandler
        if (showPlayer) {
            closePlayer()
        } else if (tab != HomeTab.HOME) {
            tab = when {
                tab == HomeTab.SEARCH && searchOnline -> HomeTab.HOME
                tab == HomeTab.SEARCH -> HomeTab.LIBRARY
                else -> HomeTab.HOME
            }
            backGuard = true
        }
    }
    LaunchedEffect(backGuard) {
        if (backGuard) {
            delay(420)
            backGuard = false
        }
    }

    MonetTheme(
        appearance = appearance,
        coverSeed = null,
    ) {
        // 灵动档：整页从下方带弹性飞进来；标准档只有平顺滑入。
        // MD3E 的两档共用同一套 spring，差别在编排与幅度（见 PlayerScreen 里的注释）。
        val ms = LocalM3Motion.current
        val full = appearance.motionTier == MotionTier.FULL
        val calm = appearance.motionTier == MotionTier.IMMERSIVE
        // 迷你条展开/回弹：灵动档用慢速空间弹簧，落位更柔；标准档保持默认，沉静档干脆。
        val expandSpec: FiniteAnimationSpec<Float> = when (appearance.motionTier) {
            MotionTier.FULL -> ms.slowSpatialSpec()
            MotionTier.STANDARD -> ms.defaultSpatialSpec()
            MotionTier.IMMERSIVE -> ms.fastSpatialSpec()
        }

        // 迷你条展开的唯一状态机：开始、拖、松手都走这里。
        // 回弹任务被下一次拖动取消时用 session 判定，旧任务不会把新一轮的清掉；
        // 手势在展开层上也能继续，所以松手未到阈值后马上再拉不会“没反应”。
        val expandBegin: () -> Unit = {
            expandJob?.cancel()
            expandJob = null
            expandSession++
            expanding = true
        }
        val expandBy: (Float) -> Unit = { delta ->
            expandProgress.floatValue =
                (expandProgress.floatValue + delta).coerceIn(0f, 1f)
        }
        val expandEnd: (Float) -> Unit = { velocityPerSec ->
            if (expandProgress.floatValue >= 0.38f || velocityPerSec <= -2.2f) {
                if (expandProgress.floatValue >= 0.985f) {
                    expandProgress.floatValue = 1f
                    openPlayerFromExpand()
                } else {
                    // 过阈值以后先把窗口补满再切播放页；否则在 40% 的位置松手会直接跳成整屏。
                    val session = expandSession
                    expandJob = expandScope.launch {
                        animate(
                            initialValue = expandProgress.floatValue,
                            targetValue = 1f,
                            animationSpec = expandSpec,
                        ) { value, _ -> expandProgress.floatValue = value }
                        if (expandSession == session) {
                            expandProgress.floatValue = 1f
                            openPlayerFromExpand()
                        }
                    }
                }
            } else {
                val session = expandSession
                expandJob = expandScope.launch {
                    try {
                        animate(
                            initialValue = expandProgress.floatValue,
                            targetValue = 0f,
                            animationSpec = expandSpec,
                        ) { value, _ -> expandProgress.floatValue = value }
                    } finally {
                        if (expandSession == session) {
                            expandProgress.floatValue = 0f
                            expanding = false
                            expandJob = null
                        }
                    }
                }
            }
        }
        // 迷你条和播放页用同一套"当前歌曲"色板：迷你条不再是覆盖在页面上的灰块。
        val miniScheme = animatedSongScheme(
            rememberSongScheme(current, appearance.coverAsSeed, appearance.spec2025)
        )
        // 官方的容器变换结构：SharedTransitionLayout 在最外层，里面套一个 AnimatedContent，
        // 让「首页」和「播放页」成为**同一个 scope 的两个分支**。
        // 只有这种结构 sharedBounds 才不会出现"同一个 key 有两份稳定值"的冲突——
        // 卡片和播放页封面从来不会同时处于"已进入"状态。
        SharedTransitionLayout {
            AnimatedContent(
                targetState = showPlayer && current != null,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (playerInstant) {
                        // 手指已经把它展开成整屏了，切分支不能再补一次淡入。
                        androidx.compose.animation.EnterTransition.None togetherWith
                            androidx.compose.animation.ExitTransition.None
                    } else if (targetState) {
                        // 首页保持不透明垫在下面，播放页整页淡入；状态栏区域也跟着一起渐变。
                        fadeIn(ms.defaultEffectsSpec()) togetherWith
                            androidx.compose.animation.ExitTransition.KeepUntilTransitionsFinished
                    } else {
                        // 系统返回 / 返回键：播放页按统一的「返回」方向向右滑出并淡出，
                        // 与其它页面的返回转场保持一致；下滑收起仍走容器变换。
                        androidx.compose.animation.EnterTransition.None togetherWith
                            if (playerExitSlide && !calm) {
                                slideOutHorizontally(ms.defaultSpatialSpec()) { it } +
                                    fadeOut(ms.fastEffectsSpec())
                            } else {
                                fadeOut(ms.fastEffectsSpec())
                            }
                    }
                },
                label = "player-container",
            ) { asPlayer ->
                if (!asPlayer) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .zIndex(0f)
        ) {
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val expandTop = maxHeight - MiniPlayerMetrics.navBarHeight - navInset -
                MiniPlayerMetrics.bottomGap - MiniPlayerMetrics.height
            val expandRangePx = with(LocalDensity.current) { expandTop.toPx() }.coerceAtLeast(1f)
            // 底色不是一块平色：底色 + 两团环境光 + 噪点。
            // 卡片浮在这上面才不像"贴在墙上"。
            AmbientBackdrop(
                motionTier = appearance.motionTier,
                backdropMode = appearance.backdropMode,
                customKey = backdropRevision,
            )
            // 内容铺满整屏，导航条与迷你条都浮在它上面；导航条不再把列表拦腰裁断。
            val homeBottomPadding = navInset + NavBarMetrics.margin + NavBarMetrics.height + Space.x2 +
                if (current != null) MiniPlayerMetrics.height + MiniPlayerMetrics.bottomGap else 0.dp
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalHomeBottomPadding provides homeBottomPadding) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // 内容铺到状态栏下面（全屏）：顶部安全区由各页面自己让出，
                        // 列表滚动时可以真的从状态栏后面滑过去，背景也不再被裁掉一条。
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                ) {
                    // 三个 tab 的内容抽成一个 lambda，好让上面那层"翻"能套在它外面
                    val tabBody: @Composable (HomeTab) -> Unit = { t ->
                        when (t) {
                            HomeTab.HOME -> NeteaseHomeScreen(
                                currentId = current?.id,
                                state = neteaseHomeState,
                                tier = appearance.motionTier,
                                onPlay = { list, idx ->
                                    player.playAll(list, idx)
                                    openPlayer(null)
                                },
                                onSearch = {
                                    searchOnline = true
                                    tab = HomeTab.SEARCH
                                },
                                modifier = Modifier.fillMaxSize(),
                            )

                            HomeTab.LIBRARY -> PlaylistsScreen(
                                tracks = orderedTracks,
                                currentId = current?.id,
                                favoriteIds = favoriteIds,
                                onToggleFavorite = toggleTrackFavorite,
                                onSetFavorite = setFavoriteBatch,
                                onPlayTracks = playTracks,
                                onPlayOnline = { list, idx ->
                                    player.playAll(list, idx)
                                    openPlayer(null)
                                },
                                shelfVersion = shelfVersion,
                                onShelfChanged = { shelfVersion++ },
                                onRemoveFromLibrary = removeFromLibrary,
                                onSearch = {
                                    searchOnline = false
                                    tab = HomeTab.SEARCH
                                },
                                tier = appearance.motionTier,
                                modifier = Modifier.fillMaxSize(),
                            )

                            HomeTab.SEARCH -> SearchScreen(
                                tracks = orderedTracks,
                                currentId = current?.id,
                                initialSource = if (searchOnline) 1 else 0,
                                favoriteIds = favoriteIds,
                                onToggleFavorite = toggleTrackFavorite,
                                onBack = { tab = if (searchOnline) HomeTab.HOME else HomeTab.LIBRARY },
                                sharedScope = this@SharedTransitionLayout,
                                avScope = this@AnimatedContent,
                                onPlay = { idx, rect ->
                                    player.playAll(orderedTracks, idx)
                                    openPlayer(rect)
                                },
                                onPlayOnline = { list, idx, rect ->
                                    player.playAll(list, idx)
                                    openPlayer(rect)
                                },
                            )

                            HomeTab.SETTINGS -> SettingsScreen(
                                appearance = appearance,
                                songCount = tracks.size,
                                scanning = scanning,
                                version = BuildConfig.VERSION_NAME,
                                backdropMode = appearance.backdropMode,
                                backdropCustom = AppBackdrop.exists(context),
                                onBackdropMode = { mode ->
                                    scope.launch { settings.setBackdropMode(mode) }
                                },
                                onPickBackdrop = { backdropPicker.launch(arrayOf("image/*")) },
                                onClearBackdrop = {
                                    AppBackdrop.clear(context)
                                    backdropRevision++
                                    scope.launch { settings.setBackdropMode(BackdropMode.ROTATION) }
                                },
                                onRescan = rescan,
                                onImport = { picker.launch(arrayOf("audio/*")) },
                                onCheckUpdate = checkUpdate,
                                updateState = updateState,
                                onRadius = { dp -> scope.launch { settings.setRadius(dp) } },
                                onSpec2025 = { on -> scope.launch { settings.setSpec2025(on) } },
                                onDark = { on -> scope.launch { settings.setDark(on) } },
                                onWallpaperMonet = { on -> scope.launch { settings.setMonet(on) } },
                                onCoverSeed = { on -> scope.launch { settings.setCoverSeed(on) } },
                                onTier = { tier -> scope.launch { settings.setTier(tier) } },
                                onLyricKaraoke = { on -> scope.launch { settings.setLyricKaraoke(on) } },
                                onPlayerAnimation = { style ->
                                    scope.launch { settings.setPlayerAnimation(style) }
                                },
                                onSeekBarStyle = { style ->
                                    scope.launch { settings.setSeekBarStyle(style) }
                                },
                                onQuality = { q -> scope.launch { settings.setQuality(q) } },
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            // M3E top-level fade-through：旧页快速淡出，新页带轻微缩放与弹簧淡入。
                            // 长按拖动导航栏时连续切换也是同一套运动，不再硬切。
                            (
                                fadeIn(ms.defaultEffectsSpec()) +
                                    if (calm) {
                                        androidx.compose.animation.EnterTransition.None
                                    } else {
                                        scaleIn(
                                            animationSpec = ms.defaultSpatialSpec(),
                                            initialScale = 0.94f,
                                        )
                                    }
                                ) togetherWith fadeOut(ms.fastEffectsSpec())
                        },
                        label = "tab",
                    ) { t -> tabBody(t) }
                }
                }

            // 迷你条独立于导航栏：它是覆盖层，悬浮在导航条上方。
            val miniVisible = current != null && !showPlayer
            androidx.compose.animation.AnimatedVisibility(
                visible = miniVisible,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = MiniPlayerMetrics.navBarHeight + navInset +
                            MiniPlayerMetrics.bottomGap
                    ),
                // mini player 是局部浮层（不是全屏）：用 default 速度，不用 slow。
                // 专辑页飞回时，封面已经落在 mini 的位置；这一下只淡入，不再从底部滑上来。
                enter = when {
                    coverDismissed -> fadeIn(ms.defaultEffectsSpec())
                    full -> fadeIn(ms.defaultEffectsSpec()) +
                        slideInVertically(ms.defaultSpatialSpec()) { it }
                    calm -> fadeIn(ms.defaultEffectsSpec())
                    else -> fadeIn(ms.defaultEffectsSpec()) +
                        slideInVertically(ms.defaultSpatialSpec()) { it }
                },
                exit = when {
                    full -> fadeOut(ms.fastEffectsSpec()) +
                        slideOutVertically(ms.fastSpatialSpec()) { it / 2 }
                    calm -> fadeOut(ms.fastEffectsSpec())
                    else -> fadeOut(ms.fastEffectsSpec()) +
                        slideOutVertically(ms.fastSpatialSpec()) { it / 2 }
                },
            ) {
                val t = current
                if (t != null) {
                    MiniPlayer(
                        track = t,
                        playing = isPlaying,
                        scheme = miniScheme,
                        expandProgress = expandProgress,
                        expandRangePx = expandRangePx,
                        onExpandStart = expandBegin,
                        onExpandDrag = expandBy,
                        onExpandEnd = expandEnd,
                        onOpen = { openPlayer(null) },
                        onPlayPause = { player.playPause() },
                        lively = lively,
                        progress = miniProgress,
                        onPrev = { player.prev() },
                        onNext = { player.next() },
                        // 从迷你条点开时，封面走官方 container transform；
                        // 手指拖开的路径已经自己做了容器形变，不再叠 sharedBounds。
                        sharedScope = if (
                            playOrigin == null && !playerNoShared && !coverDismissed
                        ) this@SharedTransitionLayout else null,
                        avScope = if (
                            playOrigin == null && !playerNoShared && !coverDismissed
                        ) this@AnimatedContent else null,
                    )
                }
            }

            // 悬浮导航条：列表铺在它后面，不再被一条方形的通栏底栏裁断。
            MonetBottomBar(
                tab = tab,
                onSelect = { tab = it },
                lively = appearance.playerAnimation == PlayerAnimationStyle.LIVELY,
                modifier = Modifier
                    .align(Alignment.BottomCenter),
            )

            // 手指上拖时，在这层画出真正随进度生长的剪裁窗口。
            // 播放页内容也在这里预组合：到顶以后直接切分支，第一帧和展开的最后一帧一致。
            val overlayTrack = current
            if (expanding && overlayTrack != null) {
                PlayerExpandOverlay(
                    progress = { expandProgress.floatValue },
                    miniScheme = miniScheme,
                    player = {
                        PlayerHost(
                            uiState = uiState,
                            lyricUi = shownLyric,
                            useCoverSeed = appearance.coverAsSeed,
                            spec2025 = appearance.spec2025,
                            tier = appearance.motionTier,
                            lyricKaraoke = appearance.lyricKaraoke,
                            playerAnimation = appearance.playerAnimation,
                            seekBarStyle = appearance.seekBarStyle,
                            onPlayPause = { player.playPause() },
                            onNext = { player.next() },
                            onPrev = { player.prev() },
                            onSeek = { player.seekTo(it) },
                            onSetPlayMode = { player.setPlayMode(it) },
                            onSelectIndex = { idx -> player.playAt(player.ui.value.queue, idx) },
                            onBack = closePlayer,
                            onBackFromCover = closePlayerFromCover,
                            favorite = overlayTrack.id in favoriteIds,
                            onToggleFavorite = toggleFavorite,
                            onRemoveQueue = { index -> player.removeQueueItem(index) },
                            onMoveQueue = { from, to -> player.moveQueueItem(from, to) },
                            landscapeMode = landscapeMode,
                            onToggleLandscape = toggleLandscape,
                            origin = null,
                            visible = true,
                            sharedScope = null,
                            avScope = null,
                        )
                    },
                    mini = {
                        MiniPlayerSurface(
                            track = overlayTrack,
                            playing = isPlaying,
                            scheme = miniScheme,
                            onPlayPause = { player.playPause() },
                            lively = lively,
                            progress = miniProgress,
                            onPrev = { player.prev() },
                            onNext = { player.next() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                    expandRangePx = expandRangePx,
                    onExpandStart = expandBegin,
                    onExpandDrag = expandBy,
                    onExpandEnd = expandEnd,
                )
            }
        }

            // 启动页：MD3E 形变指示器，扫完曲库淡出
            SplashOverlay(visible = !booted)

            }
                } else {
                    // 播放页：把这一支的 AnimatedVisibilityScope 和外层的 SharedTransitionScope
                    // 一起交给它，封面才能和曲库卡片上那块变成同一个共享元素。
                    val pageScope = this
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface)
                            .zIndex(1f)
                    ) {
                        if (current != null) {
                            key(playerSession) {
                            PlayerHost(
                                uiState = uiState,
                                lyricUi = shownLyric,
                                useCoverSeed = appearance.coverAsSeed,
                                spec2025 = appearance.spec2025,
                                tier = appearance.motionTier,
                                lyricKaraoke = appearance.lyricKaraoke,
                                playerAnimation = appearance.playerAnimation,
                                seekBarStyle = appearance.seekBarStyle,
                                onPlayPause = { player.playPause() },
                                onNext = { player.next() },
                                onPrev = { player.prev() },
                                onSeek = { player.seekTo(it) },
                                onSetPlayMode = { player.setPlayMode(it) },
                                onSelectIndex = { idx -> player.playAt(player.ui.value.queue, idx) },
                                onBack = closePlayer,
                                onBackFromCover = closePlayerFromCover,
                                favorite = current?.id?.let { it in favoriteIds } == true,
                                onToggleFavorite = toggleFavorite,
                                onRemoveQueue = { index -> player.removeQueueItem(index) },
                                onMoveQueue = { from, to -> player.moveQueueItem(from, to) },
                                landscapeMode = landscapeMode,
                                onToggleLandscape = toggleLandscape,
                                origin = playOrigin,
                                visible = showPlayer,
                                sharedScope = if (playerNoShared) null else this@SharedTransitionLayout,
                                avScope = pageScope,
                            )
                            }
                        }
                    }
                }
            }
        }

        UpdateDialog(
            state = updateState,
            onDismiss = {
                if (updateState !is UpdateUiState.Downloading) {
                    updateState = UpdateUiState.Idle
                }
            },
            onDownload = downloadUpdate,
            onInstall = installUpdate,
            onOpenRelease = openReleasePage,
        )
    }

    // 沉浸模式：默认随机播放（这个模式里没有模式切换键）
    LaunchedEffect(appearance.motionTier) {
        if (appearance.motionTier == MotionTier.IMMERSIVE) player.setPlayMode(1)
    }

    // 曲库加载完就把每首歌的封面种子和色板预先算好、落盘：
    // 点开任意一首时第一帧就是封面色，不会先闪系统/应用主题色再变。
    LaunchedEffect(booted, tracks, appearance.dark, appearance.spec2025) {
        if (!booted) return@LaunchedEffect
        val dark = appearance.dark
        val spec = appearance.spec2025
        withContext(Dispatchers.Default) {
            for (t in tracks) {
                CoverSeeds.ensure(context, t) ?: continue
                SchemeCache.warm(context, t, dark, spec)
            }
        }
    }

    // 卡死看门狗：坏文件不一定报错，只是永远"准备中"。缓冲超过 8 秒就当放不出来，
    // 标记这首坏掉、跳下一首——不然用户看到的就是"一直缓存中，切歌也没用"。
    LaunchedEffect(current?.id) {
        var stuck = 0L
        while (true) {
            delay(1000)
            val st = player.ui.value
            if (st.buffering) {
                stuck += 1000
                if (stuck >= 8000) {
                    stuck = 0
                    player.skipBroken("读取超时")
                }
            } else {
                stuck = 0
            }
        }
    }

    // 进度心跳：只有播放时才跑；publish() 会刷新 positionMs，
    // 歌词行由下面的 derivedStateOf 从 ui.positionMs 直接算，
    // 不再用 LaunchedEffect 去 key positionMs（那样根本不会重触发）。
    LaunchedEffect(isPlaying, current?.id) {
        while (player.ui.value.isPlaying) {
            player.publish()
            delay(220)
        }
        player.publish()
    }

    // 歌词和封面分成两条独立的 LaunchedEffect：
    // 之前歌词要排在"大封面 + 前后两首封面"下载/解码后面，在线封面一慢，歌词就迟迟不出现。
    LaunchedEffect(current?.id) {
        val t = current ?: return@LaunchedEffect
        if (t.sourceId == NeteaseClient.SOURCE_ID) {
            lyricUi = LyricUi()
            // NeteaseClient 自己有内存缓存：切回来是瞬间命中
            val l = withContext(Dispatchers.IO) {
                runCatching { t.onlineId?.let { NeteaseClient.lyric(it) } }.getOrNull()
            }
            if (l != null) lyricUi = LyricUi(lyric = l)
            // 顺手预热前后两首的歌词；只写缓存，不碰当前界面状态
            val i = tracks.indexOfFirst { it.id == t.id }
            if (i >= 0) {
                launch {
                    withContext(Dispatchers.IO) {
                        listOfNotNull(tracks.getOrNull(i + 1), tracks.getOrNull(i - 1))
                            .filter { it.sourceId == NeteaseClient.SOURCE_ID }
                            .forEach { n ->
                                runCatching { n.onlineId?.let { NeteaseClient.lyric(it) } }
                            }
                    }
                }
            }
        } else {
            // 顺序：内嵌/同目录 .lrc（本地就有，最快也最准）→ 上次联网缓存 → 空
            lyricUi = withContext(Dispatchers.IO) {
                val local = runCatching {
                    top.yg.monetplayer.fill.LyricSource.local(context, t)
                }.getOrNull()
                LyricUi(lyric = local ?: filler.lyricCached(t) ?: Lyric.EMPTY)
            }
            launch {
                if (!permissionGranted()) return@launch
                val l = withContext(Dispatchers.IO) {
                    runCatching { filler.fetchLyric(t) }.getOrNull()
                }
                if (l != null && lyricUi.lyric.lines.isEmpty()) {
                    lyricUi = lyricUi.copy(lyric = l)
                }
            }
        }
    }
    // 封面预热单独跑，不挡歌词
    LaunchedEffect(current?.id) {
        val t = current ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            TrackCovers.loadLarge(context, t)
            val i = tracks.indexOfFirst { it.id == t.id }
            if (i >= 0) {
                listOfNotNull(
                    tracks.getOrNull(i + 1),
                    tracks.getOrNull(i - 1),
                ).forEach { TrackCovers.loadLarge(context, it) }
            }
            CoverSeeds.ensure(context, t)?.let { CoverSeeds.put(t.id, it) }
        }
    }
}


/**
 * 播放页的独立重组作用域：只有这里读 uiState.value（每 220ms 的进度心跳只重组这一支），
 * HomeView / 曲库那一支不受影响。
 */
@Composable
private fun PlayerHost(
    uiState: androidx.compose.runtime.State<top.yg.monetplayer.playback.PlaybackUi>,
    lyricUi: LyricUi,
    useCoverSeed: Boolean,
    spec2025: Boolean,
    tier: MotionTier,
    lyricKaraoke: Boolean,
    playerAnimation: PlayerAnimationStyle,
    seekBarStyle: SeekBarStyle,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onSetPlayMode: (Int) -> Unit,
    onSelectIndex: (Int) -> Unit,
    onBack: () -> Unit,
    onBackFromCover: () -> Unit,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onRemoveQueue: (Int) -> Unit,
    onMoveQueue: (Int, Int) -> Unit,
    landscapeMode: Boolean,
    onToggleLandscape: () -> Unit,
    origin: androidx.compose.ui.geometry.Rect?,
    visible: Boolean,
    sharedScope: androidx.compose.animation.SharedTransitionScope?,
    avScope: androidx.compose.animation.AnimatedVisibilityScope?,
) {
    val ui = uiState.value
    if (ui.current == null) return
    PlayerScreen(
        ui = ui,
        lyricUi = lyricUi,
        // 队列的权威在 PlaybackController：加入/移除/重排之后这里必须看到同一份。
        queue = ui.queue,
        useCoverSeed = useCoverSeed,
        spec2025 = spec2025,
        tier = tier,
        lyricKaraoke = lyricKaraoke,
        playerAnimation = playerAnimation,
        seekBarStyle = seekBarStyle,
        onPlayPause = onPlayPause,
        onNext = onNext,
        onPrev = onPrev,
        onSeek = onSeek,
        onSetPlayMode = onSetPlayMode,
        onSelectIndex = onSelectIndex,
        onBack = onBack,
        onBackFromCover = onBackFromCover,
        favorite = favorite,
        onToggleFavorite = onToggleFavorite,
        onRemoveQueue = onRemoveQueue,
        onMoveQueue = onMoveQueue,
        landscapeMode = landscapeMode,
        onToggleLandscape = onToggleLandscape,
        origin = origin,
        visible = visible,
        sharedScope = sharedScope,
        avScope = avScope,
    )
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
