package dev.thermalex.deskshell

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView

/** 添加电脑：扫电脑端窗口里的二维码，或粘贴“复制链接”得到的链接。 */
class ConnectActivity : Activity() {
    private lateinit var link: EditText
    private lateinit var error: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = Saved(this).origin
        val changing = intent.getBooleanExtra(EXTRA_CHANGE, false)
        if (saved != null && !changing) {
            openPc()
            return
        }

        setContentView(R.layout.connect)
        padForSystemBars(findViewById(R.id.scroll))
        link = findViewById(R.id.link)
        error = findViewById(R.id.error)
        findViewById<View>(R.id.scan).setOnClickListener {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, ScanActivity::class.java), 1)
        }
        findViewById<View>(R.id.paste).setOnClickListener { paste() }
        findViewById<View>(R.id.connect).setOnClickListener { submit(link.text.toString()) }
        findViewById<View>(R.id.cancel).apply {
            visibility = if (changing && saved != null) View.VISIBLE else View.GONE
            setOnClickListener { finish() }
        }
        link.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_GO).also { if (it) submit(link.text.toString()) }
        }
    }

    @Deprecated("不引入 androidx.activity，沿用系统接口")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        if (result == RESULT_OK) data?.getStringExtra(ScanActivity.EXTRA_TEXT)?.let(::submit)
    }

    private fun paste() {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (text.isNullOrEmpty()) {
            showError("剪贴板是空的。先在电脑上点“复制链接”，再把链接发到手机上复制")
            return
        }
        link.setText(text.take(500))
        link.setSelection(link.length())
        submit(text)
    }

    private fun submit(text: String) {
        when (val result = PcAddress.read(text)) {
            is PcAddress.Bad -> showError(result.reason)
            is PcAddress.Ok -> {
                Saved(this).origin = result.origin
                openPc()
            }
        }
    }

    private fun showError(message: String) {
        error.text = message
        error.visibility = View.VISIBLE
    }

    private fun openPc() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    companion object {
        const val EXTRA_CHANGE = "change"
    }
}

/** 只存在手机上的几项设置。 */
class Saved(context: Context) {
    private val prefs = context.getSharedPreferences("shell", Context.MODE_PRIVATE)

    var origin: String?
        get() = prefs.getString("origin", null)
        set(value) = prefs.edit().putString("origin", value).apply()
    var portrait: Boolean
        get() = prefs.getBoolean("portrait", false)
        set(value) = prefs.edit().putBoolean("portrait", value).apply()
    var forceH264: Boolean
        get() = prefs.getBoolean("h264", false)
        set(value) = prefs.edit().putBoolean("h264", value).apply()

    /** 是否在画面上显示实时信息。 */
    var stats: Boolean
        get() = prefs.getBoolean("stats", false)
        set(value) = prefs.edit().putBoolean("stats", value).apply()

    /** 上排左、中、右是 0 到 2，下排是 3 到 5。 */
    var statsSpot: Int
        get() = prefs.getInt("statsSpot", 2).coerceIn(0, 5)
        set(value) = prefs.edit().putInt("statsSpot", value).apply()

    /** 悬浮球靠哪边（0 左，1 右）和高度的比例，横竖屏共用；0,0 是左上角。 */
    var ball: Pair<Float, Float>
        get() = prefs.getFloat("ballX", 0f) to prefs.getFloat("ballY", 0f)
        set(value) = prefs.edit().putFloat("ballX", value.first).putFloat("ballY", value.second).apply()
}

/** 内容可以铺到系统栏后面，但按钮和文字要避开系统栏、刘海和键盘。 */
@Suppress("DEPRECATION")
fun padForSystemBars(view: View) {
    val (l, t, r, b) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
    view.setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom)
        } else {
            v.setPadding(l + insets.systemWindowInsetLeft, t + insets.systemWindowInsetTop, r + insets.systemWindowInsetRight, b + insets.systemWindowInsetBottom)
        }
        insets
    }
}
