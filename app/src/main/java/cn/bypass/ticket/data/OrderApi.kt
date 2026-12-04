package cn.bypass.ticket.data

import cn.bypass.ticket.net.Http
import cn.bypass.ticket.net.await
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * 下单链路（对应 12306 Web 端「预订 → 排队 → 出票」）：
 *
 *   checkUser
 *   submitOrderRequest
 *   initDc                     → REPEAT_SUBMIT_TOKEN / key_check_isChange / leftTicketStr / train_location
 *   getPassengerDTOs           → 乘车人
 *   checkOrderInfo             → 校验订单（可能返回需要验证码）
 *   getQueueCount              → 排队人数
 *   confirmSingleForQueue      → 确认下单
 *   queryOrderWaitTime         → 轮询取票结果
 *   resultOrderForDcQueue      → 收尾
 *
 * 说明：12306 的滑块/图片验证码必须人工完成，这里遇到验证码会把消息抛给 UI，
 * 由 UI 打开 WebView 让用户过验证后重试本链路。
 */
object OrderApi {

    private const val BASE = "https://kyfw.12306.cn"

    data class Step(val name: String, val ok: Boolean, val message: String)

    data class OrderContext(
        val token: String,
        val keyCheckIsChange: String,
        val leftTicketStr: String,
        val trainNo: String,
        val trainLocation: String,
        val trainCode: String,
        val trainDate: String,
        val fromCode: String,
        val toCode: String,
        val fromNo: String,
        val toNo: String
    )

    private fun postForm(path: String, form: FormBody, referer: String) =
        Request.Builder()
            .url("$BASE$path")
            .header("User-Agent", Http.UA)
            .header("Referer", referer)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()

    private fun getJson(path: String, referer: String) =
        Request.Builder()
            .url("$BASE$path")
            .header("User-Agent", Http.UA)
            .header("Referer", referer)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()

    private suspend fun exec(req: Request): String = withContext(Dispatchers.IO) {
        Http.client.newCall(req).await().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    /** 1. 校验登录态 */
    suspend fun checkUser(): Step = runCatching {
        val body = exec(
            postForm(
                "/otn/login/checkUser",
                FormBody.Builder().add("_json_att", "").build(),
                "https://kyfw.12306.cn/otn/leftTicket/init"
            )
        )
        val flag = JsonParser.parseString(body).asJsonObject
            .getAsJsonObject("data")?.get("flag")?.asBoolean ?: false
        Step("checkUser", flag, if (flag) "登录态有效" else "未登录或登录已失效")
    }.getOrElse { Step("checkUser", false, "请求失败：${it.message}") }

    /** 2. 提交预订请求（拿到下单会话） */
    suspend fun submitOrderRequest(
        secretStr: String,
        trainDate: String,
        fromName: String,
        toName: String
    ): Step = runCatching {
        val form = FormBody.Builder()
            .add("secretStr", secretStr)
            .add("train_date", trainDate)
            .add("back_train_date", trainDate)
            .add("tour_flag", "dc")
            .add("purpose_codes", "ADULT")
            .add("query_from_station_name", fromName)
            .add("query_to_station_name", toName)
            .add("undefined", "")
            .build()
        val body = exec(
            postForm("/otn/leftTicket/submitOrderRequest", form,
                "https://kyfw.12306.cn/otn/leftTicket/init")
        )
        val root = JsonParser.parseString(body).asJsonObject
        val status = root.get("status")?.asBoolean ?: false
        val msg = root.getAsJsonArray("messages")?.joinToString(";") { it.asString }
            ?: root.get("message")?.asString ?: ""
        Step("submitOrderRequest", status, msg.ifBlank { if (status) "预订请求已提交" else "预订失败" })
    }.getOrElse { Step("submitOrderRequest", false, "请求失败：${it.message}") }

    /** 3. initDc：解析 token / key_check_isChange / leftTicketStr / 站点序号 */
    suspend fun initDc(trainCode: String, trainDate: String,
                       fromCode: String, toCode: String): Pair<Step, OrderContext?> =
        runCatching {
            val url = "$BASE/otn/confirmPassenger/initDc".toHttpUrl().newBuilder()
                .addQueryParameter("_json_att", "")
                .build()
            val req = Request.Builder().url(url)
                .header("User-Agent", Http.UA)
                .header("Referer", "https://kyfw.12306.cn/otn/leftTicket/init")
                .get().build()
            val html = exec(req)

            val token = Regex("globalRepeatSubmitToken\\s*=\\s*'([^']+)'")
                .find(html)?.groupValues?.get(1).orEmpty()
            val keyChange = Regex("'key_check_isChange'\\s*:\\s*'([^']*)'")
                .find(html)?.groupValues?.get(1).orEmpty()
            val leftTicket = Regex("'leftTicketStr'\\s*:\\s*'([^']*)'")
                .find(html)?.groupValues?.get(1).orEmpty()
            val trainNo = Regex("'train_no'\\s*:\\s*'([^']*)'")
                .find(html)?.groupValues?.get(1).orEmpty()
            val trainLocation = Regex("'train_location'\\s*:\\s*'([^']*)'")
                .find(html)?.groupValues?.get(1).orEmpty()
            val fromNo = Regex("'from_station_no'\\s*:\\s*'([^']*)'")
                .find(html)?.groupValues?.get(1).orEmpty()
            val toNo = Regex("'to_station_no'\\s*:\\s*'([^']*)'")
                .find(html)?.groupValues?.get(1).orEmpty()

            if (token.isBlank()) {
                Step("initDc", false, "未取到 REPEAT_SUBMIT_TOKEN（可能未登录）") to null
            } else {
                Step("initDc", true, "会话就绪") to OrderContext(
                    token = token,
                    keyCheckIsChange = keyChange,
                    leftTicketStr = leftTicket,
                    trainNo = trainNo,
                    trainLocation = trainLocation,
                    trainCode = trainCode,
                    trainDate = trainDate,
                    fromCode = fromCode,
                    toCode = toCode,
                    fromNo = fromNo,
                    toNo = toNo
                )
            }
        }.getOrElse { Step("initDc", false, "请求失败：${it.message}") to null }

    /** 4. 乘车人列表 */
    suspend fun passengers(token: String): Pair<Step, List<Passenger>> = runCatching {
        val body = exec(
            postForm(
                "/otn/confirmPassenger/getPassengerDTOs",
                FormBody.Builder().add("_json_att", "").add("REPEAT_SUBMIT_TOKEN", token).build(),
                "https://kyfw.12306.cn/otn/confirmPassenger/initDc"
            )
        )
        val root = JsonParser.parseString(body).asJsonObject
        val data = root.getAsJsonObject("data")
        val arr = data?.getAsJsonArray("normal_passengers")
            ?: return@runCatching Step("getPassengerDTOs", false, "没有可用乘车人") to emptyList()
        val list = arr.map { el ->
            val o = el.asJsonObject
            Passenger(
                name = o.get("passenger_name")?.asString.orEmpty(),
                idTypeCode = o.get("passenger_id_type_code")?.asString.orEmpty(),
                idTypeName = o.get("passenger_id_type_name")?.asString.orEmpty(),
                idNo = o.get("passenger_id_no")?.asString.orEmpty(),
                mobile = o.get("mobile_no")?.asString.orEmpty(),
                passengerType = o.get("passenger_type")?.asString ?: "1",
                passengerTypeName = o.get("passenger_type_name")?.asString.orEmpty()
            )
        }
        Step("getPassengerDTOs", list.isNotEmpty(), "共 ${list.size} 位乘车人") to list
    }.getOrElse { Step("getPassengerDTOs", false, "请求失败：${it.message}") to emptyList() }

    /** 5. 校验订单 */
    suspend fun checkOrderInfo(
        ctx: OrderContext, seatCode: String, people: List<Passenger>
    ): Step = runCatching {
        val ticketStr = people.joinToString("_") { it.ticketStr(seatCode) }
        val oldStr = people.joinToString("") { it.oldStr() }
        val passengerJson = people.joinToString(",") { p ->
            val ticket = p.ticketStr(seatCode)
            val old = p.oldStr()
            "{" +
                "\"passenger_name\":\"${p.name}\"," +
                "\"passenger_id_type_code\":\"${p.idTypeCode}\"," +
                "\"passenger_id_no\":\"${p.idNo}\"," +
                "\"mobile_no\":\"${p.mobile}\"," +
                "\"passenger_type\":\"${p.passengerType}\"," +
                "\"passengerTicketStr\":\"$ticket\"," +
                "\"oldPassengerStr\":\"$old\"}"
        }.let { "[$it]" }

        val form = FormBody.Builder()
            .add("cancel_flag", "2")
            .add("bed_train_date", ctx.trainDate)
            .add("bed_from_station_no", ctx.fromNo)
            .add("bed_to_station_no", ctx.toNo)
            .add("bed_seat_type", seatCode)
            .add("_json_att", "")
            .add("REPEAT_SUBMIT_TOKEN", ctx.token)
            .add("train_no", ctx.trainNo)
            .add("stationTrainCode", ctx.trainCode)
            .add("seatType", seatCode)
            .add("fromStationTelecode", ctx.fromCode)
            .add("toStationTelecode", ctx.toCode)
            .add("train_date", ctx.trainDate)
            .add("ticketPassengerInfoJson", passengerJson)
            .add("whatsSelect", "1")
            .add("passengerTicketStr", ticketStr)
            .add("oldPassengerStr", oldStr)
            .build()

        val body = exec(postForm("/otn/confirmPassenger/checkOrderInfo", form,
            "https://kyfw.12306.cn/otn/confirmPassenger/initDc"))
        val root = JsonParser.parseString(body).asJsonObject
        val data = root.getAsJsonObject("data")
        val submit = data?.get("submitStatus")?.asBoolean ?: false
        val needCode = (data?.get("ifShowPassCode")?.asString ?: "") == "Y"
        val msg = when {
            submit -> "订单校验通过"
            needCode -> "需要验证码：请在登录页完成滑块后重试"
            else -> root.getAsJsonArray("messages")?.joinToString(";") { it.asString ?: "" } ?: "校验未通过"
        }
        Step("checkOrderInfo", submit, msg)
    }.getOrElse { Step("checkOrderInfo", false, "请求失败：${it.message}") }

    /** 6. 排队人数 */
    suspend fun queueCount(ctx: OrderContext, seatCode: String): Pair<Step, String> = runCatching {
        val form = FormBody.Builder()
            .add("train_date", ctx.trainDate)
            .add("train_no", ctx.trainNo)
            .add("stationTrainCode", ctx.trainCode)
            .add("seatType", seatCode)
            .add("fromStationTelecode", ctx.fromCode)
            .add("toStationTelecode", ctx.toCode)
            .add("leftTicket", ctx.leftTicketStr)
            .add("purpose_codes", "00")
            .add("train_location", ctx.trainLocation)
            .add("_json_att", "")
            .add("REPEAT_SUBMIT_TOKEN", ctx.token)
            .build()
        val body = exec(postForm("/otn/confirmPassenger/getQueueCount", form,
            "https://kyfw.12306.cn/otn/confirmPassenger/initDc"))
        val data = JsonParser.parseString(body).asJsonObject.getAsJsonObject("data")
        val count = data?.get("count")?.asString ?: "?"
        val ticket = data?.get("ticket")?.asString ?: "?"
        Step("getQueueCount", data != null, "排队 $count 人，余票 $ticket") to count
    }.getOrElse { Step("getQueueCount", false, "请求失败：${it.message}") to "?" }

    /** 7. 确认下单 */
    suspend fun confirmSingleForQueue(
        ctx: OrderContext, seatCode: String, people: List<Passenger>
    ): Step = runCatching {
        val ticketStr = people.joinToString("_") { it.ticketStr(seatCode) }
        val oldStr = people.joinToString("") { it.oldStr() }
        val form = FormBody.Builder()
            .add("passengerTicketStr", ticketStr)
            .add("oldPassengerStr", oldStr)
            .add("randCode", "")
            .add("purpose_codes", "00")
            .add("key_check_isChange", ctx.keyCheckIsChange)
            .add("leftTicketStr", ctx.leftTicketStr)
            .add("train_location", ctx.trainLocation)
            .add("choose_seats", "")
            .add("seatDetailType", "000")
            .add("_json_att", "")
            .add("REPEAT_SUBMIT_TOKEN", ctx.token)
            .build()
        val body = exec(postForm("/otn/confirmPassenger/confirmSingleForQueue", form,
            "https://kyfw.12306.cn/otn/confirmPassenger/initDc"))
        val root = JsonParser.parseString(body).asJsonObject
        val ok = root.getAsJsonObject("data")?.get("submitStatus")?.asBoolean ?: false
        val msg = if (ok) "已进入出票队列"
        else root.getAsJsonArray("messages")?.joinToString(";") { it.asString ?: "" } ?: "下单失败"
        Step("confirmSingleForQueue", ok, msg)
    }.getOrElse { Step("confirmSingleForQueue", false, "请求失败：${it.message}") }

    /** 8. 轮询出票结果，返回订单号 */
    suspend fun waitOrder(ctx: OrderContext, maxRounds: Int = 20): Pair<Step, String?> =
        withContext(Dispatchers.IO) {
            var orderId: String? = null
            var lastMsg = ""
            for (i in 1..maxRounds) {
                val body = runCatching {
                    val url = "$BASE/otn/confirmPassenger/queryOrderWaitTime".toHttpUrl().newBuilder()
                        .addQueryParameter("random", (System.currentTimeMillis()).toString())
                        .addQueryParameter("tourFlag", "dc")
                        .addQueryParameter("_json_att", "")
                        .addQueryParameter("REPEAT_SUBMIT_TOKEN", ctx.token)
                        .build()
                    exec(getJson(url.toString(),
                        "https://kyfw.12306.cn/otn/confirmPassenger/initDc"))
                }.getOrElse { return@withContext Step("queryOrderWaitTime", false, "请求失败：${it.message}") to null }

                val data = runCatching {
                    JsonParser.parseString(body).asJsonObject.getAsJsonObject("data")
                }.getOrNull()

                if (data != null) {
                    val id = data.get("orderId")?.asString
                    val msg = data.get("msg")?.asString ?: ""
                    if (!id.isNullOrBlank()) {
                        orderId = id
                        break
                    }
                    lastMsg = msg.ifBlank { lastMsg }
                    // queryOrderWaitTimeStatus=false 且 waitTime=-1 表示失败
                    val waitTime = data.get("waitTime")?.asInt ?: 0
                    if (waitTime < 0) break
                }
                delay(2000)
            }

            if (orderId != null) {
                Step("queryOrderWaitTime", true, "出票成功，订单号 $orderId") to orderId
            } else {
                Step("queryOrderWaitTime", false, lastMsg.ifBlank { "未取到订单号，请到 12306 官网核对" }) to null
            }
        }

    /** 9. 收尾（把订单号回填到队列结果） */
    suspend fun resultOrder(orderId: String, ctx: OrderContext): Step = runCatching {
        val form = FormBody.Builder()
            .add("orderSequence_no", orderId)
            .add("_json_att", "")
            .add("REPEAT_SUBMIT_TOKEN", ctx.token)
            .build()
        val body = exec(postForm("/otn/confirmPassenger/resultOrderForDcQueue", form,
            "https://kyfw.12306.cn/otn/confirmPassenger/initDc"))
        val root = JsonParser.parseString(body).asJsonObject
        val ok = root.get("status")?.asBoolean ?: false
        Step("resultOrderForDcQueue", ok, if (ok) "订单已确认" else "订单确认失败")
    }.getOrElse { Step("resultOrderForDcQueue", false, "请求失败：${it.message}") }
}
