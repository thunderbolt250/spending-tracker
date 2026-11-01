package com.emmy.spendingtracker.pc

import android.content.Context
import android.os.Build
import android.util.Log
import com.emmy.spendingtracker.app
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.TxType
import com.emmy.spendingtracker.sms.MomoParser
import com.emmy.spendingtracker.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * A small JSON server for the Windows companion app (pc-app/). Only answers devices on the local network
 * and only with the PIN shown in Settings. The PC finds the phone by broadcasting [DISCOVER] on [DISCOVERY_PORT].
 *
 *  GET  /api/info          device name and accounts
 *  GET  /api/transactions  ?account=ID&type=INCOME|EXPENSE|ALL&since=ms&until=ms
 *  GET  /api/sheet         Google Sheet sync status
 *  POST /api/sheet         {url, token, accountId, since} sets up the sync ({accountId: -1} turns it off)
 *  POST /api/sheet/sync    sends anything waiting now
 */
class LanServer(private val context: Context) {

    companion object {
        const val HTTP_PORT = 8765
        const val DISCOVERY_PORT = 8766
        const val DISCOVER = "SPENDTRACK_DISCOVER"
        private const val TAG = "LanServer"
        private const val MAX_FAILS = 5
        private const val LOCKOUT_MS = 60_000L

        /** The phone's Wi-Fi (site-local IPv4) addresses, for showing in Settings. */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    private var udp: DatagramSocket? = null
    /** Wrong-PIN attempts per address: count and time of the latest. */
    private val fails = ConcurrentHashMap<String, Pair<Int, Long>>()

    fun start() {
        server = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(HTTP_PORT)) }
        scope.launch { acceptLoop() }
        try {
            udp = DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(DISCOVERY_PORT)) }
            scope.launch { discoveryLoop() }
        } catch (e: Exception) {
            Log.w(TAG, "Discovery unavailable; the PC can still connect by IP address", e)
        }
    }

    fun stop() {
        runCatching { server?.close() }
        runCatching { udp?.close() }
        scope.cancel()
    }

    private fun acceptLoop() {
        val s = server ?: return
        while (scope.isActive && !s.isClosed) {
            val client = try { s.accept() } catch (_: Exception) { break }
            scope.launch { client.use { handle(it) } }
        }
    }

    private fun discoveryLoop() {
        val sock = udp ?: return
        val buf = ByteArray(256)
        while (scope.isActive && !sock.isClosed) {
            val packet = DatagramPacket(buf, buf.size)
            try { sock.receive(packet) } catch (_: Exception) { break }
            if (!isLocal(packet.address)) continue
            if (String(packet.data, 0, packet.length).trim() != DISCOVER) continue
            val reply = "SPENDTRACK 1 $HTTP_PORT ${Build.MANUFACTURER} ${Build.MODEL}".toByteArray()
            runCatching { sock.send(DatagramPacket(reply, reply.size, packet.address, packet.port)) }
        }
    }

    private fun isLocal(a: InetAddress): Boolean =
        a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress ||
            (a is Inet6Address && (a.address[0].toInt() and 0xfe) == 0xfc)

    // --- HTTP ---

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: String)

    private suspend fun handle(socket: Socket) {
        socket.soTimeout = 15_000
        val ip = socket.inetAddress.hostAddress ?: ""
        if (!isLocal(socket.inetAddress)) return
        val req = runCatching { read(socket.getInputStream()) }.getOrNull() ?: return
        val out = socket.getOutputStream()
        fun send(code: Int, json: JSONObject) {
            val body = json.toString().toByteArray()
            val status = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"; 429 -> "Too Many Requests"; else -> "Error" }
            out.write("HTTP/1.1 $code $status\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
            out.write(body)
            out.flush()
        }

        fails[ip]?.let { (n, at) ->
            if (n >= MAX_FAILS && System.currentTimeMillis() - at < LOCKOUT_MS) {
                return send(429, JSONObject().put("error", "Too many wrong PINs. Wait a minute."))
            }
        }
        val pin = req.headers["authorization"]?.removePrefix("Bearer ")?.trim() ?: ""
        if (!MessageDigest.isEqual(pin.toByteArray(), Prefs(context).pcPin.toByteArray())) {
            val (n, at) = fails[ip] ?: (0 to 0L)
            fails[ip] = (if (System.currentTimeMillis() - at > LOCKOUT_MS) 1 else n + 1) to System.currentTimeMillis()
            return send(401, JSONObject().put("error", "Wrong PIN"))
        }
        fails.remove(ip)

        try {
            when ("${req.method} ${req.path}") {
                "GET /api/info" -> send(200, info())
                "GET /api/transactions" -> send(200, transactions(req.query))
                "GET /api/sheet" -> send(200, sheetStatus())
                "POST /api/sheet" -> send(200, setupSheet(JSONObject(req.body.ifBlank { "{}" })))
                "POST /api/sheet/sync" -> {
                    val r = SheetSync.syncPending(context)
                    send(200, sheetStatus().put("result", r?.message ?: "The Google Sheet isn't set up"))
                }
                else -> send(404, JSONObject().put("error", "Not found"))
            }
        } catch (e: IllegalArgumentException) {
            send(400, JSONObject().put("error", e.message ?: "Bad request"))
        } catch (e: Exception) {
            Log.w(TAG, "Request ${req.path} failed", e)
            send(500, JSONObject().put("error", e.message ?: "Error"))
        }
    }

    private fun read(input: InputStream): Request? {
        fun line(): String? {
            val b = ByteArrayOutputStream()
            while (true) {
                val c = input.read()
                if (c == -1) return if (b.size() == 0) null else b.toString()
                if (c == '\n'.code) return b.toString().trimEnd('\r')
                if (b.size() > 8192) return null
                b.write(c)
            }
        }
        val parts = line()?.split(" ") ?: return null
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val h = line() ?: return null
            if (h.isEmpty()) break
            val i = h.indexOf(':')
            if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65_536) ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) break
            read += n
        }
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        return Request(parts[0].uppercase(), path, query, headers, String(body, 0, read))
    }

    // --- Endpoints ---

    private suspend fun info(): JSONObject {
        val accounts = JSONArray()
        context.app().repo.getAccounts().forEach {
            accounts.put(JSONObject().put("id", it.id).put("name", it.name).put("sim", it.simSource))
        }
        return JSONObject()
            .put("app", "SpendingTracker")
            .put("version", 1)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("accounts", accounts)
    }

    private suspend fun transactions(q: Map<String, String>): JSONObject {
        val account = q["account"]?.toLongOrNull()
        val type = q["type"]?.uppercase() ?: "ALL"
        val since = q["since"]?.toLongOrNull() ?: 0L
        val until = q["until"]?.toLongOrNull() ?: Long.MAX_VALUE
        val repo = context.app().repo
        val categories = repo.getCategories().associateBy { it.id }
        val list = JSONArray()
        repo.getAllTransactions()
            .filter { t ->
                (account == null || t.accountId == account) &&
                    (type == "ALL" || t.type == type) &&
                    t.timestamp in since until until
            }
            .forEach { t -> list.put(toJson(t, categories[t.categoryId]?.name)) }
        return JSONObject().put("transactions", list)
    }

    private fun toJson(t: TransactionEntity, category: String?): JSONObject {
        val parsed = t.rawSms?.let { MomoParser.parse(it) }
        return JSONObject()
            .put("id", t.id)
            .put("key", t.smsKey ?: "manual:${t.id}")
            .put("type", t.type)
            .put("income", t.type == TxType.INCOME)
            .put("title", t.title)
            .put("amount", t.amount)
            .put("fee", t.fee)
            .put("timestamp", t.timestamp)
            .put("phone", t.counterpartyPhone ?: "")
            .put("note", t.note)
            .put("ftId", parsed?.ftId ?: parsed?.txId ?: "")
            .put("senderMessage", parsed?.senderMessage ?: "")
            .put("balanceAfter", t.balanceAfter ?: JSONObject.NULL)
            .put("accountId", t.accountId)
            .put("category", category ?: "")
            .put("fromSms", t.smsKey != null)
            .put("sheetSynced", t.sheetSynced)
    }

    private suspend fun sheetStatus(): JSONObject {
        val p = Prefs(context)
        return JSONObject()
            .put("configured", SheetSync.isConfigured(p))
            .put("url", p.sheetUrl)
            .put("accountId", p.sheetAccountId)
            .put("since", p.sheetSince)
            .put("pending", SheetSync.pendingCount(context))
            .put("last", p.sheetLastResult)
    }

    private suspend fun setupSheet(body: JSONObject): JSONObject {
        val p = Prefs(context)
        val accountId = body.optLong("accountId", -1L)
        if (accountId <= 0) {
            p.sheetAccountId = -1L
            return sheetStatus().put("result", "Google Sheet sync turned off")
        }
        val url = body.optString("url").trim()
        val token = body.optString("token").trim()
        require(SheetSync.isValidUrl(url)) { "That doesn't look like an Apps Script web app URL (https://script.google.com/.../exec)" }
        require(token.length >= 8) { "Missing token" }
        require(context.app().repo.getAccounts().any { it.id == accountId }) { "Unknown account" }
        p.sheetUrl = url
        p.sheetToken = token
        p.sheetAccountId = accountId
        p.sheetSince = body.optLong("since", System.currentTimeMillis())
        p.sheetLastResult = ""
        val r = SheetSync.syncPending(context)
        return sheetStatus().put("result", r?.message ?: "")
    }
}
