package cn.bypass.ticket.data

/** 常用乘车人（来自 /otn/confirmPassenger/getPassengerDTOs） */
data class Passenger(
    val name: String,
    val idTypeCode: String,   // 1=身份证 2=护照 ...
    val idTypeName: String,
    val idNo: String,
    val mobile: String,
    val passengerType: String,     // 1=成人 2=儿童 3=学生 4=残军
    val passengerTypeName: String
) {
    /** passengerTicketStr 的单人片段：席别,0,票种,姓名,证件类型,证件号,手机号,N */
    fun ticketStr(seatCode: String): String =
        listOf(seatCode, "0", "1", name, idTypeCode, idNo, mobile.ifBlank { "" }, "N")
            .joinToString(",")

    /** oldPassengerStr 的单人片段：姓名,证件类型,证件号,1_ */
    fun oldStr(): String = "$name,$idTypeCode,$idNo,1_"
}

/** 席别 -> 12306 席别编码 */
object SeatCode {
    private val table = linkedMapOf(
        "商务座" to "9",
        "特等座" to "P",
        "一等座" to "M",
        "二等座" to "O",
        "高级软卧" to "6",
        "软卧" to "4",
        "动卧" to "F",
        "硬卧" to "3",
        "软座" to "2",
        "硬座" to "1",
        "无座" to "5"
    )

    fun of(seatName: String): String? = table[seatName]
}
