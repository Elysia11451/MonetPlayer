package top.yg.monetplayer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import top.yg.monetplayer.ui.MotionTier
import top.yg.monetplayer.ui.PlayerAnimationStyle
import top.yg.monetplayer.ui.RadiusSteps
import top.yg.monetplayer.ui.SeekBarStyle
import top.yg.monetplayer.netease.NeteaseQuality
import top.yg.monetplayer.netease.PlaybackQualityPrefs

/**
 * 外观设置。全部落在 App 私有 Preferences，不写外部存储。
 *
 * motionTier 默认 FULL：用户要的就是 expressive 观感；
 * 若装机后掉帧，设置里切「沉浸」即可，不需要重新出包。
 */
data class Appearance(
    /** 全局形状圆角（dp），只允许用官方 M3 十档里的 4/8/12/16/20/28/32/48。 */
    val cardRadius: Int,
    /** true = Material Color Utilities 2025 光谱（更艳），false = 2021（更克制）。 */
    val spec2025: Boolean,
    val useWallpaperMonet: Boolean,
    /** true = 封面主色优先于壁纸 Monet */
    val coverAsSeed: Boolean,
    val dark: Boolean,
    val motionTier: MotionTier,
    /** true = 用逐字歌词渲染引擎（Accompanist Lyrics UI，Apache-2.0）；false = 旧版逐行渲染。 */
    val lyricKaraoke: Boolean,
    /** 在线歌曲默认音质；不可用时由客户端逐级回落。 */
    val quality: NeteaseQuality,
    /** true = 本地歌曲自动联网补全歌词（会把歌名、艺人、时长发给 lrclib）。 */
    val onlineFill: Boolean,
    /** 播放页动画设计；默认保留原来的简洁播放页。 */
    val playerAnimation: PlayerAnimationStyle,
    /** 经典播放页的进度条样式；默认保留原来的直线滑块。 */
    val seekBarStyle: SeekBarStyle,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {

    init {
        PlaybackQualityPrefs.init(context)
    }

    val appearance: Flow<Appearance> = context.dataStore.data.map { p ->
        Appearance(
            cardRadius = RadiusSteps.snap(p[K_RADIUS] ?: 12),
            spec2025 = p[K_SPEC25] ?: true,
            // 默认跟随系统壁纸：应用背景已经是模糊壁纸，配色一起跟着走才是一个整体。
            useWallpaperMonet = p[K_MONET] ?: true,
            // 默认跟随封面：播放页取色必须能看出是"这首歌的颜色"
            coverAsSeed = p[K_SEED] ?: true,
            dark = p[K_DARK] ?: true,
            motionTier = runCatching {
                val raw = p[K_TIER] ?: MotionTier.FULL.name
                MotionTier.valueOf(if (raw == "CALM") "IMMERSIVE" else raw)
            }.getOrDefault(MotionTier.FULL),
            lyricKaraoke = p[K_KARAOKE] ?: true,
            quality = NeteaseQuality.fromKey(p[K_QUALITY]),
            onlineFill = p[K_ONLINE_FILL] ?: true,
            playerAnimation = runCatching {
                PlayerAnimationStyle.valueOf(p[K_PLAYER_ANIMATION] ?: PlayerAnimationStyle.CLASSIC.name)
            }.getOrDefault(PlayerAnimationStyle.CLASSIC),
            seekBarStyle = runCatching {
                SeekBarStyle.valueOf(p[K_SEEKBAR] ?: SeekBarStyle.STANDARD.name)
            }.getOrDefault(SeekBarStyle.STANDARD),
        )
    }

    val librarySort: Flow<LibrarySort> = context.dataStore.data.map { p ->
        runCatching {
            LibrarySort.valueOf(p[K_SORT] ?: LibrarySort.TITLE.name)
        }.getOrDefault(LibrarySort.TITLE)
    }

    suspend fun setSpec2025(on: Boolean) = context.dataStore.edit { it[K_SPEC25] = on }

    suspend fun setRadius(dp: Int) = context.dataStore.edit { it[K_RADIUS] = dp }

    suspend fun setMonet(on: Boolean) = context.dataStore.edit { it[K_MONET] = on }
    suspend fun setDark(on: Boolean) = context.dataStore.edit { it[K_DARK] = on }
    suspend fun setCoverSeed(on: Boolean) = context.dataStore.edit { it[K_SEED] = on }
    suspend fun setTier(tier: MotionTier) = context.dataStore.edit { it[K_TIER] = tier.name }
    suspend fun setLyricKaraoke(on: Boolean) = context.dataStore.edit { it[K_KARAOKE] = on }
    suspend fun setOnlineFill(on: Boolean) = context.dataStore.edit { it[K_ONLINE_FILL] = on }
    suspend fun setPlayerAnimation(style: PlayerAnimationStyle) =
        context.dataStore.edit { it[K_PLAYER_ANIMATION] = style.name }
    suspend fun setSeekBarStyle(style: SeekBarStyle) =
        context.dataStore.edit { it[K_SEEKBAR] = style.name }
    suspend fun setLibrarySort(sort: LibrarySort) = context.dataStore.edit { it[K_SORT] = sort.name }
    suspend fun setQuality(quality: NeteaseQuality) {
        PlaybackQualityPrefs.save(context, quality)
        context.dataStore.edit { it[K_QUALITY] = quality.key }
    }

    private companion object {
        val K_RADIUS = androidx.datastore.preferences.core.intPreferencesKey("card_radius")
        val K_SPEC25 = booleanPreferencesKey("spec_2025")
        val K_MONET = booleanPreferencesKey("wallpaper_monet")
        val K_SEED = booleanPreferencesKey("cover_seed")
        val K_DARK = booleanPreferencesKey("dark")
        val K_TIER = stringPreferencesKey("motion_tier")
        val K_KARAOKE = booleanPreferencesKey("lyric_karaoke")
        val K_ONLINE_FILL = booleanPreferencesKey("online_fill")
        val K_PLAYER_ANIMATION = stringPreferencesKey("player_animation")
        val K_SEEKBAR = stringPreferencesKey("seekbar_style")
        val K_SORT = stringPreferencesKey("library_sort")
        val K_QUALITY = stringPreferencesKey("quality")
    }
}
