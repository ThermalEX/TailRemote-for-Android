package dev.thermalex.deskshell

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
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
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/** 阶段 0：只加载一台电脑的网页，用来在真机上确认画面、触控、延迟和视频编码。 */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var menuButton: TextView
    private var web: WebView? = null
    private var origin: String? = null
    private var forceH264 = false
    private var askedLocalNetwork = false
    private var menu: AlertDialog? = null
    private var failure: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        menuButton = TextView(this).apply {
            text = "≡"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.menu_button)
            contentDescription = "测试菜单"
            setOnClickListener { showMenu() }
        }
        setContentView(root)
        val size = dp(44)
        root.addView(menuButton, FrameLayout.LayoutParams(size, size, Gravity.START or Gravity.CENTER_VERTICAL))
        root.setOnApplyWindowInsetsListener { v, insets ->
            placeMenuButton(insets)
            keepBarsHidden(insets)
            v.onApplyWindowInsets(insets)
        }
        hideSystemBars()

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { showMenu() }
        }

        openSaved()
    }

    // 在“更换电脑”里选好后会回到这里
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSaved()
    }

    private fun openSaved() {
        origin = Saved.origin(this)
        if (origin == null) {
            startActivity(Intent(this, ConnectActivity::class.java))
            finish()
        } else {
            open()
        }
    }

    @Deprecated("Android 12 及以下用")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = showMenu()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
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
        view.loadUrl(if (forceH264) "$target/?codec=h264" else "$target/")
        view.requestFocus()
    }

    private fun closeWeb() {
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
            fail(if (detail.didCrash()) "网页进程崩溃了。" else "网页进程被系统回收了。")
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
            .setNeutralButton("更换电脑") { _, _ -> changePc() }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun changePc() {
        startActivity(Intent(this, ConnectActivity::class.java).putExtra(ConnectActivity.EXTRA_CHANGE, true))
    }

    private fun showMenu() {
        if (menu?.isShowing == true) return
        val items = listOf<Pair<String, () -> Unit>>(
            "连接信息（编码、延迟）" to ::showStats,
            "切换横屏/竖屏" to ::toggleOrientation,
            "重新连接" to ::open,
            (if (forceH264) "恢复自动选择编码" else "改用 H.264 对比") to { forceH264 = !forceH264; open() },
            "更换电脑" to ::changePc,
            "退出" to { finishAndRemoveTask() },
        )
        menu = AlertDialog.Builder(this).setTitle("测试菜单")
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .show()
    }

    private fun toggleOrientation() {
        requestedOrientation =
            if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    private fun showStats() {
        val dialog = AlertDialog.Builder(this).setTitle("连接信息").setMessage("读取中…")
            .setPositiveButton("复制", null).setNegativeButton("关闭", null).show()
        val body = dialog.findViewById<TextView>(android.R.id.message)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("stats", body.text))
            Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show()
        }
        val tick = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val view = web
                if (view == null) body.text = "还没有打开网页"
                else view.evaluateJavascript("window.__shell ? window.__shell.read() : null") { body.text = describe(it) }
                body.postDelayed(this, 1000)
            }
        }
        body.post(tick)
    }

    /** 不包含电脑地址，可以放心复制出来。 */
    private fun describe(json: String?): String {
        val s = json?.takeIf { it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() }
        fun num(key: String, unit: String, digits: Int = 1): String {
            val v = s?.optDouble(key) ?: Double.NaN
            return if (v.isNaN()) "未知" else "%.${digits}f%s".format(v, unit)
        }
        fun text(key: String) = s?.opt(key)?.takeIf { it != JSONObject.NULL }?.toString() ?: "未知"
        fun yes(key: String) = when (s?.opt(key)) { true -> "是"; false -> "否"; else -> "未知" }
        val webView = WebView.getCurrentWebViewPackage()
        return buildString {
            if (s == null) appendLine("网页还没准备好，或这个 WebView 版本不支持注入。")
            appendLine("视频编码：${text("codec")}")
            appendLine("可以硬件解码（WebView 自报）：${yes("hardware")}")
            appendLine("WebView 支持接收 HEVC：${yes("hevcSupported")}")
            appendLine("画面：${text("width")}×${text("height")}，${num("fps", " fps", 0)}，${num("mbps", " Mbps")}")
            appendLine("网络往返：${num("rttMs", " ms")}")
            appendLine("缓冲：${num("bufferMs", " ms")}，解码：${num("decodeMs", " ms")}")
            appendLine("丢包：${text("lost")}，丢帧：${text("dropped")}，连接：${text("state")}")
            appendLine()
            appendLine("手机：${Build.MODEL}，Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
            appendLine("WebView：${webView?.packageName} ${webView?.versionName}")
            append("App：${BuildConfig.VERSION_NAME}")
        }
    }

    /** 横屏时摄像头就在左右边缘的正中间，按钮要让到它里面，同时离开返回手势的感应区。 */
    private fun placeMenuButton(insets: WindowInsets) {
        val cutout = insets.displayCutout
        val gap = dp(28)
        val params = menuButton.layoutParams as FrameLayout.LayoutParams
        val left = (cutout?.safeInsetLeft ?: 0) + gap
        if (params.leftMargin != left) {
            params.leftMargin = left
            menuButton.layoutParams = params
        }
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
}
