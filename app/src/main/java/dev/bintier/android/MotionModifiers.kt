package dev.bintier.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 按压缩放反馈：按下时缩到 0.98，抬起/取消后回到 1。
 *
 * 用 graphicsLayer 缩放，不改布局边界；指针事件全程只读不消费，
 * 因此可以和 clickable/combinedClickable 叠加使用而不影响点击。
 */
fun Modifier.pressScale(enabled: Boolean = true): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(Motion.FeedbackMs, easing = Motion.Standard),
        label = "pressScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                // 不要求未被消费：外层 clickable 先消费按下时这里仍能拿到手势。
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                try {
                    waitForUpOrCancellation()
                } finally {
                    // 抬起、被上层取消或 composable 离开组合都回到原尺寸。
                    pressed = false
                }
            }
        }
}