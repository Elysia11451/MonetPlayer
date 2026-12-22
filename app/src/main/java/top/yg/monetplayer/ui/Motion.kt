package top.yg.monetplayer.ui

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * MD3E 的流畅感来自三件事，缺一不可：
 * 1) 连续动画走 vsync（withFrameNanos），不是 delay 轮询；
 * 2) 按压时有回弹的缩放；
 * 3) 曲线用 expressive 的弹性 spec。
 *
 * material3 1.5.0 尚无 pressScale / sharedAxis（那是 1.6-alpha），
 * 这里用 MotionScheme 的 spec 自己实现，观感一致、不加依赖。
 */

/** 帧同步相位角。active=false 时停住，不空跑耗电。 */
@Composable
fun wavePhase(active: Boolean, degreesPerSec: Float = 150f): Float {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last == 0L) last = t
                phase = (phase + (t - last) / 1_000_000f * degreesPerSec) % 360f
                last = t
            }
        }
    }
    return phase
}

/**
 * 帧同步相位，但以 lambda 返回——调用方必须在 Canvas 的绘制阶段读它。
 *
 * 之前这里直接返回 Float：`phase` 是 compose 状态，在组合阶段被读，
 * 于是每一帧都把整个歌词栏（几十行 Text + 弹性动画）重组一遍，
 * 画面上就是"水线一直在闪"。改成绘制阶段读，只有那条曲线重绘。
 */
@Composable
fun rememberWavePhase(active: Boolean, degreesPerSec: Float = 150f): () -> Float {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, degreesPerSec) {
        if (!active) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last == 0L) last = t
                phase.floatValue = (phase.floatValue + (t - last) / 1_000_000f * degreesPerSec) % 360f
                last = t
            }
        }
    }
    return remember(phase) { { phase.floatValue } }
}

/* ─────────────── 全局弹簧 token（M3E_MOTION_SYSTEM.md §3 / §9） ───────────────
 *
 * 整个应用只有这一套物理模型。任何页面都不许自己写 spring/tween 的参数。
 *
 * 三个档位只对应 M3 的两套官方 scheme，不自造第三套弹簧：
 *   IMMERSIVE = Standard，差别放在页面结构与信息量上（更安静）
 *   STANDARD  = Standard
 *   FULL      = Expressive（位置/尺寸会过冲、回弹）
 *
 * 效果类（颜色 / 透明度 / 遮罩 / 阴影）永远是临界阻尼：M3E 里会过冲的只允许是位置和尺寸。
 * 系统"减少动态效果"（动画时长倍率 = 0）时直接 snap，不为动画赌可用性。
 */

/** 三个速度档。官方只有 fast / default / slow 三速，每种再分 spatial / effects。 */
enum class SpringTok { FAST, DEFAULT, SLOW }

/**
 * 一套弹簧参数。
 *
 * 方法名与 `LocalM3Motion.current` 一致（fastSpatialSpec / defaultEffectsSpec …），
 * 所以页面里的调用点不用改字，只把取值来源从 MaterialTheme 换成 [LocalM3Motion]。
 */
class M3Motion(val tier: MotionTier, private val systemScale: Float = 1f) {

    /**
     * 空间弹簧（位置 / 尺寸 / 圆角变化，会过冲的那一类）。
     *
     * 官方给的是**两套 scheme**，不是"三档强度"：
     *
     *   表达 Expressive   fast 0.60 / 800 · default 0.80 / 380 · slow 0.80 / 200
     *   标准 Standard     fast 0.90 / 1400 · default 0.90 / 700 · slow 0.90 / 300
     *
     * 设置里的三档只映射官方两套 scheme：
     *   **灵动** = Expressive，**标准/沉浸** = Standard；
     *   沉浸的差别在页面结构与信息量，不再伪造第三套弹簧参数。
     *
     * 之前这里四支 token（FAST/DEFAULT/EXPRESSIVE/SLOW）都不是官方值：
     * fast 写成 0.85/800（阻尼太高，几乎不弹）、default 刚度 500（官方 380）、
     * 还多出一支 M3 里不存在的 EXPRESSIVE。这就是"弹簧不明显"的根因。
     */
    private fun spatial(tok: SpringTok): Pair<Float, Float> {
        val exp = when (tok) {
            SpringTok.FAST -> 0.60f to 800f
            SpringTok.DEFAULT -> 0.80f to 380f
            SpringTok.SLOW -> 0.80f to 200f
        }
        val std = when (tok) {
            SpringTok.FAST -> 0.90f to 1400f
            SpringTok.DEFAULT -> 0.90f to 700f
            SpringTok.SLOW -> 0.90f to 300f
        }
        return when (tier) {
            // 灵动：官方 Expressive 真值（0.6/800 一类，明显过冲）
            MotionTier.FULL -> exp
            // 标准与沉浸：官方 Standard 真值（0.9/1400 一类，快、几乎不过冲）。
            // M3 只有 Expressive / Standard 两套 scheme，没有自定义的第三套弹簧；
            // 沉浸档的差别在页面结构与信息量，不再自造"阻尼 1.0 + 刚度×0.8"。
            MotionTier.STANDARD, MotionTier.IMMERSIVE -> std
        }
    }

    private fun <T> spec(tok: SpringTok): FiniteAnimationSpec<T> {
        if (systemScale <= 0.01f) return snap()
        var (d, s) = spatial(tok)
        // 系统把动画调快了：同步加速，并且不再过冲
        if (systemScale < 0.99f) {
            s /= (systemScale * systemScale)
            d = 1f
        }
        return spring(dampingRatio = d.coerceAtLeast(0.15f), stiffness = s.coerceAtLeast(20f))
    }

    /**
     * 效果弹簧：颜色 / 透明度 / 遮罩 / 阴影。
     *
     * 官方两套 scheme 的 effects **完全相同**，而且永远是 damping 1.0 —— 效果类从不许过冲
     * （颜色过冲是脏的）。刚度 fast 3800 / default 1600 / slow 800。
     * 之前这里写成 1200 / 700 / 520 / 300：比官方慢一倍以上，明暗切换、变色都拖。
     */
    private fun <T> effect(tok: SpringTok): FiniteAnimationSpec<T> {
        if (systemScale <= 0.01f) return snap()
        var s = when (tok) {
            SpringTok.FAST -> 3800f
            SpringTok.DEFAULT -> 1600f
            SpringTok.SLOW -> 800f
        }
        if (systemScale < 0.99f) s /= (systemScale * systemScale)
        return spring(dampingRatio = 1f, stiffness = s.coerceAtLeast(20f))
    }

    /* ---- 空间：位置、尺寸、展开、进出场、封面、歌词行 ---- */
    fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = spec(SpringTok.FAST)
    fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = spec(SpringTok.DEFAULT)
    fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = spec(SpringTok.SLOW)

    /* ---- 效果：颜色、透明度、遮罩、明暗 ---- */
    fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = effect(SpringTok.FAST)
    fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = effect(SpringTok.DEFAULT)
    fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = effect(SpringTok.SLOW)

    /**
     * **一拍**：全应用唯一那支"弹一下"的弹簧 = 官方 expressive **fast spatial**（0.60 / 800）。
     *
     * 整页律动、歌词换行、封面落位都取这一支，所以同一屏里所有弹动是同一个频率、
     * 同一个过冲量 —— 这就是把"弹动"和"切换"统一。
     * 沉浸档它自动变成 standard fast spatial（0.90 / 1400），也就是不弹；那是档位本来的意思。
     */
    fun <T> beatSpec(): FiniteAnimationSpec<T> = fastSpatialSpec()

    /** 歌词换行 / 字号变化：中等区域的几何变化 → 官方 default spatial。 */
    fun <T> lyricSpec(): FiniteAnimationSpec<T> = defaultSpatialSpec()

    /**
     * 播放进度：进度是事实，不允许过冲；采用官方 effects default 的临界弹簧参数
     * （damping 1.0 / stiffness 1600）。这是把官方弹簧用于非装饰性几何进度的
     * 应用级决定，不再为三档自造 800/1000/1200 三组数字。
     */
    fun progressSpec(): FiniteAnimationSpec<Float> = effect(SpringTok.DEFAULT)

    /**
     * 封面/歌单 Pager 的翻页弹簧。
     *
     * 用临界阻尼，不吃 expressive spatial 的过冲：整页内容过冲会先越过目标页、
     * 再被拉回来，手指刚松开时会看到一次明显回弹，滑起来反而像卡了一下。
     * 灵动档稍硬一点保留跟手感，标准/沉静档更稳。
     */
    fun pagerSpec(): FiniteAnimationSpec<Float> {
        if (systemScale <= 0.01f) return snap()
        val stiffness = when (tier) {
            MotionTier.FULL -> 620f
            MotionTier.STANDARD -> 720f
            MotionTier.IMMERSIVE -> 900f
        } / (systemScale * systemScale)
        return spring(dampingRatio = 1f, stiffness = stiffness.coerceAtLeast(20f))
    }

    /** 按下：按 M3E 小元件按下的 fast spatial；松手用 default spatial。 */
    fun pressSpec(): FiniteAnimationSpec<Float> = fastSpatialSpec()

    /**
     * 大面积柔和展开 / 收起：背景遮罩、整页收进迷你条这类"整屏质感"运动。
     * 用临界阻尼的慢弹簧（不弹过头），比 slow spatial 更慢、比 effects 更有惯性，
     * 专门给封面扩散和播放页下滑使用，避免硬切或波浪式回弹。
     */
    fun softRevealSpec(): FiniteAnimationSpec<Float> {
        if (systemScale <= 0.01f) return snap()
        val s = when (tier) {
            MotionTier.FULL -> 220f
            MotionTier.STANDARD -> 300f
            MotionTier.IMMERSIVE -> 650f
        } / (systemScale * systemScale)
        return spring(dampingRatio = 1f, stiffness = s.coerceAtLeast(20f))
    }
}

/** 系统动画时长倍率：0 = 用户关掉了动画。 */
fun animatorScale(context: android.content.Context): Float = runCatching {
    android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
}.getOrDefault(1f)

/**
 * 全局动效来源。**页面里取弹簧只从这里取**，不再直接读 LocalM3Motion.current：
 * 那一份只服务 Material 组件内部，不知道我们的三档缩放。
 */
val LocalM3Motion = staticCompositionLocalOf { M3Motion(MotionTier.STANDARD) }

/** 当前界面档位：灵动 / 标准 / 沉静。组件用它决定质感投入的多少，不重复传参。 */
val LocalMotionTier = staticCompositionLocalOf { MotionTier.FULL }

@Composable
fun rememberM3Motion(tier: MotionTier): M3Motion {
    val ctx = LocalContext.current
    val scale = remember { animatorScale(ctx) }
    return remember(tier, scale) { M3Motion(tier, scale) }
}

/**
 * 官方容器变换（sharedBounds）的边界动画。
 * Compose 默认用 foundation 自带的弹簧，不是 M3 token；这里换成当前档位的
 * spatial slow（全屏容器变换属于大区域）——空间类变化，允许按 scheme 回弹。
 */
@Composable
fun rememberM3BoundsTransform(): BoundsTransform {
    val ms = LocalM3Motion.current
    return remember(ms) {
        BoundsTransform { _, _ -> ms.slowSpatialSpec() }
    }
}

/** 按下收缩、松手用 expressive 弹性回弹。MD3E 最容易被感知的一处。 */
@Composable
fun rememberPressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.90f,
): State<Float> {
    var pressed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(interaction) {
        // collectLatest 不需要，这里只关心按下的进/出
        interaction.interactions.collect { i ->
            pressed = if (i is PressInteraction.Press) 1f else 0f
        }
    }
    val m = LocalM3Motion.current
    return animateFloatAsState(
        targetValue = 1f - pressed * (1f - pressedScale),
        animationSpec = if (pressed > 0.5f) m.pressSpec()
        else m.defaultSpatialSpec(),
        label = "pressScale",
    )
}

/** 播放态决定容器形态：播放→圆润，暂停→收成多边形。 */
@Composable
fun rememberMorphT(target: Float, enabled: Boolean): Float {
    if (!enabled) return target
    val v by animateFloatAsState(
        targetValue = target,
        animationSpec = LocalM3Motion.current.slowSpatialSpec(),
        label = "morph",
    )
    return v
}

/** 每个采样点相对中轴的偏移：主正弦 × 低频包络，两端收口，像水面而非示波器。 */
fun waveHeights(count: Int, phaseDeg: Float, ampPx: Float, cycles: Float = 2.6f): FloatArray {
    val out = FloatArray(count)
    if (count == 0 || ampPx <= 0.01f) return out
    val rad = phaseDeg * (PI / 180.0).toFloat()
    for (i in 0 until count) {
        val t = if (count == 1) 0f else i.toFloat() / (count - 1)
        val envelope = sin(PI.toFloat() * t)
        val w = sin(2f * PI.toFloat() * cycles * t + rad) *
            (0.5f + 0.5f * cos(PI.toFloat() * t * 2.1f))
        out[i] = w * ampPx * envelope
    }
    return out
}

/** 距离当前行越远越压扁/越淡——MD3E 的挤压观感。 */
fun squeeze(dist: Float, maxDist: Float, floor: Float = 0.82f): Float =
    1f - (1f - floor) * (abs(dist) / maxDist).coerceIn(0f, 1f)

fun fadeAlpha(dist: Float, maxDist: Float, floor: Float = 0.28f): Float =
    (1f - (abs(dist) / maxDist).coerceIn(0f, 1f) * 0.85f).coerceAtLeast(floor)

/**
 * 全套应用只有这几个"页面级"进出场，按档位选，别处不许自己写 spec。
 *
 * 依据 MD3E：位置/尺寸/缩放用 spatial（弹簧），透明度用 effects（临界阻尼，不过冲）；
 * 进场可以错峰，退场一律统一。
 */
@Composable
fun rememberPageEnter(tier: MotionTier): androidx.compose.animation.EnterTransition {
    val ms = LocalM3Motion.current
    return when (tier) {
        // 灵动：外层几乎不进场（真正的长大交给内部的 container transform），
        // 但留一点点淡入 + 0.97 的起手缩放——纯粹 None 在"从胶囊按钮点开"时
        // 会显得是"啪"一下盖上来，也就是用户说的"切割感"。
        MotionTier.FULL -> androidx.compose.animation.fadeIn(ms.defaultEffectsSpec()) +
            androidx.compose.animation.scaleIn(ms.slowSpatialSpec(), initialScale = 0.97f)
        // 冷静：只淡入
        MotionTier.IMMERSIVE -> androidx.compose.animation.fadeIn(ms.slowEffectsSpec())
        // 标准：一小段上浮，不加缩放
        else -> androidx.compose.animation.fadeIn(ms.defaultEffectsSpec()) +
            androidx.compose.animation.slideInVertically(ms.defaultSpatialSpec()) { it / 16 }
    }
}

@Composable
fun rememberPageExit(tier: MotionTier): androidx.compose.animation.ExitTransition {
    val ms = LocalM3Motion.current
    return when (tier) {
        MotionTier.FULL -> androidx.compose.animation.fadeOut(ms.slowEffectsSpec()) +
            androidx.compose.animation.scaleOut(ms.fastSpatialSpec(), targetScale = 0.96f)
        MotionTier.IMMERSIVE -> androidx.compose.animation.fadeOut(ms.slowEffectsSpec())
        else -> androidx.compose.animation.fadeOut(ms.defaultEffectsSpec())
    }
}
