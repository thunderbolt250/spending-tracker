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

    fun updateName(v: String) { userName = v; prefs.userName = v.ifBlank { "there" } }
    fun updateAutoCapture(v: Boolean) { autoCapture = v; prefs.autoCapture = v }
    fun updateSenderFilter(v: Boolean) { senderFilter = v; prefs.senderFilter = v }

    fun hasSmsPermission() = SmsImporter.hasReadPermission(getApplication())

    /** Scan the inbox from [since]; [quiet] suppresses the "nothing found" message. */
    fun scanInbox(since: Long, quiet: Boolean = false) {
        if (scanning) return
        viewModelScope.launch {
            scanning = true
            val n = SmsImporter.scanInbox(getApplication(), since)
            prefs.lastScan = System.currentTimeMillis()
            scanning = false
            when {
                n > 0 -> messages.emit("Added $n M-Money expense${if (n == 1) "" else "s"}")
                !quiet -> messages.emit(if (hasSmsPermission()) "No new M-Money payments found" else "Allow SMS access in Settings first")
            }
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
    fun saveAccount(a: AccountEntity) = viewModelScope.launch { repo.saveAccount(a) }
    fun deleteAccount(a: AccountEntity, moveTo: Long?) = viewModelScope.launch { repo.deleteAccount(a, moveTo) }

    companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
