package top.yg.monetplayer.fill

import android.icu.text.Transliterator

/**
 * 繁 → 简。
 *
 * lrclib 的中文歌词大量是繁体（孙燕姿这类港台歌手的条目基本只有繁体版本），
 * 直接显示就和曲名对不上。这里用系统自带的 ICU 音译表做转换，
 * 不走网络、不引额外词典；拿不到该转换器时原样返回，绝不吞词。
 */
object Hanzi {

    private val converter: Transliterator? by lazy {
        // Android 的 ICU 里这个表的正式 id 是 Traditional-Simplified，
        // 个别机型只认脚本名，所以两条都试一次
        runCatching { Transliterator.getInstance("Traditional-Simplified") }.getOrNull()
            ?: runCatching { Transliterator.getInstance("Hant-Hans") }.getOrNull()
    }

    fun simplified(text: String): String {
        if (text.isEmpty()) return text
        val t = converter ?: return text
        return runCatching { t.transliterate(text) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: text
    }
}
