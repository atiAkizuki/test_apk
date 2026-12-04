package cn.bypass.ticket.data

import cn.bypass.ticket.net.Http
import cn.bypass.ticket.net.await
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 12306 余票查询。
 *
 * GET /otn/leftTicket/query?leftTicketDTO.train_date=YYYY-MM-DD
 *     &leftTicketDTO.from_station=<电报码>&leftTicketDTO.to_station=<电报码>&purpose_codes=ADULT
 *
 * 返回 result 数组，每条是竖线分隔的字符串，关键下标见 [SEAT_SLOTS]。
 * 注意：12306 会按灰度切换 query / queryG / queryZ / queryA 等路径，这里顺序回退。
 */
object TicketApi {

    private const val HOST = "https://kyfw.12306.cn"

    private val QUERY_PATHS = listOf(
        "/otn/leftTicket/query",
        "/otn/leftTicket/queryG",
        "/otn/leftTicket/queryZ",
        "/otn/leftTicket/queryA",
        "/otn/leftTicket/queryO"
    )

    /** 固定下标字段 */
    private const val IDX_SECRET = 0
    private const val IDX_TRAIN_CODE = 3
    private const val IDX_FROM_CODE = 6
    private const val IDX_TO_CODE = 7
    private const val IDX_START = 8
    private const val IDX_ARRIVE = 9
    private const val IDX_DURATION = 10

    /**
     * 席别下标。12306 历史上调整过顺序，发现解析不对时改这里即可。
     */
    private val SEAT_SLOTS = linkedMapOf(
        21 to "高级软卧",
        22 to "其他",
        23 to "软卧",
        24 to "软座",
        25 to "特等座",
        26 to "无座",
        27 to "动卧",
        28 to "硬卧",
        29 to "硬座",
        30 to "二等座",
        31 to "一等座",
        32 to "商务座"
    )

    data class Result(
        val rows: List<TrainRow>,
        val endpoint: String,
        val rawCount: Int
    )

    suspend fun query(date: String, fromCode: String, toCode: String): Result =
        withContext(Dispatchers.IO) {
            var lastError: String? = null
            for (path in QUERY_PATHS) {
                val url = "$HOST$path?leftTicketDTO.train_date=$date" +
                    "&leftTicketDTO.from_station=$fromCode" +
                    "&leftTicketDTO.to_station=$toCode&purpose_codes=ADULT"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", Http.UA)
                    .header("Referer", "https://kyfw.12306.cn/otn/leftTicket/init")
                    .header("Accept", "application/json, text/javascript, */*; q=0.01")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()

                val body = runCatching {
                    Http.client.newCall(req).await().use { resp ->
                        if (!resp.isSuccessful) null else resp.body?.string()
                    }
                }.getOrNull()

                if (body.isNullOrBlank()) {
                    lastError = "$path 无响应"
                    continue
                }
                val parsed = runCatching { parseLeftTicket(body) }.getOrNull()
                if (parsed == null || parsed.rows.isEmpty()) {
                    lastError = "$path 解析失败或结果为空"
                    continue
                }
                return@withContext Result(parsed.rows, path, parsed.rows.size)
            }
            error("查询失败：$lastError")
        }

    internal fun parseLeftTicket(body: String): Result {
        val root: JsonObject = JsonParser.parseString(body).asJsonObject
        val data = root.getAsJsonObject("data") ?: error("响应缺少 data")
        val map = data.getAsJsonObject("map")
        val arr = data.getAsJsonArray("result") ?: error("响应缺少 result")

        val rows = arr.mapNotNull { el ->
            val line = el.asString
            val f = line.split('|')
            if (f.size < 12) return@mapNotNull null
            val fromCode = f[IDX_FROM_CODE]
            val toCode = f[IDX_TO_CODE]
            val seats = linkedMapOf<String, String>()
            SEAT_SLOTS.forEach { (idx, name) ->
                if (idx < f.size) {
                    val v = f[idx].trim()
                    if (v.isNotEmpty()) seats[name] = v
                }
            }
            TrainRow(
                trainCode = f[IDX_TRAIN_CODE],
                fromStation = map?.get(fromCode)?.asString ?: fromCode,
                toStation = map?.get(toCode)?.asString ?: toCode,
                startTime = f[IDX_START],
                arriveTime = f[IDX_ARRIVE],
                duration = f[IDX_DURATION],
                seats = seats,
                secretStr = f[IDX_SECRET],
                fromCode = fromCode,
                toCode = toCode
            )
        }
        return Result(rows, "", rows.size)
    }
}

