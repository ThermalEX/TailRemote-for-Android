package dev.thermalex.deskshell

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** 仓库里发布的一个版本。 */
data class Release(val version: String, val notes: String, val apk: String, val size: Long, val sha256: String?) {
    companion object {
        const val REPOSITORY = "https://github.com/ThermalEX/TailRemote-for-Android"
        const val PAGE = "$REPOSITORY/releases/latest"

        /** 没有可安装的 APK，或 APK 不在本仓库的发布地址下时返回 null。 */
        fun parse(json: String): Release? {
            val release = JSONObject(json)
            val version = release.getString("tag_name").removePrefix("v")
            val assets = release.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            val url = apk.getString("browser_download_url")
            if (!url.startsWith("$REPOSITORY/releases/download/")) return null
            val digest = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            return Release(version, release.optString("body").trim(), url, apk.getLong("size"), digest)
        }

        /** 按数字逐段比较，0.10.0 比 0.9.0 新。 */
        fun isNewer(version: String, than: String): Boolean {
            fun parts(text: String) = text.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val (a, b) = parts(version) to parts(than)
            for (i in 0 until maxOf(a.size, b.size)) {
                val order = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
                if (order != 0) return order > 0
            }
            return false
        }
    }
}

/**
 * 从本仓库的 GitHub Release 检查、下载并安装新版本。状态放在这里而不是界面里，旋转屏幕不会打断下载。
 * 除 download 等标明在后台运行的函数外，都在主线程调用。
 */
object Updater {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val percent: Int) : State
        /** 等用户在系统的安装界面里确认。 */
        data class Installing(val release: Release) : State
        /** release 为 null 表示检查失败，否则是下载或安装失败。 */
        data class Failed(val reason: String, val release: Release?) : State
    }

    private const val LATEST = "https://api.github.com/repos/ThermalEX/TailRemote-for-Android/releases/latest"
    private const val MAX_BYTES = 100L * 1024 * 1024

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var checkedOnce = false

    /** 状态变化时通知当前界面。 */
    var listener: (() -> Unit)? = null

    var state: State = State.Idle
        private set(value) {
            field = value
            listener?.invoke()
        }

    private val busy get() = state is State.Checking || state is State.Downloading || state is State.Installing

    /** 每次启动 app 最多自动检查一次，失败时不打扰。 */
    fun checkQuietly() {
        if (checkedOnce || state != State.Idle) return
        check(quiet = true)
    }

    fun check(quiet: Boolean = false) {
        if (busy) return
        checkedOnce = true
        state = State.Checking
        worker.execute {
            val next = try {
                val release = latest()
                if (release != null && Release.isNewer(release.version, BuildConfig.VERSION_NAME)) State.Available(release) else State.UpToDate
            } catch (e: Exception) {
                if (quiet) State.Idle else State.Failed("检查更新失败，请确认手机能打开 GitHub", null)
            }
            main.post { state = next }
        }
    }

    fun install(context: Context, release: Release) {
        if (busy) return
        val app = context.applicationContext
        state = State.Downloading(release, 0)
        worker.execute {
            val file = File(app.cacheDir, "update.apk")
            val failure = try {
                download(release, file) { percent -> main.post { if (state is State.Downloading) state = State.Downloading(release, percent) } }
                val problem = problemWith(app, file, release)
                if (problem == null) handToSystem(app, file)
                problem
            } catch (e: Exception) {
                "下载或安装失败，请检查网络后重试"
            } finally {
                file.delete()
            }
            main.post { state = if (failure == null) State.Installing(release) else State.Failed(failure, release) }
        }
    }

    private fun latest(): Release? {
        val connection = open(LATEST)
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            // 还没有发布过任何版本
            if (connection.responseCode == 404) return null
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return Release.parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpsURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        useCaches = false
    }

    private fun download(release: Release, file: File, progress: (Int) -> Unit) {
        val connection = open(release.apk)
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            // GitHub 会转到自己的文件服务器，转到别处就不要
            val host = connection.url.host
            if (host != "github.com" && !host.endsWith(".githubusercontent.com")) throw IOException("unexpected host")
            var done = 0L
            var shown = 0
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        done += count
                        if (done > MAX_BYTES) throw IOException("too large")
                        output.write(buffer, 0, count)
                        val percent = if (release.size > 0) (done * 100 / release.size).toInt().coerceIn(0, 100) else 0
                        if (percent > shown) {
                            shown = percent
                            progress(percent)
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    /** 系统安装时也会核对签名，这里先查一遍，能说清楚是哪里不对。返回 null 表示没有问题。 */
    private fun problemWith(context: Context, file: File, release: Release): String? {
        if (release.sha256 != null && !sha256(file).equals(release.sha256, ignoreCase = true)) return "下载的文件不完整，请重试"
        val packages = context.packageManager
        val apk = packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return "下载的文件不是有效的安装包"
        val installed = packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (apk.packageName != installed.packageName) return "安装包不是这个 app，已拒绝"
        if (apk.longVersionCode <= installed.longVersionCode) return "安装包不比当前版本新"
        val signers = apk.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        if (signers.isEmpty() || signers != installed.signingInfo?.apkContentsSigners?.toSet()) return "安装包的签名和当前 app 不同，已拒绝"
        return null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun handToSystem(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app.apk", 0, file.length()).use { output ->
                file.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            // 系统要往里面填安装结果，所以必须可变；目标写死为本 app 的接收器
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            session.commit(PendingIntent.getBroadcast(context, id, Intent(context, InstallResult::class.java), flags).intentSender)
        }
    }

    fun installFinished(failure: String?) {
        val release = (state as? State.Installing)?.release ?: (state as? State.Downloading)?.release
        state = if (failure == null) State.Idle else State.Failed(failure, release)
    }
}

/** 接收系统安装程序的结果。不对外开放，只有本 app 创建的 PendingIntent 能到这里。 */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.installFinished(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.installFinished("已取消安装")
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updater.installFinished("手机存储空间不足")
            else -> Updater.installFinished("系统没有完成安装")
        }
    }
}
