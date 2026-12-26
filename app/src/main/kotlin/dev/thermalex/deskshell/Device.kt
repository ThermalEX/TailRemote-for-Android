package dev.thermalex.deskshell

/** 一台保存的电脑。auto 表示打开 app 时直接连接它，最多一台。 */
data class Device(val origin: String, val name: String, val auto: Boolean = false) {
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

/** 打开 app 时直接连接的电脑；返回 null 时先显示列表。 */
fun List<Device>.startWith(): Device? = singleOrNull() ?: firstOrNull { it.auto }
