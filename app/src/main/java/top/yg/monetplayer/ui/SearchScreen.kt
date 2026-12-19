package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yg.monetplayer.model.Track
import top.yg.monetplayer.netease.NeteaseClient
import top.yg.monetplayer.data.SearchHistoryStore

/**
 * 搜索页。
 *
 * 输入框就是一颗 surfaceContainerHigh 胶囊，输入即筛，不分词、不联网——
 * 曲库本来就在内存里，按标题/艺人/专辑做包含匹配即可，几毫秒出结果。
 */
@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
fun SearchScreen(
    tracks: List<Track>,
    currentId: Long?,
    initialSource: Int = 0,
    favoriteIds: List<Long> = emptyList(),
    onToggleFavorite: (Long) -> Unit = {},
    onPlay: (Int, androidx.compose.ui.geometry.Rect?) -> Unit,
    onPlayOnline: (List<Track>, Int, androidx.compose.ui.geometry.Rect?) -> Unit = { _, _, _ -> },
    onBack: (() -> Unit)? = null,
    sharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    avScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var openingId by remember { mutableStateOf<Long?>(null) }
    var source by remember { mutableIntStateOf(initialSource) }
    var onlineResults by remember { mutableStateOf<List<Track>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var onlineError by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(SearchHistoryStore.load(context)) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    // 这一页就是"来搜索"的：直接聚焦输入框，省掉再点一下才弹键盘。
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    val favoriteSet = remember(favoriteIds) { favoriteIds.toSet() }
    val resultsGridState = rememberLazyGridState()
    val resultsScrolled = rememberGridScrolled(resultsGridState)

    val results = remember(query, tracks) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else tracks.filter {
            it.title.contains(q, true) ||
                it.artist.contains(q, true) ||
                it.album.contains(q, true)
        }
    }

    val runOnlineSearch: (String) -> Unit = { raw ->
        val q = raw.trim()
        if (q.isNotEmpty() && !searching) {
            SearchHistoryStore.add(context, q)
            history = SearchHistoryStore.load(context)
            keyboard?.hide()
            searching = true
            onlineError = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { NeteaseClient.search(q, 30) }
                }
                searching = false
                searched = true
                result.onSuccess { onlineResults = it }
                    .onFailure { onlineError = "搜索失败，请检查网络后重试" }
            }
        }
    }

    // 键盘上的"搜索"键。本地模式按输入即筛，这里只负责收键盘、记历史；
    // 网易云模式才真正发请求。
    val submitSearch: () -> Unit = {
        val q = query.trim()
        if (q.isNotEmpty()) {
            if (source == 1) runOnlineSearch(q)
            else {
                SearchHistoryStore.add(context, q)
                history = SearchHistoryStore.load(context)
            }
        }
        keyboard?.hide()
        focusManager.clearFocus()
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
    val wide = maxWidth >= 600.dp
    Box(Modifier.fillMaxSize()) {
    Column(
        if (wide) {
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxHeight()
                .widthIn(max = 820.dp)
                .fillMaxWidth()
        } else {
            Modifier.fillMaxSize()
        }
    ) {
        // 搜索页不再重复写"搜索"标题：返回键 + 输入框本身就是这一屏的全部标题。
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Page.horizontal, vertical = Page.top),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                Md3eIconButton(
                    onClick = onBack,
                    contentDescription = "返回曲库",
                    size = 48.dp,
                    icon = { c -> BackIcon(c) },
                )
                Spacer(Modifier.width(Space.x2))
            }
            // 这里不能用 material3 的 SearchBar(state, inputField)：它为了等
            // ExpandedSearchBar 接管输入，会用 InterceptPlatformTextInput 屏蔽软键盘，
            // 而本页始终把结果放在下方、从不展开，结果就是点进来打不了字。
            // 用普通 TextField 做同样的胶囊即可，输入与"搜索"键都正常。
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                placeholder = {
                    Text(
                        "搜索歌曲、艺人或专辑",
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant,
                    )
                },
                leadingIcon = { SearchIcon(cs.onSurfaceVariant, Modifier.size(22.dp)) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            ClearIcon(cs.onSurfaceVariant, Modifier.size(18.dp))
                        }
                    }
                } else null,
                shape = capsuleShape(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = cs.surfaceContainerHigh,
                    unfocusedContainerColor = cs.surfaceContainerHigh,
                    disabledContainerColor = cs.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = cs.primary,
                    focusedTextColor = cs.onSurface,
                    unfocusedTextColor = cs.onSurface,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
            )
        }

        Spacer(Modifier.height(Space.x3))
        Md3eSegmentedRow(
            options = listOf("本地", "网易云"),
            selectedIndex = source,
            onSelect = { source = it },
            modifier = Modifier.padding(horizontal = Page.horizontal),
        )

        Spacer(Modifier.height(Space.x4))

        Box(Modifier.fillMaxSize()) {
        if (query.isBlank()) {
            SearchHistoryPanel(
                history = history,
                modifier = Modifier.padding(horizontal = Page.horizontal),
                onPick = { item ->
                    query = item
                    if (source == 1) {
                        runOnlineSearch(item)
                    } else {
                        keyboard?.hide()
                        focusManager.clearFocus()
                    }
                },
                onRemove = { item ->
                    SearchHistoryStore.remove(context, item)
                    history = SearchHistoryStore.load(context)
                },
                onClear = {
                    SearchHistoryStore.clear(context)
                    history = emptyList()
                },
            )
        } else if (source == 0) {
            when {
                results.isEmpty() -> Hint("没有匹配的歌曲")
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (wide) 2 else 1),
                    state = resultsGridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdgeBlur(top = resultsScrolled, bottom = true),
                    contentPadding = PaddingValues(
                        start = Space.x4,
                        end = Space.x4,
                        bottom = LocalHomeBottomPadding.current + Space.x4,
                    ),
                    verticalArrangement = Arrangement.spacedBy(CardTokens.gap),
                    horizontalArrangement = Arrangement.spacedBy(Space.x3),
                ) {
                    gridItems(
                        results,
                        key = { it.id },
                        contentType = { "track-row" },
                    ) { t ->
                        TrackRow(
                            track = t,
                            playing = t.id == currentId,
                            favorite = t.id in favoriteSet,
                            onToggleFavorite = { onToggleFavorite(t.id) },
                            sharedScope = if (openingId == t.id) sharedScope else null,
                            avScope = if (openingId == t.id) avScope else null,
                            onClick = { rect ->
                                val i = tracks.indexOfFirst { it.id == t.id }
                                if (i >= 0) {
                                    openingId = t.id
                                    onPlay(i, rect)
                                }
                            },
                        )
                    }
                }
            }
        } else {
            when {
                searching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .width(120.dp)
                            .padding(top = Space.x5),
                    )
                }

                onlineError != null -> Hint(onlineError!!)
                !searched -> Hint("输入歌名或艺人，按搜索键联网搜索")
                onlineResults.isEmpty() -> Hint("没有找到歌曲")
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (wide) 2 else 1),
                    state = resultsGridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdgeBlur(top = resultsScrolled, bottom = true),
                    contentPadding = PaddingValues(
                        start = Space.x4,
                        end = Space.x4,
                        bottom = LocalHomeBottomPadding.current + Space.x4,
                    ),
                    verticalArrangement = Arrangement.spacedBy(CardTokens.gap),
                    horizontalArrangement = Arrangement.spacedBy(Space.x3),
                ) {
                    gridItems(
                        onlineResults,
                        key = { it.id },
                        contentType = { "track-row" },
                    ) { t ->
                        TrackRow(
                            track = t,
                            playing = t.id == currentId,
                            onClick = { rect ->
                                val i = onlineResults.indexOfFirst { it.id == t.id }
                                if (i >= 0) onPlayOnline(onlineResults, i, rect)
                            },
                        )
                    }
                }
            }
        }
            TopEdgeScrim(
                visible = resultsScrolled,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .height(Space.x6),
            )
        }
    }
    }
    }
}

@Composable
private fun SearchHistoryPanel(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.x1, vertical = Space.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "搜索历史",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (history.isNotEmpty()) {
                Md3eButton(
                    text = "清空",
                    onClick = onClear,
                    variant = Md3eVariant.TEXT,
                    size = Md3eSize.XS,
                )
            }
        }
        if (history.isEmpty()) {
            Text(
                "搜索过的歌名、艺人会留在这里",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.x1, vertical = Space.x4),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = LocalHomeBottomPadding.current + Space.x4),
                verticalArrangement = Arrangement.spacedBy(Space.x1),
            ) {
                items(
                    history,
                    key = { it },
                    contentType = { "history-row" },
                ) { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(smoothShape(Corner.l))
                            .clickable { onPick(item) }
                            .padding(horizontal = Space.x2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HistoryIcon(cs.onSurfaceVariant, size = 20.dp)
                        Spacer(Modifier.width(Space.x3))
                        Text(
                            item,
                            style = MaterialTheme.typography.bodyLarge,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Md3eIconButton(
                            onClick = { onRemove(item) },
                            contentDescription = "删除搜索记录 $item",
                            size = 40.dp,
                            icon = { c -> ClearIcon(c, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x5),
        )
    }
}
