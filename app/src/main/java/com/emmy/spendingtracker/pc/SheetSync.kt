package com.emmy.spendingtracker.pc

import android.content.Context
import android.util.Log
import com.emmy.spendingtracker.app
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.sms.MomoParser
import com.emmy.spendingtracker.util.Fmt
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.format.DateTimeFormatter

/**
 * Sends received M-Money payments of one account to a Google Sheet through an Apps Script web app
 * (see pc-app/MomoSync.gs). Each record is marked once the script confirms it, so nothing is sent twice;
 * the script also skips keys it already has.
 */
object SheetSync {

    private const val TAG = "SheetSync"
    // Small batches: the sheet script may look up each new student's email in the CMU directory
    private const val BATCH = 20
    private val mutex = Mutex()
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    data class Result(val ok: Boolean, val sent: Int, val message: String)

    fun isConfigured(p: Prefs) = p.sheetUrl.isNotBlank() && p.sheetToken.isNotBlank() && p.sheetAccountId > 0

    fun isValidUrl(url: String) = url.startsWith("https://script.google.com/") && url.contains("/exec")

    /**
     * How much more the balance in [t]'s SMS is than the previous SMS's balance plus [t]'s amount:
     * above 0 means a payment arrived in between whose SMS never came. Below 0 is spending (or a missing
     * spending SMS), and null means a balance is unknown.
     */
    fun balanceGap(t: TransactionEntity, prev: TransactionEntity?): Long? {
        val now = t.balanceAfter ?: return null
        val before = prev?.balanceAfter ?: return null
        return now - (before + t.amount)
    }

    suspend fun pendingCount(context: Context): Int {
        val p = Prefs(context)
        if (!isConfigured(p)) return 0
        return context.app().repo.countPendingForSheet(p.sheetAccountId, p.sheetSince)
    }

    /** Send everything waiting. Returns null when the sheet isn't set up. */
    suspend fun syncPending(context: Context): Result? = withContext(Dispatchers.IO) {
        val p = Prefs(context)
        if (!isConfigured(p)) return@withContext null
        mutex.withLock {
            val repo = context.app().repo
            val accountName = repo.getAccounts().firstOrNull { it.id == p.sheetAccountId }?.name ?: "?"
            var sent = 0
            val result = try {
                while (true) {
                    val batch = repo.pendingForSheet(p.sheetAccountId, p.sheetSince, BATCH)
                    if (batch.isEmpty()) break
                    val rows = JSONArray()
                    batch.forEach { t ->
                        val parsed = t.rawSms?.let { MomoParser.parse(it) }
                        val prev = repo.previousWithBalance(t)
                        rows.put(
                            JSONObject()
                                .put("key", t.smsKey)
                                .put("date", Fmt.local(t.timestamp).format(dateFmt))
                                .put("name", t.title)
                                .put("amount", t.amount)
                                .put("phone", t.counterpartyPhone ?: "")
                                .put("message", parsed?.senderMessage ?: "")
                                .put("ftId", parsed?.ftId ?: "")
                                .put("account", accountName)
                                // Money that came in between the previous SMS and this one without an SMS of its own
                                .put("gap", balanceGap(t, prev) ?: 0L)
                                .put("prevDate", prev?.let { Fmt.local(it.timestamp).format(dateFmt) } ?: "")
                        )
                    }
                    val reply = post(p.sheetUrl, JSONObject().put("token", p.sheetToken).put("rows", rows))
                    if (!reply.optBoolean("ok")) {
                        throw IllegalStateException(reply.optString("error", "The sheet script didn't accept the rows"))
                    }
                    repo.markSheetSynced(batch.map { it.id })
                    sent += batch.size
                    if (batch.size < BATCH) break
                }
                Result(true, sent, if (sent == 0) "Up to date" else "Sent $sent payment${if (sent == 1) "" else "s"}")
            } catch (e: Exception) {
                Log.w(TAG, "Sheet sync failed", e)
                Result(false, sent, "Failed: ${e.message ?: e.javaClass.simpleName}")
            }
            if (sent > 0 || !result.ok) p.sheetLastResult = "${Fmt.dateTime(System.currentTimeMillis())} • ${result.message}"
            result
        }
    }

    /**
     * Apps Script answers a POST with a redirect to the result, which has to be fetched with GET.
     */
    private fun post(url: String, body: JSONObject): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location") ?: error("Redirect without a location")
                return get(location)
            }
            if (code !in 200..299) error("HTTP $code from the sheet script")
            return parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun get(url: String): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 120_000
        }
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode} from the sheet script")
            return parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(text: String): JSONObject = try {
        JSONObject(text)
    } catch (_: Exception) {
        // Usually a Google sign-in page: the web app isn't deployed for "Anyone"
        error("The sheet script didn't reply with data. Check it's deployed with access set to \"Anyone\".")
    }
}
