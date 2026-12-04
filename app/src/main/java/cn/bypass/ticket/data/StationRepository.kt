package cn.bypass.ticket.data

import cn.bypass.ticket.net.Http
import cn.bypass.ticket.net.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 车站电报码表。
 * 数据源：https://kyfw.12306.cn/otn/resources/js/framework/station_name.js
 * 格式：var station_names ='@bjb|北京北|VAP|beijingbei|bjb|0|0357|北京|...';
 *       字段 0=简拼 1=中文名 2=电报码 3=全拼 4=首字母 ...
 */
object StationRepository {

    private const val URL = "https://kyfw.12306.cn/otn/resources/js/framework/station_name.js"

    @Volatile
    private var cached: List<Station>? = null

    suspend fun all(): List<Station> = cached ?: withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(URL)
            .header("User-Agent", Http.UA)
            .header("Referer", "https://kyfw.12306.cn/otn/leftTicket/init")
            .build()
        val text = Http.client.newCall(req).await().use { resp ->
            if (!resp.isSuccessful) error("车站表下载失败 HTTP ${resp.code}")
            resp.body?.string() ?: error("车站表为空")
        }
        val list = parseStationJs(text)
        cached = list
        list
    }

    internal fun parseStationJs(js: String): List<Station> {
        val begin = js.indexOf('\'')
        val end = js.lastIndexOf('\'')
        if (begin < 0 || end <= begin) return emptyList()
        return js.substring(begin + 1, end)
            .split('@')
            .asSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { entry ->
                val f = entry.split('|')
                if (f.size < 5) return@mapNotNull null
                Station(
                    short = f[0],
                    name = f[1],
                    code = f[2],
                    pinyin = f[3]
                )
            }
            .toList()
    }

    /** 名称/拼音/简拼 -> 电报码 */
    suspend fun resolve(input: String): Station? {
        val q = input.trim()
        if (q.isEmpty()) return null
        val list = all()
        return list.firstOrNull { it.name == q }
            ?: list.firstOrNull { it.code.equals(q, true) }
            ?: list.firstOrNull { it.pinyin.equals(q, true) }
            ?: list.firstOrNull { it.short.equals(q, true) }
            ?: list.firstOrNull { it.name.contains(q) }
    }
}

