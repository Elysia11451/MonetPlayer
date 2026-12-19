package top.yg.monetplayer.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.compose.runtime.Immutable
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.netease.NeteaseClient

/** UI 只看这个状态，不知道 Media3 的存在。 */
@Immutable
data class PlaybackUi(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    /** 0=不循环 1=列表循环 2=单曲循环 */
    val repeat: Int = 1,
    /** 上一首放了但放不出来时的说明（正常播放时为 null）。 */
    val error: String? = null,
) {
    val current: Track? get() = queue.getOrNull(index)
    /** 播放方式：0=顺序播放 1=随机播放 2=单曲循环。 */
    val playMode: Int
        get() = when {
            repeat == 2 -> 2
            shuffle -> 1
            else -> 0
        }
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/**
 * MediaController 的封装。
 * 连接是异步的：Activity 生命周期内只建一次，断开时释放。
 */
class PlaybackController(private val context: Context) {

    private val _ui = MutableStateFlow(PlaybackUi())
    val ui: StateFlow<PlaybackUi> = _ui.asStateFlow()

    /** 一次性事件（换曲后需要重新拉歌词/封面）。 */
    private val _trackChanged = Channel<Track?>(Channel.CONFLATED)
    val trackChanged: Flow<Track?> = _trackChanged.receiveAsFlow()

    private var controller: MediaController? = null
    private var lastTrackId: Long = Long.MIN_VALUE
    /** 这一次播放里已经确认放不出来的曲目：跳过它们，不要反复在同一个坑里撞。 */
    private val broken = HashSet<Long>()

    /** 换曲淡出淡入的活儿。 */
    private var fadeJob: Job? = null
    /** 曲尾预淡出（自动连播用）。和 fadeJob 分开：一个管手切，一个管自然播完。 */
    private var tailJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val cur = player.currentMediaItem?.mediaId?.toLongOrNull()
            if (cur != lastTrackId) {
                lastTrackId = cur ?: Long.MIN_VALUE
                _ui.value = _ui.value.copy(error = null)
                _trackChanged.trySend(_ui.value.queue.getOrNull(player.currentMediaItemIndex))
                // 上一首的淡出已经把它压到 ~0：新的一首接上来时抬回去，抬的过程本身也是斜坡
                if (fadeJob?.isActive != true) {
                    val from = runCatching { player.volume }.getOrDefault(1f)
                    if (from < 0.99f) fadeJob = rampVolume(player, from, 1f, 140L)
                }
                armTailFade(player)
            }
            publish(player)
        }

        /**
         * 放不出来只有两种：源读不到（文件被删/是空壳/权限丢了），或者解不出来（坏文件）。
         * 之前这里没有回调，界面就永远停在"缓冲中"，用户看到的是"缓存中"然后一直切歌。
         * 现在统一走 [skipBroken]：记下这首坏曲、明确告诉界面、自动跳下一首；全坏就停。
         */
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            skipBroken("无法播放（${error.errorCodeName}）")
        }

    }

    suspend fun connect() {
        if (controller?.isConnected == true) return
        val token = SessionToken(context, ComponentName(context, PlayerService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching {
                val c = future.get()
                controller = c
                c.addListener(listener)
                publish(c)
            }
        }, directExecutor())
    }

    fun disconnect() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    /** 用整份曲库 + 起始下标播放。 */
    // 造 MediaItem 是纯数据活，但两百首在主线程 map 一遍要几百毫秒——
    // 点歌那一下的"卡住"就是它。放后台造，造完再交给会话。
    private val builderScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var builtKey: String = ""
    private var builtItems: List<MediaItem> = emptyList()

    fun playAll(tracks: List<Track>, startAt: Int) {
        val c = controller ?: return
        // 先让界面立刻切到这首歌（current 由 queue/index 推导），动画不用等播放器
        _ui.value = _ui.value.copy(queue = tracks, index = startAt)

        val key = tracks.joinToString("|") { it.id.toString() }
        if (key == builtKey && builtItems.size == tracks.size) {
            applyQueue(c, builtItems, startAt)
            return
        }
        builderScope.launch {
            val items = withContext(Dispatchers.Default) { tracks.map { it.toMediaItem() } }
            if (items.isEmpty()) return@launch
            builtKey = key
            builtItems = items
            applyQueue(c, items, startAt)
        }
    }

    private fun applyQueue(c: MediaController, items: List<MediaItem>, startAt: Int) {
        if (items.isEmpty()) return
        c.setMediaItems(items, startAt.coerceIn(0, items.size - 1), 0L)
        c.prepare()
        c.playWhenReady = true
        publish(c)
    }

    /**
     * 直接跳到队列里的第 index 首。
     *
     * 和 [playAll] 的区别：playAll 会把整张列表重新造成 MediaItem（两百首就是两百次构建），
     * 翻封面时用它会卡一下。队列没变的时候这里只是 seekTo(index)，几十毫秒。
     */
    fun playAt(tracks: List<Track>, index: Int) {
        val c = controller ?: run { playAll(tracks, index); return }
        if (c.mediaItemCount != tracks.size) {
            playAll(tracks, index)
            return
        }
        val target = index.coerceIn(0, c.mediaItemCount - 1)
        _ui.value = _ui.value.copy(queue = tracks, index = target)
        fadeSwitch(c) {
            c.seekTo(target, 0L)
            c.playWhenReady = true
        }
        publish(c)
    }

    fun playPause() = controller?.let {
        if (it.isPlaying) {
            // 暂停也要收干净：淡出中途被打断的话，音量会停在半格
            fadeJob?.cancel()
            runCatching { it.volume = 1f }
            it.pause()
        } else {
            it.playWhenReady = true
            it.play()
            armTailFade(it)
        }
    }

    fun next() {
        val c = controller ?: return
        fadeSwitch(c) {
            c.seekToNextMediaItem()
            c.playWhenReady = true
        }
    }

    fun prev() {
        val c = controller ?: return
        // 播了两秒以上再点“上一首”= 回到本曲开头，符合国内播放器习惯
        if (c.currentPosition > 2000) {
            c.seekTo(0)
            armTailFade(c)
        } else {
            fadeSwitch(c) {
                c.seekToPreviousMediaItem()
                c.playWhenReady = true
            }
        }
    }

    fun seekTo(ms: Long) { controller?.seekTo(ms) }

    /**
     * 加入队列。队列按曲目 id 去重（同一首歌不重复排队），
     * 这样 UI 就能用 track.id 作为稳定的拖拽/动画 key。
     */
    fun addToQueue(tracks: List<Track>, next: Boolean) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        val current = _ui.value
        if (current.queue.isEmpty()) {
            playAll(tracks, 0)
            return
        }
        val existing = current.queue.map { it.id }.toSet()
        val fresh = tracks.filter { it.id !in existing }
        if (fresh.isEmpty()) return
        builderScope.launch {
            val items = withContext(Dispatchers.Default) { fresh.map { it.toMediaItem() } }
            val idx = _ui.value.index.coerceAtLeast(0)
            val insertAt = if (next) (idx + 1).coerceAtMost(c.mediaItemCount) else c.mediaItemCount
            c.addMediaItems(insertAt, items)
            val newQueue = _ui.value.queue.toMutableList().apply {
                addAll(insertAt.coerceIn(0, size), fresh)
            }
            _ui.value = _ui.value.copy(queue = newQueue)
            publish(c)
        }
    }

    /** 移出队列；当前正在播放的那首不允许从这里删。 */
    fun removeQueueItem(index: Int) {
        val c = controller ?: return
        val ui = _ui.value
        if (index !in ui.queue.indices || index == ui.index) return
        c.removeMediaItem(index)
        val nextQueue = ui.queue.toMutableList().apply { removeAt(index) }
        val nextIndex = if (index < ui.index) ui.index - 1 else ui.index
        _ui.value = ui.copy(queue = nextQueue, index = nextIndex)
        publish(c)
    }

    fun moveQueueItem(from: Int, to: Int) {
        val c = controller ?: return
        val ui = _ui.value
        if (from !in ui.queue.indices || to !in ui.queue.indices || from == to) return
        c.moveMediaItem(from, to)
        val nextQueue = ui.queue.toMutableList().apply {
            add(to, removeAt(from))
        }
        val curId = ui.current?.id
        _ui.value = ui.copy(
            queue = nextQueue,
            index = nextQueue.indexOfFirst { it.id == curId }.takeIf { it >= 0 } ?: ui.index,
        )
        publish(c)
    }

    /**
     * 当前这首放不出来：标记、报错、跳到下一首（跳的过程里不再播它）。
     * [reason] 只用于界面展示，不参与逻辑。
     */
    fun skipBroken(reason: String) {
        val c = controller ?: return
        val queue = _ui.value.queue
        val cur = queue.getOrNull(c.currentMediaItemIndex) ?: return
        broken += cur.id
        val playable = queue.count { it.id !in broken }
        if (playable <= 0) {
            c.pause()
            _ui.value = _ui.value.copy(buffering = false, error = "没有可播放的歌曲")
            return
        }
        _ui.value = _ui.value.copy(
            buffering = false,
            error = "无法播放「${cur.title}」：$reason，已跳过",
        )
        fadeSwitch(c) {
            c.seekToNextMediaItem()
            c.prepare()
            c.playWhenReady = true
        }
    }

    /**
     * 换曲一律走这条：**先淡出、换、再淡入**。
     *
     * 直接 seekToNextMediaItem 会把旧曲的 AudioTrack 从满音量一刀切断，
     * 出一个小台阶（听感就是"咔"一下）。90ms 下去、150ms 上来，人耳听不到斜坡，
     * 但那个台阶没了。音量是 Player 的软件音量，不动系统音量。
     */
    private fun fadeSwitch(c: Player, switch: () -> Unit) {
        fadeJob?.cancel()
        fadeJob = builderScope.launch {
            rampVolumeNow(c, runCatching { c.volume }.getOrDefault(1f), 0f, 90L)
            runCatching { switch() }
            rampVolumeNow(c, 0f, 1f, 150L)
            armTailFade(c)
        }
    }

    private fun rampVolume(c: Player, from: Float, to: Float, ms: Long): Job =
        builderScope.launch { rampVolumeNow(c, from, to, ms) }

    private suspend fun rampVolumeNow(c: Player, from: Float, to: Float, ms: Long) {
        val steps = (ms / 10L).coerceAtLeast(1L)
        for (i in 0..steps) {
            val v = from + (to - from) * (i.toFloat() / steps)
            runCatching { c.volume = v.coerceIn(0f, 1f) }
            delay(10L)
        }
    }

    /**
     * 曲尾预淡出：自动连播时没人去点"下一首"，所以要在最后 220ms 自己把音量推下去。
     *
     * 挂一次就够（算好还剩多久，睡到那一刻再动手），不是每 60ms 轮询一次。
     * 刚换曲时 duration 可能还是 0（还没准备好），那就等一秒再挂，最多几次。
     */
    private fun armTailFade(c: Player) {
        tailJob?.cancel()
        tailJob = builderScope.launch { scheduleTailFade(c, 3) }
    }

    private suspend fun scheduleTailFade(c: Player, retries: Int) {
        if (controller !== c) return
        if (!hasNextToPlay(c)) return
        val dur = runCatching { c.duration }.getOrDefault(0L)
        val pos = runCatching { c.currentPosition }.getOrDefault(0L)
        if (dur <= 0L) {
            if (retries > 0) {
                delay(1000L)
                scheduleTailFade(c, retries - 1)
            }
            return
        }
        val id = c.currentMediaItem?.mediaId
        val wait = dur - pos - 220L
        if (wait <= 0L) return
        delay(wait)
        if (controller !== c || !c.isPlaying) return
        if (c.currentMediaItem?.mediaId != id) return
        rampVolumeNow(c, 1f, 0f, 220L)
    }

    private fun hasNextToPlay(c: Player): Boolean {
        val count = c.mediaItemCount
        if (count <= 1) return false
        val last = c.currentMediaItemIndex >= count - 1
        return !last || c.repeatMode != Player.REPEAT_MODE_OFF
    }

    /** 卡在缓冲超过阈值：当作放不出来处理（有些坏文件不会报错，只是永远准备不好）。 */
    fun stallCheck() {
        val c = controller ?: return
        if (c.playbackState == Player.STATE_BUFFERING && c.isPlaying) return
        if (c.playbackState == Player.STATE_BUFFERING) skipBroken("读取超时")
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        publish(c)
    }

    /**
     * 单一入口设置播放方式。随机 / 单曲 / 顺序三选一，
     * 界面上的按钮只有这一个状态来源，不再分别去猜 shuffle 和 repeatMode。
     */
    fun setPlayMode(mode: Int) {
        val c = controller ?: return
        c.shuffleModeEnabled = mode == 1
        c.repeatMode = when (mode) {
            2 -> Player.REPEAT_MODE_ONE
            1 -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        publish(c)
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        publish(c)
    }

    fun publish(p: Player? = controller) {
        p ?: return
        val cur = p.currentMediaItemIndex
        _ui.value = _ui.value.copy(
            index = cur,
            isPlaying = p.isPlaying,
            positionMs = p.currentPosition.coerceAtLeast(0L),
            durationMs = if (p.duration > 0) p.duration else _ui.value.queue.getOrNull(cur)?.durationMs ?: 0L,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
        )
    }

    private fun Track.toMediaItem(): MediaItem {
        val uri: Uri = when {
            sourceId == NeteaseClient.SOURCE_ID && onlineId != null ->
                Uri.Builder().scheme("netease").authority("song")
                    .appendPath(onlineId.toString()).build()
            contentUri != null -> contentUri
            filePath != null -> filePath.toUri()
            else -> Uri.EMPTY
        }
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .apply {
                        val art = when {
                            sourceId == NeteaseClient.SOURCE_ID && !artworkUrl.isNullOrBlank() ->
                                artworkUrl.toUri()
                            filePath != null -> ArtworkProvider.uri(context, filePath)
                            contentUri != null -> ArtworkProvider.uri(context, contentUri.toString())
                            else -> null
                        }
                        if (art != null) setArtworkUri(art)
                    }
                    .build()
            )
            .build()
    }

    private fun directExecutor() = java.util.concurrent.Executor { it.run() }
}
