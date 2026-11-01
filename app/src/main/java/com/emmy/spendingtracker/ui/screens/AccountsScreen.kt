package com.emmy.spendingtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.emmy.spendingtracker.data.AccountEntity
import com.emmy.spendingtracker.data.SimSource
import com.emmy.spendingtracker.data.simConflict
import com.emmy.spendingtracker.sms.SimResolver
import com.emmy.spendingtracker.ui.AccountCard
import com.emmy.spendingtracker.ui.FitText
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.PillToggle
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.ui.theme.cardStyles
import com.emmy.spendingtracker.ui.totals
import com.emmy.spendingtracker.util.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(vm: MainViewModel, onMenu: () -> Unit, onAddTx: () -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var range by remember { mutableIntStateOf(1) } // 0 this month, 1 all time
    var editing by remember { mutableStateOf<AccountEntity?>(null) }
    var deleting by remember { mutableStateOf<AccountEntity?>(null) }
    var backfilling by remember { mutableStateOf<AccountEntity?>(null) }
    // Re-read when accounts change so labels pick up a newly granted phone permission
    val sims = remember(accounts) { vm.activeSims() }

    val now = YearMonth.now()
    val scoped = if (range == 0) txs.filter { Fmt.yearMonth(it.timestamp) == now } else txs
    val all = scoped.totals()

    Scaffold(
        containerColor = AppColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.Bg),
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Settings") } },
                title = { Text("Accounts", fontWeight = FontWeight.SemiBold) }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddTx, shape = CircleShape, containerColor = AppColors.Blue, contentColor = Color.White) {
                Icon(Icons.Filled.Add, "Add transaction")
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { PillToggle(listOf("This Month", "All Time"), range, { range = it }) }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppColors.Surface)
                        .border(1.dp, AppColors.Border, RoundedCornerShape(20.dp)).padding(16.dp)
                ) {
                    Stat("Income", Fmt.money(all.income), AppColors.Income, Modifier.weight(1f))
                    Stat("Net Balance", Fmt.money(all.net), AppColors.Blue, Modifier.weight(1f))
                    Stat("Expense", Fmt.money(all.expense), AppColors.Expense, Modifier.weight(1f))
                }
            }
            item {
                Row {
                    Text("ACCOUNTS", color = AppColors.Muted, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
                    Text(
                        "+ New account", color = AppColors.Blue, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable { editing = AccountEntity(name = "", iconKey = "wallet", style = accounts.size % cardStyles.size) }
                            .padding(horizontal = 4.dp)
                    )
                }
            }
            items(accounts, key = { it.id }) { acc ->
                val accTx = scoped.filter { it.accountId == acc.id }
                var menu by remember { mutableStateOf(false) }
                AccountCard(
                    acc, accTx.totals(), Modifier.fillMaxWidth(),
                    footnote = if (acc.simSource != SimSource.NONE) "Auto-filled from ${simLabel(acc.simSource, sims)} M-Money SMS" else null,
                    trailing = {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Filled.MoreHoriz, "Options", tint = cardStyles[acc.style.mod(cardStyles.size)].content)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; editing = acc })
                            if (acc.simSource != SimSource.NONE) DropdownMenuItem(
                                text = { Text("Import past M-Money SMS…") },
                                enabled = !vm.scanning,
                                onClick = { menu = false; backfilling = acc }
                            )
                            if (!acc.isSystem) DropdownMenuItem(
                                text = { Text("Delete", color = AppColors.Expense) },
                                onClick = { menu = false; deleting = acc }
                            )
                        }
                    }
                )
            }
        }
    }

    editing?.let { a ->
        var name by remember(a) { mutableStateOf(a.name) }
        var style by remember(a) { mutableIntStateOf(a.style) }
        var sim by remember(a) { mutableStateOf(a.simSource) }
        var simError by remember(a) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (a.id == 0L) "New account" else "Edit account") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    Text("Card colour", color = AppColors.Muted)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cardStyles.forEachIndexed { i, s ->
                            androidx.compose.foundation.layout.Box(
                                Modifier.height(36.dp).weight(1f).clip(RoundedCornerShape(10.dp))
                                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(s.start, s.end)))
                                    .border(2.dp, if (i == style) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                                    .clickable { style = i }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("M-Money SMS from", color = AppColors.Muted)
                    if (!vm.hasPhonePermission()) {
                        Text("Allow phone access in Settings so the app can tell which SIM a message came in on.", color = AppColors.Expense, fontSize = 12.sp)
                    }
                    SimSource.all.forEach { option ->
                        val owner = accounts.simConflict(a, option)
                        ChoiceRow(
                            simLabel(option, sims) + (owner?.let { " · used by ${it.name}" } ?: ""),
                            sim == option,
                            if (owner != null) AppColors.Muted else Color.Unspecified
                        ) {
                            if (owner != null) {
                                simError = "${simLabel(option, sims)} is already linked to ${owner.name}. Set that account to another SIM or None first."
                            } else {
                                sim = option; simError = null
                            }
                        }
                    }
                    simError?.let { Text(it, color = AppColors.Expense, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && accounts.simConflict(a, sim) == null,
                    onClick = { vm.saveAccount(a.copy(name = name.trim(), style = style, simSource = sim)); editing = null }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }

    deleting?.let { a ->
        val count = txs.count { it.accountId == a.id }
        val others = accounts.filter { it.id != a.id }
        // null = delete the records along with the account
        var moveTo by remember(a) { mutableStateOf(others.firstOrNull()?.id) }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${a.name}?") },
            text = {
                Column {
                    if (count == 0) {
                        Text("This account has no records.")
                    } else {
                        Text("It has $count record${if (count == 1) "" else "s"}. What should happen to ${if (count == 1) "it" else "them"}?")
                        Spacer(Modifier.height(8.dp))
                        others.forEach { o ->
                            ChoiceRow("Move to ${o.name}", moveTo == o.id) { moveTo = o.id }
                        }
                        ChoiceRow("Delete them too", moveTo == null, AppColors.Expense) { moveTo = null }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteAccount(a, if (count == 0) null else moveTo); deleting = null }) {
                    Text("Delete", color = AppColors.Expense)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }

    backfilling?.let { a ->
        // DatePicker works in UTC midnights
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { backfilling = null },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        vm.backfill(a, day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }
                    backfilling = null
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { backfilling = null }) { Text("Cancel") } }
        ) {
            DatePicker(state, title = {
                Text(
                    "Import ${simLabel(a.simSource, sims)} M-Money SMS into ${a.name} from…",
                    Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            })
        }
    }
}

/** "SIM 1 – MTN" when the carrier is known, else "SIM 1". */
private fun simLabel(source: String, sims: List<SimResolver.Sim>): String {
    fun slot(i: Int) = sims.firstOrNull { it.slot == i }?.label ?: SimResolver.slotName(i)
    return when (source) {
        SimSource.SIM1 -> slot(0)
        SimSource.SIM2 -> slot(1)
        SimSource.BOTH -> "Both SIMs"
        else -> "None (manual only)"
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, color: Color = Color.Unspecified, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected, onClick)
        Text(label, color = color)
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = color, fontSize = 13.sp)
        FitText(value, 15.sp, fontWeight = FontWeight.Bold)
    }
}
