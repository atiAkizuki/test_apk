package cn.bypass.ticket.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * 登录页。12306 的登录要过滑块验证，直接用 WebView 最稳；
 * 登录后 cookie（JSESSIONID / RAIL_DEVICEID / RAIL_EXPIRATION / tk / uamtk）
 * 会被 Http 里的 CookieJar 自动复用。
 */
private const val LOGIN_URL = "https://kyfw.12306.cn/otn/resources/login.html"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(onDone: () -> Unit, onCancel: () -> Unit) {

    var status by remember { mutableStateOf("请在下方页面完成登录（支持扫码 / 账号密码 / 滑块）") }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Text(status, modifier = Modifier.padding(bottom = 8.dp))

        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = cn.bypass.ticket.net.Http.UA
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    loadUrl(LOGIN_URL)
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("返回")
            }
            Button(
                onClick = {
                    val cookie = CookieManager.getInstance()
                        .getCookie("https://kyfw.12306.cn") ?: ""
                    status = if (cookie.contains("JSESSIONID") || cookie.contains("tk=")) {
                        "已捕获登录态，继续"
                    } else {
                        "还没检测到登录 cookie，请先在页面里完成登录"
                    }
                    if (cookie.contains("JSESSIONID") || cookie.contains("tk=")) onDone()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("登录完成")
            }
        }
    }
}

