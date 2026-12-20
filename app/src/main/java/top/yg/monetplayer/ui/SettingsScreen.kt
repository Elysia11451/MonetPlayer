@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package top.yg.monetplayer.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yg.monetplayer.data.Appearance
import top.yg.monetplayer.data.BackdropMode
import top.yg.monetplayer.data.StorageTools
import top.yg.monetplayer.data.UpdateInfo
import top.yg.monetplayer.data.UpdateResult
import top.yg.monetplayer.data.UpdateChecker
import top.yg.monetplayer.netease.NeteaseClient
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
 * - 播放：封面取色、逐字歌词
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
    onPlayerAnimation: (PlayerAnimationStyle) -> Unit = {},
    onSeekBarStyle: (SeekBarStyle) -> Unit = {},
    onQuality: (NeteaseQuality) -> Unit = {},
    onRadius: (Int) -> Unit = {},
    onSpec2025: (Boolean) -> Unit = {},
    backdropMode: BackdropMode = BackdropMode.ROTATION,
    backdropCustom: Boolean = false,
    onBackdropMode: (BackdropMode) -> Unit = {},
    onPickBackdrop: () -> Unit = {},
    onClearBackdrop: () -> Unit = {},
    songCount: Int = 0,
    scanning: Boolean = false,
    version: String = "0.9.4",
    onRescan: () -> Unit = {},
    onImport: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val profile by NeteaseSession.profile.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accountOpen by remember { mutableStateOf(false) }
    var cacheBusy by remember { mutableStateOf(false) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    val ms = LocalM3Motion.current

    val checkUpdate: () -> Unit = {
        if (!updateChecking) {
            updateChecking = true
            scope.launch {
                when (val result = UpdateChecker.check(version)) {
                    is UpdateResult.Available -> {
                        updateInfo = result.info
                    }
                    is UpdateResult.UpToDate -> {
                        Toast.makeText(context, "已是最新版本 v$version", Toast.LENGTH_SHORT).show()
                    }
                    is UpdateResult.Failed -> {
                        Toast.makeText(context, "检查更新失败：${result.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                updateChecking = false
            }
        }
    }
    AnimatedContent(
        targetState = accountOpen,
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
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
            ChoiceItem(
                index = 0,
                count = 3,
                title = "配色规范",
                supporting = "Material 3 配色",
                value = if (appearance.spec2025) "2025" else "2021",
                options = listOf(ChoiceOption("2021"), ChoiceOption("2025")),
                selected = if (appearance.spec2025) 1 else 0,
                onSelect = { onSpec2025(it == 1) },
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
                supporting = "使用系统壁纸生成配色",
                checked = appearance.useWallpaperMonet,
                onCheckedChange = onWallpaperMonet,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("背景")
        SegmentedGroup {
            val custom = backdropMode == BackdropMode.CUSTOM && backdropCustom
            ChoiceItem(
                index = 0,
                count = 2,
                title = "背景样式",
                supporting = if (custom) "正在使用你从图库选择的图片"
                    else "Material 3 Expressive 官方形状背景",
                value = if (custom) "图库" else "M3E",
                options = listOf(
                    ChoiceOption("M3E 背景", "官方形状与主题色"),
                    ChoiceOption("图库图片", "从系统图库选择一张自己的图片"),
                ),
                selected = if (custom) 1 else 0,
                onSelect = {
                    if (it == 0) onBackdropMode(BackdropMode.ROTATION) else onPickBackdrop()
                },
            )
            ActionItem(
                index = 1,
                count = 2,
                title = "恢复默认背景",
                supporting = "清除自选图片，回到 M3E 形状背景",
                trailing = if (backdropCustom) "恢复" else "默认",
                enabled = backdropCustom,
                onClick = onClearBackdrop,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("播放")
        SegmentedGroup {
            ChoiceItem(
                index = 0,
                count = 3,
                title = "音质",
                supporting = "在线歌曲默认音质 · 不可用时自动下一档",
                value = appearance.quality.label,
                options = NeteaseQuality.entries.map { ChoiceOption(it.label, it.detail) },
                selected = NeteaseQuality.entries.indexOf(appearance.quality),
                onSelect = { onQuality(NeteaseQuality.entries[it]) },
            )
            SwitchItem(
                index = 1,
                count = 3,
                title = "封面配色",
                supporting = "使用专辑封面生成配色",
                checked = appearance.coverAsSeed,
                onCheckedChange = onCoverSeed,
            )
            SwitchItem(
                index = 2,
                count = 3,
                title = "逐字歌词",
                supporting = "按演唱进度高亮歌词",
                checked = appearance.lyricKaraoke,
                onCheckedChange = onLyricKaraoke,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("界面")
        SegmentedGroup {
            ChoiceItem(
                index = 0,
                count = 4,
                title = "动画设计",
                supporting = when (appearance.playerAnimation) {
                    PlayerAnimationStyle.CLASSIC -> "原来的播放页"
                    PlayerAnimationStyle.LIVELY -> "黑胶、律动声波与新进度条"
                },
                value = when (appearance.playerAnimation) {
                    PlayerAnimationStyle.CLASSIC -> "经典"
                    PlayerAnimationStyle.LIVELY -> "律动"
                },
                options = listOf(ChoiceOption("经典"), ChoiceOption("律动")),
                selected = when (appearance.playerAnimation) {
                    PlayerAnimationStyle.CLASSIC -> 0
                    PlayerAnimationStyle.LIVELY -> 1
                },
                onSelect = {
                    onPlayerAnimation(
                        if (it == 0) PlayerAnimationStyle.CLASSIC
                        else PlayerAnimationStyle.LIVELY
                    )
                },
            )
            ChoiceItem(
                index = 1,
                count = 4,
                title = "进度条样式",
                supporting = when (appearance.seekBarStyle) {
                    SeekBarStyle.STANDARD -> "经典播放页的直线滑块"
                    SeekBarStyle.WAVY -> "经典播放页的 M3 波浪进度条"
                },
                value = when (appearance.seekBarStyle) {
                    SeekBarStyle.STANDARD -> "标准"
                    SeekBarStyle.WAVY -> "波浪"
                },
                options = listOf(ChoiceOption("标准"), ChoiceOption("波浪")),
                selected = when (appearance.seekBarStyle) {
                    SeekBarStyle.STANDARD -> 0
                    SeekBarStyle.WAVY -> 1
                },
                onSelect = {
                    onSeekBarStyle(
                        if (it == 0) SeekBarStyle.STANDARD else SeekBarStyle.WAVY
                    )
                },
            )
            ChoiceItem(
                index = 2,
                count = 4,
                title = "动效",
                supporting = when (appearance.motionTier) {
                    MotionTier.IMMERSIVE -> "减少动效"
                    MotionTier.STANDARD -> "默认动效"
                    MotionTier.FULL -> "增强回弹与形变"
                },
                value = when (appearance.motionTier) {
                    MotionTier.IMMERSIVE -> "沉浸"
                    MotionTier.STANDARD -> "标准"
                    MotionTier.FULL -> "灵动"
                },
                options = listOf(
                    ChoiceOption("沉浸"),
                    ChoiceOption("标准"),
                    ChoiceOption("灵动"),
                ),
                selected = when (appearance.motionTier) {
                    MotionTier.IMMERSIVE -> 0
                    MotionTier.STANDARD -> 1
                    MotionTier.FULL -> 2
                },
                onSelect = {
                    onTier(
                        when (it) {
                            0 -> MotionTier.IMMERSIVE
                            1 -> MotionTier.STANDARD
                            else -> MotionTier.FULL
                        }
                    )
                },
            )
            RadiusItem(
                index = 3,
                count = 4,
                value = appearance.cardRadius,
                onChange = onRadius,
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("储存空间")
        SegmentedGroup {
            ActionItem(
                index = 0,
                count = 1,
                title = "清理缓存",
                supporting = "封面图片、歌词、临时文件与在线播放缓存",
                trailing = if (cacheBusy) "清理中…" else "清理",
                enabled = !cacheBusy,
                onClick = {
                    if (!cacheBusy) {
                        scope.launch {
                            cacheBusy = true
                            var freed = StorageTools.clearAppCache(context)
                            freed += StorageTools.clearMusicCache(context)
                            TrackCovers.clearAll()
                            RemoteImages.clearAll()
                            Backdrops.clear()
                            NeteaseClient.clearHomeCache()
                            cacheBusy = false
                            Toast.makeText(
                                context,
                                "已清理缓存 ${formatBytes(freed)}",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
            )
        }

        Spacer(Modifier.height(Space.x6))

        SectionTitle("关于")
        SegmentedGroup {
            AboutItem(index = 0, count = 2, version = version)
            ActionItem(
                index = 1,
                count = 2,
                title = "检查更新",
                supporting = "从 GitHub Releases 获取最新版本",
                trailing = if (updateChecking) "检查中…" else "检查",
                enabled = !updateChecking,
                onClick = checkUpdate,
            )
        }

        Spacer(Modifier.height(LocalHomeBottomPadding.current + Space.x4))
    }
    }
    }
    updateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { updateInfo = null },
            title = { Text("发现新版本 v${info.version}") },
            text = {
                Column {
                    Text(
                        "当前版本 v$version",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (info.notes.isNotBlank()) {
                        Spacer(Modifier.height(Space.x2))
                        Text(
                            info.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.url))
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        updateInfo = null
                    },
                ) { Text("前往下载") }
            },
            dismissButton = {
                TextButton(onClick = { updateInfo = null }) { Text("稍后") }
            },
        )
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
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = if (checked) {
                    { CheckIcon(color = MaterialTheme.colorScheme.onPrimary, size = 16.dp) }
                } else null,
            )
        },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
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

/** 可点击的设置动作行：清理缓存、检查更新这类一次性动作。 */
@Composable
private fun ActionItem(
    index: Int,
    count: Int,
    title: String,
    supporting: String,
    trailing: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = { if (enabled) onClick() },
        shapes = itemShapes(index, count),
        colors = itemColors(),
        supportingContent = {
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        },
        trailingContent = if (trailing != null) {
            {
                Text(
                    trailing,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (enabled) cs.primary else cs.onSurfaceVariant,
                )
            }
        } else null,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) cs.onSurface else cs.onSurfaceVariant,
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return if (unit == 0) "$bytes B"
    else String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
}

private data class ChoiceOption(val label: String, val detail: String? = null)

/**
 * 设置页统一的选项行：左边标题和说明，右边一个 M3E 小胶囊显示当前值；
 * 点开是官方 DropdownMenuPopup，列表里用对勾标出当前项。
 * 配色规范、音质、动画设计、进度条样式、动效都走这一套，不再各画各的控件。
 */
@Composable
private fun ChoiceItem(
    index: Int,
    count: Int,
    title: String,
    supporting: String,
    value: String,
    options: List<ChoiceOption>,
    selected: Int,
    onSelect: (Int) -> Unit,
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
                    supporting,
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
                            options.forEachIndexed { i, option ->
                                DropdownMenuItem(
                                    text = {
                                        if (option.detail == null) {
                                            Text(option.label)
                                        } else {
                                            Column {
                                                Text(
                                                    option.label,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                )
                                                Text(
                                                    option.detail,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = cs.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    },
                                    shape = MenuDefaults.itemShape(i, options.size).shape,
                                    trailingContent = if (i == selected) {
                                        { CheckIcon(color = cs.primary, size = 20.dp) }
                                    } else null,
                                    onClick = {
                                        onSelect(i)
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
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface,
            )
        }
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
