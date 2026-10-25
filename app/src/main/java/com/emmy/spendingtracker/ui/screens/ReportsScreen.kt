package com.emmy.spendingtracker.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emmy.spendingtracker.data.isIncome
import com.emmy.spendingtracker.data.total
import com.emmy.spendingtracker.ui.Badge
import com.emmy.spendingtracker.ui.CategoryBadge
import com.emmy.spendingtracker.ui.FitText
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.PillToggle
import com.emmy.spendingtracker.ui.SummaryBox
import com.emmy.spendingtracker.ui.TransactionRow
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.ui.totals
import com.emmy.spendingtracker.util.Fmt
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(vm: MainViewModel, onMenu: () -> Unit, onOpenTx: (Long) -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val catMap = remember(categories) { categories.associateBy { it.id } }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var tab by remember { mutableIntStateOf(0) } // 0 expense, 1 income
    val wantIncome = tab == 1

    val monthTx = remember(txs, month) { txs.filter { Fmt.yearMonth(it.timestamp) == month } }
    val t = monthTx.totals()
    val selected = monthTx.filter { it.isIncome == wantIncome }
    val selectedTotal = selected.sumOf { it.total }
    val today = LocalDate.now()
    val daysElapsed = if (month == YearMonth.from(today)) today.dayOfMonth else month.lengthOfMonth()
    val burn = if (daysElapsed > 0) t.expense / daysElapsed else 0
    val savingsRate = if (t.income > 0) t.net * 100.0 / t.income else 0.0
    val accent = if (wantIncome) AppColors.Income else AppColors.Expense

    Scaffold(
        containerColor = AppColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.Bg),
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Settings") } },
                title = { Text("Reports", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { PillToggle(listOf("Expense", "Income"), tab, { tab = it }) }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1F25)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { month = month.minusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", tint = AppColors.Blue)
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CalendarMonth, null, tint = AppColors.Blue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(Fmt.shortMonth(month), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }
                    IconButton(onClick = { month = month.plusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", tint = AppColors.Blue)
                    }
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1273FF), Color(0xFF0040A8)))).padding(24.dp)
                ) {
                    Text("Net Balance", fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text("Monthly financial position", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    FitText(Fmt.money(t.net), 40.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Badge(if (t.net >= 0) "● Surplus" else "● Deficit", Color.White)
                        Badge("${Fmt.money(burn)}/day burn", Color.White)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("Transactions", monthTx.size.toString(), Modifier.weight(1f))
                    Tile("Avg ${if (wantIncome) "income" else "expense"}", if (selected.isEmpty()) "0" else Fmt.number(selectedTotal / selected.size), Modifier.weight(1f))
                    Tile("Savings rate", "%.0f%%".format(savingsRate), Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryBox("Income", t.income, true, Modifier.weight(1f))
                    SummaryBox("Expense", t.expense, false, Modifier.weight(1f))
                }
            }
            item {
                Card {
                    Text("Daily ${if (wantIncome) "income" else "spending"}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    val perDay = LongArray(month.lengthOfMonth())
                    selected.forEach { perDay[Fmt.local(it.timestamp).dayOfMonth - 1] += it.total }
                    DailyBars(perDay, accent)
                    Row(Modifier.fillMaxWidth()) {
                        Text("1", color = AppColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text("15", color = AppColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text("${perDay.size}", color = AppColors.Muted, fontSize = 11.sp)
                    }
                    val max = perDay.maxOrNull() ?: 0
                    if (max > 0) Text("Highest day: ${Fmt.money(max)}", color = AppColors.Muted, fontSize = 12.sp)
                }
            }
            item {
                Card {
                    Text("By category", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    if (selected.isEmpty()) {
                        Text("No ${if (wantIncome) "income" else "expenses"} in ${Fmt.month(month)}", color = AppColors.Muted)
                    }
                    selected.groupBy { it.categoryId }
                        .map { (cid, list) -> Triple(cid?.let { catMap[it] }, list.sumOf { it.total }, list.size) }
                        .sortedByDescending { it.second }
                        .forEach { (cat, sum, count) ->
                            val frac = if (selectedTotal > 0) sum.toFloat() / selectedTotal else 0f
                            val color = cat?.let { Color(it.color) } ?: AppColors.Muted
                            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CategoryBadge(cat, 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row {
                                        Text(cat?.name ?: "Uncategorized", modifier = Modifier.weight(1f))
                                        Text(Fmt.money(sum), fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { frac }, color = color, trackColor = AppColors.SurfaceHigh,
                                        strokeCap = StrokeCap.Round, modifier = Modifier.fillMaxWidth().height(6.dp),
                                        drawStopIndicator = {}
                                    )
                                    Text("${(frac * 100).toInt()}% • $count transactions", color = AppColors.Muted, fontSize = 12.sp)
                                }
                            }
                        }
                }
            }
            if (selected.isNotEmpty()) {
                item {
                    Card(padded = false) {
                        Text("Largest", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(16.dp))
                        selected.sortedByDescending { it.total }.take(5).forEach { tx ->
                            TransactionRow(tx, tx.categoryId?.let { catMap[it] }) { onOpenTx(tx.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(padded: Boolean = true, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(AppColors.Surface)
            .border(1.dp, AppColors.Border, RoundedCornerShape(24.dp)).padding(if (padded) 16.dp else 0.dp)
    ) { content() }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(AppColors.Surface)
            .border(1.dp, AppColors.Border, RoundedCornerShape(20.dp)).padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FitText(value, 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = AppColors.Muted, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun DailyBars(values: LongArray, color: Color) {
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Box(Modifier.fillMaxWidth().height(140.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val n = values.size
            val slot = size.width / n
            val barW = slot * 0.62f
            values.forEachIndexed { i, v ->
                val h = if (v == 0L) 3f else (v.toFloat() / max) * size.height
                drawRoundRect(
                    color = if (v == 0L) color.copy(alpha = 0.15f) else color,
                    topLeft = Offset(i * slot + (slot - barW) / 2, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 3, barW / 3)
                )
            }
        }
    }
}
