package cn.bypass.ticket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.bypass.ticket.data.Settings
import cn.bypass.ticket.net.Http

@Composable
fun SettingsScreen(onBack: () -> Unit) {

    var proxyType by remember { mutableStateOf(Settings.proxyType) }
    var host by remember { mutableStateOf(Settings.proxyHost) }
    var port by remember { mutableStateOf(if (Settings.proxyPort > 0) Settings.proxyPort.toString() else "") }
    var user by remember { mutableStateOf(Settings.proxyUser) }
    var pass by remember { mutableStateOf(Settings.proxyPass) }
    var interval by remember { mutableStateOf(Settings.intervalSec.toString()) }
    var seats by remember { mutableStateOf(Settings.seatFilter) }
    var saved by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)
    ) {
        Text("分流代理（可留空 = 直连 12306）")
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { proxyType = "socks" },
                modifier = Modifier.weight(1f)
            ) { Text(if (proxyType == "socks") "● SOCKS5" else "○ SOCKS5") }
            OutlinedButton(
                onClick = { proxyType = "http" },
                modifier = Modifier.weight(1f)
            ) { Text(if (proxyType == "http") "● HTTP" else "○ HTTP") }
        }

        OutlinedTextField(
            value = host, onValueChange = { host = it },
            label = { Text("代理地址") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
        OutlinedTextField(
            value = port, onValueChange = { port = it.filter(Char::isDigit) },
            label = { Text("代理端口") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
        OutlinedTextField(
            value = user, onValueChange = { user = it },
            label = { Text("代理账号（可空）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
        OutlinedTextField(
            value = pass, onValueChange = { pass = it },
            label = { Text("代理密码（可空）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )

        OutlinedTextField(
            value = interval, onValueChange = { interval = it.filter(Char::isDigit) },
            label = { Text("轮询间隔（秒，2–120）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        OutlinedTextField(
            value = seats, onValueChange = { seats = it },
            label = { Text("监控席别（逗号分隔，留空=全部）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )

        Button(
            onClick = {
                Settings.proxyType = proxyType
                Settings.proxyHost = host.trim()
                Settings.proxyPort = port.toIntOrNull() ?: 0
                Settings.proxyUser = user.trim()
                Settings.proxyPass = pass
                Settings.intervalSec = (interval.toIntOrNull() ?: 5).coerceIn(2, 120)
                Settings.seatFilter = seats.trim()

                Http.proxyConfig = if (Settings.proxyHost.isBlank() || Settings.proxyPort == 0) {
                    null
                } else {
                    Http.ProxyConfig(
                        Settings.proxyType, Settings.proxyHost, Settings.proxyPort,
                        Settings.proxyUser, Settings.proxyPass
                    )
                }
                saved = "已保存"
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) { Text("保存") }

        if (saved.isNotEmpty()) {
            Text(saved, modifier = Modifier.padding(top = 8.dp))
        }

        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Text("返回")
        }
    }
}
