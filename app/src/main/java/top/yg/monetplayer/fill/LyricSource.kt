package top.yg.monetplayer.fill

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yg.monetplayer.model.Lyric
import top.yg.monetplayer.model.LyricLine
import top.yg.monetplayer.model.Track
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 本地歌词来源。
 *
 * 之前歌词只有一条路：lrclib 在线搜。没网、搜不到、或者歌名被标签改过，就是"暂无歌词"。
 * 但本地文件里其实已经带着词了——只是没人去读。
 *
 * 这里按可用性从高到低找三处（参考 Neiro / Halcyon 的顺序，读法自己写，不搬它们的代码）：
 * 1. 同目录同名外挂文件：`歌.lrc`、`歌.LRC`；译文另放 `歌.zh.lrc`；
 * 2. 内嵌歌词：MP3 的 ID3v2 `USLT`（还有 `SYLT` 就不碰了，格式重且少见）、FLAC 的 VorbisComment；
 * 3. 放弃，交给上层去联网。
 *
 * 编码：先严格 UTF-8，失败再按 GBK 读——国内导出的 LRC 有一大半是 GBK。
 */
object LyricSource {

    suspend fun local(context: Context, track: Track): Lyric? = withContext(Dispatchers.IO) {
        sidecar(track) ?: embedded(track)
    }

    /* ------------------------------ 外挂文件 ------------------------------ */

    private fun sidecar(track: Track): Lyric? {
        val path = track.filePath ?: return null
        val audio = File(path)
        val dir = audio.parentFile ?: return null
        val base = audio.nameWithoutExtension

        val main = listOf("$base.lrc", "$base.LRC", "$base.Lrc")
            .map { File(dir, it) }
            .firstOrNull { it.isFile && it.length() > 0 }
            ?: return null

        val text = readText(main) ?: return null
        if (text.isBlank()) return null
        val lyric = MetadataFiller.parseLrc(text)

        // 译文文件：`歌.zh.lrc` / `歌.trans.lrc`，按时间戳贴回正文
        val extra = listOf("$base.zh.lrc", "$base.trans.lrc", "$base.zh.LRC")
            .map { File(dir, it) }
            .firstOrNull { it.isFile && it.length() > 0 }
        if (extra == null) return lyric

        val second = readText(extra)?.let { MetadataFiller.parseLrc(it) } ?: return lyric
        val byTime = second.lines.associate { (it.timeMs ?: -1L) to it.text }
        if (byTime.isEmpty()) return lyric
        return Lyric(
            lyric.lines.map { l ->
                if (l.translation.isNullOrBlank()) {
                    val t = byTime[l.timeMs ?: -1L]?.takeIf { it.isNotBlank() && it != l.text }
                    if (t != null) l.copy(translation = t) else l
                } else l
            }
        )
    }

    /** 严格 UTF-8 优先，坏了再 GBK；带 BOM 的去掉 BOM。 */
    private fun readText(file: File): String? = runCatching {
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return null
        decodeStrict(bytes, Charsets.UTF_8)
            ?: decodeStrict(bytes, Charset.forName("GBK"))
            ?: String(bytes, Charsets.UTF_8)
    }.getOrNull()?.trimStart('\uFEFF')?.trim()

    private fun decodeStrict(bytes: ByteArray, cs: Charset): String? = runCatching {
        cs.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()

    /* ------------------------------ 内嵌歌词 ------------------------------ */

    private fun embedded(track: Track): Lyric? {
        val path = track.filePath ?: return null
        val file = File(path)
        if (!file.isFile) return null
        // 标签在内嵌图片后面也不奇怪，但 2MB 足够覆盖绝大多数 ID3/FLAC 头
        val head = runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(2 * 1024 * 1024)
                var read = 0
                while (read < buf.size) {
                    val n = input.read(buf, read, buf.size - read)
                    if (n <= 0) break
                    read += n
                }
                buf.copyOf(read)
            }
        }.getOrNull() ?: return null
        if (head.size < 16) return null

        val text = when {
            head.startsWith("ID3") -> id3Uslt(head)
            head.startsWith("fLaC") -> flacComment(head)
            else -> null
        } ?: return null
        if (text.isBlank()) return null
        val lyric = MetadataFiller.parseLrc(text)
        return lyric.takeIf { it.lines.isNotEmpty() }
    }

    private fun ByteArray.startsWith(tag: String): Boolean {
        if (size < tag.length) return false
        for (i in tag.indices) if (this[i] != tag[i].code.toByte()) return false
        return true
    }

    private fun beInt(b: ByteArray, off: Int, len: Int): Int {
        var v = 0
        for (i in 0 until len) v = (v shl 8) or (b[off + i].toInt() and 0xFF)
        return v
    }

    /** ID3 的 synchsafe 整数：每字节只用低 7 位。 */
    private fun synchsafe(b: ByteArray, off: Int, len: Int): Int {
        var v = 0
        for (i in 0 until len) v = (v shl 7) or (b[off + i].toInt() and 0x7F)
        return v
    }

    private fun leInt(b: ByteArray, off: Int, len: Int): Int {
        var v = 0
        for (i in len - 1 downTo 0) v = (v shl 8) or (b[off + i].toInt() and 0xFF)
        return v
    }

    /** ID3v2 的 USLT（v2.3/v2.4）与 ULT（v2.2）：只管"非同步歌词"。 */
    private fun id3Uslt(b: ByteArray): String? {
        val ver = b[3].toInt()
        val flags = b[5].toInt() and 0xFF
        val total = synchsafe(b, 6, 4)
        val end = minOf(b.size, 10 + total)
        var p = 10
        if (flags and 0x40 != 0 && p + 4 <= end) {
            val ext = synchsafe(b, p, 4)
            p += 4 + ext
        }
        val idLen = if (ver == 2) 3 else 4
        val headLen = if (ver == 2) 6 else 10

        while (p + headLen <= end) {
            val id = String(b, p, idLen, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val frameSize = when {
                ver == 2 -> beInt(b, p + 3, 3)
                ver == 4 -> synchsafe(b, p + 4, 4)
                else -> beInt(b, p + 4, 4)
            }
            val dataStart = p + headLen
            if (frameSize <= 0) break
            if ((id == "USLT" || id == "ULT") && dataStart + 4 <= end) {
                val enc = b[dataStart].toInt() and 0xFF
                var q = dataStart + 4 // enc(1) + lang(3)
                val frameEnd = minOf(end, dataStart + frameSize)
                // 跳过内容描述符（到 0 结尾；UTF-16 是两个 0）
                while (q < frameEnd) {
                    if (b[q].toInt() == 0) {
                        q += 1
                        if (enc == 1 || enc == 2) {
                            if (q < frameEnd && b[q].toInt() == 0) q += 1
                        }
                        break
                    }
                    q++
                }
                decodeId3(b, q, frameEnd, enc)?.let { return it }
            }
            p = dataStart + frameSize
        }
        return null
    }

    private fun decodeId3(b: ByteArray, from: Int, to: Int, enc: Int): String? {
        if (to <= from) return null
        val bytes = b.copyOfRange(from, to)
        return runCatching {
            when (enc) {
                1 -> String(bytes, Charsets.UTF_16) // 带 BOM
                2 -> String(bytes, Charsets.UTF_16BE)
                3 -> String(bytes, Charsets.UTF_8)
                else -> String(bytes, Charsets.ISO_8859_1)
            }.trim('\u0000', '\n', '\r', ' ')
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** FLAC 的 VorbisComment：LYRICS / UNSYNCEDLYRICS / SYNCEDLYRICS。 */
    private fun flacComment(b: ByteArray): String? {
        var p = 4
        while (p + 4 <= b.size) {
            val header = b[p].toInt() and 0xFF
            val last = header and 0x80 != 0
            val type = header and 0x7F
            val len = beInt(b, p + 1, 3)
            val start = p + 4
            if (start + len > b.size) return null
            if (type == 4) return parseVorbis(b, start, len)
            p = start + len
            if (last) break
        }
        return null
    }

    private fun parseVorbis(b: ByteArray, start: Int, len: Int): String? {
        val end = minOf(b.size, start + len)
        if (start + 4 > end) return null
        val vendorLen = leInt(b, start, 4)
        var p = start + 4 + vendorLen
        if (p + 4 > end) return null
        val count = leInt(b, p, 4)
        p += 4
        val wanted = listOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED LYRICS")
        repeat(count.coerceAtMost(512)) {
            if (p + 4 > end) return null
            val n = leInt(b, p, 4)
            p += 4
            if (n <= 0 || p + n > end) return null
            val entry = String(b, p, n, Charsets.UTF_8)
            p += n
            val eq = entry.indexOf('=')
            if (eq <= 0) return@repeat
            val key = entry.substring(0, eq).uppercase()
            if (key in wanted) {
                val v = entry.substring(eq + 1)
                if (v.isNotBlank()) return v
            }
        }
        return null
    }

    /** 供上层使用：判断一首歌本地是否已经有词（避免无谓的联网请求）。 */
    fun hasLocal(track: Track): Boolean {
        val path = track.filePath ?: return false
        val audio = File(path)
        val dir = audio.parentFile ?: return false
        val base = audio.nameWithoutExtension
        return listOf("$base.lrc", "$base.LRC", "$base.Lrc").any { File(dir, it).isFile }
    }

    /** 给播放页"来源"用的短标签（当前未在 UI 展示，保留给以后）。 */
    fun sourceOf(track: Track): String? = if (hasLocal(track)) "本地" else null
}
