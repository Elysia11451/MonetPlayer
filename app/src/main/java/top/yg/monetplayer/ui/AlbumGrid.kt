package top.yg.monetplayer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.model.Track

/**
 * 曲库的专辑区：双列等宽网格。
 *
 * 封面是纯封面，不再把歌名/艺人和播放条塞在封面上——文字在封面下面。
 * 滚动边缘的吸入/淡出交给整块列表的渐进模糊 + 页面遮罩，不给每张卡片另加 RenderEffect。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AlbumGrid(
    tracks: List<Track>,
    currentId: Long?,
    onPlay: (Int, Rect?) -> Unit,
    onLongSelect: (Track) -> Unit = {},
    selecting: Boolean = false,
    picked: Set<Long> = emptySet(),
    onToggleSelect: (Track) -> Unit = {},
    favoriteIds: List<Long> = emptyList(),
    onToggleFavorite: (Long) -> Unit = {},
    contentTop: Dp = 0.dp,
    state: LazyGridState = rememberLazyGridState(),
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) return
    var openingId by remember { mutableStateOf<Long?>(null) }
    val m = LocalM3Motion.current
    val favoriteSet = remember(favoriteIds) { favoriteIds.toSet() }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 164.dp),
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Page.horizontal,
            end = Page.horizontal,
            top = contentTop,
            bottom = maxOf(Space.x8 * 3, LocalHomeBottomPadding.current + Space.x4),
        ),
        horizontalArrangement = Arrangement.spacedBy(Space.x3),
        verticalArrangement = Arrangement.spacedBy(Space.x4),
    ) {
        itemsIndexed(
            items = tracks,
            key = { _, t -> t.id },
            contentType = { _, _ -> "album-tile" },
        ) { index, track ->
            AlbumCard(
                track = track,
                playing = track.id == currentId,
                favorite = track.id in favoriteSet,
                sharedScope = if (openingId == track.id) sharedScope else null,
                avScope = if (openingId == track.id) avScope else null,
                onClickPlay = {
                    if (selecting) {
                        onToggleSelect(track)
                    } else {
                        openingId = track.id
                        onPlay(index, null)
                    }
                },
                onLongClick = {
                    if (selecting) onToggleSelect(track) else onLongSelect(track)
                },
                onToggleFavorite = { onToggleFavorite(track.id) },
                selecting = selecting,
                picked = picked.contains(track.id),
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = m.fastEffectsSpec(),
                        placementSpec = m.defaultSpatialSpec(),
                        fadeOutSpec = m.fastEffectsSpec(),
                    ),
            )
        }
    }
}

/**
 * 网格里的一首歌：封面在上，歌名/艺人在下。
 * 封面与文字不再共用"封面下沿音调牌"——那会把标题压在图片上，缩小封面可读面积。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun AlbumCard(
    track: Track,
    playing: Boolean,
    favorite: Boolean,
    sharedScope: androidx.compose.animation.SharedTransitionScope?,
    avScope: androidx.compose.animation.AnimatedVisibilityScope?,
    onClickPlay: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    selecting: Boolean,
    picked: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = TrackCovers.peek(track.id),
        track.id,
    ) {
        value = TrackCovers.peek(track.id)
        if (value == null) value = TrackCovers.load(context, track)
    }
    val radius = LocalCardRadius.current
    val clip = remember(radius) { smoothShape(radius) }
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClickPlay,
                onLongClick = onLongClick,
            )
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(clip)
                .background(cs.surfaceContainerHighest)
        ) {
            // 官方容器变换的起点
            Box(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (sharedScope != null && avScope != null) {
                            with(sharedScope) {
                                Modifier.sharedBounds(
                                    rememberSharedContentState("cover-${track.id}"),
                                    animatedVisibilityScope = avScope,
                                    boundsTransform = rememberM3BoundsTransform(),
                                    resizeMode = androidx.compose.animation.SharedTransitionScope.ResizeMode
                                        .scaleToBounds(ContentScale.Crop, Alignment.Center),
                                )
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val image = bitmap
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    MonetPlaceholder(
                        seed = track.title.hashCode(),
                        fillColor = cs.surfaceContainerHighest,
                        lineColor = cs.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            // 多选：勾选浮在封面角上，文字仍在下面。
            if (selecting) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(Space.x2)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (picked) cs.primary else cs.surfaceContainerHighest)
                        .then(
                            if (picked) Modifier
                            else Modifier.border(2.dp, cs.outline, CircleShape)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (picked) CheckIcon(color = cs.onPrimary, size = 16.dp)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = Space.x1, end = Space.x1, top = Space.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.titleMedium.let {
                        if (playing) MaterialTheme.typography.titleMediumEmphasized else it
                    },
                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (playing) cs.primary else cs.onSurface,
                )
                Spacer(Modifier.size(Space.x1))
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = cs.onSurfaceVariant,
                )
            }
            if (!selecting) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = onToggleFavorite,
                        )
                        .semantics {
                            contentDescription = if (favorite) {
                                "取消收藏 ${track.title}"
                            } else {
                                "收藏 ${track.title}"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    FavoriteIcon(
                        filled = favorite,
                        color = if (favorite) cs.error else cs.onSurfaceVariant,
                        size = 20.dp,
                    )
                }
            }
        }
    }
}
