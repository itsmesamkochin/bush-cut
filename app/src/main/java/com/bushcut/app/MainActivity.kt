package com.bushcut.app

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

enum class TimerStatus { IDLE, RUNNING, PAUSED }
enum class AppLang { EN, ML, BI }

data class JobRecord(
    val id: Long,
    val client: String,
    val durationSec: Long,
    val ratePerHour: Int,
    val amount: Int,
    val isPaid: Boolean
)

data class ExpenseRecord(
    val id: Long,
    val category: String,
    val amount: Int
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BushCutApp() }
    }
}

@Composable
fun BushCutApp() {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val prefs = remember { context.getSharedPreferences("bushcut_prefs", Context.MODE_PRIVATE) }

    var tab by remember { mutableIntStateOf(0) }
    var amoledDark by remember { mutableStateOf(prefs.getBoolean("amoled_dark", true)) }
    var lang by remember {
        mutableStateOf(
            when (prefs.getString("lang", "BI")) {
                "EN" -> AppLang.EN
                "ML" -> AppLang.ML
                else -> AppLang.BI
            }
        )
    }
    var ratePerHour by remember { mutableIntStateOf(prefs.getInt("rate", 500)) }
    var clientName by remember { mutableStateOf(prefs.getString("client", "") ?: "") }
    var status by remember {
        mutableStateOf(
            runCatching { TimerStatus.valueOf(prefs.getString("status", "IDLE") ?: "IDLE") }
                .getOrDefault(TimerStatus.IDLE)
        )
    }
    var workStartMs by remember { mutableLongStateOf(prefs.getLong("work_start", 0L)) }
    var accWorkMs by remember { mutableLongStateOf(prefs.getLong("acc_work", 0L)) }
    var breakStartMs by remember { mutableLongStateOf(prefs.getLong("break_start", 0L)) }
    var accBreakMs by remember { mutableLongStateOf(prefs.getLong("acc_break", 0L)) }
    var jobs by remember { mutableStateOf(loadJobs(prefs)) }
    var expenses by remember { mutableStateOf(loadExpenses(prefs)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(status) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    fun persist() {
        prefs.edit()
            .putString("status", status.name)
            .putLong("work_start", workStartMs)
            .putLong("acc_work", accWorkMs)
            .putLong("break_start", breakStartMs)
            .putLong("acc_break", accBreakMs)
            .putString("client", clientName)
            .putInt("rate", ratePerHour)
            .putBoolean("amoled_dark", amoledDark)
            .putString("lang", lang.name)
            .apply()
    }

    val liveWorkMs = accWorkMs + if (status == TimerStatus.RUNNING && workStartMs > 0L)
        (nowMs - workStartMs).coerceAtLeast(0L) else 0L
    val liveBreakMs = accBreakMs + if (status == TimerStatus.PAUSED && breakStartMs > 0L)
        (nowMs - breakStartMs).coerceAtLeast(0L) else 0L
    val liveWorkSec = liveWorkMs / 1000L
    val liveBill = ((liveWorkMs / 3_600_000.0) * ratePerHour).roundToInt()
    val totalEarnings = jobs.sumOf { it.amount }
    val totalExpenses = expenses.sumOf { it.amount }
    val netProfit = totalEarnings - totalExpenses

    fun lbl(en: String, ml: String) = when (lang) {
        AppLang.EN -> en
        AppLang.ML -> ml
        AppLang.BI -> "$en / $ml"
    }

    val bg = if (amoledDark) Color(0xFF000000) else Color(0xFFF3F8F5)
    val cardBg = if (amoledDark) Color(0xFF0F1913) else Color.White
    val textColor = if (amoledDark) Color(0xFFF2FBF5) else Color(0xFF0E1B13)
    val accent = if (amoledDark) Color(0xFF22C55E) else Color(0xFF1B7F4B)
    val amber = if (amoledDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val danger = if (amoledDark) Color(0xFFF87171) else Color(0xFFC81E1E)

    Scaffold(
        containerColor = bg,
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(cardBg)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("BushCut", color = textColor, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Row {
                    TextButton(onClick = {
                        lang = when (lang) {
                            AppLang.BI -> AppLang.ML
                            AppLang.ML -> AppLang.EN
                            AppLang.EN -> AppLang.BI
                        }
                        persist()
                    }) { Text(lang.name, color = accent) }
                    IconButton(onClick = {
                        amoledDark = !amoledDark
                        persist()
                    }) { Icon(Icons.Default.Contrast, null, tint = textColor) }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = cardBg) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.Timer, null) },
                    label = { Text(lbl("Timer", "ടൈമർ")) }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.Build, null) },
                    label = { Text(lbl("Costs", "ചിലവുകൾ")) }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Default.List, null) },
                    label = { Text(lbl("Ledger", "കണക്ക്")) }
                )
            }
        }
    ) { padding ->
        when (tab) {
            0 -> LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = cardBg), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(formatHms(liveWorkSec), color = accent, fontSize = 46.sp, fontWeight = FontWeight.Black)
                            Text("₹$liveBill • Break ${formatHms(liveBreakMs / 1000L)}", color = textColor.copy(alpha = 0.75f))
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = clientName,
                                onValueChange = { clientName = it; persist() },
                                label = { Text(lbl("Client / Plot", "സ്ഥലം / പേര്")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = ratePerHour.toString(),
                                onValueChange = { it.toIntOrNull()?.let { r -> ratePerHour = r; persist() } },
                                label = { Text(lbl("Rate ₹ / hr", "മണിക്കൂർ നിരക്ക് ₹")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (status != TimerStatus.RUNNING) {
                                    Button(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val now = System.currentTimeMillis()
                                            if (status == TimerStatus.PAUSED && breakStartMs > 0L) {
                                                accBreakMs += (now - breakStartMs).coerceAtLeast(0L)
                                                breakStartMs = 0L
                                            }
                                            workStartMs = now
                                            status = TimerStatus.RUNNING
                                            persist()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                                        modifier = Modifier.weight(1f).height(56.dp)
                                    ) {
                                        Text(if (status == TimerStatus.PAUSED) lbl("Resume", "തുടരുക") else lbl("Start", "തുടങ്ങുക"))
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val now = System.currentTimeMillis()
                                            if (workStartMs > 0L) {
                                                accWorkMs += (now - workStartMs).coerceAtLeast(0L)
                                                workStartMs = 0L
                                            }
                                            breakStartMs = now
                                            status = TimerStatus.PAUSED
                                            persist()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = amber, contentColor = Color.Black),
                                        modifier = Modifier.weight(1f).height(56.dp)
                                    ) {
                                        Text(lbl("Break", "ഇടവേള"))
                                    }
                                }
                                Button(
                                    onClick = {
                                        if (liveWorkSec > 0L) {
                                            jobs = listOf(
                                                JobRecord(
                                                    System.currentTimeMillis(),
                                                    clientName.ifBlank { "Bush Cut" },
                                                    liveWorkSec,
                                                    ratePerHour,
                                                    liveBill.coerceAtLeast(1),
                                                    false
                                                )
                                            ) + jobs
                                            saveJobs(prefs, jobs)
                                            status = TimerStatus.IDLE
                                            workStartMs = 0L
                                            accWorkMs = 0L
                                            breakStartMs = 0L
                                            accBreakMs = 0L
                                            clientName = ""
                                            persist()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = danger, contentColor = Color.White),
                                    modifier = Modifier.weight(1f).height(56.dp)
                                ) {
                                    Text(lbl("Finish", "തീർന്നു"))
                                }
                            }
                        }
                    }
                }
            }

            1 -> LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Petrol" to 120, "2T Oil" to 80, "Blade" to 250).forEach { (cat, amt) ->
                            Button(
                                onClick = {
                                    expenses = listOf(ExpenseRecord(System.currentTimeMillis(), cat, amt)) + expenses
                                    saveExpenses(prefs, expenses)
                                },
                                modifier = Modifier.weight(1f).height(56.dp)
                            ) { Text("+ $cat ₹$amt") }
                        }
                    }
                }
                items(expenses, key = { it.id }) { e ->
                    Card(colors = CardDefaults.cardColors(containerColor = cardBg)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(e.category, color = textColor)
                            Text("₹${e.amount}", color = danger, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            2 -> LazyColumn(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = cardBg)) {
                        Column(Modifier.padding(18.dp)) {
                            Text(lbl("Net Profit", "ആകെ ലാഭം"), color = accent, fontWeight = FontWeight.Bold)
                            Text("₹$netProfit", color = textColor, fontSize = 36.sp, fontWeight = FontWeight.Black)
                            Text("Earnings ₹$totalEarnings • Costs ₹$totalExpenses", color = textColor.copy(alpha = 0.7f))
                        }
                    }
                }
                items(jobs, key = { it.id }) { job ->
                    Card(colors = CardDefaults.cardColors(containerColor = cardBg)) {
                        Column(Modifier.padding(14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(job.client, color = textColor, fontWeight = FontWeight.Bold)
                                Text("₹${job.amount}", color = accent, fontWeight = FontWeight.ExtraBold)
                            }
                            Text(formatHms(job.durationSec), color = textColor.copy(alpha = 0.7f), fontSize = 12.sp)
                            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    jobs = jobs.map { if (it.id == job.id) it.copy(isPaid = !it.isPaid) else it }
                                    saveJobs(prefs, jobs)
                                }) { Text(if (job.isPaid) lbl("Paid", "അടച്ചു") else lbl("Pending", "ബാക്കി")) }
                                OutlinedButton(onClick = {
                                    val i = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "BushCut Bill\nClient: ${job.client}\nDuration: ${formatHms(job.durationSec)}\nTotal: ₹${job.amount}"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(i, lbl("Share Bill", "ബിൽ അയക്കുക")))
                                }) { Text(lbl("Share", "അയക്കുക")) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatHms(sec: Long): String {
    val s = sec.coerceAtLeast(0L)
    return "%02d:%02d:%02d".format(s / 3600L, (s % 3600L) / 60L, s % 60L)
}

private fun loadJobs(prefs: SharedPreferences): List<JobRecord> {
    val arr = JSONArray(prefs.getString("jobs_json", "[]") ?: "[]")
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        JobRecord(
            o.optLong("id"),
            o.optString("client"),
            o.optLong("durationSec"),
            o.optInt("ratePerHour"),
            o.optInt("amount"),
            o.optBoolean("isPaid")
        )
    }
}

private fun saveJobs(prefs: SharedPreferences, list: List<JobRecord>) {
    val arr = JSONArray()
    list.forEach {
        arr.put(
            JSONObject().apply {
                put("id", it.id)
                put("client", it.client)
                put("durationSec", it.durationSec)
                put("ratePerHour", it.ratePerHour)
                put("amount", it.amount)
                put("isPaid", it.isPaid)
            }
        )
    }
    prefs.edit().putString("jobs_json", arr.toString()).apply()
}

private fun loadExpenses(prefs: SharedPreferences): List<ExpenseRecord> {
    val arr = JSONArray(prefs.getString("expenses_json", "[]") ?: "[]")
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        ExpenseRecord(o.optLong("id"), o.optString("category"), o.optInt("amount"))
    }
}

private fun saveExpenses(prefs: SharedPreferences, list: List<ExpenseRecord>) {
    val arr = JSONArray()
    list.forEach {
        arr.put(
            JSONObject().apply {
                put("id", it.id)
                put("category", it.category)
                put("amount", it.amount)
            }
        )
    }
    prefs.edit().putString("expenses_json", arr.toString()).apply()
}
