package dev.thermalex.deskshell

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * 首页：选择要连接的电脑，也在这里提示更新。设了自动连接时，打开 app 直接进入画面。
 * 它是桌面图标指向的入口，改类名会让用户桌面上的图标消失。
 */
class ConnectActivity : Activity() {
    private lateinit var saved: Saved
    private lateinit var thumbnails: Thumbnails
    private lateinit var list: LinearLayout
    private val checking = HashSet<String>()
    private var shown: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        saved = Saved(this)
        thumbnails = Thumbnails(this)
        val wantsList = savedInstanceState != null || intent.getBooleanExtra(EXTRA_LIST, false)
        val start = saved.devices.startWith()
        if (start != null && !wantsList) {
            connect(start)
            return
        }

        setContentView(R.layout.devices)
        padForSystemBars(findViewById(R.id.scroll))
        list = findViewById(R.id.list)
        findViewById<View>(R.id.add).setOnClickListener { add() }
        findViewById<View>(R.id.version).setOnClickListener { Updater.check() }
        if (saved.devices.isEmpty() && savedInstanceState == null) add()
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        render()
        check()
        Updater.listener = ::showUpdate
        showUpdate()
        if (saved.checkUpdates) Updater.checkQuietly()
    }

    override fun onPause() {
        Updater.listener = null
        window.decorView.removeCallbacks(again)
        super.onPause()
    }

    @Deprecated("不引入 androidx.activity，沿用系统接口")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        // 已经加好并开始连接，首页不留在画面后面
        if (result == RESULT_OK) finish()
    }

    private fun add() {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, AddActivity::class.java), 1)
    }

    private fun connect(device: Device) {
        saved.origin = device.origin
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private val again = Runnable { check() }

    private fun check() {
        for (origin in saved.devices.map { it.origin }) {
            if (!checking.add(origin)) continue
            thread(name = "reachability") {
                val result = Reachability.check(origin)
                runOnUiThread {
                    checking.remove(origin)
                    known[origin] = result
                    if (!isDestroyed) render()
                }
            }
        }
        window.decorView.removeCallbacks(again)
        window.decorView.postDelayed(again, CHECK_MS)
    }

    private fun render() {
        val devices = saved.devices
        val states = devices.map { known[it.origin] ?: Reachability.CHECKING }
        val collapsed = saved.offlineCollapsed
        // 内容没变就不重建，免得打断正在进行的点按
        val now = listOf(devices, states, collapsed, saved.thumbnails, devices.map { thumbnails.savedAt(it.origin) })
        if (now == shown) return
        shown = now

        list.removeAllViews()
        findViewById<View>(R.id.empty).visibility = if (devices.isEmpty()) View.VISIBLE else View.GONE
        val (ready, offline) = devices.zip(states).partition { (_, state) -> state == Reachability.ONLINE || state == Reachability.CHECKING }
        cards(ready)
        if (offline.isEmpty()) return
        val header = LayoutInflater.from(this).inflate(R.layout.devices_header, list, false)
        header.findViewById<TextView>(R.id.title).text = getString(R.string.offline_devices, offline.size)
        header.findViewById<View>(R.id.arrow).rotation = if (collapsed) 90f else -90f
        header.stateDescription(if (collapsed) "已收起" else "已展开")
        header.setOnClickListener {
            saved.offlineCollapsed = !collapsed
            render()
        }
        list.addView(header)
        if (!collapsed) cards(offline)
    }

    /** 竖屏一列，横屏两列。 */
    private fun cards(devices: List<Pair<Device, Reachability>>) {
        val columns = if (resources.configuration.screenWidthDp >= 600) 2 else 1
        val gap = (12 * resources.displayMetrics.density).toInt()
        for (group in devices.chunked(columns)) {
            val row = LinearLayout(this)
            for (i in 0 until columns) {
                val cell = group.getOrNull(i)?.let { (device, state) -> card(row, device, state) } ?: FrameLayout(this)
                row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = gap })
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = gap })
        }
    }

    private fun card(parent: ViewGroup, device: Device, state: Reachability): View {
        val card = LayoutInflater.from(this).inflate(R.layout.device, parent, false)
        val off = state == Reachability.OFFLINE || state == Reachability.BAD_CERTIFICATE
        card.clipToOutline = true
        card.findViewById<TextView>(R.id.name).text = device.name
        card.findViewById<TextView>(R.id.state).text = if (device.auto) "${state.label} · 自动连接" else state.label
        card.findViewById<ImageView>(R.id.dot).setColorFilter(
            getColor(
                when (state) {
                    Reachability.ONLINE -> R.color.online
                    Reachability.BAD_CERTIFICATE -> R.color.danger
                    else -> R.color.faint
                },
            ),
        )
        val picture = if (saved.thumbnails) thumbnails.load(device.origin) else null
        card.findViewById<ImageView>(R.id.picture).apply {
            setImageBitmap(picture)
            alpha = if (off) 0.45f else 1f
        }
        card.findViewById<View>(R.id.placeholder).visibility = if (picture == null) View.VISIBLE else View.GONE
        val more = card.findViewById<View>(R.id.more)
        more.contentDescription = getString(R.string.device_options, device.name)
        more.setOnClickListener { options(it, device) }
        // 检查结果可能过时，离线的也允许点进去试
        card.setOnClickListener { connect(device) }
        card.setOnLongClickListener { options(more, device); true }
        return card
    }

    private fun options(anchor: View, device: Device) {
        PopupMenu(this, anchor).apply {
            menu.add(if (device.auto) "取消自动连接" else "打开 app 时自动连接").setOnMenuItemClickListener {
                saved.devices = saved.devices.connectingTo(if (device.auto) null else device.origin)
                render()
                true
            }
            menu.add("改名").setOnMenuItemClickListener { rename(device); true }
            menu.add("删除").setOnMenuItemClickListener { delete(device); true }
            show()
        }
    }

    private fun showUpdate() {
        val state = Updater.state
        val version = "版本 ${BuildConfig.VERSION_NAME}"
        findViewById<TextView>(R.id.version).text = when (state) {
            Updater.State.Checking -> "正在检查更新…"
            Updater.State.UpToDate -> "$version · 已是最新"
            is Updater.State.Idle -> "$version · 检查更新"
            else -> version
        }
        val (text, action) = when (state) {
            is Updater.State.Available -> "有新版本 ${state.release.version}" to "查看"
            is Updater.State.Downloading -> "正在下载 ${state.release.version}　${state.percent}%" to ""
            is Updater.State.Installing -> "请在系统界面里确认安装 ${state.release.version}" to ""
            is Updater.State.Failed -> state.reason to "重试"
            else -> null to ""
        }
        val banner = findViewById<View>(R.id.update)
        banner.visibility = if (text == null) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.update_text).text = text
        findViewById<TextView>(R.id.update_action).text = action
        banner.setOnClickListener {
            when (state) {
                is Updater.State.Available -> offer(state.release)
                is Updater.State.Failed -> state.release?.let(::offer) ?: Updater.check()
                else -> {}
            }
        }
        banner.isClickable = action.isNotEmpty()
    }

    private fun offer(release: Release) {
        val dialog = AlertDialog.Builder(this).setTitle("更新到 ${release.version}")
            .setMessage(release.notes.ifEmpty { "这个版本没有写更新说明。" })
            .setNegativeButton("以后", null)
        if (BuildConfig.DEBUG) {
            // 测试版的包名和签名都不同，不能用正式版覆盖
            dialog.setPositiveButton("打开发布页") { _, _ -> openReleasePage() }
        } else {
            dialog.setPositiveButton("更新") { _, _ -> Updater.install(this, release) }
        }
        dialog.show()
    }

    private fun openReleasePage() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Release.PAGE)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    private fun rename(device: Device) {
        val view = LayoutInflater.from(this).inflate(R.layout.device_name, FrameLayout(this), false)
        val field = view.findViewById<EditText>(R.id.name)
        field.filters = arrayOf(InputFilter.LengthFilter(40))
        field.inputType = InputType.TYPE_CLASS_TEXT
        field.hint = Device.defaultName(device.origin)
        field.setText(device.name)
        field.selectAll()
        AlertDialog.Builder(this).setTitle("改名").setView(view)
            .setPositiveButton("保存") { _, _ ->
                saved.devices = saved.devices.renamed(device.origin, field.text.toString())
                render()
            }
            .setNegativeButton("取消", null)
            .show()
        field.requestFocus()
    }

    private fun delete(device: Device) {
        AlertDialog.Builder(this).setTitle("删除“${device.name}”？")
            .setMessage("只从这台手机里删除，电脑不受影响。以后可以重新扫码添加。")
            .setPositiveButton("删除") { _, _ ->
                saved.devices = saved.devices.without(device.origin)
                if (saved.origin == device.origin) saved.origin = null
                thumbnails.delete(device.origin)
                known.remove(device.origin)
                render()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun View.stateDescription(text: String) {
        if (android.os.Build.VERSION.SDK_INT >= 30) stateDescription = text
    }

    companion object {
        const val EXTRA_LIST = "list"
        private const val CHECK_MS = 10_000L

        /** 上次检查的结果，回到首页时先显示它，避免每次都从“正在检查”开始。 */
        private val known = HashMap<String, Reachability>()
    }
}
