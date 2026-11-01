package com.emmy.spendingtracker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emmy.spendingtracker.data.CategoryEntity
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.isIncome
import com.emmy.spendingtracker.ui.AccountCard
import com.emmy.spendingtracker.ui.Badge
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.SummaryBox
import com.emmy.spendingtracker.ui.TransactionRow
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.ui.totals
import com.emmy.spendingtracker.util.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, onOpenTx: (Long) -> Unit, onAdd: () -> Unit, onMenu: () -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val catMap = remember(categories) { categories.associateBy { it.id } }

    var filter by remember { mutableIntStateOf(0) } // 0 all, 1 expense, 2 income
    var day by remember { mutableStateOf<LocalDate?>(null) } // null = any time
    var pickingDay by remember { mutableStateOf(false) }
    val expanded = remember { mutableStateMapOf<YearMonth, Boolean>() }

    // The account card currently in view drives the history below it
    val pager = rememberPagerState { accounts.size }
    val focused = accounts.getOrNull(pager.currentPage)

    val today = LocalDate.now()
    val filtered = txs.filter { t ->
        (focused == null || t.accountId == focused.id) &&
            when (filter) {
                1 -> !t.isIncome
                2 -> t.isIncome
                else -> true
            } &&
            (day == null || Fmt.local(t.timestamp).toLocalDate() == day)
    }
    val groups: List<Pair<YearMonth, List<TransactionEntity>>> = remember(filtered) {
        filtered.groupBy { Fmt.yearMonth(it.timestamp) }.toList().sortedByDescending { it.first }
    }

    Scaffold(
        containerColor = AppColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.Bg),
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Settings") } },
                title = { Text("Home", fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (vm.scanning) {
                        CircularProgressIndicator(Modifier.size(22.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(16.dp))
                    } else {
                        IconButton(onClick = { vm.catchUp(quiet = false) }) { Icon(Icons.Filled.Sync, "Check M-Money SMS") }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, shape = CircleShape, containerColor = AppColors.Blue, contentColor = Color.White) {
                Icon(Icons.Filled.Add, "Add transaction", Modifier.size(30.dp))
            }
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = 96.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(greeting(), color = AppColors.Muted, fontSize = 18.sp)
                    Text(vm.userName.ifBlank { "there" }, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(AppColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Receipt, null, tint = AppColors.Muted, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${txs.size} transactions", color = AppColors.Muted)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("Your Accounts", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                }
            }
            item {
                HorizontalPager(
                    pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 14.dp,
                    key = { accounts[it].id }
                ) { page ->
                    val acc = accounts[page]
                    val accTx = txs.filter { it.accountId == acc.id }
                    // Each SIM-linked account shows the balance from its own latest M-Money SMS
                    val lastSmsBalance = accTx.firstOrNull { it.balanceAfter != null }?.balanceAfter
                    AccountCard(
                        acc, accTx.totals(), Modifier.fillMaxWidth(),
                        footnote = lastSmsBalance?.let { "MoMo balance (last SMS): ${Fmt.money(it)}" }
                    )
                }
                if (accounts.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        repeat(accounts.size) { i ->
                            val on = i == pager.currentPage
                            Box(
                                Modifier.height(8.dp).width(if (on) 20.dp else 8.dp).clip(CircleShape)
                                    .background(if (on) AppColors.Blue else AppColors.Muted.copy(alpha = 0.4f))
                            )
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 8.dp)) {
                    Text("Transaction History", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    focused?.let { Text(it.name, color = AppColors.Muted, fontSize = 14.sp) }
                }
                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Expenses", "Income").forEachIndexed { i, l ->
                        Chip(l, filter == i) { filter = i }
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val yesterday = today.minusDays(1)
                    val custom = day?.takeIf { it != today && it != yesterday }
                    Chip("Any time", day == null) { day = null }
                    Chip("Today", day == today) { day = today }
                    Chip("Yesterday", day == yesterday) { day = yesterday }
                    Chip(custom?.let { dayLabel(it) } ?: "Pick a day", custom != null, Icons.Filled.CalendarMonth) { pickingDay = true }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (groups.isEmpty()) {
                item {
                    Text(
                        when {
                            day != null -> "No transactions on ${dayLabel(day!!)}${focused?.let { " in ${it.name}" } ?: ""}."
                            txs.isNotEmpty() && focused != null -> "No transactions in ${focused.name} yet."
                            else -> "No transactions yet.\nM-Money payments and transfers will show up here automatically. Tap + to add income or cash spending."
                        },
                        color = AppColors.Muted, modifier = Modifier.padding(20.dp)
                    )
                }
            }
            val selectedDay = day
            if (selectedDay != null) {
                // A single day: one card titled with the date instead of month groups
                if (filtered.isNotEmpty()) item(key = "day") {
                    val title = when (selectedDay) {
                        today -> "Today"
                        today.minusDays(1) -> "Yesterday"
                        else -> dayLabel(selectedDay)
                    }
                    MonthCard(title, filtered, catMap, true, onToggle = {}, onOpenTx = onOpenTx)
                }
            } else {
                groups.forEachIndexed { index, (ym, list) ->
                    item(key = ym.toString()) {
                        val isOpen = expanded[ym] ?: (index == 0)
                        MonthCard(Fmt.month(ym), list, catMap, isOpen, onToggle = { expanded[ym] = !isOpen }, onOpenTx = onOpenTx)
                    }
                }
            }
        }
    }

    if (pickingDay) {
        // DatePicker works in UTC midnights
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (day ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickingDay = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickingDay = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDay = false }) { Text("Cancel") } }
        ) { DatePicker(state) }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        leadingIcon = icon?.let { { Icon(it, null, Modifier.size(18.dp)) } },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = AppColors.Blue, selectedLabelColor = Color.White, selectedLeadingIconColor = Color.White
        )
    )
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)
private fun dayLabel(d: LocalDate): String = d.format(dayFmt)

@Composable
private fun MonthCard(
    title: String,
    list: List<TransactionEntity>,
    catMap: Map<Long, CategoryEntity>,
    open: Boolean,
    onToggle: () -> Unit,
    onOpenTx: (Long) -> Unit,
) {
    val t = list.totals()
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)).background(AppColors.Surface)
            .border(1.dp, AppColors.Border, RoundedCornerShape(24.dp))
    ) {
        Row(Modifier.clickable(onClick = onToggle).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("${list.size} transactions", color = AppColors.Muted, fontSize = 14.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    Fmt.money(t.net), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = if (t.net >= 0) AppColors.Income else AppColors.Expense
                )
                if (t.net >= 0) Badge("Surplus", AppColors.Income) else Badge("Deficit", AppColors.Expense)
            }
            Spacer(Modifier.width(8.dp))
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = AppColors.Muted)
        }
        AnimatedVisibility(open) {
            Column {
                HorizontalDivider(color = AppColors.Border)
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryBox("Income", t.income, true, Modifier.weight(1f))
                    SummaryBox("Expense", t.expense, false, Modifier.weight(1f))
                }
                list.forEach { tx -> TransactionRow(tx, tx.categoryId?.let { catMap[it] }) { onOpenTx(tx.id) } }
                Box(Modifier.height(8.dp))
            }
        }
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good Morning"
    in 12..16 -> "Good Afternoon"
    else -> "Good Evening"
}
