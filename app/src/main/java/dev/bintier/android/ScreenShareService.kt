package dev.bintier.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import java.io.ByteArrayOutputStream
import java.net.BindException
import java.util.concurrent.atomic.AtomicBoolean
import androidx.core.content.ContextCompat

/**
 * 本机屏幕共享前台服务。
 *
 * 默认只提供画面；远程控制必须由 Activity 发起、用户在系统设置里开启无障碍服务，
 * 再在共享界面单独打开本次开关。[EtState.screenShare] 只在内存中保存口令和地址。
 */
class ScreenShareService : Service() {
    companion object {
        const val ACTION_START = "dev.bintier.android.SCREEN_SHARE_START"
        const val ACTION_STOP = "dev.bintier.android.SCREEN_SHARE_STOP"
        const val ACTION_SET_CONTROL = "dev.bintier.android.SCREEN_SHARE_SET_CONTROL"
        const val ACTION_DISABLE_CONTROL = "dev.bintier.android.SCREEN_SHARE_DISABLE_CONTROL"
        const val ACTION_REFRESH_NOTIFICATION = "dev.bintier.android.SCREEN_SHARE_REFRESH_NOTIFICATION"

        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_CONTROL = "control"
        private const val CHANNEL_ID = "bintier_screen_share"
        private const val NOTIFICATION_ID = 1002
        private const val TARGET_FRAME_INTERVAL_MS = 120L
        private const val IDLE_FRAME_INTERVAL_MS = 1_000L
        private const val JPEG_QUALITY = 72

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenShareService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, ScreenShareService::class.java).setAction(ACTION_STOP),
                )
            }
        }

        fun setControlEnabled(context: Context, enabled: Boolean): Boolean =
            runCatching {
                context.startService(
                    Intent(context, ScreenShareService::class.java)
                        .setAction(ACTION_SET_CONTROL)
                        .putExtra(EXTRA_CONTROL, enabled),
                )
            }.isSuccess

        fun refreshNotification(context: Context) {
            if (!EtState.screenShare.active) return
            runCatching {
                context.startService(
                    Intent(context, ScreenShareService::class.java)
                        .setAction(ACTION_REFRESH_NOTIFICATION),
                )
            }
        }
    }

    private class CaptureTarget(
        val reader: ImageReader,
        val width: Int,
        val height: Int,
    ) {
        @Volatile
        var virtualDisplay: VirtualDisplay? = null
        var paddedWidth: Int = 0
        var sourceBitmap: Bitmap? = null
        var frameBitmap: Bitmap? = null
        var canvas: Canvas? = null

        fun render(image: Image): Bitmap? {
            val plane = image.planes.firstOrNull() ?: return null
            val pixelStride = plane.pixelStride
            if (pixelStride <= 0) return null
            val currentPaddedWidth = plane.rowStride / pixelStride
            if (currentPaddedWidth < width) return null
            if (sourceBitmap == null || paddedWidth != currentPaddedWidth) {
                sourceBitmap = Bitmap.createBitmap(currentPaddedWidth, height, Bitmap.Config.ARGB_8888)
                paddedWidth = currentPaddedWidth
                if (currentPaddedWidth == width) {
                    frameBitmap = sourceBitmap
                    canvas = null
                } else {
                    frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    canvas = Canvas(frameBitmap!!)
                }
            }
            val source = sourceBitmap ?: return null
            val buffer = plane.buffer
            buffer.rewind()
            source.copyPixelsFromBuffer(buffer)
            canvas?.drawBitmap(source, 0f, 0f, null)
            return frameBitmap
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val captureLock = Any()
    private val encoding = AtomicBoolean(false)

    @Volatile
    private var capturing = false

    private var foregroundStarted = false
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var target: CaptureTarget? = null
    private var server: RemoteShareServer? = null
    private var lastFrameAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (capturing) return START_NOT_STICKY
                @Suppress("DEPRECATION")
                val resultData = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                if (resultData == null) {
                    fail(ScreenShareError.CaptureFailed)
                } else {
                    startSharing(resultCode, resultData)
                }
            }
            ACTION_STOP -> {
                stopSharing(error = null)
                stopSelf()
            }
            ACTION_SET_CONTROL -> {
                setControl(intent.getBooleanExtra(EXTRA_CONTROL, false))
            }
            ACTION_DISABLE_CONTROL -> {
                if (capturing) {
                    applyControl(false, reason = "无障碍服务已关闭，远程控制已停用")
                } else {
                    stopSelf()
                }
            }
            ACTION_REFRESH_NOTIFICATION -> {
                if (capturing) refreshNotification() else stopSelf()
            }
            else -> {
                if (!capturing) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopSharing(error = null)
        super.onDestroy()
    }

    private fun startSharing(resultCode: Int, resultData: Intent) {
        val scope = EtState.lanScope
        if (scope == null) {
            fail(ScreenShareError.NotConnected)
            return
        }
        createChannel()
        startForegroundShare(localized(R.string.screen_share_notif_starting))

        val manager = getSystemService(MediaProjectionManager::class.java)
        val newProjection = runCatching {
            manager.getMediaProjection(resultCode, resultData)
        }.getOrNull()
        if (newProjection == null) {
            fail(ScreenShareError.CaptureFailed)
            return
        }
        projection = newProjection

        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post {
                    if (projection === newProjection) {
                        EtState.log("系统已停止屏幕共享")
                        stopSharing(error = null)
                        stopSelf()
                    }
                }
            }
        }
        projectionCallback = callback
        newProjection.registerCallback(callback, mainHandler)

        captureThread = HandlerThread("bintier-screen-capture").also { it.start() }
        captureHandler = Handler(captureThread!!.looper)

        val token = RemoteShareToken.generate()
        val newServer = try {
            RemoteShareServer(
                token = token,
                preferredPort = RemoteShareServer.DEFAULT_PORT,
                controlSink = RemoteShareControlSink { action ->
                    RemoteControlAccessibilityService.perform(this, action)
                },
                onViewersChanged = { count ->
                    mainHandler.post {
                        if (capturing) updateViewers(count)
                    }
                },
                allowClient = { local, remote ->
                    scope.contains(local) && scope.contains(remote)
                },
            ).also { it.start() }
        } catch (_: BindException) {
            fail(ScreenShareError.PortUnavailable)
            return
        } catch (_: Throwable) {
            fail(ScreenShareError.CaptureFailed)
            return
        }
        server = newServer

        displayManager = getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    mainHandler.post { recreateCaptureIfNeeded() }
                }
            }
        }
        displayListener = listener
        runCatching { displayManager?.registerDisplayListener(listener, mainHandler) }

        capturing = true
        val initialTarget = runCatching { createCaptureTarget() }.getOrNull()
        if (initialTarget == null) {
            fail(ScreenShareError.CaptureFailed)
            return
        }

        EtState.screenShare = ScreenShareState(
            active = true,
            port = newServer.port,
            token = token,
            addresses = RemoteShareNetwork.localIpv4Addresses(scope),
            controlEnabled = false,
            accessibilityEnabled = RemoteControlAccessibilityService.isEnabled(this),
            viewers = 0,
        )
        EtState.log("已开始屏幕共享")
        refreshNotification()
    }

    private fun createCaptureTarget(): CaptureTarget {
        val activeProjection = projection ?: error("MediaProjection is not ready")
        val activeHandler = captureHandler ?: error("Capture thread is not ready")
        val (screenWidth, screenHeight) = realScreenSize()
        val size = RemoteShareCaptureSizes.fit(screenWidth, screenHeight)
        val reader = ImageReader.newInstance(
            size.width,
            size.height,
            PixelFormat.RGBA_8888,
            2,
        )
        val captureTarget = CaptureTarget(reader, size.width, size.height)
        synchronized(captureLock) { target = captureTarget }
        reader.setOnImageAvailableListener({ source -> onImageAvailable(source) }, activeHandler)
        val virtualDisplay = activeProjection.createVirtualDisplay(
            "BinTierScreenShare",
            size.width,
            size.height,
            resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            activeHandler,
        )
        if (virtualDisplay == null) {
            synchronized(captureLock) {
                if (target === captureTarget) target = null
            }
            reader.setOnImageAvailableListener(null, null)
            reader.close()
            error("VirtualDisplay creation failed")
        }
        captureTarget.virtualDisplay = virtualDisplay
        return captureTarget
    }

    private fun recreateCaptureIfNeeded() {
        if (!capturing || projection == null) return
        val old = synchronized(captureLock) { target }
        if (old == null) return
        val (width, height) = realScreenSize()
        val expected = RemoteShareCaptureSizes.fit(width, height)
        if (old.width == expected.width && old.height == expected.height) return

        synchronized(captureLock) { target = null }
        releaseTarget(old)
        val next = runCatching { createCaptureTarget() }.getOrNull()
        if (next == null) {
            fail(ScreenShareError.CaptureFailed)
            return
        }
        if (!capturing) {
            synchronized(captureLock) {
                if (target === next) target = null
            }
            releaseTarget(next)
        }
    }

    private fun onImageAvailable(reader: ImageReader) {
        val current = synchronized(captureLock) {
            target?.takeIf { it.reader === reader }
        }
        if (current == null) {
            drain(reader)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val activeServer = server
        val hasViewers = activeServer?.hasViewers() == true
        val interval = if (hasViewers) TARGET_FRAME_INTERVAL_MS else IDLE_FRAME_INTERVAL_MS
        if (!capturing ||
            activeServer == null ||
            encoding.get() ||
            now - lastFrameAt < interval
        ) {
            drain(reader)
            return
        }
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        if (!encoding.compareAndSet(false, true)) {
            image.close()
            return
        }
        try {
            lastFrameAt = now
            val bitmap = try {
                current.render(image)
            } finally {
                image.close()
            } ?: return
            val output = ByteArrayOutputStream(64 * 1024)
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) return
            val stillCurrent = synchronized(captureLock) { target === current }
            if (capturing && stillCurrent) {
                activeServer.publishFrame(output.toByteArray(), current.width, current.height)
            }
        } catch (_: Throwable) {
            // 旋转或停止时旧 Surface 可能恰好失效；丢弃这一帧，下一帧继续。
        } finally {
            encoding.set(false)
        }
    }

    private fun drain(reader: ImageReader) {
        runCatching { reader.acquireLatestImage()?.close() }
    }

    private fun setControl(enabled: Boolean) {
        if (!capturing) {
            stopSelf()
            return
        }
        val ready = RemoteControlAccessibilityService.isReady(this)
        if (enabled && !ready) {
            applyControl(false, reason = "无障碍服务未就绪，无法开启远程控制")
            return
        }
        applyControl(enabled, reason = if (enabled) "已允许远程控制" else "已关闭远程控制")
    }

    private fun applyControl(enabled: Boolean, reason: String) {
        val activeServer = server ?: return
        activeServer.setControlEnabled(enabled)
        val accessibilityReady = RemoteControlAccessibilityService.isReady(this)
        val accessibilityEnabled = RemoteControlAccessibilityService.isEnabled(this)
        EtState.screenShare = EtState.screenShare.copy(
            controlEnabled = enabled && accessibilityReady,
            accessibilityEnabled = accessibilityEnabled,
        )
        EtState.log(reason)
        refreshNotification()
    }

    private fun updateViewers(count: Int) {
        if (!capturing) return
        EtState.screenShare = EtState.screenShare.copy(viewers = count)
    }

    private fun fail(error: ScreenShareError) {
        EtState.log(
            when (error) {
                ScreenShareError.NotConnected -> "未连接 EasyTier 网络，无法开始屏幕共享"
                ScreenShareError.ProjectionDenied -> "用户拒绝了屏幕共享授权"
                ScreenShareError.PortUnavailable -> "屏幕共享端口不可用"
                ScreenShareError.CaptureFailed -> "屏幕采集启动失败"
                ScreenShareError.ServiceStartFailed -> "屏幕共享服务启动失败"
            },
        )
        stopSharing(error)
        stopSelf()
    }

    private fun stopSharing(error: ScreenShareError?) {
        val hadResources = capturing ||
            server != null ||
            projection != null ||
            target != null ||
            foregroundStarted
        if (!hadResources && error == null) {
            return
        }
        capturing = false

        val oldServer = server
        server = null
        runCatching { oldServer?.close() }

        val oldTarget = synchronized(captureLock) {
            val value = target
            target = null
            value
        }
        oldTarget?.let { releaseTarget(it) }

        displayListener?.let { listener ->
            runCatching { displayManager?.unregisterDisplayListener(listener) }
        }
        displayListener = null
        displayManager = null

        val oldCallback = projectionCallback
        projectionCallback = null
        if (oldCallback != null) {
            runCatching { projection?.unregisterCallback(oldCallback) }
        }
        val oldProjection = projection
        projection = null
        runCatching { oldProjection?.stop() }

        captureHandler?.removeCallbacksAndMessages(null)
        captureHandler = null
        captureThread?.quitSafely()
        captureThread = null
        encoding.set(false)
        lastFrameAt = 0L

        EtState.screenShare = ScreenShareState(
            accessibilityEnabled = RemoteControlAccessibilityService.isEnabled(this),
            error = error,
        )
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
    }

    private fun releaseTarget(value: CaptureTarget) {
        runCatching { value.reader.setOnImageAvailableListener(null, null) }
        runCatching { value.virtualDisplay?.release() }
        runCatching { value.reader.close() }
    }

    private fun realScreenSize(): Pair<Int, Int> {
        val point = Point()
        runCatching {
            @Suppress("DEPRECATION")
            displayManager
                ?.getDisplay(Display.DEFAULT_DISPLAY)
                ?.getRealSize(point)
        }
        if (point.x > 0 && point.y > 0) return point.x to point.y
        val metrics = resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                localized(R.string.screen_share_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun startForegroundShare(text: String) {
        createChannel()
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun refreshNotification() {
        if (!capturing) return
        createChannel()
        val message = if (EtState.screenShare.controlEnabled) {
            localized(R.string.screen_share_notif_control)
        } else {
            localized(R.string.screen_share_notif_readonly)
        }
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(message))
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(localized(R.string.screen_share_notif_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_bintier)
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(
                    null,
                    localized(R.string.screen_share_notif_stop),
                    stop,
                ).build(),
            )
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(true)
            .build()
    }

    private fun localized(resId: Int, vararg args: Any): String =
        AppLanguage.wrap(this).getString(resId, *args)
}
