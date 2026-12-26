package dev.thermalex.deskshell

import android.os.Build
import org.json.JSONObject
import java.util.Locale

/** inject.js 读到的一次连接统计。null 表示这一项还没有数据。 */
data class Stats(
    val state: String? = null,
    val codec: String? = null,
    val size: String? = null,
    val fps: Double? = null,
    val mbps: Double? = null,
    val roundTrip: Double? = null,
    val buffer: Double? = null,
    val decode: Double? = null,
    val lost: Long? = null,
    val dropped: Long? = null,
    val hardware: Boolean? = null,
    val hevcSupported: Boolean? = null,
    /** 网页自己正显示着的按钮条，左、上、右、下按画面宽高的比例。 */
    val controls: List<List<Double>> = emptyList(),
) {
    /** 浮在画面上的一行。lostBefore 是上一次的累计丢包数，用来算新增。 */
    fun line(lostBefore: Long?): String {
        if (codec == null && fps == null) return "等待画面…"
        val newlyLost = if (lost != null && lostBefore != null) lost - lostBefore else 0
        return listOfNotNull(
            fps?.let { show(it, " fps") },
            roundTrip?.let { "网络 " + show(it, " ms") },
            decode?.let { "解码 " + show(it, " ms") },
            mbps?.let { show(it, " Mbps", 1) },
            if (newlyLost > 0) "丢包 +$newlyLost" else null,
        ).joinToString("  ")
    }

    fun bars(width: Int, height: Int) = controls.filter { it.size == 4 }.map { (l, t, r, b) ->
        Block((l * width).toFloat(), (t * height).toFloat(), (r * width).toFloat(), (b * height).toFloat())
    }

    /** 设置里“连接状态”的各行。 */
    fun rows(): Map<String, String?> = linkedMapOf(
        "视频编码" to codec,
        "分辨率" to size,
        "帧率和码率" to listOfNotNull(fps?.let { show(it, " fps") }, mbps?.let { show(it, " Mbps", 1) }).joinToString("，").ifEmpty { null },
        "网络往返" to roundTrip?.let { show(it, " ms") },
        "解码" to decode?.let { show(it, " ms") },
        "累计丢包 / 丢帧" to lost?.let { "$it / ${dropped ?: "—"}" },
    )

    /** 不包含电脑地址，可以放心复制出来。 */
    fun report(webView: String): String = buildString {
        for ((name, value) in rows()) appendLine("$name：${value ?: "未知"}")
        appendLine("缓冲：${buffer?.let { show(it, " ms", 1) } ?: "未知"}，连接：${state ?: "未知"}")
        appendLine("可以硬件解码（WebView 自报）：${yes(hardware)}，支持 HEVC：${yes(hevcSupported)}")
        appendLine("手机：${Build.MODEL}，Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
        appendLine("WebView：$webView")
        append("App：${BuildConfig.VERSION_NAME}")
    }

    private fun yes(value: Boolean?) = when (value) { true -> "是"; false -> "否"; null -> "未知" }

    companion object {
        private fun show(value: Double, unit: String, digits: Int = 0) = String.format(Locale.ROOT, "%.${digits}f%s", value, unit)

        fun parse(json: String?): Stats {
            val s = json?.takeIf { it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return Stats()
            fun value(key: String) = s.opt(key)?.takeIf { it != JSONObject.NULL }
            fun number(key: String) = (value(key) as? Number)?.toDouble()
            return Stats(
                state = value("state")?.toString(),
                codec = when (val c = value("codec")?.toString()?.substringAfter('/')) { "H265" -> "HEVC（H.265）"; "H264" -> "H.264"; else -> c },
                size = value("width")?.let { "$it×${value("height")}" },
                fps = number("fps"),
                mbps = number("mbps"),
                roundTrip = number("rttMs"),
                buffer = number("bufferMs"),
                decode = number("decodeMs"),
                lost = number("lost")?.toLong(),
                dropped = number("dropped")?.toLong(),
                hardware = value("hardware") as? Boolean,
                hevcSupported = value("hevcSupported") as? Boolean,
                controls = s.optJSONArray("controls")?.let { all ->
                    (0 until all.length()).mapNotNull { i -> all.optJSONArray(i)?.let { box -> List(box.length()) { box.optDouble(it, 0.0) } } }
                }.orEmpty(),
            )
        }
    }
}
