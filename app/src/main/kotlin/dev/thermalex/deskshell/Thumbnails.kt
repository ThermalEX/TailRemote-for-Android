package dev.thermalex.deskshell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONTokener
import java.io.File
import java.security.MessageDigest

/** 每台电脑上次的画面，只放在 app 自己的目录里，系统备份也不会带走。 */
class Thumbnails(context: Context) {
    private val folder = File(context.noBackupFilesDir, "thumbnails")

    private fun file(origin: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(origin.toByteArray())
        return File(folder, hash.joinToString("") { "%02x".format(it) } + ".jpg")
    }

    /** 接收 inject.js 的 thumbnail() 返回的 JSON 字符串；还没有画面时返回 false。 */
    fun save(origin: String, json: String?): Boolean {
        val url = runCatching { JSONTokener(json ?: "").nextValue() as? String }.getOrNull() ?: return false
        if (!url.startsWith(PREFIX) || url.length > 1_000_000) return false
        val bytes = runCatching { Base64.decode(url.substring(PREFIX.length), Base64.DEFAULT) }.getOrNull() ?: return false
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth !in 1..1000 || size.outHeight !in 1..2000) return false
        return runCatching {
            folder.mkdirs()
            file(origin).writeBytes(bytes)
        }.isSuccess
    }

    fun load(origin: String): Bitmap? = file(origin).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** 用来判断画面有没有换过；没有画面时是 0。 */
    fun savedAt(origin: String): Long = file(origin).lastModified()

    fun delete(origin: String) {
        file(origin).delete()
    }

    fun deleteAll() {
        folder.deleteRecursively()
    }

    private companion object {
        const val PREFIX = "data:image/jpeg;base64,"
    }
}
