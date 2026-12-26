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
import android.text.InputType
import android.view.Gravity
import android.view.View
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
import android.widget.EditText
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

    private val prefs by lazy { getSharedPreferences("shell", MODE_PRIVATE) }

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
            setBackgroundColor(0x66000000)
            contentDescription = "测试菜单"
            setOnClickListener { showMenu() }
        }
        setContentView(root)
        val size = dp(40)
        root.addView(menuButton, FrameLayout.LayoutParams(size, size, Gravity.START or Gravity.CENTER_VERTICAL))
        hideSystemBars()

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { showMenu() }
        }

        origin = prefs.getString("origin", null)
        if (origin == null) askAddress() else open()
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
        AlertDialog.Builder(this).setTitle("连接失败").setMessage(message)
            .setPositiveButton("重试") { _, _ -> open() }
            .setNeutralButton("改地址") { _, _ -> askAddress() }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun askAddress() {
        val input = EditText(this).apply {
            setText(origin.orEmpty())
            hint = "电脑名.xxxx.ts.net"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        val dialog = AlertDialog.Builder(this).setTitle("电脑地址")
            .setMessage("填浏览器里用的 https 地址，端口不填就是 7443。只保存在这台手机上。")
            .setView(input)
            .setPositiveButton("连接", null)
            .setNegativeButton("取消", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val parsed = PcAddress.parse(input.text.toString())
            if (parsed == null) {
                input.error = "需要 https 的完整 .ts.net 地址，不能用 IP 或短名字"
            } else {
                origin = parsed
                prefs.edit().putString("origin", parsed).apply()
                dialog.dismiss()
                open()
            }
        }
    }

    private fun showMenu() {
        if (menu?.isShowing == true) return
        val items = listOf<Pair<String, () -> Unit>>(
            "连接信息（编码、延迟）" to ::showStats,
            "切换横屏/竖屏" to ::toggleOrientation,
            "重新连接" to ::open,
            (if (forceH264) "恢复自动选择编码" else "改用 H.264 对比") to { forceH264 = !forceH264; open() },
            "修改电脑地址" to ::askAddress,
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

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(android.view.WindowInsets.Type.systemBars())
                systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
