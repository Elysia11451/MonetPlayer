package top.yg.monetplayer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import top.yg.monetplayer.data.SettingsStore
import top.yg.monetplayer.fill.MetadataFiller
import top.yg.monetplayer.playback.PlaybackController
import top.yg.monetplayer.source.LibraryRepository
import top.yg.monetplayer.ui.HomeView

/**
 * 只有壳：生命周期、权限、依赖。
 *
 * 界面整体在 ui/Home.kt。之前把这些全塞在这一个类里，类体大到几十个内部 lambda，
 * 结果 dex 阶段整个 MainActivity 类被丢掉（运行时 ClassNotFoundException）。
 * 拆开之后每个类都小而明确，这条路也不会再踩。
 */
class MainActivity : ComponentActivity() {

    private lateinit var settings: SettingsStore
    private lateinit var library: LibraryRepository
    private lateinit var player: PlaybackController
    private lateinit var filler: MetadataFiller

    /**
     * 请求这块屏幕能给的最高刷新率。
     *
     * 系统默认按省电给帧率：App 不表态通常只拿到 60，有的机型静止时还会掉到 30。
     * 两个地方都要表态：
     * 1) `preferredDisplayModeId` 指定分辨率/刷新率组合里最高的那一档（最可靠，老系统也认）；
     * 2) `preferredRefreshRate` 作为浮点帧率的兜底。
     *
     * `Window#setFrameRate` 是系统内部接口，应用侧拿不到，所以这里不用它；
     * 上面两条已经足够让 SurfaceFlinger 选到高刷模式。
     */
    private fun requestHighestFrameRate() {
        runCatching {
            val modes = windowManager.defaultDisplay.supportedModes
            if (modes.isEmpty()) return
            // 同时有多种分辨率时，最高刷新率那一档可能是低分辨率；
            // 先保住最高分辨率，再在它里面挑最高刷新率。
            val bestResolution = modes.maxOf {
                it.physicalWidth.toLong() * it.physicalHeight.toLong()
            }
            val best = modes
                .filter {
                    it.physicalWidth.toLong() * it.physicalHeight.toLong() == bestResolution
                }
                .maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply {
                preferredRefreshRate = best.refreshRate
                preferredDisplayModeId = best.modeId
            }
        }
    }

    private val askPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) { /* HomeView 的 LaunchedEffect 会读到权限并扫描 */ }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestHighestFrameRate()
        settings = SettingsStore(this)
        library = LibraryRepository(this)
        player = PlaybackController(this)
        filler = MetadataFiller(this)

        if (!hasAudioPermission()) askPermission.launch(audioPermission())

        setContent {
            HomeView(
                settings = settings,
                library = library,
                player = player,
                filler = filler,
                permissionGranted = ::hasAudioPermission,
                readEmbeddedCover = ::embeddedCover,
                scope = lifecycleScope,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        MonetTrace.log("activity:onStart")
        lifecycleScope.launch { player.connect() }
    }

    override fun onStop() {
        MonetTrace.log("activity:onStop")
        super.onStop()
        // 不在这里释放 MediaController：队列操作要跟着服务继续工作；
        // 真正的释放放到 onDestroy。
    }

    override fun onDestroy() {
        MonetTrace.log("activity:onDestroy finishing=$isFinishing")
        player.disconnect()
        super.onDestroy()
    }

    private fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, audioPermission()) ==
            PackageManager.PERMISSION_GRANTED

    /** 读音频文件内嵌封面，读不到返回 null。 */
    private fun embeddedCover(path: String?): Bitmap? {
        if (path == null) return null
        var r: MediaMetadataRetriever? = null
        return runCatching {
            r = MediaMetadataRetriever()
            r.setDataSource(path)
            r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }.getOrNull().also { runCatching { r?.close() } }
    }
}
