package top.yg.monetplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * 主页：首页（网易云推荐）、本地曲库、设置。
 * 搜索从本地曲库进入，播放页由点歌推上来，都不占一级导航。
 */
enum class HomeTab { HOME, LIBRARY, SEARCH, SETTINGS }

/**
 * 悬浮导航条的几何。
 *
 * From M3：导航区域使用 surface container，选中项用 secondary container 指示器，
 * 图标 24dp、labelMedium。
 *
 * From M3：NavigationBar 容器高度 64dp（M3E 的 flexible navigation bar 也是 64dp）。
 * 我的设计决定（M3 没有给两目的地的浮动导航条尺寸）：
 * - 只有两个目的地，容器不拉满整屏：收成 208dp 宽的居中胶囊（每格 104dp），
 *   底下只离系统手势区 4dp，不再像一块横在屏幕上的大板。
 * - 屏幕内容继续铺到导航条后面，靠各自的底部 contentPadding 让出空间；
 *   导航条不再参与内容区的裁剪。
 */
object NavBarMetrics {
    /** M3 NavigationBar ContainerHeight token，不改。 */
    val height = 64.dp
    /** 悬浮栏与屏幕底部手势区的间距；导航条不再贴死底边。 */
    val margin = 8.dp
    val horizontalMargin = Page.horizontal
    /** 三格共 288dp（每格 96dp，仍是 4dp 栅格）；这是设计决定，不是 M3 token。 */
    val width = 288.dp
    val shape: Shape = capsuleShape()
}

/**
 * 首页各滚动页的底部留白：悬浮导航条 +（有歌时的）迷你播放条。
 * 由 [HomeView] 计算，避免每个页面自己猜导航条和迷你条有多高。
 */
val LocalHomeBottomPadding = staticCompositionLocalOf<Dp> { 0.dp }

/**
 * 底部导航：按 M3 NavigationBar 的几何自己排三格。
 *
 * 容器贴屏幕底边铺满、surface container 角色、无阴影、选中项用
 * secondary container 胶囊指示器。三格用 Row 的 weight 等分，
 * 不依赖 ShortNavigationBar 的测量策略（那套在本机上只量出了第一格）。
 * 额外支持长按后横向拖动直接切换目的地（用户要求），仍然不是整页横滑。
 */
@Composable
fun MonetBottomBar(
    tab: HomeTab,
    onSelect: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
    lively: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val tier = LocalMotionTier.current
    var barWidth by remember { mutableIntStateOf(0) }
    val widthNow = rememberUpdatedState(barWidth)
    val selectNow = rememberUpdatedState(onSelect)
    val selectedIndex = when (tab) {
        HomeTab.HOME -> 0
        HomeTab.LIBRARY -> 1
        else -> 2
    }
    val indicatorSlide by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = LocalM3Motion.current.defaultSpatialSpec(),
        label = "nav-indicator-slide",
    )
    val density = LocalDensity.current
    val indicatorWidthPx = with(density) { 64.dp.toPx() }
    val indicatorTopPx = with(density) { 6.dp.toPx() }
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = NavBarMetrics.horizontalMargin)
            .windowInsetsPadding(
                WindowInsets.systemBars.only(WindowInsetsSides.Bottom)
            )
            .padding(bottom = NavBarMetrics.margin)
            .onSizeChanged { barWidth = it.width }
            .pointerInput(Unit) {
                var lastPick = -1
                fun pick(x: Float) {
                    val w = widthNow.value
                    if (w <= 0) return
                    val i = (x / w * 3f).toInt().coerceIn(0, 2)
                    if (i != lastPick) {
                        lastPick = i
                        selectNow.value(
                            when (i) {
                                0 -> HomeTab.HOME
                                1 -> HomeTab.LIBRARY
                                else -> HomeTab.SETTINGS
                            }
                        )
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                detectDragGesturesAfterLongPress(
                    onDragStart = { pick(it.x) },
                    onDrag = { change, _ ->
                        change.consume()
                        pick(change.position.x)
                    },
                )
            },
    ) {
        Surface(
            modifier = if (lively) {
                Modifier
                    .fillMaxWidth()
                    .height(NavBarMetrics.height)
                    .livelyPanel(
                        shape = NavBarMetrics.shape,
                        elevation = 12.dp,
                        container = cs.surfaceContainerHigh,
                        grain = 0.9f,
                    )
                    .drawWithContent {
                        // 律动模式的旧版润色：主题色斜向玻璃反光 + 两侧薄染。
                        drawRect(
                            Brush.horizontalGradient(
                                0f to cs.primary.copy(alpha = 0.10f),
                                0.5f to Color.Transparent,
                                1f to cs.tertiary.copy(alpha = 0.10f),
                            )
                        )
                        drawRect(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.02f),
                                    Color.Transparent,
                                ),
                            )
                        )
                        drawContent()
                    }
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(NavBarMetrics.height)
                    // M3E 抬升层：阴影让导航条看起来是浮在内容上方的一层，
                    // 不用玻璃、不做模糊；不同动效档只浅一点，不再突然掉成平面。
                    .shadow(
                        elevation = if (tier == MotionTier.IMMERSIVE) 2.dp else 3.dp,
                        shape = NavBarMetrics.shape,
                        clip = false,
                        ambientColor = cs.scrim.copy(alpha = 0.22f),
                        spotColor = cs.scrim.copy(alpha = 0.28f),
                    )
                    .border(1.dp, cs.outlineVariant.copy(alpha = 0.20f), NavBarMetrics.shape)
                    .clip(NavBarMetrics.shape)
            },
            color = if (lively) Color.Transparent else cs.surfaceContainerHigh,
            contentColor = cs.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            shape = NavBarMetrics.shape,
        ) {
            Box(Modifier.fillMaxSize()) {
                // 单个选中指示器在三格之间滑动：长按拖动快速切换时也走同一支 M3 弹簧。
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                x = ((indicatorSlide + 0.5f) * (barWidth / 3f) - indicatorWidthPx / 2f)
                                    .roundToInt(),
                                y = indicatorTopPx.roundToInt(),
                            )
                        }
                        .width(64.dp)
                        .height(32.dp)
                        .clip(capsuleShape())
                        .background(cs.secondaryContainer),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxSize()
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                BarItem(
                    selected = tab == HomeTab.HOME,
                    label = "首页",
                    onClick = { onSelect(HomeTab.HOME) },
                    modifier = Modifier.weight(1f),
                    indicator = false,
                ) { color -> HomeIcon(color, size = 24.dp) }
                BarItem(
                    selected = tab == HomeTab.LIBRARY,
                    label = "歌单",
                    onClick = { onSelect(HomeTab.LIBRARY) },
                    modifier = Modifier.weight(1f),
                    indicator = false,
                ) { color ->
                    LibraryIcon(
                        color,
                        Modifier.size(24.dp),
                        filled = tab == HomeTab.LIBRARY,
                    )
                }
                BarItem(
                    selected = tab == HomeTab.SETTINGS,
                    label = "设置",
                    onClick = { onSelect(HomeTab.SETTINGS) },
                    modifier = Modifier.weight(1f),
                    indicator = false,
                ) { color ->
                    SettingsIcon(
                        color,
                        Modifier.size(24.dp),
                        filled = tab == HomeTab.SETTINGS,
                    )
                }
                }
            }
        }
    }
}

/** 单个导航项：胶囊指示器 + 图标 + 标签，几何走 M3 NavigationBar token。 */
@Composable
private fun BarItem(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    indicator: Boolean = true,
    icon: @Composable (Color) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ms = LocalM3Motion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = ms.fastSpatialSpec(),
        label = "nav-press",
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (selected && indicator) cs.secondaryContainer else Color.Transparent,
        animationSpec = ms.defaultEffectsSpec(),
        label = "nav-indicator",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (selected && indicator) 1f else 0.68f,
        animationSpec = ms.defaultSpatialSpec(),
        label = "nav-indicator-scale",
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
        animationSpec = ms.defaultEffectsSpec(),
        label = "nav-icon",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) cs.onSurface else cs.onSurfaceVariant,
        animationSpec = ms.defaultEffectsSpec(),
        label = "nav-label",
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = ripple(bounded = false),
                role = Role.Tab,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(32.dp)
                    .graphicsLayer {
                        scaleX = if (indicator) indicatorScale else 1f
                        scaleY = if (indicator) indicatorScale else 1f
                    }
                    .background(
                        if (indicator) indicatorColor else Color.Transparent,
                        capsuleShape(),
                    ),
                contentAlignment = Alignment.Center,
            ) { icon(iconColor) }
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
                maxLines = 1,
            )
        }
    }
}
