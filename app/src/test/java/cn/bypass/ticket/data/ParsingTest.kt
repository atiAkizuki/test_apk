package cn.bypass.ticket.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 单测：只覆盖解析逻辑，不碰网络。 */
class ParsingTest {

    /** 造一条 35 段的 leftTicket 记录 */
    private fun fakeLine(): String {
        val f = MutableList(35) { "" }
        f[0] = "secret%2Bstr"
        f[2] = "6i000G1"
        f[3] = "G1"
        f[6] = "VNP"
        f[7] = "AOH"
        f[8] = "09:00"
        f[9] = "13:28"
        f[10] = "04:28"
        f[29] = "12"     // 硬座
        f[30] = "有"      // 二等座
        return f.joinToString("|")
    }

    private fun fakeJson(): String = """
        {
          "httpstatus": 200,
          "status": true,
          "data": {
            "map": { "VNP": "北京南", "AOH": "上海虹桥" },
            "result": [ "${fakeLine()}" ]
          }
        }
    """.trimIndent()

    @Test
    fun parseLeftTicket_reads_core_fields() {
        val res = TicketApi.parseLeftTicket(fakeJson())
        assertEquals(1, res.rows.size)
        val row = res.rows[0]
        assertEquals("G1", row.trainCode)
        assertEquals("北京南", row.fromStation)
        assertEquals("上海虹桥", row.toStation)
        assertEquals("09:00", row.startTime)
        assertEquals("13:28", row.arriveTime)
        assertEquals("04:28", row.duration)
        assertEquals("VNP", row.fromCode)
        assertEquals("AOH", row.toCode)
        assertEquals("secret%2Bstr", row.secretStr)
        assertEquals("12", row.seats["硬座"])
        assertEquals("有", row.seats["二等座"])
    }

    @Test
    fun availableSeats_filters_empty_and_wildcard() {
        val row = TrainRow(
            trainCode = "G1", fromStation = "北京南", toStation = "上海虹桥",
            startTime = "09:00", arriveTime = "13:28", duration = "04:28",
            seats = linkedMapOf("二等座" to "有", "一等座" to "--", "无座" to "*", "硬座" to "12")
        )
        val seats = row.availableSeats()
        assertTrue(seats.containsKey("二等座"))
        assertTrue(seats.containsKey("硬座"))
        assertTrue(!seats.containsKey("一等座"))
        assertTrue(!seats.containsKey("无座"))
    }

    @Test
    fun seatCode_maps_common_seats() {
        assertEquals("O", SeatCode.of("二等座"))
        assertEquals("M", SeatCode.of("一等座"))
        assertEquals("9", SeatCode.of("商务座"))
        assertEquals("1", SeatCode.of("硬座"))
        assertEquals(null, SeatCode.of("不存在"))
    }

    @Test
    fun passenger_str_formats() {
        val p = Passenger(
            name = "张三", idTypeCode = "1", idTypeName = "中国居民身份证",
            idNo = "110101199001011234", mobile = "13800000000",
            passengerType = "1", passengerTypeName = "成人"
        )
        assertEquals("O,0,1,张三,1,110101199001011234,13800000000,N", p.ticketStr("O"))
        assertEquals("张三,1,110101199001011234,1_", p.oldStr())
    }

    @Test
    fun station_js_parsing() {
        val js = "var station_names ='@bjb|北京北|VAP|beijingbei|bjb|0|0357|北京|'"
        val list = StationRepository.parseStationJs(js)
        assertEquals(1, list.size)
        assertEquals("北京北", list[0].name)
        assertEquals("VAP", list[0].code)
        assertEquals("beijingbei", list[0].pinyin)
        assertEquals("bjb", list[0].short)
    }
}
