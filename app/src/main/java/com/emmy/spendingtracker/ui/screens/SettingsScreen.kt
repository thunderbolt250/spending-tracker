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
import com.emmy.spendingtracker.sms.MomoParser
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.util.Fmt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onRequestPermissions: () -> Unit, onBack: () -> Unit) {
    val granted = vm.hasSmsPermission()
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
                if (!granted) {
                    Button(onClick = onRequestPermissions, colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue)) { Text("Allow SMS access") }
                }
                ToggleRow("Capture new payments automatically", "Records \"payment of … RWF to …\" and \"… RWF transferred to …\" messages as expenses. \"Received\" messages are ignored.", vm.autoCapture, vm::updateAutoCapture)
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

            Group("Test a message") {
                Text("Paste an M-Money SMS to see how it will be read.", color = AppColors.Muted, fontSize = 13.sp)
                OutlinedTextField(testSms, { testSms = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, label = { Text("SMS text") })
                if (testSms.isNotBlank()) {
                    val p = MomoParser.parse(testSms)
                    Text(
                        if (p == null) "Not recognised — this message would be ignored."
                        else "${if (p.kind == MomoParser.Kind.PAYMENT) "Payment" else "Transfer"} to ${p.counterparty}\n" +
                            "Amount ${Fmt.money(p.amount)} • Fee ${Fmt.money(p.fee)}" +
                            (p.dateText?.let { "\nAt $it" } ?: "") + (p.balance?.let { "\nBalance after: ${Fmt.money(it)}" } ?: ""),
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
