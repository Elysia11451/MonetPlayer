package top.yg.monetplayer.playback
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import top.yg.monetplayer.netease.NeteaseClient
import top.yg.monetplayer.netease.PlaybackQualityPrefs
class PlayerService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    override fun onCreate() {
        super.onCreate()
        PlaybackQualityPrefs.init(this)
        // 音频焦点/拔出耳机自动暂停/CPU 唤醒都交给 ExoPlayer 的官方策略，
        // 不再靠界面层猜"现在有没有别的应用在放声音"。
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        // 在线曲目用 netease://song/<id> 占位，真正地址在加载线程里现取，
        // 队列和下一首切歌不用提前把所有 URL 都请求一遍。
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
            .setAllowCrossProtocolRedirects(true)
        // 在线音频走 Media3 的磁盘缓存（512MB LRU），设置页可以查看和清理。
        val cachedHttp = CacheDataSource.Factory()
            .setCache(MusicCache.open(this))
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // 上游必须是 DefaultDataSource：它按 scheme 分流，本地 content:// 和 file://
        // 走文件数据源，http/https 才交给上面配好 UA 的 HTTP 数据源。
        // 之前直接用 DefaultHttpDataSource 当上游，本地歌曲会被判成不支持 scheme，
        // 于是点歌就报"无法播放"并一路跳歌。
        val resolving = ResolvingDataSource.Factory(
            DefaultDataSource.Factory(this, cachedHttp)
        ) { spec ->
            if (spec.uri.scheme == "netease") {
                val id = spec.uri.lastPathSegment?.toLongOrNull()
                    ?: throw java.io.IOException("无效的在线曲目")
                spec.withUri(Uri.parse(NeteaseClient.resolveUrl(id)))
            } else {
                spec
            }
        }
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .also { session = MediaSession.Builder(this, it).build() }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session
    override fun onTaskRemoved(rootIntent: android.content.Intent?) {}
    override fun onDestroy() {
        session?.release(); player?.release(); session = null; player = null
        MusicCache.close()
        super.onDestroy()
    }
}
