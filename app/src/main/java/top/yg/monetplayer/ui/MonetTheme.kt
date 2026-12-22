package top.yg.monetplayer.ui

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.ImageBitmap
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.themeColorOrNull
import com.materialkolor.rememberDynamicColorScheme
import top.yg.monetplayer.data.Appearance

/**
 * 三档动效。设备 mediaPerformanceClass = 0（中低端）。
 * FULL = Expressive；STANDARD / IMMERSIVE = Standard（沉浸的差别在页面结构，不在自造弹簧）。
 */
enum class MotionTier { IMMERSIVE, STANDARD, FULL }

/**
 * 播放页动画设计：
 * CLASSIC = 原来的简洁播放页（默认）；
 * LIVELY = 黑胶唱片、律动声波和新版进度条。
 */
enum class PlayerAnimationStyle { CLASSIC, LIVELY }

/**
 * 经典播放页的进度条样式：
 * STANDARD = 原来的直线滑块；WAVY = Material 3 波浪进度条。
 * 只作用于经典设计，律动设计有自己固定的进度条。
 */
enum class SeekBarStyle { STANDARD, WAVY }

/** Android 12 起支持壁纸 Monet；低版本回落到内置种子。 */
private fun systemMonet(context: Context, dark: Boolean) = runCatching {
    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}.getOrNull()

/**
 * 律动模式的壁纸动态取色。
 *
 * 直接用系统的 Material You 色板时，多数壁纸会被 TonalSpot 压成一层灰绿。
 * 这里只把系统取出的 primary 当种子，再用 Fidelity 光谱重新推导整套色板。
 * 经典模式保留 v0.9.4 的直接系统取色，不套这层风格。
 */
@Composable
private fun wallpaperScheme(context: Context, dark: Boolean, spec2025: Boolean): ColorScheme? {
    val system = remember(dark) { systemMonet(context, dark) } ?: return null
    return remember(system, dark, spec2025) {
        runCatching {
            dynamicColorScheme(
                seedColor = system.primary,
                isDark = dark,
                style = PaletteStyle.Fidelity,
                specVersion = if (spec2025) ColorSpec.SpecVersion.SPEC_2025
                else ColorSpec.SpecVersion.SPEC_2021,
            )
        }.getOrNull()
    }
}

@Composable
fun MonetTheme(
    appearance: Appearance,
    coverSeed: Color? = null,
    content: @Composable () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current

    // M3 只有两套官方 motion scheme：灵动用 Expressive，标准与沉浸用 Standard。
    // Material 组件与自绘组件从此拿到同一套物理参数。
    val motion = when (appearance.motionTier) {
        MotionTier.FULL -> MotionScheme.expressive()
        MotionTier.STANDARD, MotionTier.IMMERSIVE -> MotionScheme.standard()
    }
    // 三档 token 在主题**外面**就建好：根色板过渡要用它，而它自己的 provider 在主题里面。
    val tokens = rememberM3Motion(appearance.motionTier)
    val lively = appearance.playerAnimation == PlayerAnimationStyle.LIVELY

    val scheme = when {
        // 1) 壁纸 Monet：只有用户主动打开才走系统取色（默认关）。
        //    律动模式下再经 Fidelity 重新推导，经典保留原来的直接系统色板。
        appearance.useWallpaperMonet && lively ->
            wallpaperScheme(ctx, appearance.dark, appearance.spec2025)
                ?: coverSeed?.let { coverScheme(it, appearance.dark, appearance.spec2025) }
                ?: fixedScheme(appearance.dark, appearance.spec2025)
        appearance.useWallpaperMonet -> systemMonet(ctx, appearance.dark)
            ?: coverSeed?.let { coverScheme(it, appearance.dark, appearance.spec2025) }
            ?: fixedScheme(appearance.dark, appearance.spec2025)

        // 2) 跟随封面取色
        coverSeed != null -> coverScheme(coverSeed, appearance.dark, appearance.spec2025)

        // 3) 莫奈蓝紫固定种子 —— 默认就是这一条：内置 2025 光谱，
        //    不跟系统壁纸走。系统取色在多数机器上会压成一片灰，看着"毛坯"。
        else -> fixedScheme(appearance.dark, appearance.spec2025)
    }

    MaterialExpressiveTheme(
        // 表面色统一往 primary 上带一点色相：M3E 的 surfaceContainer 系列本来就是
        // "有颜色的灰"，纯中性灰出来就是用户说的"毛坯"。
        // 再过一层 animatedRoot：明暗切换时整棵树共享同一条颜色过渡。
        // 染色只给 2025：2021 的 neutral 本来就该是干净的米白，混进主色就成了"脏紫底"
        // 2025 的表面染色属于律动模式的视觉润色，经典保持仓库 9.4 的原始色板。
        colorScheme = animatedRoot(if (lively && appearance.spec2025) scheme.tinted() else scheme, tokens),
        motionScheme = motion,
        shapes = MonetShapes,
        typography = Typography(),
        content = {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalCardRadius provides appearance.cardRadius.dp,
                // 三档弹簧在这里注入，页面里所有弹簧都从这一份取（见 Motion.kt）
                LocalM3Motion provides tokens,
                LocalMotionTier provides appearance.motionTier,
                content = content,
            )
        },
    )
}


/**
 * 根色板的过渡。
 *
 * 明暗切换如果只"换值"，结果是一半先变、一半后变：吃 animateColorAsState 的组件
 * 慢慢化过去，直接读 colorScheme 的 Text 瞬间变——画面上就是"局部先切"。
 * 所以在根上把真正用到的十几个槽位做成动画，整棵树拿到的是**同一个在动的色板**，
 * 同步是结构性的，不靠每个组件自觉。
 *
 * 代价只有一次：切换那 300ms 里整棵树按帧重组。用户手动切外观，这个代价换同步值得。
 */
@Composable
private fun animatedRoot(target: ColorScheme, m: M3Motion): ColorScheme {
    val spec = m.defaultEffectsSpec<Color>()
    val surface by animateColorAsState(target.surface, spec, label = "r-surface")
    val surfaceDim by animateColorAsState(target.surfaceDim, spec, label = "r-surfaceDim")
    val surfaceBright by animateColorAsState(target.surfaceBright, spec, label = "r-surfaceBright")
    val lowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "r-lowest")
    val low by animateColorAsState(target.surfaceContainerLow, spec, label = "r-low")
    val container by animateColorAsState(target.surfaceContainer, spec, label = "r-container")
    val high by animateColorAsState(target.surfaceContainerHigh, spec, label = "r-high")
    val highest by animateColorAsState(target.surfaceContainerHighest, spec, label = "r-highest")
    val variant by animateColorAsState(target.surfaceVariant, spec, label = "r-variant")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "r-onSurface")
    val onVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "r-onVariant")
    val primary by animateColorAsState(target.primary, spec, label = "r-primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "r-onPrimary")
    val primaryC by animateColorAsState(target.primaryContainer, spec, label = "r-primaryC")
    val onPrimaryC by animateColorAsState(target.onPrimaryContainer, spec, label = "r-onPrimaryC")
    val secondaryC by animateColorAsState(target.secondaryContainer, spec, label = "r-secondaryC")
    val onSecondaryC by animateColorAsState(target.onSecondaryContainer, spec, label = "r-onSecondaryC")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "r-tertiary")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "r-outlineV")
    return target.copy(
        surface = surface,
        surfaceDim = surfaceDim,
        surfaceBright = surfaceBright,
        surfaceContainerLowest = lowest,
        surfaceContainerLow = low,
        surfaceContainer = container,
        surfaceContainerHigh = high,
        surfaceContainerHighest = highest,
        surfaceVariant = variant,
        onSurface = onSurface,
        onSurfaceVariant = onVariant,
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryC,
        onPrimaryContainer = onPrimaryC,
        secondaryContainer = secondaryC,
        onSecondaryContainer = onSecondaryC,
        tertiary = tertiary,
        outlineVariant = outlineVariant,
    )
}

/**
 * 调色板统一用 Material Color Utilities 的 **2025 版光谱**（Android 16 / M3E 那一版）。
 *
 * 2021 版的容器色偏灰，尤其深色主题的 surfaceContainer 系列几乎是纯黑，
 * 莫奈那种"颜料化开"的背景放上去会显得很毛坯；2025 版把色度重新拉开，
 * 同一颗种子出来的深色底是带紫的深棕，光斑才立得起来。
 */
@Composable
private fun coverScheme(seed: Color, dark: Boolean, spec2025: Boolean) =
    rememberDynamicColorScheme(
        seedColor = seed,
        isDark = dark,
        style = PaletteStyle.TonalSpot,
        specVersion = if (spec2025) ColorSpec.SpecVersion.SPEC_2025
        else ColorSpec.SpecVersion.SPEC_2021,
    )

@Composable
private fun fixedScheme(dark: Boolean, spec2025: Boolean): ColorScheme =
    // 用显式 remember 而不是库里的 rememberDynamicColorScheme：
    // 曾出现切换 2021/2025 后重新组合仍拿到旧色板的情况，这里按参数强制重算。
    remember(dark, spec2025) {
        dynamicColorScheme(
            seedColor = if (spec2025) MONET_FALLBACK else SEED_2021,
            isDark = dark,
            style = if (spec2025) PaletteStyle.Fidelity else PaletteStyle.TonalSpot,
            specVersion = if (spec2025) ColorSpec.SpecVersion.SPEC_2025
            else ColorSpec.SpecVersion.SPEC_2021,
        )
    }

/**
 * 给表面色上色。
 *
 * TonalSpot 的 neutral 调色板色度很低，深色主题下 surfaceContainer 系列几乎就是
 * 一块灰——卡片、面板、导航栏全一块灰，看着像没做完。M3E 的规范里这些"容器色"
 * 都是**带色相的**（同一条 neutral 色相、只是色度低），所以这里按比例把 primary
 * 混进去：越高一层的容器混得越多，层次就出来了。
 *
 * 只动表面，不动 primary/secondary 这些"颜料"，内容色对比度不受影响。
 */
internal fun ColorScheme.tinted(): ColorScheme {
    fun mix(base: Color, amount: Float) = lerp(base, primary, amount)
    return copy(
        // 染色量要小且**递增**：各级之间必须还能看出"高一级更亮"，
        // 染得太狠会把这五级压成同一片色，那就是"哪哪都一样颜色"的来源。
        surface = mix(surface, 0.02f),
        surfaceDim = mix(surfaceDim, 0.02f),
        surfaceBright = mix(surfaceBright, 0.02f),
        surfaceContainerLowest = mix(surfaceContainerLowest, 0.03f),
        surfaceContainerLow = mix(surfaceContainerLow, 0.04f),
        surfaceContainer = mix(surfaceContainer, 0.05f),
        surfaceContainerHigh = mix(surfaceContainerHigh, 0.06f),
        surfaceContainerHighest = mix(surfaceContainerHighest, 0.07f),
        surfaceVariant = mix(surfaceVariant, 0.08f),
    )
}

/**
 * 把一套色板"化"成动画版本：换歌时颜色是过渡过去的，不是跳过去的。
 *
 * 播放页的固定层（歌词、进度、传输键）用的是这一份，
 * 所以换歌时按键和歌词的色一起变——之前那一层直接吃 MaterialTheme 的静态色板，
 * 换歌是整个页面啪一下换配色，观感上就是"只有封面在动"。
 *
 * 只抬 8 个真正用到的槽位，别整套 40 多个颜色都建动画。
 */
@Composable
fun animatedSongScheme(target: ColorScheme): ColorScheme {
    val ms = LocalM3Motion.current
    val spec = ms.slowEffectsSpec<Color>()
    val primary by animateColorAsState(target.primary, spec, label = "c-primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "c-onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "c-primaryC")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "c-onPrimaryC")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "c-secondaryC")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "c-onSecondaryC")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "c-onSurface")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "c-onSurfaceVariant")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "c-sch")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "c-outlineVariant")
    return remember(target, primary, onSurface) {
        target.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerHighest = surfaceContainerHighest,
            outlineVariant = outlineVariant,
        )
    }
}

/** 封面取主色。MaterialKolor 做量化 + 视觉权重，比“出现最多的像素”更接近人眼印象。 */
@Composable
fun rememberCoverSeed(bitmap: ImageBitmap?): Color? = remember(bitmap) {
    bitmap?.themeColorOrNull()
}

/**
 * 形状档位严格按 M3E 的十档 scale 取值（0/4/8/12/16/20/28/32/48/全圆）。
 * 之前这套值是自造的（12/16/22/30/40…），跟规范对不上，也导致一处 30、一处 28，
 * 看起来"不齐"。现在全部走 [Corner] 里那几个数。
 */
private val MonetShapes = Shapes(
    extraSmall = continuousShape(Corner.xs),
    small = continuousShape(Corner.s),
    medium = continuousShape(Corner.m),
    large = continuousShape(Corner.l),
    extraLarge = continuousShape(Corner.xl),
    largeIncreased = continuousShape(Corner.lPlus),
    extraLargeIncreased = continuousShape(Corner.xlPlus),
    extraExtraLarge = continuousShape(Corner.xxl),
)

private val MONET_FALLBACK = Color(0xFF6750A4)

/**
 * 2021 光谱的种子。
 *
 * 2021 的 TonalSpot 出来是"乳白底 + 浅绿容器、深绿主色"那种克制的样子（系统自带应用的味道），
 * 2025 才允许高色度。所以两版不能共用一颗种子：共用的话 2021 只是把 2025 的紫调淡，
 * 出来仍然不是那个米绿。
 */
private val SEED_2021 = Color(0xFF6E8B5A)
