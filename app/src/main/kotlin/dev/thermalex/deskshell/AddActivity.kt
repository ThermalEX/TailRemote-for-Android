package dev.thermalex.deskshell

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView

/** 添加电脑：扫电脑端窗口里的二维码，或粘贴“复制链接”得到的链接。 */
class AddActivity : Activity() {
    private lateinit var link: EditText
    private lateinit var error: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            visibility = if (Saved(this@AddActivity).devices.isNotEmpty()) View.VISIBLE else View.GONE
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
                val saved = Saved(this)
                saved.devices = saved.devices.adding(result.origin)
                saved.origin = result.origin
                setResult(RESULT_OK)
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                finish()
            }
        }
    }

    private fun showError(message: String) {
        error.text = message
        error.visibility = View.VISIBLE
    }
}
