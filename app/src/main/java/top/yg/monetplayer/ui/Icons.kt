package top.yg.monetplayer.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.R

/**
 * 图标统一使用 Google Material Symbols Rounded（官方默认图标集，Apache-2.0）。
 *
 * From M3：官方图标规范要求整个产品保持同一套图标风格；能用的符号不要自绘。
 * 这里用 Rounded 风格，与 M3E 的圆角形状体系一致；主控制用 fill1，导航/次级操作用 outlined。
 * 旧的莫奈手绘图标（返回、播放、队列、模式等）全部删除——手绘线条和官方符号混在一起，
 * 就是播放页看起来"割裂"的根源。
 */
@Composable
private fun SymbolIcon(
    @DrawableRes id: Int,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        painter = painterResource(id),
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size),
    )
}

@Composable
fun PlayIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_play_arrow, color, size, modifier)

/** 实心播放三角：卡片上的播放标。 */
@Composable
fun PlayTriangle(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_play_arrow, color, size, modifier)

@Composable
fun PauseIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_pause, color, size, modifier)

/** 扫描/刷新。 */
@Composable
fun RefreshIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_refresh, color, size, modifier)

/** 勾选。 */
@Composable
fun CheckIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_check, color, size, modifier)

@Composable
fun PlusIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_add, color, size, modifier)

/** 返回：官方 arrow_back，不再是一根手绘折线。 */
@Composable
fun BackIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_arrow_back, color, size, modifier)

@Composable
fun PrevIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_skip_previous, color, size, modifier)

@Composable
fun NextIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_skip_next, color, size, modifier)

@Composable
fun ShuffleIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_shuffle, color, size, modifier)

/** 顺序播放：官方 playlist_play（列表按顺序播放）。 */
@Composable
fun SequentialIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_playlist_play, color, size, modifier)

@Composable
fun RepeatIcon(one: Boolean, color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(if (one) R.drawable.ms_repeat_one else R.drawable.ms_repeat, color, size, modifier)

/** 曲库：官方 library_music。 */
@Composable
fun LibraryIcon(
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) = SymbolIcon(
    if (filled) R.drawable.ms_library_music else R.drawable.ms_library_music_outline,
    color, 24.dp, modifier,
)

@Composable
fun SettingsIcon(
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) = SymbolIcon(
    if (filled) R.drawable.ms_settings else R.drawable.ms_settings_outline,
    color, 24.dp, modifier,
)

/** 正在播放时列表行尾的三道小条：状态图形，不是图标。 */
@Composable
fun PlayingBars(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.16f
        fun bar(x: Float, from: Float, to: Float) {
            drawLine(
                color,
                Offset(x * s, from * s),
                Offset(x * s, to * s),
                strokeWidth = w,
                cap = StrokeCap.Round,
            )
        }
        bar(0.2f, 0.38f, 0.72f)
        bar(0.5f, 0.24f, 0.80f)
        bar(0.8f, 0.46f, 0.72f)
    }
}

/** 次级按钮：圆底 + 图标。active 时用 primaryContainer 表示开关已打开。 */
@Composable
fun IconChip(
    onClick: () -> Unit,
    label: String,
    active: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .semantics { contentDescription = label }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** 搜索。 */
@Composable
fun SearchIcon(color: Color, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_search, color, 24.dp, modifier)

/** 清空。 */
@Composable
fun ClearIcon(color: Color, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_close, color, 20.dp, modifier)

/** 歌词：官方 lyrics 符号。 */
@Composable
fun LyricsIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_lyrics, color, size, modifier)

/** 播放队列：官方 queue_music，不再和歌词图标撞形状。 */
@Composable
fun QueueIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_queue_music, color, size, modifier)

@Composable
fun ChevronDown(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_keyboard_arrow_down, color, size, modifier)

/** 首页（网易云推荐）。 */
@Composable
fun HomeIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_home, color, size, modifier)

/** 账号头像占位。 */
@Composable
fun PersonIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_person, color, size, modifier)

/** 收藏：实心 / 空心两种状态，同一套官方 heart 图形。 */
@Composable
fun FavoriteIcon(
    filled: Boolean,
    color: Color,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
) = SymbolIcon(
    if (filled) R.drawable.ms_favorite else R.drawable.ms_favorite_border,
    color, size, modifier,
)

@Composable
fun HistoryIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_history, color, size, modifier)

@Composable
fun TimerIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_timer, color, size, modifier)

@Composable
fun SortIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_sort, color, size, modifier)

@Composable
fun DragHandleIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_drag_handle, color, size, modifier)

@Composable
fun DeleteIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_delete, color, size, modifier)

@Composable
fun EditIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_edit, color, size, modifier)

@Composable
fun PlaylistAddIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_playlist_add, color, size, modifier)

@Composable
fun BarChartIcon(
    color: Color,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) = SymbolIcon(
    if (filled) R.drawable.ms_bar_chart else R.drawable.ms_bar_chart_outline,
    color, size, modifier,
)

@Composable
fun MoreIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_more_vert, color, size, modifier)

/** 横屏 / 旋转屏幕。 */
@Composable
fun ScreenRotationIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_screen_rotation, color, size, modifier)

/** 列表视图。 */
@Composable
fun ViewListIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_view_list, color, size, modifier)

/** 网格视图。 */
@Composable
fun GridViewIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    SymbolIcon(R.drawable.ms_grid_view, color, size, modifier)
