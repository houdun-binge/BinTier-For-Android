package dev.bintier.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * 可选的远程控制执行器。
 *
 * 只有用户在系统设置中手动启用，并且本次共享里又单独打开控制开关后，
 * [ScreenShareService] 才会把校验过的输入交给这里。读取窗口内容的能力只用于
 * 定位当前焦点输入框来写入对方发送的文字，不读取、记录或上传任何文本。
 */
class RemoteControlAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        clearInstance()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clearInstance()
        super.onDestroy()
    }

    private fun clearInstance() {
        val hadInstance = instance === this
        if (hadInstance) instance = null
        if (hadInstance && EtState.screenShare.active) {
            runCatching {
                startService(
                    Intent(this, ScreenShareService::class.java)
                        .setAction(ScreenShareService.ACTION_DISABLE_CONTROL),
                )
            }
        }
    }

    companion object {
        @Volatile
        private var instance: RemoteControlAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, RemoteControlAccessibilityService::class.java)
            val enabled = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                )
            }.getOrNull().orEmpty()
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }

        /** 系统开关已打开且服务已绑定，才允许开启本次远程控制。 */
        fun isReady(context: Context): Boolean = isEnabled(context) && instance != null

        fun perform(context: Context, action: RemoteControlAction): Boolean {
            if (!isReady(context)) return false
            val service = instance ?: return false
            if (Looper.myLooper() == Looper.getMainLooper()) return dispatch(service, action)

            val completed = CountDownLatch(1)
            val result = AtomicBoolean(false)
            val posted = Handler(Looper.getMainLooper()).post {
                try {
                    result.set(dispatch(service, action))
                } finally {
                    completed.countDown()
                }
            }
            if (!posted) return false
            val awaited = runCatching {
                completed.await(800, TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
            return awaited && result.get()
        }

        private fun dispatch(service: RemoteControlAccessibilityService, action: RemoteControlAction): Boolean {
            if (!isEnabled(service)) return false
            return when (action) {
                is RemoteControlAction.Global -> when (action.action) {
                    RemoteControlAction.GlobalAction.Back ->
                        service.performGlobalAction(GLOBAL_ACTION_BACK)
                    RemoteControlAction.GlobalAction.Home ->
                        service.performGlobalAction(GLOBAL_ACTION_HOME)
                    RemoteControlAction.GlobalAction.Recents ->
                        service.performGlobalAction(GLOBAL_ACTION_RECENTS)
                }
                is RemoteControlAction.Tap -> {
                    val (width, height) = realScreenSize(service)
                    val x = toPixel(action.x, width)
                    val y = toPixel(action.y, height)
                    val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
                    dispatchStroke(service, path, 80L)
                }
                is RemoteControlAction.Swipe -> {
                    val (width, height) = realScreenSize(service)
                    val path = Path().apply {
                        moveTo(toPixel(action.x1, width).toFloat(), toPixel(action.y1, height).toFloat())
                        lineTo(toPixel(action.x2, width).toFloat(), toPixel(action.y2, height).toFloat())
                    }
                    dispatchStroke(service, path, action.durationMs.toLong())
                }
                is RemoteControlAction.Text -> setFocusedText(service, action.value)
                RemoteControlAction.ImeEnter -> performImeEnter(service)
            }
        }

        private fun setFocusedText(service: RemoteControlAccessibilityService, text: String): Boolean {
            val node = findFocusedInput(service) ?: return false
            return try {
                val arguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                runCatching {
                    node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
                }.getOrDefault(false)
            } finally {
                recycle(node)
            }
        }

        private fun performImeEnter(service: RemoteControlAccessibilityService): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
            val node = findFocusedInput(service) ?: return false
            return try {
                runCatching {
                    node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                }.getOrDefault(false)
            } finally {
                recycle(node)
            }
        }

        /** 优先取输入焦点节点；部分应用（WebView/跨平台控件）只在树里暴露可编辑的焦点子节点。 */
        private fun findFocusedInput(service: RemoteControlAccessibilityService): AccessibilityNodeInfo? {
            val root = runCatching { service.rootInActiveWindow }.getOrNull() ?: return null
            try {
                val focused = runCatching {
                    root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                }.getOrNull()
                if (focused != null) {
                    if (runCatching { focused.isEnabled }.getOrDefault(false)) return focused
                    recycle(focused)
                }
                return findFocusedEditableInTree(root)
            } finally {
                recycle(root)
            }
        }

        private fun findFocusedEditableInTree(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.addLast(root)
            var scanned = 0
            var result: AccessibilityNodeInfo? = null
            while (queue.isNotEmpty() && scanned < MAX_NODE_SCAN && result == null) {
                val node = queue.removeFirst()
                scanned += 1
                val isRoot = node === root
                val matches = !isRoot && runCatching {
                    node.isEditable && node.isFocused && node.isEnabled
                }.getOrDefault(false)
                if (matches) {
                    result = node
                    break
                }
                val childCount = runCatching { node.childCount }.getOrDefault(0)
                for (index in 0 until childCount) {
                    val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
                    queue.addLast(child)
                }
                if (!isRoot) recycle(node)
            }
            while (queue.isNotEmpty()) recycle(queue.removeFirst())
            return result
        }

        @Suppress("DEPRECATION")
        private fun recycle(node: AccessibilityNodeInfo) {
            runCatching { node.recycle() }
        }

        private fun dispatchStroke(
            service: RemoteControlAccessibilityService,
            path: Path,
            durationMs: Long,
        ): Boolean {
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(20L, 2_000L)))
                .build()
            return service.dispatchGesture(gesture, null, null)
        }

        private fun toPixel(normalized: Float, size: Int): Int =
            (normalized.coerceIn(0f, 1f) * (size - 1).coerceAtLeast(0)).roundToInt()

        private fun realScreenSize(service: AccessibilityService): Pair<Int, Int> {
            val point = Point()
            runCatching {
                @Suppress("DEPRECATION")
                service.getSystemService(DisplayManager::class.java)
                    ?.getDisplay(Display.DEFAULT_DISPLAY)
                    ?.getRealSize(point)
            }
            return if (point.x > 0 && point.y > 0) {
                point.x to point.y
            } else {
                service.resources.displayMetrics.widthPixels to
                    service.resources.displayMetrics.heightPixels
            }
        }

        private const val MAX_NODE_SCAN = 200
    }
}
