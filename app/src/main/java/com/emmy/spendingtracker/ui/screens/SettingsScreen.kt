package com.emmy.spendingtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emmy.spendingtracker.data.SimSource
import com.emmy.spendingtracker.sms.MomoParser
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.util.Fmt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onRequestPermissions: () -> Unit, onBack: () -> Unit) {
    val granted = vm.hasSmsPermission()
    val phoneGranted = vm.hasPhonePermission()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val anyLinked = accounts.any { it.simSource != SimSource.NONE }
    var testSms by remember { mutableStateOf("") }
    val now = System.currentTimeMillis()

    Scaffold(
        containerColor = AppColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.Bg),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Settings") }
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Group("Profile") {
                OutlinedTextField(vm.userName, { vm.updateName(it.take(30)) }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }

            Group("M-Money SMS capture") {
                Text(
                    if (granted) "✓ SMS access granted" else "SMS access is off — payments can't be captured yet.",
                    color = if (granted) AppColors.Income else AppColors.Expense, fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (phoneGranted) "✓ Phone access granted (tells SIM 1 and SIM 2 apart)"
                    else "Phone access is off — the app can't tell which SIM a message came in on, so M-Money SMS are skipped.",
                    color = if (phoneGranted) AppColors.Income else AppColors.Expense, fontWeight = FontWeight.SemiBold
                )
                if (!granted || !phoneGranted) {
                    Button(onClick = onRequestPermissions, colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue)) {
                        Text(if (!granted) "Allow SMS access" else "Allow phone access")
                    }
                }
                if (!anyLinked) {
                    Text(
                        "No account is linked to a SIM yet, so M-Money SMS are skipped. Open Accounts → … → Edit and choose a SIM.",
                        color = AppColors.Expense, fontSize = 13.sp
                    )
                }
                ToggleRow("Capture new transactions automatically", "Records \"payment of … RWF to …\" and \"… RWF transferred to …\" as expenses and \"You have received …\" as income, in the account linked to the SIM the message came in on.", vm.autoCapture, vm::updateAutoCapture)
                ToggleRow("Only from M-Money sender", "Ignore look-alike texts that don't come from M-Money / MoMo / MTN.", vm.senderFilter, vm::updateSenderFilter)
                Text("Scan inbox for older messages", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                Text("Already-imported messages are skipped, so it's safe to run more than once.", color = AppColors.Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !vm.scanning, onClick = { vm.scanInbox(now - 30 * MainViewModel.DAY) }) { Text("30 days") }
                    OutlinedButton(enabled = !vm.scanning, onClick = { vm.scanInbox(now - 180 * MainViewModel.DAY) }) { Text("6 months") }
                    OutlinedButton(enabled = !vm.scanning, onClick = { vm.scanInbox(0) }) { Text("All") }
                }
                if (vm.scanning) Text("Scanning…", color = AppColors.Muted)
            }

            Group("Share with PC") {
                Text(
                    "Lets the Spending Tracker PC app on your computer show these records, split by account, " +
                        "so you can copy names into your Google Sheet. Your phone and PC must be on the same Wi-Fi.",
                    color = AppColors.Muted, fontSize = 13.sp
                )
                ToggleRow("Share records with my PC", "Keeps running in the background with a notification until you turn it off.", vm.pcShare, vm::updatePcShare)
                if (vm.pcShare) {
                    val addresses = remember(vm.pcShare) { vm.pcAddresses() }
                    Text(
                        if (addresses.isEmpty()) "Not connected to Wi-Fi" else "Phone address: ${addresses.joinToString(", ") { "$it:8765" }}",
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("PIN for the PC app: ", color = AppColors.Muted)
                    Text(vm.pcPin, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = vm::newPcPin) { Text("New PIN") }
                }
            }

            Group("Google Sheet") {
                LaunchedEffect(Unit) { vm.refreshSheetStatus() }
                val s = vm.sheetStatus
                if (!s.configured) {
                    Text(
                        "Not set up. Set it up from the PC app (Google Sheet menu) — it sends each received payment of one account straight into your sheet.",
                        color = AppColors.Muted, fontSize = 13.sp
                    )
                } else {
                    val name = accounts.firstOrNull { it.id == s.accountId }?.name ?: "?"
                    Text("Sending received payments of $name from ${Fmt.date(s.since)}", fontWeight = FontWeight.SemiBold)
                    Text(
                        (if (s.pending == 0) "Nothing waiting" else "${s.pending} waiting to be sent") + (if (s.last.isNotBlank()) "\nLast: ${s.last}" else ""),
                        color = AppColors.Muted, fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.syncSheet(quiet = false) }) { Text("Send now") }
                        OutlinedButton(onClick = vm::turnOffSheet) { Text("Turn off", color = AppColors.Expense) }
                    }
                }
            }

            Group("Test a message") {
                Text("Paste an M-Money SMS to see how it will be read.", color = AppColors.Muted, fontSize = 13.sp)
                OutlinedTextField(testSms, { testSms = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, label = { Text("SMS text") })
                if (testSms.isNotBlank()) {
                    val p = MomoParser.parse(testSms)
                    Text(
                        if (p == null) "Not recognised — this message would be ignored."
                        else when (p.kind) {
                            MomoParser.Kind.RECEIVED -> "Received from ${p.counterparty}${p.phone?.let { " ($it)" } ?: ""}\nAmount ${Fmt.money(p.amount)} (income)" +
                                (p.senderMessage?.let { "\nMessage: $it" } ?: "") + (p.ftId?.let { "\nFT Id: $it" } ?: "")
                            else -> "${if (p.kind == MomoParser.Kind.PAYMENT) "Payment" else "Transfer"} to ${p.counterparty}\n" +
                                "Amount ${Fmt.money(p.amount)} • Fee ${Fmt.money(p.fee)}"
                        } + (p.dateText?.let { "\nAt $it" } ?: "") + (p.balance?.let { "\nBalance after: ${Fmt.money(it)}" } ?: ""),
                        color = if (p == null) AppColors.Expense else AppColors.Income
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppColors.Surface)
            .border(1.dp, AppColors.Border, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, color = AppColors.Muted, fontSize = 12.sp)
        }
        Switch(checked, onChange)
    }
}
