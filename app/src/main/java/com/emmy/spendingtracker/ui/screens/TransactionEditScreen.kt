package com.emmy.spendingtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emmy.spendingtracker.data.Defaults
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.TxType
import com.emmy.spendingtracker.ui.AppIcons
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.PillToggle
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.util.Fmt
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEditScreen(vm: MainViewModel, id: Long, onBack: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()

    var original by remember { mutableStateOf<TransactionEntity?>(null) }
    var type by remember { mutableStateOf(TxType.EXPENSE) }
    var amount by remember { mutableStateOf("") }
    var fee by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var accountId by remember { mutableStateOf(Defaults.ACC_CASH) }
    var time by remember { mutableStateOf(System.currentTimeMillis()) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(id) {
        if (id != 0L) vm.getTransaction(id)?.let { t ->
            original = t; type = t.type; amount = t.amount.toString(); fee = if (t.fee > 0) t.fee.toString() else ""
            title = t.title; note = t.note; categoryId = t.categoryId; accountId = t.accountId; time = t.timestamp
        }
    }

    val typeCats = categories.filter { it.type == type }

    fun save() {
        val a = amount.replace(",", "").toLongOrNull()
        if (a == null || a <= 0) { error = "Enter an amount"; return }
        val f = fee.replace(",", "").toLongOrNull() ?: 0L
        val catName = categories.firstOrNull { it.id == categoryId }?.name
        val base = original ?: TransactionEntity(title = "", amount = 0)
        vm.saveTransaction(
            base.copy(
                title = title.trim().ifBlank { catName ?: if (type == TxType.INCOME) "Income" else "Expense" },
                amount = a, fee = if (type == TxType.EXPENSE) f else 0L, type = type,
                categoryId = categoryId?.takeIf { cid -> typeCats.any { it.id == cid } },
                accountId = accountId, timestamp = time, note = note.trim(),
            )
        )
        onBack()
    }

    Scaffold(
        containerColor = AppColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.Bg),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(if (id == 0L) "Add Transaction" else "Edit Transaction") },
                actions = {
                    if (original != null) IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, "Delete", tint = AppColors.Expense)
                    }
                }
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        ) {
            PillToggle(
                listOf("Expense", "Income"), if (type == TxType.EXPENSE) 0 else 1,
                onSelect = { type = if (it == 0) TxType.EXPENSE else TxType.INCOME }
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = amount, onValueChange = { v -> amount = v.filter { it.isDigit() }; error = null },
                label = { Text("Amount (FRw)") }, singleLine = true, isError = error != null,
                supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White),
                modifier = Modifier.fillMaxWidth()
            )
            if (type == TxType.EXPENSE) {
                OutlinedTextField(
                    value = fee, onValueChange = { v -> fee = v.filter { it.isDigit() } },
                    label = { Text("Fee (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(60) },
                label = { Text(if (type == TxType.INCOME) "Description / From" else "Description / Paid to") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            SectionLabel("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                typeCats.forEach { c ->
                    SelectChip(c.name, categoryId == c.id, Color(c.color), AppIcons.of(c.iconKey)) { categoryId = c.id }
                }
            }

            SectionLabel("Account")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { a ->
                    SelectChip(a.name, accountId == a.id, AppColors.Blue, AppIcons.of(a.iconKey)) { accountId = a.id }
                }
            }

            SectionLabel("Date & time")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip(Fmt.date(time), false, AppColors.Blue, Icons.Filled.CalendarMonth) { showDate = true }
                SelectChip(Fmt.time(time), false, AppColors.Blue, Icons.Filled.Schedule) { showTime = true }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = note, onValueChange = { note = it }, label = { Text("Note (optional)") },
                modifier = Modifier.fillMaxWidth(), minLines = 2
            )

            original?.rawSms?.let { sms ->
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface)
                        .border(1.dp, AppColors.Border, RoundedCornerShape(16.dp)).padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Sms, null, tint = AppColors.Gold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Captured from M-Money SMS", color = AppColors.Gold, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(sms, color = AppColors.Muted, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = ::save, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue)
            ) {
                Icon(Icons.Filled.Check, null)
                Spacer(Modifier.width(8.dp))
                Text("Save", fontSize = 18.sp)
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    val current = remember(time) { LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault()) }

    if (showDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = current.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        time = d.atTime(current.toLocalTime()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }
        ) { DatePicker(state) }
    }

    if (showTime) {
        val state = rememberTimePickerState(current.hour, current.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = {
                    time = current.withHour(state.hour).withMinute(state.minute)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    showTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } },
            text = { TimePicker(state) }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete transaction?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { original?.let { vm.deleteTransaction(it) }; confirmDelete = false; onBack() }) {
                    Text("Delete", color = AppColors.Expense)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
}

@Composable
internal fun SelectChip(
    label: String,
    selected: Boolean,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) color.copy(alpha = 0.22f) else AppColors.Surface)
            .border(1.dp, if (selected) color else AppColors.Border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (selected) Color.White else Color(0xFFD7DCE4), fontSize = 14.sp)
    }
}
