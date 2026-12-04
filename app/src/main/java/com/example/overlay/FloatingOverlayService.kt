package com.example.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.MusicPlayerEngine
import com.example.model.PortalConfig
import com.example.util.NotificationHelper
import kotlin.math.abs

class FloatingOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.aerox.admin.ACTION_START_OVERLAY"
        const val ACTION_STOP = "com.aerox.admin.ACTION_STOP_OVERLAY"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        private const val NOTIFICATION_ID = 4091
    }

    private lateinit var windowManager: WindowManager
    private var rootContainer: FrameLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var bubbleView: LinearLayout? = null
    private var webView: WebView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var portalUrl: String = PortalConfig.DEFAULT_PORTAL_URL
    private var portalTitle: String = "AeroX Live"
    private var isCollapsed = false

    private var screenW = 1080
    private var screenH = 1920
    private var currentWidthPx = 820
    private var currentHeightPx = 1080

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = resources.displayMetrics
        screenW = metrics.widthPixels
        screenH = metrics.heightPixels
        currentWidthPx = (screenW * 0.82f).toInt().coerceIn(dp(240), screenW - dp(20))
        currentHeightPx = (screenH * 0.54f).toInt().coerceIn(dp(240), screenH - dp(80))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        portalUrl = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() }
            ?: PortalConfig.DEFAULT_PORTAL_URL
        portalTitle = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
            ?: "AeroX Live"

        NotificationHelper.ensureChannels(this)
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (rootContainer == null) {
            createAndAttachOverlay()
        } else {
            webView?.loadUrl(portalUrl)
        }
        FloatingOverlayBus.setRunning(true)
        return START_STICKY
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun createAndAttachOverlay() {
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            currentWidthPx,
            currentHeightPx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenW - currentWidthPx) / 2
            y = dp(90)
        }
        layoutParams = params

        val container = FrameLayout(this)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111827"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#22D3EE"))
            }
            clipToOutline = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#182235"))
            setPadding(dp(10), dp(6), dp(6), dp(6))
        }

        val titleText = TextView(this).apply {
            text = portalTitle
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 14f
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(titleText)

        header.addView(makeSizeChip("S") { resizeWindow(0.62f, 0.36f) })
        header.addView(makeSizeChip("M") { resizeWindow(0.82f, 0.54f) })
        header.addView(makeSizeChip("L") { resizeWindow(0.95f, 0.74f) })

        header.addView(makeIconBtn(android.R.drawable.ic_media_play, "#818CF8") {
            MusicPlayerEngine.togglePlayPause()
        })

        header.addView(makeIconBtn(android.R.drawable.ic_popup_sync, "#94A3B8") {
            webView?.reload()
        })

        header.addView(makeIconBtn(android.R.drawable.arrow_down_float, "#22D3EE") {
            toggleCollapsed(true)
        })

        header.addView(makeIconBtn(android.R.drawable.ic_menu_close_clear_cancel, "#F43F5E") {
            stopSelfCleanly()
        })

        attachDragListener(header)
        card.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val webWrapper = FrameLayout(this)
        attachFreshWebView(webWrapper, useSoftwareLayer = false)

        val resizeGrip = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#22D3EE"))
                cornerRadius = dp(4).toFloat()
            }
        }
        val gripParams = FrameLayout.LayoutParams(dp(18), dp(18)).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            setMargins(0, 0, dp(6), dp(6))
        }
        attachResizeListener(resizeGrip)
        webWrapper.addView(resizeGrip, gripParams)

        card.addView(
            webWrapper,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(8), dp(8))
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111827"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#22D3EE"))
            }
        }
        val bubbleLabel = TextView(this).apply {
            text = portalTitle
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 13f
            setPadding(0, 0, dp(8), 0)
        }
        bubble.addView(bubbleLabel)
        bubble.addView(makeIconBtn(android.R.drawable.ic_menu_close_clear_cancel, "#F43F5E") {
            stopSelfCleanly()
        })
        attachBubbleTouchListener(bubble)

        expandedPanel = card
        bubbleView = bubble

        container.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        container.addView(
            bubble,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        rootContainer = container
        windowManager.addView(container, params)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun attachFreshWebView(webWrapper: FrameLayout, useSoftwareLayer: Boolean) {
        val themedCtx = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_NoActionBar)
        val isEmulator = Build.FINGERPRINT.contains("generic", true) ||
            Build.FINGERPRINT.contains("emulator", true) ||
            Build.HARDWARE.contains("ranchu", true) ||
            Build.HARDWARE.contains("goldfish", true)
        val wv = WebView(themedCtx).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            if (useSoftwareLayer || isEmulator) {
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }
            val wvInstance = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wvInstance, true)
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = userAgentString.replace("; wv)", ")")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = false
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val u = request?.url?.toString().orEmpty()
                    return !(u.startsWith("http://") || u.startsWith("https://"))
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    CookieManager.getInstance().flush()
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    try {
                        webWrapper.removeView(view)
                        view?.destroy()
                    } catch (_: Exception) {
                    }
                    webView = null
                    attachFreshWebView(webWrapper, useSoftwareLayer = true)
                    return true
                }
            }
            loadUrl(portalUrl)
        }
        webView = wv
        webWrapper.addView(
            wv,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun makeSizeChip(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.parseColor("#22D3EE"))
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0E3A4D"))
                cornerRadius = dp(6).toFloat()
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            layoutParams = lp
            setOnClickListener { onClick() }
        }
    }

    private fun makeIconBtn(resId: Int, tintHex: String, onClick: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(resId)
            setColorFilter(Color.parseColor(tintHex))
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener { onClick() }
        }
    }

    private fun resizeWindow(widthFraction: Float, heightFraction: Float) {
        val params = layoutParams ?: return
        val root = rootContainer ?: return
        currentWidthPx = (screenW * widthFraction).toInt().coerceIn(dp(220), screenW - dp(16))
        currentHeightPx = (screenH * heightFraction).toInt().coerceIn(dp(200), screenH - dp(48))
        params.width = currentWidthPx
        params.height = currentHeightPx
        params.x = params.x.coerceIn(0, (screenW - currentWidthPx).coerceAtLeast(0))
        params.y = params.y.coerceIn(0, (screenH - currentHeightPx).coerceAtLeast(0))
        windowManager.updateViewLayout(root, params)
    }

    private fun toggleCollapsed(collapse: Boolean) {
        val params = layoutParams ?: return
        val root = rootContainer ?: return
        isCollapsed = collapse
        if (collapse) {
            expandedPanel?.visibility = View.GONE
            bubbleView?.visibility = View.VISIBLE
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        } else {
            bubbleView?.visibility = View.GONE
            expandedPanel?.visibility = View.VISIBLE
            params.width = currentWidthPx
            params.height = currentHeightPx
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        }
        windowManager.updateViewLayout(root, params)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(target: View) {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f

        target.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            val root = rootContainer ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (initX + (event.rawX - touchX)).toInt()
                        .coerceIn(0, (screenW - currentWidthPx).coerceAtLeast(0))
                    params.y = (initY + (event.rawY - touchY)).toInt()
                        .coerceIn(0, (screenH - currentHeightPx).coerceAtLeast(0))
                    windowManager.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachResizeListener(target: View) {
        var initW = 0
        var initH = 0
        var touchX = 0f
        var touchY = 0f

        target.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            val root = rootContainer ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initW = params.width
                    initH = params.height
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    currentWidthPx = (initW + (event.rawX - touchX)).toInt()
                        .coerceIn(dp(220), screenW - dp(12))
                    currentHeightPx = (initH + (event.rawY - touchY)).toInt()
                        .coerceIn(dp(200), screenH - dp(40))
                    params.width = currentWidthPx
                    params.height = currentHeightPx
                    windowManager.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachBubbleTouchListener(target: View) {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        target.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            val root = rootContainer ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = (initX + dx).toInt().coerceIn(0, (screenW - dp(120)).coerceAtLeast(0))
                    params.y = (initY + dy).toInt().coerceIn(0, (screenH - dp(60)).coerceAtLeast(0))
                    windowManager.updateViewLayout(root, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleCollapsed(false)
                    true
                }
                else -> false
            }
        }
    }

    private fun buildForegroundNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            11,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotificationHelper.OVERLAY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aerox)
            .setContentTitle(portalTitle)
            .setContentText("Floating portal active — tap Stop to turn off")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop Floating", stopPending)
            .build()
    }

    private fun stopSelfCleanly() {
        FloatingOverlayBus.setRunning(false)
        try {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
            rootContainer?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }
        rootContainer = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        FloatingOverlayBus.setRunning(false)
        try {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
            rootContainer?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }
        rootContainer = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
