package cn.bypass.ticket.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import cn.bypass.ticket.data.OrderApi
import cn.bypass.ticket.data.Passenger
import cn.bypass.ticket.data.SeatCode
import cn.bypass.ticket.data.TrainRow
import kotlinx.coroutines.launch

/**
 * 下单页：把 OrderApi 的 9 步串起来，逐步打日志。
 * 遇到验证码时提示回登录页过滑块，然后回来重试。
 */
@Composable
fun OrderScreen(
    row: TrainRow,
    date: String,
    onBack: () -> Unit,
    onNeedCaptcha: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val logs = remember { mutableStateListOf<String>() }
    var passengers by remember { mutableStateOf<List<Passenger>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var seat by remember { mutableStateOf(row.seats.keys.firstOrNull() ?: "") }
    var busy by remember { mutableStateOf(false) }
    var orderId by remember { mutableStateOf("") }

    fun log(s: String) {
        logs.add(s)
    }

    fun loadPassengers() {
        scope.launch {
            busy = true
            try {
                val (initStep, ctx) = OrderApi.initDc(row.trainCode, date, row.fromCode, row.toCode)
                log("${initStep.name}: ${initStep.message}")
                if (ctx != null) {
                    val (pStep, list) = OrderApi.passengers(ctx.token)
                    log("${pStep.name}: ${pStep.message}")
                    passengers = list
                }
            } catch (t: Throwable) {
                log("异常：${t.message}")
            } finally {
                busy = false
            }
        }
    }

    fun submit() {
        if (seat.isBlank()) {
            log("请选择席别")
            return
        }
        val code = SeatCode.of(seat)
        if (code == null) {
            log("席别「$seat」暂无编码映射")
            return
        }
        val people = passengers.filter { selected.contains(it.idNo) }
        if (people.isEmpty()) {
            log("请至少选择一位乘车人")
            return
        }

        scope.launch {
            busy = true
            try {
                log("—— 开始下单：${row.trainCode} $seat ${people.size} 人 ——")

                val cu = OrderApi.checkUser()
                log("${cu.name}: ${cu.message}")
                if (!cu.ok) {
                    log("请先到登录页完成登录")
                    return@launch
                }

                val so = OrderApi.submitOrderRequest(row.secretStr, date, row.fromStation, row.toStation)
                log("${so.name}: ${so.message}")
                if (!so.ok) return@launch

                val (initStep, ctx) = OrderApi.initDc(row.trainCode, date, row.fromCode, row.toCode)
                log("${initStep.name}: ${initStep.message}")
                if (ctx == null) return@launch

                val (pStep, list) = OrderApi.passengers(ctx.token)
                log("${pStep.name}: ${pStep.message}")
                if (list.isNotEmpty()) passengers = list

                val co = OrderApi.checkOrderInfo(ctx, code, people)
                log("${co.name}: ${co.message}")
                if (!co.ok) {
                    if (co.message.contains("验证码")) {
                        log("需要人工过验证码 → 打开登录页")
                        onNeedCaptcha()
                    }
                    return@launch
                }

                val (qStep, _) = OrderApi.queueCount(ctx, code)
                log("${qStep.name}: ${qStep.message}")

                val cs = OrderApi.confirmSingleForQueue(ctx, code, people)
                log("${cs.name}: ${cs.message}")
                if (!cs.ok) {
                    if (cs.message.contains("验证码")) onNeedCaptcha()
                    return@launch
                }

                val (wStep, id) = OrderApi.waitOrder(ctx)
                log("${wStep.name}: ${wStep.message}")
                if (id != null) {
                    orderId = id
                    val r = OrderApi.resultOrder(id, ctx)
                    log("${r.name}: ${r.message}")
                }
            } catch (t: Throwable) {
                log("异常：${t.message}")
            } finally {
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Text("${row.trainCode}  ${row.startTime} → ${row.arriveTime}  $date")
        Text("${row.fromStation} → ${row.toStation}", modifier = Modifier.padding(bottom = 6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            row.seats.keys.take(4).forEach { name ->
                FilterChip(
                    selected = seat == name,
                    onClick = { seat = name },
                    label = { Text(name) }
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            OutlinedButton(onClick = { loadPassengers() }, enabled = !busy) { Text("读取乘车人") }
            Text("已选 ${selected.size} 人")
        }

        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(passengers) { p ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        selected = if (selected.contains(p.idNo)) selected - p.idNo else selected + p.idNo
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = selected.contains(p.idNo),
                        onCheckedChange = {
                            selected = if (it) selected + p.idNo else selected - p.idNo
                        }
                    )
                    Text("${p.name}  ${p.idTypeName}  ${p.idNo.take(6)}****")
                }
            }
        }

        if (busy) CircularProgressIndicator(modifier = Modifier.padding(6.dp))
        if (orderId.isNotEmpty()) Text("订单号：$orderId", modifier = Modifier.padding(vertical = 4.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("返回") }
            Button(onClick = { submit() }, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("提交订单")
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp)
        ) {
            logs.takeLast(30).forEach { Text(it, fontFamily = FontFamily.Monospace) }
        }
    }
}

