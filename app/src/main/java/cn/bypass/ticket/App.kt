package cn.bypass.ticket

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import cn.bypass.ticket.data.Settings
import cn.bypass.ticket.net.Http

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        // 启动时把保存的代理配置装进 OkHttp
        Http.proxyConfig = if (Settings.proxyHost.isBlank() || Settings.proxyPort == 0) {
            null
        } else {
            Http.ProxyConfig(
                Settings.proxyType, Settings.proxyHost, Settings.proxyPort,
                Settings.proxyUser, Settings.proxyPass
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_WATCH,
                    "余票提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "监控到有票时提醒"
                    enableVibration(true)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_SERVICE,
                    "后台监控",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    companion object {
        const val CHANNEL_WATCH = "watch"
        const val CHANNEL_SERVICE = "service"
    }
}
