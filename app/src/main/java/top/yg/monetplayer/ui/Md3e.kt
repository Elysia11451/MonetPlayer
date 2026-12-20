@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package top.yg.monetplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 官方 Material 3 Expressive 组件的薄适配层。
 *
 * 尺寸、颜色、形状形变、按压反馈和无障碍全部交给 material3 自带组件；
 * 这里只保留应用内部的短名称和少量参数映射，不再自己绘制按钮表面。
 */

enum class Md3eSize { XS, S, M, L, XL }
enum class Md3eVariant { FILLED, TONAL, ELEVATED, OUTLINED, TEXT }

private val Md3eSize.height: Dp
    get() = when (this) {
        Md3eSize.XS -> ButtonDefaults.ExtraSmallContainerHeight
        Md3eSize.S -> ButtonDefaults.MinHeight
        Md3eSize.M -> ButtonDefaults.MediumContainerHeight
        Md3eSize.L -> ButtonDefaults.LargeContainerHeight
        Md3eSize.XL -> ButtonDefaults.ExtraLargeContainerHeight
    }

@Composable
fun Md3eButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: Md3eVariant = Md3eVariant.FILLED,
    size: Md3eSize = Md3eSize.S,
    enabled: Boolean = true,
    icon: (@Composable (Color, Dp) -> Unit)? = null,
) {
    val height = size.height
    val shapes = ButtonDefaults.shapesFor(height)
    val contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = icon != null)
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            icon(LocalContentColor.current, ButtonDefaults.iconSizeFor(height))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val buttonModifier = modifier.height(height)
    when (variant) {
        Md3eVariant.FILLED -> Button(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
        Md3eVariant.TONAL -> FilledTonalButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
        Md3eVariant.ELEVATED -> ElevatedButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
        Md3eVariant.OUTLINED -> OutlinedButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
        Md3eVariant.TEXT -> TextButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            contentPadding = contentPadding,
            content = content,
        )
    }
}

@Composable
fun Md3eIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    variant: Md3eVariant = Md3eVariant.TEXT,
    size: Dp = 48.dp,
    enabled: Boolean = true,
    contentColor: Color? = null,
    icon: @Composable (Color) -> Unit,
) {
    val bucket = when {
        size <= 36.dp -> 0
        size <= 44.dp -> 1
        size <= 64.dp -> 2
        size <= 110.dp -> 3
        else -> 4
    }
    val containerSize: DpSize = when (bucket) {
        0 -> IconButtonDefaults.extraSmallContainerSize()
        1 -> IconButtonDefaults.smallContainerSize()
        2 -> IconButtonDefaults.mediumContainerSize()
        3 -> IconButtonDefaults.largeContainerSize()
        else -> IconButtonDefaults.extraLargeContainerSize()
    }
    val shape = when (bucket) {
        0 -> IconButtonDefaults.extraSmallRoundShape
        1 -> IconButtonDefaults.smallRoundShape
        2 -> IconButtonDefaults.mediumRoundShape
        3 -> IconButtonDefaults.largeRoundShape
        else -> IconButtonDefaults.extraLargeRoundShape
    }
    val pressedShape = when (bucket) {
        0 -> IconButtonDefaults.extraSmallPressedShape
        1 -> IconButtonDefaults.smallPressedShape
        2 -> IconButtonDefaults.mediumPressedShape
        3 -> IconButtonDefaults.largePressedShape
        else -> IconButtonDefaults.extraLargePressedShape
    }
    val shapes = IconButtonDefaults.shapes(shape = shape, pressedShape = pressedShape)
    val buttonModifier = modifier
        .size(containerSize)
        .semantics { this.contentDescription = contentDescription }
    val content: @Composable () -> Unit = { icon(LocalContentColor.current) }
    val colors = when (variant) {
        Md3eVariant.FILLED -> if (contentColor != null)
            IconButtonDefaults.filledIconButtonColors(contentColor = contentColor)
        else IconButtonDefaults.filledIconButtonColors()
        Md3eVariant.TONAL -> if (contentColor != null)
            IconButtonDefaults.filledTonalIconButtonColors(contentColor = contentColor)
        else IconButtonDefaults.filledTonalIconButtonColors()
        Md3eVariant.OUTLINED -> if (contentColor != null)
            IconButtonDefaults.outlinedIconButtonColors(contentColor = contentColor)
        else IconButtonDefaults.outlinedIconButtonColors()
        else -> if (contentColor != null)
            IconButtonDefaults.iconButtonColors(contentColor = contentColor)
        else IconButtonDefaults.iconButtonColors()
    }
    when (variant) {
        Md3eVariant.FILLED -> FilledIconButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            colors = colors,
            content = content,
        )
        Md3eVariant.TONAL -> FilledTonalIconButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            colors = colors,
            content = content,
        )
        Md3eVariant.OUTLINED -> OutlinedIconButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            colors = colors,
            content = content,
        )
        else -> IconButton(
            onClick = onClick,
            shapes = shapes,
            modifier = buttonModifier,
            enabled = enabled,
            colors = colors,
            content = content,
        )
    }
}

/**
 * M3E 搜索入口：首页顶部的搜索胶囊。只负责显示，点击后进入搜索页。
 * 几何、容器色、图标与文字样式和 [Md3eSearchField] 保持一致，
 * 两个页面不再各画一套搜索栏。
 */
@Composable
fun Md3eSearchEntry(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val radius = LocalCardRadius.current
    val shape = remember(radius) { smoothShape(radius) }
    Row(
        modifier
            .height(56.dp)
            .floatingSurface(shape, cs.surfaceContainerHigh, elevation = 4.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchIcon(cs.onSurfaceVariant, Modifier.size(22.dp))
        Spacer(Modifier.width(Space.x3))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * M3E 搜索输入框：搜索页使用。外形与首页的 [Md3eSearchEntry] 相同，
 * 输入、清除和软键盘搜索键都在这里统一处理。
 */
@Composable
fun Md3eSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
    onClear: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val radius = LocalCardRadius.current
    val shape = remember(radius) { smoothShape(radius) }
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
        placeholder = {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = { SearchIcon(cs.onSurfaceVariant, Modifier.size(22.dp)) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(
                    onClick = { if (onClear != null) onClear() else onValueChange("") },
                ) {
                    ClearIcon(cs.onSurfaceVariant, Modifier.size(18.dp))
                }
            }
        } else null,
        shape = shape,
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
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    )
}

/** 分区标题：MD3E 里那种小小的、拉开字距的标签。 */
@Composable
fun Md3eSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = Space.x1, bottom = Space.x2),
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
    )
}

/**
 * 分段选择：官方 connected button group 的单选实现。
 * 由 ToggleButton 和官方连接处形状完成选中、按压形变，不再自己画滑动胶囊。
 */
@Composable
fun Md3eSegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val shapes = when {
                options.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = index == selectedIndex,
                onCheckedChange = { checked ->
                    if (checked && index != selectedIndex) onSelect(index)
                },
                modifier = Modifier.weight(1f),
                buttonSize = ToggleButtonSize.Small,
                shapes = shapes,
                contentPadding = ToggleButtonDefaults.contentPaddingFor(ToggleButtonSize.Small),
                content = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

/**
 * 播放进度条：官方 Slider。
 * 这里只保留拖动结束后等待播放器回报位置的逻辑，组件本身完全使用官方实现。
 */
@Composable
fun Md3eSeekBar(
    progress: () -> Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var pending by remember { mutableStateOf<Float?>(null) }
    val actual = progress().coerceIn(0f, 1f)
    LaunchedEffect(actual, pending) {
        val p = pending ?: return@LaunchedEffect
        if (kotlin.math.abs(actual - p) < 0.01f) {
            pending = null
        } else {
            delay(700)
            pending = null
        }
    }
    val value = (drag ?: pending ?: actual).coerceIn(0f, 1f)
    val sliderState = rememberSliderState(value = value)
    sliderState.value = value
    Slider(
        state = sliderState,
        onValueChange = { drag = it; pending = null },
        onValueChangeFinished = {
            val f = drag
            drag = null
            if (f != null) {
                pending = f
                onSeek(f)
            }
        },
        modifier = modifier,
    )
}

/**
 * 吃掉落在这一层的手势，不再穿透到下面的列表。
 */
fun Modifier.blockTouchesBehind(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        }
    }
}

/**
 * 页面大标题。使用官方 M3E 的 headlineLargeEmphasized 字体样式。
 */
@Composable
fun PageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.headlineLargeEmphasized,
            color = cs.onSurface,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(Space.x1))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }
    }
}
