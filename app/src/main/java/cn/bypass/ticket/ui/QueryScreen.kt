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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.bypass.ticket.data.Settings
import cn.bypass.ticket.data.StationRepository
import cn.bypass.ticket.data.TicketApi
import cn.bypass.ticket.data.TrainRow
import cn.bypass.ticket.service.GrabService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun QueryScreen(onLogin: () -> Unit, onSettings: () -> Unit, onSelect: (TrainRow, String) -> Unit) {

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    var date by remember { mutableStateOf(fmt.format(Date())) }
    var from by remember { mutableStateOf(Settings.lastFrom) }
    var to by remember { mutableStateOf(Settings.lastTo) }
    var trainFilter by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<TrainRow>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var watching by remember { mutableStateOf(false) }

    fun search() {
        if (from.isBlank() || to.isBlank()) {
            message = "请填写出发站和到达站"
            return
        }
        loading = true
        message = ""
        scope.launch {
            runCatching {
                val fromStation = StationRepository.resolve(from) ?: error("找不到车站：$from")
                val toStation = StationRepository.resolve(to) ?: error("找不到车站：$to")
                Settings.lastFrom = fromStation.name
                Settings.lastTo = toStation.name
                val res = TicketApi.query(date, fromStation.code, toStation.code)
                Pair(res, fromStation to toStation)
            }.onSuccess { (res, stations) ->
                rows = res.rows
                from = stations.first.name
                to = stations.second.name
                message = "共 ${res.rows.size} 趟（接口 ${res.endpoint}）"
            }.onFailure {
                rows = emptyList()
                message = "查询失败：${it.message}"
            }
            loading = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onLogin, modifier = Modifier.weight(1f)) { Text("登录 12306") }
            OutlinedButton(onClick = onSettings, modifier = Modifier.weight(1f)) { Text("设置") }
        }

        OutlinedTextField(
            value = date, onValueChange = { date = it },
            label = { Text("乘车日期 yyyy-MM-dd") },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = from, onValueChange = { from = it },
                label = { Text("出发站") }, singleLine = true,
                modifier = Modifier.weight(1f).padding(top = 8.dp)
            )
            OutlinedTextField(
                value = to, onValueChange = { to = it },
                label = { Text("到达站") }, singleLine = true,
                modifier = Modifier.weight(1f).padding(top = 8.dp)
            )
        }
        OutlinedTextField(
            value = trainFilter, onValueChange = { trainFilter = it },
            label = { Text("只监控指定车次（可空，如 G1）") },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { search() }, enabled = !loading, modifier = Modifier.weight(1f)) {
                Text(if (loading) "查询中…" else "查询余票")
            }
            OutlinedButton(
                onClick = {
                    if (watching) {
                        GrabService.stop(ctx)
                        watching = false
                    } else {
                        scope.launch {
                            val fs = StationRepository.resolve(from)
                            val ts = StationRepository.resolve(to)
                            if (fs == null || ts == null) {
                                message = "车站名无法识别"
                                return@launch
                            }
                            GrabService.start(
                                ctx, date, fs.code, ts.code, fs.name, ts.name,
                                trainFilter, Settings.intervalSec
                            )
                            watching = true
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (watching) "停止监控" else "开始监控")
            }
        }

        if (message.isNotEmpty()) {
            Text(message, modifier = Modifier.padding(top = 8.dp))
        }
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(rows, key = { it.trainCode + it.startTime }) { row ->
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onSelect(row, date) }) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            "${row.trainCode}  ${row.startTime} → ${row.arriveTime}  ${row.duration}",
                            fontWeight = FontWeight.Bold
                        )
                        Text("${row.fromStation} → ${row.toStation}")
                        val seats = row.availableSeats()
                        if (seats.isEmpty()) {
                            Text("无票")
                        } else {
                            Text(seats.entries.joinToString("   ") { "${it.key}:${it.value}" })
                        }
                    }
                }
            }
        }
    }
}


