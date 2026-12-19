package top.yg.monetplayer.ui

import android.graphics.Color as AndroidColor
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.themeColorOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yg.monetplayer.model.Track

/**
 * 每首歌的取色。
 *
 * 三件事必须成立，否则切歌时画面会"先掉回应用主题色、过一会儿才变成封面色"：
 * 1) 种子色**按曲目缓存**，切回去立刻就是对的颜色；
 * 2) 缓存里没有时先用标题派生的兜底色顶上，绝不留白；
 * 3) 真正的 HCT 色板在 Default 线程算，算完再换上去。
 */
/**
 * 算好的整套色板缓存。
 *
 * HCT 推导一首歌要几十毫秒，切歌那一刻现算一定会被抓到。
 * 所以在"听当前这首"的时候，就把前后几首的色板烘好（[warm]），
 * 翻过去直接命中缓存，主线程一次都不算。
 */
object SchemeCache {
    // 键带上明暗 + 光谱版本：以前只按曲目 id 缓存，
    // 主题明暗/2021↔2025 切换后还会拿回旧色板——这就是"内置曲色和播放器取色冲突"。
    private val schemes = LruCache<String, ColorScheme>(36)

    private fun key(id: Long, dark: Boolean, spec2025: Boolean) =
        "$id:${if (dark) "d" else "l"}:${if (spec2025) "25" else "21"}"

    fun peek(id: Long, dark: Boolean, spec2025: Boolean): ColorScheme? =
        schemes.get(key(id, dark, spec2025))

    fun put(id: Long, dark: Boolean, spec2025: Boolean, scheme: ColorScheme) {
        schemes.put(key(id, dark, spec2025), scheme)
    }

    suspend fun warm(context: android.content.Context, track: Track, dark: Boolean, spec2025: Boolean) {
        if (peek(track.id, dark, spec2025) != null) return
        val seed = CoverSeeds.peek(track.id) ?: CoverSeeds.ensure(context, track) ?: return
        val scheme = withContext(Dispatchers.Default) {
            runCatching {
                dynamicColorScheme(
                    seedColor = seed,
                    isDark = dark,
                    style = PaletteStyle.TonalSpot,
                    specVersion = if (spec2025) ColorSpec.SpecVersion.SPEC_2025
                    else ColorSpec.SpecVersion.SPEC_2021,
                )
            }.getOrNull()
        } ?: return
        put(track.id, dark, spec2025, scheme)
    }
}

object CoverSeeds {

    private val cache = LruCache<Long, Color>(128)

    /** 落盘：冷启动第一帧就是对的颜色，不用等解码+取色跑完。 */
    private const val PREFS = "monet_seeds"
    private var prefs: android.content.SharedPreferences? = null

    private fun prefs(context: android.content.Context): android.content.SharedPreferences =
        prefs ?: context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .also { prefs = it }

    fun peek(id: Long): Color? = cache.get(id)

    /** 从磁盘读（同步，几微秒）。冷启动时用它先把颜色摆正。 */
    fun peekStored(context: android.content.Context, id: Long): Color? {
        peek(id)?.let { return it }
        val v = prefs(context).getInt(id.toString(), 0)
        if (v == 0) return null
        val c = Color(v)
        cache.put(id, c)
        return c
    }

    /**
     * 兜底色：封面【确实拿不到】时才用，由标题决定，稳定、低饱和。
     *
     * 注意：以前这里是"取色失败就当兜底"，于是黑白封面也会被染成乱七八糟的
     * 绿和粉——用户看到的"取色没生效"其实就是它。现在只有 loadLarge 返回 null
     * 才会走到这里。
     */
    fun fallback(track: Track): Color {
        val base = track.title.hashCode()
        return Color(
            AndroidColor.HSVToColor(
                floatArrayOf(((base ushr 3) % 360 + 360) % 360f, 0.20f, 0.62f)
            )
        )
    }

    suspend fun ensure(context: android.content.Context, track: Track): Color? {
        peek(track.id)?.let { return it }
        peekStored(context, track.id)?.let { return it }
        // 用列表缩略图取色：更快，也避免和播放页大图解码抢 IO
        val bmp = TrackCovers.load(context, track) ?: return null
        // MaterialKolor 的量化 + 视觉权重取色：比自写的 24 个色相桶稳，
        // 不会因为封面上有一块高饱和小色块就把整页染色。取不到再退回自写算法。
        val seed = withContext(Dispatchers.Default) {
            runCatching { bmp.themeColorOrNull() }.getOrNull() ?: extract(bmp)
        } ?: return null
        cache.put(track.id, seed)
        runCatching {
            prefs(context).edit().putInt(track.id.toString(), seed.toArgb()).apply()
        }
        return seed
    }

    fun put(id: Long, seed: Color) {
        cache.put(id, seed)
    }

    /**
     * 自己从封面里取一个种子色。
     *
     * 为什么不用现成的取色库：它们对整张图做加权平均，黑白封面会得到一块灰，
     * 花花绿绿的封面会得到一块脏棕。这里要的是**"这张画的主色"**：
     * 缩到 32×32，按色相分成 24 个桶，权重 = 像素数 × 饱和度 × 亮度，
     * 取权重最高的那一桶的平均色。所以黑白封面就是低饱和灰（诚实地反映封面），
     * 红封面就是红，不会被别的颜色带跑。
     */
    private fun extract(bmp: androidx.compose.ui.graphics.ImageBitmap): Color? {
        val src = bmp.asAndroidBitmap()
        if (src.width <= 0 || src.height <= 0) return null
        val small = android.graphics.Bitmap.createScaledBitmap(src, 32, 32, true)
        val px = IntArray(32 * 32)
        small.getPixels(px, 0, 32, 0, 0, 32, 32)
        if (small !== src) small.recycle()

        val hsv = FloatArray(3)
        val weight = FloatArray(24)
        val rSum = FloatArray(24)
        val gSum = FloatArray(24)
        val bSum = FloatArray(24)
        var totalW = 0f
        var rAll = 0f
        var gAll = 0f
        var bAll = 0f
        var n = 0

        px.forEach { p ->
            val r = p shr 16 and 0xFF
            val g = p shr 8 and 0xFF
            val b = p and 0xFF
            if (p ushr 24 and 0xFF < 128) return@forEach
            n++
            rAll += r; gAll += g; bAll += b
            AndroidColor.RGBToHSV(r, g, b, hsv)
            // 太黑、太白、太灰的像素不参与"主色"竞争，但计入整体均值
            if (hsv[2] < 0.14f) return@forEach
            val bucket = ((hsv[0] / 15f).toInt()) % 24
            // 权重：饱和度为主，亮度次之（暗部颜色铺满整屏会显脏）
            val w = (0.25f + hsv[1]) * (0.35f + hsv[2] * hsv[2])
            weight[bucket] += w
            rSum[bucket] += r * w
            gSum[bucket] += g * w
            bSum[bucket] += b * w
            totalW += w
        }
        if (n == 0) return null

        val best = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[best] < totalW * 0.12f) {
            // 没有明显主色（纯黑白照片之类）：用整体均值，保持低饱和，别硬染色
            return Color(
                AndroidColor.RGBToHSV(
                    (rAll / n).toInt(), (gAll / n).toInt(), (bAll / n).toInt(), hsv,
                ).let {
                    // 轻微提亮，避免深色封面把界面拖进"看不清"
                    AndroidColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], (hsv[2] * 1.15f).coerceAtMost(1f)))
                }
            )
        }
        val w = weight[best]
        val r = (rSum[best] / w).toInt().coerceIn(0, 255)
        val g = (gSum[best] / w).toInt().coerceIn(0, 255)
        val b = (bSum[best] / w).toInt().coerceIn(0, 255)
        AndroidColor.RGBToHSV(r, g, b, hsv)
        // 统一抬一点亮度和饱和度：种子色太暗会推出满屏"泥巴色"
        return Color(
            AndroidColor.HSVToColor(
                floatArrayOf(
                    hsv[0],
                    (hsv[1] * 1.05f).coerceIn(0f, 1f),
                    (hsv[2] * 1.10f).coerceIn(0.18f, 1f),
                )
            )
        )
    }
}

/**
 * 这首歌的整套颜色。
 *
 * 色板一律由 MaterialKolor 的 TonalSpot 按当前光谱版本真算，并进缓存。
 * 种子还没解读出来时用中性灰临时色板（不是应用主题色），
 * 这样不会出现"先系统壁纸蓝、后封面色"的跳变。
 */
@Composable
fun rememberSongScheme(track: Track?, useCoverSeed: Boolean, spec2025: Boolean): ColorScheme {
    val base = MaterialTheme.colorScheme
    if (!useCoverSeed || track == null) return base

    val context = LocalContext.current
    val dark = base.surface.luminance() < 0.5f
    val id = track.id
    val seedState by produceState<Color?>(
        // 内存种子 → 落盘种子；都没有才异步解码封面取色
        initialValue = CoverSeeds.peek(id) ?: CoverSeeds.peekStored(context, id),
        id,
    ) {
        value = CoverSeeds.peek(id) ?: CoverSeeds.peekStored(context, id)
        if (value == null) CoverSeeds.ensure(context, track)?.let { value = it }
    }
    val seed = seedState
    // 关键：种子还没到时用**中性灰**做临时色板，绝不回落到应用主题。
    // 以前这里 return base（系统壁纸色/内置色），用户点开黑白封面的歌先看到一片蓝，
    // 过一会儿封面解码完才切成封面色——"先壁纸蓝、再 2021 色"就是这一条。
    val effectiveSeed = seed ?: Color(0xFF7A7A7A)
    val scheme = remember(id, effectiveSeed, dark, spec2025) {
        // 命中预热缓存（曲库加载后预热 / 切歌前预热）→ 零计算。
        // 没命中就同步算一次（同一首只算一次），避免"先顶个近似色、过一会再换"
        // 造成两次变色。计算量只有几十毫秒，且预热之后首页点歌基本都命中。
        SchemeCache.peek(id, dark, spec2025)
            ?: runCatching {
                dynamicColorScheme(
                    seedColor = effectiveSeed,
                    isDark = dark,
                    style = PaletteStyle.TonalSpot,
                    specVersion = if (spec2025) ColorSpec.SpecVersion.SPEC_2025
                    else ColorSpec.SpecVersion.SPEC_2021,
                )
            }.getOrNull()?.also { if (seed != null) SchemeCache.put(id, dark, spec2025, it) }
            ?: base
    }
    return if (spec2025) scheme.tinted() else scheme
}
