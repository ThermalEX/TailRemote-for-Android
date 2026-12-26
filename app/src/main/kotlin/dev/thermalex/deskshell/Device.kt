package dev.thermalex.deskshell

/** 一台保存的电脑。auto 表示打开 app 时直接连接它，最多一台；group 是所在分组的名字，null 表示没有分组。 */
data class Device(val origin: String, val name: String, val auto: Boolean = false, val group: String? = null) {
    companion object {
        /** 没起名字时用地址的第一段，也就是电脑在 Tailscale 里的名字。 */
        fun defaultName(origin: String) = origin.substringAfter("://").substringBefore(':').substringBefore('.')
    }
}

/** 同一台电脑重复添加时保留原来的名字和设置。 */
fun List<Device>.adding(origin: String) = if (any { it.origin == origin }) this else this + Device(origin, Device.defaultName(origin))

fun List<Device>.without(origin: String) = filter { it.origin != origin }

fun List<Device>.renamed(origin: String, name: String) =
    map { if (it.origin == origin) it.copy(name = name.trim().take(40).ifEmpty { Device.defaultName(origin) }) else it }

/** 传 null 表示都不自动连接。 */
fun List<Device>.connectingTo(origin: String?) = map { it.copy(auto = it.origin == origin) }

/** 打开 app 时直接连接的电脑；返回 null 时先显示列表。只有主动设过自动连接的才算。 */
fun List<Device>.startWith(): Device? = firstOrNull { it.auto }

fun List<Device>.movedTo(origin: String, group: String?) = map { if (it.origin == origin) it.copy(group = group) else it }

/** 分组改名；to 为 null 表示分组被删除，里面的电脑留下来，变成没有分组。 */
fun List<Device>.groupRenamed(from: String, to: String?) = map { if (it.group == from) it.copy(group = to) else it }

/** 首页上的一段。title 为 null 时不显示标题；custom 表示是用户自己建的分组，可以改名和删除。 */
data class Section(val key: String, val title: String?, val devices: List<Device>, val custom: Boolean = false)

/**
 * 没有自建分组时，离线的单独放一段。有自建分组时按分组显示，离线的留在自己的分组里；
 * 空的分组也显示，没有分组的电脑放在最后。
 */
fun List<Device>.sections(groups: List<String>, isOffline: (Device) -> Boolean): List<Section> {
    if (groups.isEmpty()) {
        val (offline, ready) = partition(isOffline)
        return listOf(Section("ready", null, ready), Section("offline", "离线设备", offline)).filter { it.devices.isNotEmpty() }
    }
    val rest = filter { it.group !in groups }
    return groups.map { name -> Section("group:$name", name, filter { it.group == name }, custom = true) } +
        listOf(Section("rest", "未分组", rest)).filter { it.devices.isNotEmpty() }
}
