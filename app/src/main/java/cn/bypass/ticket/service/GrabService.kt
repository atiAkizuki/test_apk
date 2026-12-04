package cn.bypass.ticket.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import cn.bypass.ticket.App
import cn.bypass.ticket.MainActivity
import cn.bypass.ticket.data.Settings
import cn.bypass.ticket.data.TicketApi
import cn.bypass.ticket.data.TrainRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 后台余票监控。只做“查到有票就提醒”，不自动下单：
 * 下单要过 checkUser / 排队 / 滑块，属于交互链路，放前台由用户手动完成。
 */
class GrabService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFY_SERVICE, serviceNotification("监控准备中…"))

        val date = intent?.getStringExtra(EXTRA_DATE).orEmpty()
        val fromCode = intent?.getStringExtra(EXTRA_FROM).orEmpty()
        val toCode = intent?.getStringExtra(EXTRA_TO).orEmpty()
        val fromName = intent?.getStringExtra(EXTRA_FROM_NAME).orEmpty()
        val toName = intent?.getStringExtra(EXTRA_TO_NAME).orEmpty()
        val trainFilter = intent?.getStringExtra(EXTRA_TRAIN).orEmpty().trim()
        val interval = (intent?.getIntExtra(EXTRA_INTERVAL, Settings.intervalSec) ?: Settings.intervalSec)
            .coerceIn(2, 120)
        val seatFilter = Settings.seatFilterSet()

        job?.cancel()
        job = scope.launch {
            var round = 0
            while (isActive) {
                round++
                val text = runCatching {
                    val res = TicketApi.query(date, fromCode, toCode)
                    val hit = res.rows.filter { row ->
                        (trainFilter.isEmpty() || row.trainCode.contains(trainFilter, true)) &&
                            row.availableSeats(seatFilter).isNotEmpty()
                    }
                    if (hit.isNotEmpty()) {
                        notifyHit(hit, fromName, toName, date)
                        "发现 ${hit.size} 趟有票（第 $round 轮）"
                    } else {
                        "第 $round 轮：暂无票 ${res.rows.size} 趟"
                    }
                }.getOrElse { "第 $round 轮失败：${it.message}" }

                updateServiceNotification(text)
                delay(interval * 1000L)
            }
        }
        return START_STICKY
    }

    private fun notifyHit(rows: List<TrainRow>, from: String, to: String, date: String) {
        val brief = rows.take(3).joinToString("\n") { r ->
            val seats = r.availableSeats().entries.joinToString(" ") { "${it.key}${it.value}" }
            "${r.trainCode} ${r.startTime}-${r.arriveTime} $seats"
        }
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, App.CHANNEL_WATCH)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("$from → $to $date 有票了")
            .setContentText(rows.first().trainCode + " 等 ${rows.size} 趟")
            .setStyle(NotificationCompat.BigTextStyle().bigText(brief))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        getSystemService(android.app.NotificationManager::class.java)
            .notify(NOTIFY_HIT, n)
    }

    private fun serviceNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, App.CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("余票监控运行中")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateServiceNotification(text: String) {
        getSystemService(android.app.NotificationManager::class.java)
            .notify(NOTIFY_SERVICE, serviceNotification(text))
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFY_SERVICE = 1001
        private const val NOTIFY_HIT = 1002

        const val EXTRA_DATE = "date"
        const val EXTRA_FROM = "from"
        const val EXTRA_TO = "to"
        const val EXTRA_FROM_NAME = "fromName"
        const val EXTRA_TO_NAME = "toName"
        const val EXTRA_TRAIN = "train"
        const val EXTRA_INTERVAL = "interval"

        fun start(ctx: Context, date: String, fromCode: String, toCode: String,
                  fromName: String, toName: String, train: String, intervalSec: Int) {
            val i = Intent(ctx, GrabService::class.java).apply {
                putExtra(EXTRA_DATE, date)
                putExtra(EXTRA_FROM, fromCode)
                putExtra(EXTRA_TO, toCode)
                putExtra(EXTRA_FROM_NAME, fromName)
                putExtra(EXTRA_TO_NAME, toName)
                putExtra(EXTRA_TRAIN, train)
                putExtra(EXTRA_INTERVAL, intervalSec)
            }
            androidx.core.content.ContextCompat.startForegroundService(ctx, i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, GrabService::class.java))
        }
    }
}

