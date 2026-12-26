package dev.thermalex.deskshell

import java.net.URI

/** 只接受 https；结果是 "https://主机:端口" 形式的来源，不保留路径和参数（里面可能有 token）。 */
object PcAddress {
    sealed interface Result
    data class Ok(val origin: String) : Result
    data class Bad(val reason: String) : Result

    private const val DEFAULT_PORT = 7443
    private val link = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    /** 输入可以是二维码内容、复制来的链接（前后可以带别的文字），或手打的域名。 */
    fun read(input: String): Result {
        val text = (link.find(input)?.value ?: input).trim()
        if (text.isEmpty()) return Bad("请先粘贴链接")
        val uri = runCatching { URI(if ("://" in text) text else "https://$text") }.getOrNull()
        val host = uri?.host?.lowercase()?.trimEnd('.')
        if (uri == null || host == null || uri.userInfo != null) return Bad("这不是 TailRemote 的链接")
        if (!uri.scheme.equals("https", ignoreCase = true))
            return Bad("这个链接没有加密。请在电脑上的 TailRemote 里切到 Tailscale，再扫码或复制链接")
        // 电脑端会核对完整域名，短名字和 IP 都会被它拒绝
        if (!host.endsWith(".ts.net")) return Bad("需要以 .ts.net 结尾的完整地址，不能用 IP 或短名字")
        val port = if (uri.port == -1) DEFAULT_PORT else uri.port
        if (port !in 1..65535) return Bad("端口不正确")
        return Ok("https://$host:$port")
    }

    fun sameOrigin(url: String?, origin: String): Boolean {
        val uri = runCatching { URI(url ?: return false) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return false
        val port = if (uri.port == -1) 443 else uri.port
        return "https://${uri.host?.lowercase()}:$port" == origin
    }
}
