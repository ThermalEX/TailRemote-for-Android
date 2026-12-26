package dev.thermalex.deskshell

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** 全屏显示已保存电脑的网页，上面浮着悬浮球和设置界面。 */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var saved: Saved
    private lateinit var thumbnails: Thumbnails
    private lateinit var ball: FloatingBall
    private lateinit var settings: SettingsPanel
    private lateinit var overlay: StatsOverlay
    private var web: WebView? = null
    private var origin: String? = null
    private var askedLocalNetwork = false
    private var inFront = false
    private var failure: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        saved = Saved(this)
        thumbnails = Thumbnails(this)
        saved.watch(deviceRemoved)
        applyOrientation()
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        ball = FloatingBall(this, saved).apply { setOnClickListener { openSettings() } }
        settings = SettingsPanel(this, saved, SettingsActions())
        val size = dp(48)
        overlay = StatsOverlay(this, saved)
        overlay.onMoved = { placeBall(root.rootWindowInsets) }
        root.addView(overlay, FrameLayout.LayoutParams(-2, -2))
        root.addView(ball, FrameLayout.LayoutParams(size, size))
        root.addView(settings, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            arrange(insets)
            keepBarsHidden(insets)
            v.onApplyWindowInsets(insets)
        }
        root.addOnLayoutChangeListener { _, l, t, right, b, oldL, oldT, oldR, oldB ->
            if (right - l != oldR - oldL || b - t != oldB - oldT) root.post { arrange(root.rootWindowInsets) }
        }
        hideSystemBars()

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }

        openSaved()
    }

    // 在设备列表里选好后会回到这里
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSaved()
    }

    private fun openSaved() {
        val chosen = saved.device?.origin
        if (chosen == null) {
            startActivity(Intent(this, ConnectActivity::class.java))
            finish()
        } else if (chosen != origin || web == null) {
            // 选的还是正在连接的这一台时，直接回到画面，不重连
            origin = chosen
            open()
        }
    }

    // 在设备列表里删除了正在连接的电脑：马上断开。存成字段是因为系统只弱引用监听器
    private val deviceRemoved = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        val current = origin
        if (current != null && !isFinishing && saved.devices.none { it.origin == current }) {
            closeWeb()
            origin = null
            finish()
        }
    }

    @Deprecated("Android 12 及以下用")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = back()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        root.removeCallbacks(giveUp)
        KeepAliveService.stop(this)
        // 离开太久已经断开，或网页进程在后台被回收了
        if (web == null && origin != null && failure?.isShowing != true) open()
        pollStats()
    }

    override fun onPause() {
        root.removeCallbacks(poll)
        takeThumbnail()
        inFront = false
        // 短暂离开时不断开：网页照常收画面，回来时它会自己要一帧新的
        if (web != null && !isFinishing) {
            KeepAliveService.start(this)
            root.postDelayed(giveUp, KEEP_MS)
        }
        super.onPause()
    }

    private val giveUp = Runnable {
        closeWeb()
        KeepAliveService.stop(this)
    }

    override fun onDestroy() {
        saved.unwatch(deviceRemoved)
        root.removeCallbacks(giveUp)
        KeepAliveService.stop(this)
        closeWeb()
        super.onDestroy()
    }

    private fun open() {
        val target = origin ?: return
        failure?.dismiss()
        closeWeb()
        val view = createWeb(target)
        web = view
        root.addView(view, 0, FrameLayout.LayoutParams(-1, -1))
        view.loadUrl(if (saved.forceH264) "$target/?codec=h264" else "$target/")
        view.requestFocus()
        root.postDelayed(firstThumbnail, 5000)
    }

    private val firstThumbnail = Runnable { takeThumbnail(retry = true) }

    /** 更新设备列表里的缩略图。打开设置和离开时各存一次；retry 用于刚连接时等第一帧。 */
    private fun takeThumbnail(retry: Boolean = false) {
        root.removeCallbacks(firstThumbnail)
        val from = origin ?: return
        val view = web ?: return
        if (!saved.thumbnails) return
        view.evaluateJavascript("window.__shell ? window.__shell.thumbnail() : null") { json ->
            // 等结果时可能已经删除、换了电脑或关掉了这个选项
            if (web !== view || !saved.thumbnails || saved.devices.none { it.origin == from }) return@evaluateJavascript
            if (!thumbnails.save(from, json) && retry && inFront) root.postDelayed(firstThumbnail, 5000)
        }
    }

    private fun closeWeb() {
        root.removeCallbacks(firstThumbnail)
        web?.let {
            root.removeView(it)
            it.destroy()
        }
        web = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWeb(target: String) = WebView(this).apply {
        setBackgroundColor(Color.BLACK)
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
        }
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            // 第一帧画面到达前，WebView 会把一个灰底播放图标拉伸到全屏；换成纯黑
            override fun getDefaultVideoPoster(): Bitmap =
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        }
        webViewClient = Client(target)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val script = assets.open("inject.js").bufferedReader().use { it.readText() }
            WebViewCompat.addDocumentStartJavaScript(this, script, setOf(target))
        }
    }

    private inner class Client(private val target: String) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (PcAddress.sameOrigin(url.toString(), target)) return false
            // 只有用户自己点的 http(s) 链接才交给系统浏览器，其余一律丢弃
            if (request.isForMainFrame && request.hasGesture() && url.scheme in setOf("http", "https")) openExternal(url)
            return true
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (PcAddress.sameOrigin(url, target) || request.url.scheme in setOf("blob", "data")) return null
            // 网页的中文文字要从上游的服务器下载。这里直接给它 app 里自带的那份，不连第三方
            if (request.url.host == "dl.tailremote.com" && request.url.path == "/i18n/zh-Hans.json") {
                val headers = mapOf("Access-Control-Allow-Origin" to target)
                return WebResourceResponse("application/json", "utf-8", 200, "OK", headers, assets.open("upstream/zh-Hans.json"))
            }
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), "".byteInputStream())
        }

        // 证书有问题就断开，没有“继续访问”
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            fail("证书验证失败，已拒绝连接（错误类型 ${error.primaryError}）。")
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            val reason = error.description.toString()
            if ("LOCAL_NETWORK_PERMISSION" in reason && Build.VERSION.SDK_INT >= 37 && !askedLocalNetwork) {
                askedLocalNetwork = true
                requestPermissions(arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK), 1)
                return
            }
            fail("打不开电脑：$reason\n\n请检查 Tailscale 是否已连接、电脑是否开机、TailRemote 是否在运行。")
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame) fail("电脑返回了错误 ${response.statusCode}。")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            closeWeb()
            if (inFront) fail(if (detail.didCrash()) "网页进程崩溃了。" else "网页进程被系统回收了。")
            return true
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        open()
    }

    private fun openExternal(url: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fail(message: String) {
        if (isFinishing) return
        // 一次失败可能触发多个回调，只保留最先说明原因的那个提示
        if (failure?.isShowing == true) return
        failure = AlertDialog.Builder(this).setTitle("连接失败").setMessage(message)
            .setPositiveButton("重试") { _, _ -> open() }
            .setNeutralButton("设备列表") { _, _ -> showDevices() }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showDevices() {
        startActivity(Intent(this, ConnectActivity::class.java).putExtra(ConnectActivity.EXTRA_LIST, true))
    }

    private fun back() {
        if (settings.visibility == View.VISIBLE) settings.close() else openSettings()
    }

    private fun openSettings() {
        web?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        ball.visibility = View.GONE
        settings.open()
        takeThumbnail()
        pollStats()
    }

    private fun applyOrientation() {
        requestedOrientation =
            if (saved.portrait) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private inner class SettingsActions : SettingsPanel.Actions {
        override fun orientationChanged() = applyOrientation()
        override fun codecChanged() = open()
        override fun reconnect() = open()
        override fun showDevices() = this@MainActivity.showDevices()
        override fun resetBall() = ball.reset()
        override fun quit() = finishAndRemoveTask()
        override fun thumbnailsChanged() {
            if (saved.thumbnails) takeThumbnail() else thumbnails.deleteAll()
        }

        override fun closed() {
            ball.visibility = View.VISIBLE
            web?.requestFocus()
        }

        override fun openLink(url: String) = openExternal(Uri.parse(url))
        override fun statsChanged() {
            overlay.arrange(root.rootWindowInsets)
            pollStats()
        }
    }

    private val poll = Runnable { pollStats() }

    /** 浮窗和设置共用这一次读取。两个都没显示时停下，不产生开销。 */
    private fun pollStats() {
        root.removeCallbacks(poll)
        if (!saved.stats && settings.visibility != View.VISIBLE) return
        web?.evaluateJavascript("window.__shell ? window.__shell.read() : null") {
            val stats = Stats.parse(it)
            overlay.show(stats)
            settings.showStats(stats)
        }
        root.postDelayed(poll, 1000)
    }

    private fun arrange(insets: WindowInsets?) {
        settings.fit(insets)
        overlay.arrange(insets)
        placeBall(insets)
    }

    private fun placeBall(insets: WindowInsets?) {
        if (root.width == 0) return
        val gap = dp(6).toFloat()
        val holes = insets?.displayCutout?.boundingRects.orEmpty().map { Block(it.left - gap, it.top - gap, it.right + gap, it.bottom + gap) }
        ball.place(BallPlacement(root.width.toFloat(), root.height.toFloat(), dp(48).toFloat(), dp(6).toFloat(), dp(16).toFloat(), holes + listOfNotNull(overlay.block())))
    }

    private val rehide = Runnable { hideSystemBars() }

    /** 系统栏被划出来以后不会自己收回，过两秒再藏起来。 */
    private fun keepBarsHidden(insets: WindowInsets) {
        if (Build.VERSION.SDK_INT < 30) return
        root.removeCallbacks(rehide)
        val shown = insets.isVisible(WindowInsets.Type.statusBars()) || insets.isVisible(WindowInsets.Type.navigationBars())
        if (shown && !insets.isVisible(WindowInsets.Type.ime())) root.postDelayed(rehide, 2000)
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                // 用“滑动临时显示”模式时，第一次侧滑只会叫出系统栏，第二次才算返回；默认模式一次就生效
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_DEFAULT
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        /** 切到后台后保持连接的时间。 */
        const val KEEP_MS = 5 * 60 * 1000L
    }
}
