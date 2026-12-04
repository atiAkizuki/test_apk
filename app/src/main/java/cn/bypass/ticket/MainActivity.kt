package cn.bypass.ticket

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import cn.bypass.ticket.data.TrainRow
import cn.bypass.ticket.ui.LoginScreen
import cn.bypass.ticket.ui.OrderScreen
import cn.bypass.ticket.ui.QueryScreen
import cn.bypass.ticket.ui.SettingsScreen

enum class Screen { Login, Query, Settings, Order }

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        askNotificationPermission()

        setContent {
            MaterialTheme {
                var screen by remember { mutableStateOf(Screen.Query) }
                var orderRow by remember { mutableStateOf<TrainRow?>(null) }
                var orderDate by remember { mutableStateOf("") }

                Surface(modifier = Modifier.fillMaxSize()) {
                    when (screen) {
                        Screen.Login -> LoginScreen(
                            onDone = { screen = Screen.Query },
                            onCancel = { screen = Screen.Query }
                        )

                        Screen.Query -> QueryScreen(
                            onLogin = { screen = Screen.Login },
                            onSettings = { screen = Screen.Settings },
                            onSelect = { row, date ->
                                orderRow = row
                                orderDate = date
                                screen = Screen.Order
                            }
                        )

                        Screen.Settings -> SettingsScreen(
                            onBack = { screen = Screen.Query }
                        )

                        Screen.Order -> {
                            val row = orderRow
                            if (row == null) {
                                screen = Screen.Query
                            } else {
                                OrderScreen(
                                    row = row,
                                    date = orderDate,
                                    onBack = { screen = Screen.Query },
                                    onNeedCaptcha = { screen = Screen.Login }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ok = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!ok) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001
                )
            }
        }
    }
}
