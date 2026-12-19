@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package top.yg.monetplayer.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import top.yg.monetplayer.data.Appearance
import top.yg.monetplayer.netease.NeteaseProfile
import top.yg.monetplayer.netease.NeteaseQuality
import top.yg.monetplayer.netease.NeteaseSession

/**
 * 设置页。
 *
 * 结构参考 Android 16 的 M3 Expressive 设置：分组标题 + 分段列表（SegmentedListItem），
 * 不是一叠各自带标题的卡片。每一组里，第一项和最后一项是组的外角，中间项共享边角；
 * 组内间距取 ListItemDefaults.SegmentedGap。开关仍在行尾，整行可点，语义交给列表。
 *
 * 文案按「音乐播放器里用户真正会改的东西」重排：
 * - 外观：配色版本、深色外观、壁纸取色
 * - 播放：封面取色、逐字歌词、在线歌词补全
 * - 界面：动效风格、界面圆角
 * - 关于
 */
@Composable
fun SettingsScreen(
    appearance: Appearance,
    onDark: (Boolean) -> Unit,
    onWallpaperMonet: (Boolean) -> Unit,
    onCoverSeed: (Boolean) -> Unit,
    onTier: (MotionTier) -> Unit,
    onLyricKaraoke: (Boolean) -> Unit = {},
    onOnlineFill: (Boolean) -> Unit = {},
    onPlayerAnimation: (PlayerAnimationStyle) -> Unit = {},
    onSeekBarStyle: (SeekBarStyle) -> Unit = {},
    onQuality: (NeteaseQuality) -> Unit = {},
    onRadius: (Int) -> Unit = {},
    onSpec2025: (Boolean) -> Unit = {},
    songCount: Int = 0,
    scanning: Boolean = false,
    version: String = "0.9.3",
    onRescan: () -> Unit = {},
    onImport: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val profile by NeteaseSession.profile.collectAsState()
    var accountOpen by remember { mutableStateOf(false) }
    val ms = LocalM3Motion.current
    AnimatedContent(
        targetState = accountOpen,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(ms.defaultSpatialSpec()) { it / 8 } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { -it / 8 } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            } else {
                (slideInHorizontally(ms.defaultSpatialSpec()) { -it / 8 } +
                    fadeIn(ms.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(ms.fastSpatialSpec()) { it / 8 } +
                            fadeOut(ms.fastEffectsSpec())
                    )
            }
        },
        label = "settings-account",
    ) { openAccount ->
    if (openAccount) {
        NeteaseAccountScreen(onBack = { accountOpen = false })
    } else {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .scrollEdgeBlur(top = false, bottom = true)
            .padding(horizontal = Page.horizontal),
    ) {
        PageHeader(
            title = "设置",
            modifier = Modifier.padding(top = Page.top + Space.x3, bottom = Space.x5),
        )

        SectionTitle("账号")
        SegmentedGroup {
            AccountItem(profile = profile, onClick = { accountOpen = true })
        }

        Spacer(Modifier.height(Space.x5))

        LibrarySummary(count = songCount, scanning = scanning)

        Spacer(Modifier.height(Space.x3))

        Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
            Md3eButton(
                text = "导入",
                onClick = onImport,
                modifier = Modifier.weight(1f),
                variant = Md3eVariant.TONAL,
                size = Md3eSize.S,
                enabled = !scanning,
                icon = { c, _ -> PlusIcon(c, size = 20.dp) },
            )
            Md3eButton(
                text = if (scanning) "扫描中…" else "重新扫描",
                onClick = onRescan,
                modifier = Modifier.weight(1f),
                variant = Md3eVariant.TONAL,
                size = Md3eSize.S,
                enabled = !scanning,
                icon = { c, _ -> RefreshIcon(c, size = 20.dp) },
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("外观")
        SegmentedGroup {
            ColorVersionItem(
                index = 0,
                count = 3,
                value = if (appearance.spec2025) "2025" else "2021",
                onPick = onSpec2025,
            )
            SwitchItem(
                index = 1,
                count = 3,
                title = "深色模式",
                supporting = "始终使用深色主题",
                checked = appearance.dark,
                onCheckedChange = onDark,
            )
            SwitchItem(
                index = 2,
                count = 3,
                title = "动态取色",
                supporting = "使用系统壁纸生成配色与模糊背景",
                checked = appearance.useWallpaperMonet,
                onCheckedChange = onWallpaperMonet,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("播放")
        SegmentedGroup {
            QualityItem(
                index = 0,
                count = 4,
                quality = appearance.quality,
                onPick = onQuality,
            )
            SwitchItem(
                index = 1,
                count = 4,
                title = "封面配色",
                supporting = "使用专辑封面生成配色",
                checked = appearance.coverAsSeed,
                onCheckedChange = onCoverSeed,
            )
            SwitchItem(
                index = 2,
                count = 4,
                title = "逐字歌词",
                supporting = "按演唱进度高亮歌词",
                checked = appearance.lyricKaraoke,
                onCheckedChange = onLyricKaraoke,
            )
            SwitchItem(
                index = 3,
                count = 4,
                title = "在线补全歌词",
                supporting = "本地歌曲联网查歌词，会发送歌名与艺人",
                checked = appearance.onlineFill,
                onCheckedChange = onOnlineFill,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("界面")
        SegmentedGroup {
            AnimationDesignItem(
                index = 0,
                count = 4,
                style = appearance.playerAnimation,
                onStyle = onPlayerAnimation,
            )
            SeekBarStyleItem(
                index = 1,
                count = 4,
                style = appearance.seekBarStyle,
                onStyle = onSeekBarStyle,
            )
            MotionItem(
                index = 2,
                count = 4,
                tier = appearance.motionTier,
                onTier = onTier,
            )
            RadiusItem(
                index = 3,
                count = 4,
                value = appearance.cardRadius,
                onChange = onRadius,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("关于")
        SegmentedGroup {
            AboutItem(index = 0, count = 1, version = version)
        }

        Spacer(Modifier.height(LocalHomeBottomPadding.current + Space.x4))
    }
    }
    }
}

/** 设置页的网易云账号行：头像 + 昵称/登录入口。 */
@Composable
private fun AccountItem(profile: NeteaseProfile?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = itemShapes(0, 1),
        colors = itemColors(),
        leadingContent = {
            NeteaseAvatar(url = profile?.avatarUrl, size = 40.dp)
        },
        supportingContent = {
            Text(
                if (profile == null) "未登录 · 点击登录"
                else if (profile.vipType > 0) "网易云音乐 · VIP 会员"
                else "网易云音乐 · 已登录",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        },
        trailingContent = {
            Text(
                if (profile == null) "登录" else "已登录",
                style = MaterialTheme.typography.labelLarge,
                color = cs.primary,
            )
        },
    ) {
        Text(
            profile?.nickname ?: "网易云音乐",
            style = MaterialTheme.typography.bodyLarge,
            color = cs.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * 顶部摘要：一块比设置行更亮的 surface container，配一枚 M3E 形状的图标。
 * 这里用 tertiaryContainer 作为小面积强调色；它与列表的底色不抢主次。
 */
@Composable
private fun LibrarySummary(count: Int, scanning: Boolean) {
    val cs = MaterialTheme.colorScheme
    val badgeShape = remember { PolygonShape(MaterialShapes.Cookie9Sided) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(smoothShape(LocalCardRadius.current))
            .background(cs.surfaceContainerHigh)
            .padding(Space.x4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(badgeShape)
                    .background(cs.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                LibraryIcon(cs.onTertiaryContainer, Modifier.size(28.dp))
            }
            Spacer(Modifier.width(Space.x4))
            Column(Modifier.weight(1f)) {
                Text(
                    "本地曲库",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = cs.onSurface,
                )
                Text(
                    if (scanning) "正在扫描" else "$count 首歌曲",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        if (scanning) {
            Spacer(Modifier.height(Space.x3))
            // 只有在真的扫描时才出现；这是活动进度，不是常驻装饰动画。
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

/** 页内分组标题。M3 设置页用标题 + 间距分组，不拿卡片标题充当分组。 */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = Space.x1, bottom = Space.x2)
            .semantics { heading() },
    )
}

/**
 * 分段列表的组容器：组内 2dp，对应 ListItemDefaults.SegmentedGap。
 * 组本身不画底板，边角由每一行的 segmentedShapes 拼出来。
 */
@Composable
private fun SegmentedGroup(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) { content() }
}

@Composable
private fun itemShapes(index: Int, count: Int): ListItemShapes =
    // 每一项都是完整圆角，并且跟随设置里的全局圆角。
    smoothShape(LocalCardRadius.current).let { shape ->
        ListItemShapes(shape, shape, shape, shape, shape, shape)
    }

@Composable
private fun itemColors(): ListItemColors {
    val cs = MaterialTheme.colorScheme
    val tier = LocalMotionTier.current
    val container = when (tier) {
        MotionTier.FULL -> cs.surfaceContainer
        MotionTier.STANDARD -> cs.surfaceContainerLow
        MotionTier.IMMERSIVE -> cs.surfaceContainerLow
    }
    return ListItemDefaults.segmentedColors(
        containerColor = container,
        contentColor = cs.onSurface,
        leadingContentColor = cs.onSurfaceVariant,
        trailingContentColor = cs.onSurfaceVariant,
        supportingContentColor = cs.onSurfaceVariant,
        selectedContainerColor = container,
        selectedContentColor = cs.onSurface,
        selectedLeadingContentColor = cs.onSurfaceVariant,
        selectedTrailingContentColor = cs.onSurfaceVariant,
        selectedSupportingContentColor = cs.onSurfaceVariant,
    )
}

/**
 * 在线音质：显示当前档位，点整行开菜单。选中的档位拿不到时客户端会自动逐级回落。
 */
@Composable
private fun QualityItem(
    index: Int,
    count: Int,
    quality: NeteaseQuality,
    onPick: (NeteaseQuality) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        SegmentedListItem(
            onClick = { open = true },
            shapes = itemShapes(index, count),
            colors = itemColors(),
            supportingContent = {
                Text(
                    "在线歌曲默认音质 · 不可用时自动下一档",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            },
            trailingContent = {
                Box {
                    ValuePill(quality.label)
                    DropdownMenuPopup(
                        expanded = open,
                        onDismissRequest = { open = false },
                    ) {
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(0, 1),
                        ) {
                            NeteaseQuality.entries.forEachIndexed { index, q ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(q.label, style = MaterialTheme.typography.bodyLarge)
                                            Text(
                                                q.detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                    },
                                    shape = MenuDefaults.itemShape(index, NeteaseQuality.entries.size).shape,
                                    trailingContent = if (q == quality) {
                                        { CheckIcon(color = cs.primary, size = 20.dp) }
                                    } else null,
                                    onClick = {
                                        onPick(q)
                                        open = false
                                    },
                                )
                            }
                        }
                    }
                }
            },
        ) {
            Text(
                "音质",
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface,
            )
        }
    }
}

/** 一行开关。整行可点，Switch 只负责显示，语义由 SegmentedListItem 的 checked 状态承担。 */
@Composable
private fun SwitchItem(
    index: Int,
    count: Int,
    title: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = {
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = null)
        },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 配色规范版本：一行里放当前值，点整行开菜单。
 *
 * 这是单选（2021 / 2025），用菜单而不是两行开关。M3 菜单是临时浮层；
 * 当前值保留在右侧的胶囊里，设置页不需要进去才知道选了什么。
 */
@Composable
private fun ColorVersionItem(
    index: Int,
    count: Int,
    value: String,
    onPick: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val options = listOf(false to "2021", true to "2025")
    Box(Modifier.fillMaxWidth()) {
        SegmentedListItem(
            onClick = { open = true },
            shapes = itemShapes(index, count),
            colors = itemColors(),
            supportingContent = {
                Text(
                    "Material 3 配色",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            },
            trailingContent = {
                Box {
                    ValuePill(value)
                    DropdownMenuPopup(
                        expanded = open,
                        onDismissRequest = { open = false },
                    ) {
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(0, 1),
                        ) {
                            options.forEachIndexed { index, (v, label) ->
                                val chosen = (v && value == "2025") || (!v && value == "2021")
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    shape = MenuDefaults.itemShape(index, options.size).shape,
                                    trailingContent = if (chosen) {
                                        { CheckIcon(color = cs.primary, size = 20.dp) }
                                    } else null,
                                    onClick = {
                                        onPick(v)
                                        open = false
                                    },
                                )
                            }
                        }
                    }
                }
            },
        ) {
            Text(
                "配色规范",
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface,
            )
        }
    }
}

/** 右侧的当前值胶囊。只负责显示；点击由整行承担，触控区至少是一整行。 */
@Composable
private fun ValuePill(text: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .height(32.dp)
            .clip(capsuleShape())
            .background(cs.surfaceContainerHigh)
            .padding(start = Space.x3, end = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = cs.onSurface,
        )
        Spacer(Modifier.width(Space.x1))
        ChevronDown(cs.onSurfaceVariant)
    }
}

/**
 * 播放页动画设计：经典（原来的简洁播放页）或律动（黑胶、声波和新进度条）。
 * 和动效风格一样，说明文字和分段按钮放在同一行的 supporting 区里，
 * 组内只有这一项，边角保持完整。
 */
@Composable
private fun AnimationDesignItem(
    index: Int,
    count: Int,
    style: PlayerAnimationStyle,
    onStyle: (PlayerAnimationStyle) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val hint = when (style) {
        PlayerAnimationStyle.CLASSIC -> "原来的播放页"
        PlayerAnimationStyle.LIVELY -> "黑胶、律动声波与新进度条"
    }
    SegmentedListItem(
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.x3))
                Md3eSegmentedRow(
                    options = listOf("经典", "律动"),
                    selectedIndex = when (style) {
                        PlayerAnimationStyle.CLASSIC -> 0
                        PlayerAnimationStyle.LIVELY -> 1
                    },
                    onSelect = { i ->
                        onStyle(
                            if (i == 0) PlayerAnimationStyle.CLASSIC
                            else PlayerAnimationStyle.LIVELY
                        )
                    },
                )
            }
        },
    ) {
        Text(
            "动画设计",
            style = MaterialTheme.typography.bodyLarge,
            color = cs.onSurface,
        )
    }
}

/**
 * 经典播放页的进度条样式：标准直线或 M3 波浪。
 * 律动设计固定使用自己的新进度条，不受这里影响。
 */
@Composable
private fun SeekBarStyleItem(
    index: Int,
    count: Int,
    style: SeekBarStyle,
    onStyle: (SeekBarStyle) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val hint = when (style) {
        SeekBarStyle.STANDARD -> "经典播放页的直线滑块"
        SeekBarStyle.WAVY -> "经典播放页的 M3 波浪进度条"
    }
    SegmentedListItem(
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.x3))
                Md3eSegmentedRow(
                    options = listOf("标准", "波浪"),
                    selectedIndex = when (style) {
                        SeekBarStyle.STANDARD -> 0
                        SeekBarStyle.WAVY -> 1
                    },
                    onSelect = { i ->
                        onStyle(
                            if (i == 0) SeekBarStyle.STANDARD
                            else SeekBarStyle.WAVY
                        )
                    },
                )
            }
        },
    ) {
        Text(
            "进度条样式",
            style = MaterialTheme.typography.bodyLarge,
            color = cs.onSurface,
        )
    }
}

/**
 * 动效风格：不是开关，是三选一。说明文字和分段按钮一起放在这一行的 supporting 区，
 * 所以组里仍然只有一项，共享边角不会被打断。
 */
@Composable
private fun MotionItem(
    index: Int,
    count: Int,
    tier: MotionTier,
    onTier: (MotionTier) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val hint = when (tier) {
        MotionTier.IMMERSIVE -> "减少动效"
        MotionTier.STANDARD -> "默认动效"
        MotionTier.FULL -> "增强回弹与形变"
    }
    SegmentedListItem(
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.x3))
                Md3eSegmentedRow(
                    options = listOf("沉浸", "标准", "灵动"),
                    selectedIndex = when (tier) {
                        MotionTier.IMMERSIVE -> 0
                        MotionTier.STANDARD -> 1
                        MotionTier.FULL -> 2
                    },
                    onSelect = { i ->
                        onTier(
                            when (i) {
                                0 -> MotionTier.IMMERSIVE
                                1 -> MotionTier.STANDARD
                                else -> MotionTier.FULL
                            }
                        )
                    },
                )
            }
        },
    ) {
        Text(
            "动效",
            style = MaterialTheme.typography.bodyLarge,
            color = cs.onSurface,
        )
    }
}

/** 界面圆角：官方八档，滑杆只停在这些值上；右侧小方块实时预览。 */
@Composable
private fun RadiusItem(
    index: Int,
    count: Int,
    value: Int,
    onChange: (Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = { RadiusRow(value = value, onChange = onChange) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "圆角",
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                "$value dp",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AboutItem(index: Int, count: Int, version: String) {
    val cs = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = {
            Text(
                "本地音乐播放器",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        },
        trailingContent = {
            Text(
                "v$version",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = cs.onSurfaceVariant,
            )
        },
    ) {
        Text(
            "莫奈",
            style = MaterialTheme.typography.bodyLarge,
            color = cs.onSurface,
        )
    }
}

/**
 * 圆角一行：滑杆 + 右侧实时示意图。
 *
 * 滑杆只能停在官方十档圆角里的八个值上（4/8/12/16/20/28/32/48），
 * 每格一格就是这个值，不存在 24、30 这种 M3 里没有的圆角。
 */
@Composable
private fun RadiusRow(value: Int, onChange: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val m = LocalM3Motion.current
    val idx = RadiusSteps.indexOf(value)
    val dp = RadiusSteps.all[idx]
    val radiusDp by animateDpAsState(
        targetValue = dp.dp,
        animationSpec = m.defaultSpatialSpec(),
        label = "radius-preview",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = Space.x1, bottom = Space.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val sliderState = rememberSliderState(
            value = idx.toFloat(),
            steps = RadiusSteps.all.size - 2,
            trackRange = 0f..RadiusSteps.all.lastIndex.toFloat(),
        )
        sliderState.value = idx.toFloat()
        Slider(
            state = sliderState,
            onValueChange = {
                onChange(RadiusSteps.all[it.roundToInt().coerceIn(0, RadiusSteps.all.lastIndex)])
            },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Space.x4))
        Box(
            Modifier
                .size(52.dp)
                .clip(smoothShape(radiusDp))
                .background(cs.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$dp",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = cs.onPrimaryContainer,
            )
        }
    }
}
