package top.yg.monetplayer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 启动页 = MD3E 的形变加载指示器。
 *
 * 系统启动屏只能放静态图标（Android 12 的 splash 也不接受自定义动画逻辑），
 * 所以真正的"加载动画"放在第一帧应用内：一组多边形（9 边 → 圆角方 → 4 边圆）
 * 之间连续形变，扫完曲库就淡出。这样从点图标到看见曲库是连贯的一段动效。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplashOverlay(visible: Boolean) {
    val m = LocalM3Motion.current
    AnimatedVisibility(
        visible = visible,
        // 进场用 effects default；出场更短（M3：退出不比进入更长）
        enter = fadeIn(m.defaultEffectsSpec()),
        exit = fadeOut(m.fastEffectsSpec()),
    ) {
        val cs = MaterialTheme.colorScheme
        Box(
            Modifier
                .fillMaxSize()
                .background(cs.surface),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // 官方 LoadingIndicator：形状使用 Material3 自带的默认多边形组
                // （形变顺序与弹簧由主题的 MotionScheme 决定，不再手写几何序列）
                LoadingIndicator(
                    modifier = Modifier.size(96.dp),
                    color = cs.primary,
                )
                Spacer(Modifier.height(28.dp))
                LinearWavyProgressIndicator(
                    modifier = Modifier.width(128.dp),
                    color = cs.primary,
                    trackColor = cs.surfaceContainerHighest,
                )
            }
        }
    }
}
