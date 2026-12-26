package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/** 设置界面：横屏时从右侧盖住一部分画面，竖屏时占满全屏。打开时连接不会断。 */
@SuppressLint("ViewConstructor")
class SettingsPanel(context: Context, private val saved: Saved, private val actions: Actions) : FrameLayout(context) {
    interface Actions {
        fun orientationChanged()
        fun codecChanged()
        fun reconnect()
        fun changePc()
        fun resetBall()
        fun quit()
        fun closed()
        fun readStats(done: (String?) -> Unit)
    }

    private val sheet = LayoutInflater.from(context).inflate(R.layout.settings, this, false)
    private val list: LinearLayout = sheet.findViewById(R.id.list)
    private val stats = LinkedHashMap<String, TextView>()
    private var report = ""
    private val tick = object : Runnable {
        override fun run() {
            if (!isShown) return
            actions.readStats(::showStats)
            postDelayed(this, 1000)
        }
    }

    init {
        setBackgroundColor(0x80000000.toInt())
        visibility = GONE
        setOnClickListener { close() }
        // 点在面板空白处不应该关闭它
        sheet.isClickable = true
        sheet.findViewById<View>(R.id.close).setOnClickListener { close() }
        addView(sheet)
    }

    fun open() {
        if (visibility == VISIBLE) return
        build()
        visibility = VISIBLE
        (list.parent as View).scrollTo(0, 0)
        val distance = 48 * resources.displayMetrics.density
        alpha = 0f
        sheet.translationX = distance
        animate().alpha(1f).setDuration(160)
        sheet.animate().translationX(0f).setDuration(200)
        post(tick)
    }

    fun close() {
        if (visibility != VISIBLE) return
        removeCallbacks(tick)
        animate().cancel()
        visibility = GONE
        actions.closed()
    }

    /** 横竖屏切换和系统栏变化时都要重新算宽度和边距。 */
    fun fit(insets: WindowInsets?) {
        val dp = resources.displayMetrics.density
        val wide = resources.configuration.screenWidthDp >= 600
        sheet.layoutParams = LayoutParams(if (wide) (440 * dp).toInt() else -1, -1, Gravity.END)
        val cutout = insets?.displayCutout
        val side = (20 * dp).toInt()
        sheet.setPadding(
            side + if (wide) 0 else cutout?.safeInsetLeft ?: 0,
            cutout?.safeInsetTop ?: 0,
            side + (cutout?.safeInsetRight ?: 0),
            cutout?.safeInsetBottom ?: 0,
        )
    }

    private fun build() {
        list.removeAllViews()
        stats.clear()

        group("电脑") {
            action(saved.origin?.substringAfter("://")?.substringBefore('.') ?: "未添加", "更换") { close(); actions.changePc() }
            action("重新连接") { close(); actions.reconnect() }
        }
        group("画面") {
            choice("屏幕方向", "横屏", "竖屏", saved.portrait) { saved.portrait = it; actions.orientationChanged() }
            choice("视频编码", "自动", "H.264", saved.forceH264) { saved.forceH264 = it; actions.codecChanged() }
        }
        note("自动会优先使用更省流量的 HEVC。画面花屏或打不开时再选 H.264。")
        group("悬浮球") {
            action("放回左上角") { actions.resetBall(); toast("已放回左上角") }
        }
        group("连接状态") {
            for (name in listOf(CODEC, PICTURE, SPEED, ROUND_TRIP, DECODE, LOSS)) info(name, "—")
            action("复制诊断信息") {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("stats", report))
                toast("已复制，不包含电脑地址")
            }
        }
        group("关于") {
            info("版本", BuildConfig.VERSION_NAME)
            action("开源许可") { showLicences() }
        }
        val quit = LayoutInflater.from(context).inflate(R.layout.settings_quit, list, false)
        quit.setOnClickListener { actions.quit() }
        list.addView(quit)
    }

    private fun group(title: String, fill: LinearLayout.() -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_group, list, false)
        view.findViewById<TextView>(R.id.title).text = title
        view.findViewById<LinearLayout>(R.id.rows).apply { clipToOutline = true }.fill()
        list.addView(view)
    }

    private fun note(text: String) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_note, list, false) as TextView
        view.text = text
        list.addView(view)
    }

    private fun ViewGroup.row(label: String, value: String): View {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_row, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        view.findViewById<TextView>(R.id.value).text = value
        addView(view)
        return view
    }

    private fun ViewGroup.info(label: String, value: String) {
        stats[label] = row(label, value).findViewById(R.id.value)
    }

    private fun ViewGroup.action(label: String, value: String = "", run: () -> Unit) {
        row(label, value).apply {
            findViewById<View>(R.id.next).visibility = VISIBLE
            setBackgroundResource(R.drawable.row)
            setOnClickListener { run() }
        }
    }

    private fun ViewGroup.choice(label: String, first: String, second: String, secondOn: Boolean, changed: (Boolean) -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_choice, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        val a = view.findViewById<RadioButton>(R.id.first).apply { text = first }
        val b = view.findViewById<RadioButton>(R.id.second).apply { text = second }
        (if (secondOn) b else a).isChecked = true
        view.findViewById<RadioGroup>(R.id.choices).setOnCheckedChangeListener { _, id -> changed(id == R.id.second) }
        addView(view)
    }

    private fun showStats(json: String?) {
        val s = json?.takeIf { it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() }
        fun num(key: String, unit: String, digits: Int = 0): String? =
            s?.optDouble(key)?.takeIf { !it.isNaN() }?.let { "%.${digits}f%s".format(it, unit) }
        fun text(key: String) = s?.opt(key)?.takeIf { it != JSONObject.NULL }?.toString()
        fun yes(key: String) = when (s?.opt(key)) { true -> "是"; false -> "否"; else -> "未知" }

        val codec = when (val c = text("codec")?.substringAfter('/')) { null -> null; "H265" -> "HEVC（H.265）"; "H264" -> "H.264"; else -> c }
        val picture = text("width")?.let { "$it×${text("height")}" }
        val speed = listOfNotNull(num("fps", " fps"), num("mbps", " Mbps", 1)).joinToString("，").ifEmpty { null }
        val loss = text("lost")?.let { "$it / ${text("dropped") ?: "—"}" }
        val values = mapOf(CODEC to codec, PICTURE to picture, SPEED to speed, ROUND_TRIP to num("rttMs", " ms"), DECODE to num("decodeMs", " ms"), LOSS to loss)
        for ((name, value) in values) stats[name]?.text = value ?: "—"

        val webView = WebView.getCurrentWebViewPackage()
        report = buildString {
            for ((name, value) in values) appendLine("$name：${value ?: "未知"}")
            appendLine("缓冲：${num("bufferMs", " ms", 1) ?: "未知"}，连接：${text("state") ?: "未知"}")
            appendLine("可以硬件解码（WebView 自报）：${yes("hardware")}，支持 HEVC：${yes("hevcSupported")}")
            appendLine("手机：${Build.MODEL}，Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
            appendLine("WebView：${webView?.packageName} ${webView?.versionName}")
            append("App：${BuildConfig.VERSION_NAME}")
        }
    }

    private fun showLicences() {
        fun asset(name: String) = context.assets.open("upstream/$name").bufferedReader().use { it.readText() }
        val text = "ZXing core、androidx.webkit、Kotlin：Apache License 2.0\n\n" + asset("NOTICE.txt") + "\n" + asset("LICENSE")
        AlertDialog.Builder(context).setTitle("开源许可").setMessage(text).setPositiveButton("关闭", null).show()
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val CODEC = "视频编码"
        const val PICTURE = "分辨率"
        const val SPEED = "帧率和码率"
        const val ROUND_TRIP = "网络往返"
        const val DECODE = "解码"
        const val LOSS = "丢包 / 丢帧"
    }
}
