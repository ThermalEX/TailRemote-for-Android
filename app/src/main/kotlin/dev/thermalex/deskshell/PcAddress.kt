package dev.thermalex.deskshell

import java.net.URI

/** 只接受 https；返回 "https://主机:端口" 形式的来源，不保留路径和参数（里面可能有 token）。 */
object PcAddress {
    private const val DEFAULT_PORT = 7443

    fun parse(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val withScheme = if ("://" in text) text else "https://$text"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return null
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        // 电脑端会核对完整域名，短名字和 IP 都会被它拒绝
        if (!host.endsWith(".ts.net")) return null
        val port = if (uri.port == -1) DEFAULT_PORT else uri.port
        if (port !in 1..65535) return null
        return "https://$host:$port"
    }

    fun sameOrigin(url: String?, origin: String): Boolean {
        val uri = runCatching { URI(url ?: return false) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return false
        val port = if (uri.port == -1) 443 else uri.port
        return "https://${uri.host?.lowercase()}:$port" == origin
    }
}
