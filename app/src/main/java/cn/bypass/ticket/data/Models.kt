package cn.bypass.ticket.data

data class Station(
    val name: String,     // 北京南
    val code: String,     // VNP（12306 内部电报码）
    val pinyin: String,   // beijingnan
    val short: String     // bjn
)

data class TrainRow(
    val trainCode: String,   // G1
    val fromStation: String, // 北京南
    val toStation: String,   // 上海虹桥
    val startTime: String,   // 09:00
    val arriveTime: String,  // 13:28
    val duration: String,    // 04:28
    val seats: Map<String, String>, // 席别名 -> 余票（"有" 或 数字）
    val secretStr: String = "",     // 下单时要用，未登录时为空
    val fromCode: String = "",      // 出发站电报码
    val toCode: String = ""         // 到达站电报码
) {
    /** 有票的席别摘要 */
    fun availableSeats(only: Set<String> = emptySet()): Map<String, String> =
        seats.filter { (name, v) ->
            v.isNotBlank() && v != "*" && v != "无" && v != "--" &&
                (only.isEmpty() || only.contains(name))
        }
}
