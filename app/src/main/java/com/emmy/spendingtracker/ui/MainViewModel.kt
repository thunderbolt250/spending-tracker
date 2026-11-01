package com.emmy.spendingtracker.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.emmy.spendingtracker.SpendingApp
import com.emmy.spendingtracker.data.AccountEntity
import com.emmy.spendingtracker.data.CategoryEntity
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.simSlots
import com.emmy.spendingtracker.pc.LanServer
import com.emmy.spendingtracker.pc.PcShareService
import com.emmy.spendingtracker.pc.SheetSync
import com.emmy.spendingtracker.sms.SimResolver
import com.emmy.spendingtracker.sms.SmsImporter
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as SpendingApp).repo
    val prefs = Prefs(application)

    val transactions: StateFlow<List<TransactionEntity>> =
        repo.transactions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories: StateFlow<List<CategoryEntity>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val accounts: StateFlow<List<AccountEntity>> =
        repo.accounts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    var userName by mutableStateOf(prefs.userName)
        private set
    var autoCapture by mutableStateOf(prefs.autoCapture)
        private set
    var senderFilter by mutableStateOf(prefs.senderFilter)
        private set
    var scanning by mutableStateOf(false)
        private set
    var pcShare by mutableStateOf(prefs.pcShare)
        private set
    var pcPin by mutableStateOf(prefs.pcPin)
        private set
    var sheetStatus by mutableStateOf(SheetStatus())
        private set

    data class SheetStatus(val configured: Boolean = false, val accountId: Long = -1, val since: Long = 0, val pending: Int = 0, val last: String = "")

    fun updateName(v: String) { userName = v; prefs.userName = v.ifBlank { "there" } }
    fun updateAutoCapture(v: Boolean) { autoCapture = v; prefs.autoCapture = v }
    fun updateSenderFilter(v: Boolean) { senderFilter = v; prefs.senderFilter = v }

    fun updatePcShare(v: Boolean) {
        pcShare = v
        prefs.pcShare = v
        if (v) PcShareService.start(getApplication()) else PcShareService.stop(getApplication())
    }

    /** Restart sharing when the app opens, if it was left on (the system may have stopped it). */
    fun resumePcShare() {
        pcShare = prefs.pcShare
        if (pcShare) PcShareService.start(getApplication())
    }

    fun newPcPin() { pcPin = prefs.newPcPin() }

    fun pcAddresses() = LanServer.localAddresses()

    fun refreshSheetStatus() = viewModelScope.launch {
        sheetStatus = SheetStatus(
            SheetSync.isConfigured(prefs), prefs.sheetAccountId, prefs.sheetSince,
            SheetSync.pendingCount(getApplication()), prefs.sheetLastResult
        )
    }

    /** Send waiting received payments to the Google Sheet; [quiet] only reports failures. */
    fun syncSheet(quiet: Boolean = true) = viewModelScope.launch {
        val r = SheetSync.syncPending(getApplication())
        if (r != null && (!quiet || !r.ok || r.sent > 0)) messages.emit("Google Sheet: ${r.message}")
        refreshSheetStatus()
    }

    fun turnOffSheet() {
        prefs.sheetAccountId = -1L
        refreshSheetStatus()
    }

    fun hasSmsPermission() = SmsImporter.hasReadPermission(getApplication())
    fun hasPhonePermission() = SimResolver.hasPhonePermission(getApplication())

    /** Active SIMs with their carrier labels, for the account SIM picker. */
    fun activeSims() = SimResolver.activeSims(getApplication())

    /** Scan the inbox from [since]; [quiet] suppresses the "nothing found" message. */
    fun scanInbox(since: Long, quiet: Boolean = false) {
        if (scanning) return
        viewModelScope.launch {
            scanning = true
            val r = SmsImporter.scanInbox(getApplication(), since)
            prefs.lastScan = System.currentTimeMillis()
            scanning = false
            report(r, quiet)
            syncSheet()
        }
    }

    /** Import past M-Money SMS from [since] for [account]'s SIM only. */
    fun backfill(account: AccountEntity, since: Long) {
        if (scanning) return
        viewModelScope.launch {
            scanning = true
            val r = SmsImporter.scanInbox(getApplication(), since, onlySlots = account.simSlots)
            scanning = false
            report(r, quiet = false, into = account.name)
            syncSheet()
        }
    }

    private suspend fun report(r: SmsImporter.ScanResult, quiet: Boolean, into: String? = null) {
        val skipped = if (r.skipped > 0) " • ${r.skipped} skipped (SIM not linked${if (hasPhonePermission()) "" else " – allow phone access"})" else ""
        when {
            r.added > 0 -> messages.emit("Added ${r.added} M-Money record${if (r.added == 1) "" else "s"}${into?.let { " to $it" } ?: ""}" + if (quiet) "" else skipped)
            quiet -> {}
            !hasSmsPermission() -> messages.emit("Allow SMS access in Settings first")
            else -> messages.emit("No new M-Money transactions found$skipped")
        }
    }

    /** Called when the app comes to the foreground: picks up anything the receiver missed. */
    fun catchUp(quiet: Boolean = true) {
        if (!hasSmsPermission()) return
        val last = prefs.lastScan
        val since = if (last == 0L) System.currentTimeMillis() - 30L * DAY else last - 2 * DAY
        scanInbox(since, quiet)
    }

    suspend fun getTransaction(id: Long) = repo.getTransaction(id)
    fun saveTransaction(t: TransactionEntity) = viewModelScope.launch { repo.saveTransaction(t) }
    fun deleteTransaction(t: TransactionEntity) = viewModelScope.launch { repo.deleteTransaction(t) }
    fun saveCategory(c: CategoryEntity) = viewModelScope.launch { repo.saveCategory(c) }
    fun deleteCategory(c: CategoryEntity) = viewModelScope.launch { repo.deleteCategory(c) }
    fun saveAccount(a: AccountEntity) = viewModelScope.launch {
        repo.saveAccount(a)?.let { messages.emit("That SIM is already linked to ${it.name}") }
    }
    fun deleteAccount(a: AccountEntity, moveTo: Long?) = viewModelScope.launch { repo.deleteAccount(a, moveTo) }

    companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
