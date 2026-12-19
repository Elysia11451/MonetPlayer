package top.yg.monetplayer.netease

import android.content.Context

/**
 * 网易云音乐播放音质档位。
 *
 * 顺序从高到低：选择某一档后，如果接口拿不到这一档，就自动往下一档试，
 * 一直回落到「标准」。名称与网易云客户端一致；key 直接使用官方接口的 level。
 */
enum class NeteaseQuality(
    val key: String,
    val label: String,
    val detail: String,
    val level: String,
    val br: Int,
) {
    MASTER("jymaster", "超清母带", "192kHz / 24bit", "jymaster", 999_000),
    IMMERSIVE("sky", "沉浸环绕声", "空间音频", "sky", 999_000),
    HD("jyeffect", "高清臻音", "96kHz / 24bit", "jyeffect", 999_000),
    HIRES("hires", "Hi-Res", "24bit / 96kHz", "hires", 999_000),
    LOSSLESS("lossless", "无损", "FLAC", "lossless", 999_000),
    EXHIGH("exhigh", "极高", "320kbps", "exhigh", 320_000),
    HIGHER("higher", "较高", "192kbps", "higher", 192_000),
    STANDARD("standard", "标准", "128kbps", "standard", 128_000),
    ;

    val nextLower: NeteaseQuality?
        get() = entries.getOrNull(ordinal + 1)

    companion object {
        val default: NeteaseQuality = LOSSLESS

        fun fromKey(value: String?): NeteaseQuality =
            entries.firstOrNull { it.key == value } ?: default
    }
}

/**
 * 播放器服务与界面共用的当前音质。
 *
 * DataStore 是设置页的权威；这里同步写一份 SharedPreferences，好让播放服务在
 * 没有界面、被系统重新拉起时也能立刻读到当前档位。
 */
object PlaybackQualityPrefs {
    private const val NAME = "playback_quality"
    private const val KEY = "quality"

    @Volatile
    var current: NeteaseQuality = NeteaseQuality.default
        private set

    fun init(context: Context) {
        val prefs = context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
        current = NeteaseQuality.fromKey(prefs.getString(KEY, null))
    }

    fun save(context: Context, quality: NeteaseQuality) {
        current = quality
        context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, quality.key)
            .apply()
        NeteaseClient.clearUrlCache()
    }
}
