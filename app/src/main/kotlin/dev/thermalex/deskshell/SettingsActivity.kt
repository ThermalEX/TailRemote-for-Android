package dev.thermalex.deskshell

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/** 从设备列表打开的设置，不需要连接电脑。改动会在下次进入画面时生效。 */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = Saved(this)
        val panel = SettingsPanel(this, saved, PageActions(saved), connected = false)
        setContentView(panel)
        padForSystemBars(panel)
        panel.fit(null)
        panel.open()
    }

    private inner class PageActions(private val saved: Saved) : SettingsPanel.Actions {
        override fun closed() = finish()
        override fun resetBall() {
            saved.ball = 0f to 0f
        }

        override fun thumbnailsChanged() {
            if (!saved.thumbnails) Thumbnails(this@SettingsActivity).deleteAll()
        }

        override fun openLink(url: String) = openInBrowser(Uri.parse(url))
    }
}

/** 交给系统浏览器打开。 */
fun Activity.openInBrowser(url: Uri) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
    }
}
