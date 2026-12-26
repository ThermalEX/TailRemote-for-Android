package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * 设置界面。连接时盖在画面上：横屏时从右侧盖住一部分，竖屏时占满全屏，打开时连接不会断。
 * connected 为 false 时是单独的一页，不显示只对当前连接有意义的项目。
 */
@SuppressLint("ViewConstructor")
class SettingsPanel(
    context: Context,
    private val saved: Saved,
    private val actions: Actions,
    private val connected: Boolean = true,
) : FrameLayout(context) {
    /** 没有连接电脑时用不到的操作不必实现。 */
    interface Actions {
        fun orientationChanged() {}
        fun codecChanged() {}
        fun statsChanged() {}
        fun reconnect() {}
        fun showDevices() {}
        fun quit() {}
        fun resetBall()
        fun closed()
        fun thumbnailsChanged()
        fun openLink(url: String)
    }

    private val sheet = LayoutInflater.from(context).inflate(R.layout.settings, this, false)
    private val list: LinearLayout = sheet.findViewById(R.id.list)
    private val stats = LinkedHashMap<String, TextView>()
    private var report = ""
    init {
        visibility = GONE
        if (connected) {
            setBackgroundColor(0x80000000.toInt())
            setOnClickListener { close() }
        }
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
        if (!connected) return
        val distance = 48 * resources.displayMetrics.density
        alpha = 0f
        sheet.translationX = distance
        animate().alpha(1f).setDuration(160)
        sheet.animate().translationX(0f).setDuration(200)
    }

    fun close() {
        if (visibility != VISIBLE) return
        animate().cancel()
        visibility = GONE
        actions.closed()
    }

    /** 横竖屏切换和系统栏变化时都要重新算宽度和边距。 */
    fun fit(insets: WindowInsets?) {
        val dp = resources.displayMetrics.density
        val wide = resources.configuration.screenWidthDp >= 600
        if (!connected) {
            // 单独一页时由外层避开系统栏，横屏时内容居中，不拉满整个宽度
            sheet.layoutParams = LayoutParams(if (wide) (560 * dp).toInt() else -1, -1, Gravity.CENTER_HORIZONTAL)
            sheet.setPadding((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
            return
        }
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

        if (connected) {
            group("电脑") {
                action(saved.device?.name ?: "未添加", "设备列表") { close(); actions.showDevices() }
                action("重新连接") { close(); actions.reconnect() }
            }
        }
        group("设备列表") {
            toggle("显示上次的画面", saved.thumbnails) { saved.thumbnails = it; actions.thumbnailsChanged() }
        }
        note("画面只存在这台手机里，关闭后会立即删除。")
        group("画面") {
            choice("屏幕方向", listOf("横屏", "竖屏"), if (saved.portrait) 1 else 0) { saved.portrait = it == 1; actions.orientationChanged() }
            choice("视频编码", listOf("自动", "H.264"), if (saved.forceH264) 1 else 0) { saved.forceH264 = it == 1; actions.codecChanged() }
        }
        note("自动会优先使用更省流量的 HEVC。画面花屏或打不开时再选 H.264。")
        group("实时信息") {
            var spot: View? = null
            toggle("在画面上显示帧率、延迟等", saved.stats) {
                saved.stats = it
                spot?.visibility = if (it) VISIBLE else GONE
                actions.statsChanged()
            }
            spot = screen("显示位置", saved.statsSpot) { saved.statsSpot = it; actions.statsChanged() }
            spot.visibility = if (saved.stats) VISIBLE else GONE
        }
        group("悬浮球") {
            action("放回左上角") { actions.resetBall(); toast("已放回左上角") }
        }
        if (connected) {
            group("连接状态") {
                for (name in Stats().rows().keys) info(name, "—")
                action("复制诊断信息") {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("stats", report))
                    toast("已复制，不包含电脑地址")
                }
            }
        }
        group("关于") {
            info("版本", BuildConfig.VERSION_NAME)
            toggle("自动检查更新", saved.checkUpdates) { saved.checkUpdates = it }
            info("作者", "ThermalEX")
            action("仓库", "ThermalEX/TailRemote-for-Android") { actions.openLink(Release.REPOSITORY) }
            action("开源许可", "AGPL-3.0") { showLicences() }
        }
        note("个人制作的非官方客户端，和 TailRemote 作者无关。")
        if (!connected) return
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

    private fun ViewGroup.choice(label: String, options: List<String>, selected: Int, changed: (Int) -> Unit): View {
        val inflater = LayoutInflater.from(context)
        val view = inflater.inflate(R.layout.settings_choice, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        val group = view.findViewById<RadioGroup>(R.id.choices)
        val ids = options.mapIndexed { i, option ->
            val button = inflater.inflate(R.layout.settings_segment, group, false) as RadioButton
            button.id = generateViewId()
            button.text = option
            group.addView(button)
            button.isChecked = i == selected
            button.id
        }
        group.setOnCheckedChangeListener { _, id -> changed(ids.indexOf(id)) }
        addView(view)
        return view
    }

    /** 一个代表屏幕的长方形，上下各三个位置。 */
    private fun ViewGroup.screen(label: String, selected: Int, changed: (Int) -> Unit): View {
        val inflater = LayoutInflater.from(context)
        val view = inflater.inflate(R.layout.settings_screen, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        val spots = ArrayList<RadioButton>()
        for ((i, name) in listOf("左上", "中上", "右上", "左下", "中下", "右下").withIndex()) {
            val row = view.findViewById<LinearLayout>(if (i < 3) R.id.top else R.id.bottom)
            val spot = inflater.inflate(R.layout.settings_spot, row, false) as RadioButton
            spot.text = name
            spot.isChecked = i == selected
            spot.setOnClickListener {
                spots.forEach { it.isChecked = it === spot }
                changed(i)
            }
            spots += spot
            row.addView(spot)
        }
        addView(view)
        return view
    }

    private fun ViewGroup.toggle(label: String, on: Boolean, changed: (Boolean) -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_toggle, this, false) as Switch
        view.text = label
        view.isChecked = on
        view.setOnCheckedChangeListener { _, checked -> changed(checked) }
        addView(view)
    }

    fun showStats(value: Stats) {
        if (visibility != VISIBLE) return
        for ((name, text) in value.rows()) stats[name]?.text = text ?: "—"
        val webView = WebView.getCurrentWebViewPackage()
        report = value.report("${webView?.packageName} ${webView?.versionName}")
    }

    private fun showLicences() {
        fun asset(name: String) = context.assets.open("upstream/$name").bufferedReader().use { it.readText() }
        val text = "本 app：AGPL-3.0，Copyright © 2026 ThermalEX\n\nZXing core、androidx.webkit、Kotlin：Apache License 2.0\n\n" + asset("NOTICE.txt") + "\n" + asset("LICENSE")
        AlertDialog.Builder(context).setTitle("开源许可").setMessage(text).setPositiveButton("关闭", null).show()
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
