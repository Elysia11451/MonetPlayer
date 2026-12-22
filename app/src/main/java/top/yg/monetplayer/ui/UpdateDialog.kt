package top.yg.monetplayer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yg.monetplayer.update.UpdateInfo
import top.yg.monetplayer.update.UpdateUiState

/**
 * 更新弹窗：先展示版本说明，下载完成后由用户点"安装"。
 * 下载中不允许关闭，避免用户以为取消后文件还在后台跑。
 */
@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onDismiss: () -> Unit,
    onDownload: (UpdateInfo) -> Unit,
    onInstall: () -> Unit,
    onOpenRelease: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    when (state) {
        UpdateUiState.Idle, UpdateUiState.Checking -> Unit
        is UpdateUiState.Available -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("发现新版本 v${state.info.version}") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        if (state.info.assetSize > 0L) {
                            "安装包 ${formatBytes(state.info.assetSize)}"
                        } else "新版本已发布",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.primary,
                    )
                    Spacer(Modifier.height(Space.x3))
                    Text(
                        state.info.notes.ifBlank { "包含功能优化和问题修复。" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onDownload(state.info) }) { Text("下载并安装") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onOpenRelease) { Text("前往 GitHub") }
                    TextButton(onClick = onDismiss) { Text("稍后") }
                }
            },
        )

        is UpdateUiState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("正在下载 v${state.info.version}") },
            text = {
                Column {
                    Text(
                        "${(state.progress * 100).toInt()}% · ${state.info.assetName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Space.x3))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(Space.x2))
                    Text(
                        "下载完成后会校验安装包，再交给你确认安装。",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {},
        )

        is UpdateUiState.Ready -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("v${state.info.version} 已下载") },
            text = {
                Text(
                    "点击安装后，系统会弹出安装确认。安装前请确认系统已允许 MonetPlayer 安装应用。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = onInstall) { Text("安装") }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("稍后") }
            },
        )
    }
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
