package cn.bypass.ticket.net

import android.webkit.CookieManager
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 统一出口。两个要点：
 * 1) Cookie 与 WebView 共享，登录在 WebView 里做完，OkHttp 直接接管登录态；
 * 2) 可选 SOCKS5 / HTTP 代理，对应 PC 版 Bypass 的“分流”能力，
 *    代理服务端地址/账号由用户自己填（原版的票据换取协议需要抓包才能复刻，这里不做）。
 */
object Http {

    const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.0.0 Mobile Safari/537.36"

    data class ProxyConfig(
        val type: String,      // "socks" 或 "http"
        val host: String,
        val port: Int,
        val user: String = "",
        val pass: String = ""
    )

    @Volatile
    var proxyConfig: ProxyConfig? = null
        set(value) {
            field = value
            cached = null
        }

    @Volatile
    private var cached: OkHttpClient? = null

    val client: OkHttpClient
        get() = cached ?: buildClient().also { cached = it }

    private fun buildClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .cookieJar(WebViewCookieJar)

        proxyConfig?.let { p ->
            if (p.host.isNotBlank() && p.port > 0) {
                val type = if (p.type.equals("socks", true)) Proxy.Type.SOCKS else Proxy.Type.HTTP
                builder.proxy(Proxy(type, InetSocketAddress(p.host.trim(), p.port)))
                if (p.user.isNotBlank()) {
                    builder.proxyAuthenticator(object : Authenticator {
                        override fun authenticate(route: Route?, response: Response): Request? {
                            val cred = Credentials.basic(p.user, p.pass)
                            return response.request.newBuilder()
                                .header("Proxy-Authorization", cred)
                                .build()
                        }
                    })
                }
            }
        }
        return builder.build()
    }

    /** WebView 与 OkHttp 共用的 Cookie 仓库 */
    private object WebViewCookieJar : CookieJar {

        private val cm: CookieManager get() = CookieManager.getInstance()

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val header = runCatching { cm.getCookie(url.toString()) }.getOrNull() ?: return emptyList()
            return header.split(";").mapNotNull { part ->
                val kv = part.trim().split("=", limit = 2)
                if (kv.size != 2 || kv[0].isBlank()) return@mapNotNull null
                runCatching {
                    Cookie.Builder()
                        .domain(url.host)
                        .path("/")
                        .name(kv[0].trim())
                        .value(kv[1].trim())
                        .build()
                }.getOrNull()
            }
        }

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookies.forEach { c ->
                runCatching { cm.setCookie(url.toString(), c.toString()) }
            }
        }
    }
}

/** OkHttp 的挂起版 enqueue */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: java.io.IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}
