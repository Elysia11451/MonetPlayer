package top.yg.monetplayer.ui

import androidx.compose.ui.unit.dp

/**
 * 全站度量。数值全部取自 M3 / M3E 公开 token，不再夹带自造值。
 *
 * 来源：
 * - 间距：M3 的 4dp 栅格（4/8/12/16/24/32/40/48）
 * - 圆角：M3E 的**十档** shape scale（0 / 4 / 8 / 12 / 16 / 20 / 28 / 32 / 48 / 全圆）
 * - 卡片：M3 cards 规格 —— 内容内距 16dp、卡片之间 8dp；
 *   M3E 里独立卡片圆角 24dp、对话框 32dp、底部面板顶部 28dp
 *
 * 为什么要集中：之前每屏各写各的 padding（有 14 有 20 有 22），
 * 摆在一起就"不齐"；集中之后改一个数，全站一起变。
 */
object Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x7 = 28.dp
    val x8 = 32.dp
    val x9 = 40.dp
    val x10 = 48.dp
}

/** M3E 十档圆角。命名跟官方 token 对齐，别再出现 30dp、22dp 这种数。 */
object Corner {
    val none = 0.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val lPlus = 20.dp
    val xl = 28.dp
    val xlPlus = 32.dp
    val xxl = 48.dp

    /** 独立卡片（M3E） */
    val card = 24.dp
    /** 对话框：官方 Container shape = 28dp 圆角（不是 32）。 */
    val dialog = 28.dp
    /** 底部面板顶部两角（M3E） */
    val sheet = 28.dp
}

/**
 * 卡片圆角可选的档位 = 官方十档圆角里去掉 0 和 full 的那八档。
 *
 * M3 的 shape scale 是 **0 / 4 / 8 / 12 / 16 / 20 / 28 / 32 / 48 / full**，
 * 设置里的滑杆只能停在这几档上，不许停在 24、30、37 这种 M3 里不存在的值
 * （之前默认 24 就是自造的：三张 card 变体的 ContainerShape 都是 CornerMedium = 12dp）。
 */
object RadiusSteps {
    val all = listOf(4, 8, 12, 16, 20, 28, 32, 48)

    /** 就近吸附：老的 24 会被吸到 20（而不是留在非法档上）。 */
    fun snap(v: Int): Int = all.minByOrNull { kotlin.math.abs(it - v) } ?: 16
    fun indexOf(v: Int): Int = all.indexOf(snap(v)).coerceAtLeast(0)
}

/** 页面级留白：M3 的 body margin 是 16dp，左右统一。 */
object Page {
    val horizontal = Space.x4
    val top = Space.x4
    val titleGap = Space.x2
}

/** 卡片规格：所有卡片同一套圆角与内距（M3 cards 规格）。 */
/**
 * 卡片圆角：设置里可调（8 / 16 / 24 / 32）。
 * 放在 CompositionLocal 里，是为了让所有卡片组件不必层层传参——
 * 改一个值，全应用一起变。
 */
val LocalCardRadius = androidx.compose.runtime.compositionLocalOf { 12.dp }

object CardTokens {
    val padding = Space.x4
    /** 官方 card ContainerShape = CornerMedium(12dp)；设置里可在十档之间调。 */
    val radius = Corner.m
    /** 卡片之间（M3 规格上限 8dp） */
    val gap = Space.x2
    val rowGap = Space.x2
}

/** 列表行规格。 */
object RowTokens {
    /** 官方 list item 高度三档：56 / 72 / 88（按行内最高元素取）。 */
    val height = 56.dp
    val thumb = 48.dp
    val gap = Space.x3
    val horizontal = Space.x3
}
