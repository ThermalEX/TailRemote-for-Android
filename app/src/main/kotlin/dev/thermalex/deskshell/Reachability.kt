package dev.thermalex.deskshell

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException

enum class Reachability(val label: String) {
    CHECKING("正在检查…"),
    ONLINE("在线"),
    OFFLINE("离线"),
    BAD_CERTIFICATE("证书异常");

    val isOffline get() = this == OFFLINE || this == BAD_CERTIFICATE

    companion object {
        /** 请求网页自己也会用的状态接口，只看有没有正常回应，不读取内容。会阻塞，要在后台线程调用。 */
        fun check(origin: String): Reachability {
            val connection = try {
                URL("$origin/api/status").openConnection() as HttpsURLConnection
            } catch (_: Exception) {
                return OFFLINE
            }
            return try {
                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                if (connection.responseCode == 200) ONLINE else OFFLINE
            } catch (e: Exception) {
                // 握手中途断线也会报 SSLException，只有证书本身有问题才单独提示
                val certificate = generateSequence<Throwable>(e) { it.cause }.any { it is java.security.cert.CertificateException || it is javax.net.ssl.SSLPeerUnverifiedException }
                if (e is SSLException && certificate) BAD_CERTIFICATE else OFFLINE
            } finally {
                connection.disconnect()
            }
        }
    }
}
