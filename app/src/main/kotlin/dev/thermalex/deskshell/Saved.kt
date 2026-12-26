package dev.thermalex.deskshell

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** 只存在手机上的设备列表和设置。 */
class Saved(context: Context) {
    private val prefs = context.getSharedPreferences("shell", Context.MODE_PRIVATE)

    var devices: List<Device>
        get() {
            val list = runCatching { JSONArray(prefs.getString(DEVICES, "[]")) }.getOrElse { JSONArray() }
            return (0 until list.length()).mapNotNull { i ->
                val item = list.optJSONObject(i) ?: return@mapNotNull null
                val origin = item.optString("origin").ifEmpty { return@mapNotNull null }
                Device(origin, item.optString("name").ifEmpty { Device.defaultName(origin) }, item.optBoolean("auto"), item.optString("group").ifEmpty { null })
            }
        }
        set(value) {
            val list = JSONArray()
            value.forEach { list.put(JSONObject().put("origin", it.origin).put("name", it.name).put("auto", it.auto).put("group", it.group)) }
            prefs.edit().putString(DEVICES, list.toString()).apply()
        }

    init {
        // 0.4.2 及以前只存一台电脑
        val old = prefs.getString("origin", null)
        if (old != null && !prefs.contains(DEVICES)) devices = emptyList<Device>().adding(old)
    }

    /** 正在连接或上次连接的电脑。 */
    var origin: String?
        get() = prefs.getString("origin", null)
        set(value) = prefs.edit().putString("origin", value).apply()

    val device: Device? get() = origin?.let { current -> devices.firstOrNull { it.origin == current } }

    /** 用户自建的分组，按显示顺序。 */
    var groups: List<String>
        get() {
            val list = runCatching { JSONArray(prefs.getString("groups", "[]")) }.getOrElse { JSONArray() }
            return (0 until list.length()).map { list.optString(it) }.filter { it.isNotEmpty() }
        }
        set(value) = prefs.edit().putString("groups", JSONArray(value).toString()).apply()

    /** 首页上收起的各段，存的是 Section.key。 */
    var collapsed: Set<String>
        get() = prefs.getStringSet("collapsed", null).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("collapsed", value).apply()

    /** 设备列表里是否显示上次的画面。 */
    var thumbnails: Boolean
        get() = prefs.getBoolean("thumbnails", true)
        set(value) = prefs.edit().putBoolean("thumbnails", value).apply()

    /** 打开首页时检查 GitHub 上有没有新版本。 */
    var checkUpdates: Boolean
        get() = prefs.getBoolean("checkUpdates", true)
        set(value) = prefs.edit().putBoolean("checkUpdates", value).apply()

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

    // 系统只弱引用监听器，调用的一方要自己留住它
    fun watch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)
    fun unwatch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private companion object {
        const val DEVICES = "devices"
    }
}
