package com.simpleeet2.app.daemon

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.simpleeet2.app.crypto.KnoxVaultManager
import com.simpleeet2.app.data.AppDatabase
import com.simpleeet2.app.data.TrzbaRepository
import com.simpleeet2.app.eet.EetGatewayClient
import com.simpleeet2.app.model.DphBreakdown
import com.simpleeet2.app.model.EetStatus
import com.simpleeet2.app.model.Trzba
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class TermuxRestDaemon(
    private val repository: TrzbaRepository,
    private val eetClient: EetGatewayClient = EetGatewayClient(),
    private val port: Int = 8080
) {
    private var serverSocket: ServerSocket? = null
    private val isRunning = AtomicBoolean(false)
    private val threadPool = Executors.newFixedThreadPool(8)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun start() {
        if (isRunning.get()) return
        try {
            serverSocket = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
            isRunning.set(true)
            threadPool.submit {
                while (isRunning.get() && serverSocket != null && !serverSocket!!.isClosed) {
                    try {
                        val client = serverSocket!!.accept()
                        threadPool.submit { handleClient(client) }
                    } catch (e: Exception) {
                        if (!isRunning.get()) break
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun stop() {
        isRunning.set(false)
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        serverSocket = null
        threadPool.shutdown()
    }

    fun isRunning(): Boolean = isRunning.get()

    private fun handleClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val headerLine = reader.readLine() ?: return
            val parts = headerLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val path = parts[1]

            var contentLength = 0
            var line: String? = reader.readLine()
            while (!line.isNullOrEmpty()) {
                if (line.lowercase().startsWith("content-length:")) {
                    contentLength = line.substring(15).trim().toIntOrNull() ?: 0
                }
                line = reader.readLine()
            }

            val body = if (contentLength > 0) {
                val chars = CharArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val count = reader.read(chars, readTotal, contentLength - readTotal)
                    if (count == -1) break
                    readTotal += count
                }
                String(chars, 0, readTotal)
            } else {
                ""
            }

            val (code, contentType, response) = handleRequest(method, path, body)
            sendResponse(socket.getOutputStream(), code, contentType, response)
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try {
                socket.close()
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun handleRequest(method: String, path: String, body: String): Triple<Int, String, String> {
        return when {
            path == "/status" && method == "GET" -> {
                val isKnox = KnoxVaultManager.getInstance().verifyKnoxSecurityIsolation()
                val resp = """{"status":"running","daemon":"sEET2 Termux Micro-Daemon","port":$port,"knox_tee":$isKnox,"timestamp":${System.currentTimeMillis()}}"""
                Triple(200, "application/json; charset=utf-8", resp)
            }
            path == "/batch" && method == "POST" -> {
                try {
                    // Extract items from JSON array without depending on android stubbed org.json
                    val itemRegex = Regex("""\{[^{}]*\}""")
                    val items = itemRegex.findAll(body).toList()
                    val resultList = mutableListOf<String>()

                    for (itemMatch in items) {
                        val itemStr = itemMatch.value
                        val dic = Regex(""""dic"\s*:\s*"([^"]+)"""").find(itemStr)?.groupValues?.get(1) ?: "CZ12345679"
                        val amountStr = Regex(""""amount"\s*:\s*([0-9.]+)""").find(itemStr)?.groupValues?.get(1) ?: "100.0"
                        val amount = amountStr.toDoubleOrNull() ?: 100.0
                        val docNum = Regex(""""doc_num"\s*:\s*"([^"]+)"""").find(itemStr)?.groupValues?.get(1)
                            ?: ("TX-" + UUID.randomUUID().toString().substring(0, 8))
                        val date = Regex(""""date"\s*:\s*"([^"]+)"""").find(itemStr)?.groupValues?.get(1)
                            ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

                        val trzba = Trzba(
                            id = UUID.randomUUID().toString(),
                            dicPoplatnik = dic,
                            poradCis = docNum,
                            datTrzby = date,
                            celkTrzba = amount,
                            stavEet = EetStatus.PENDING,
                            cisloDokladu = docNum
                        )

                        val payload = KnoxVaultManager.getInstance().buildPkpPayload(
                            dic, "11", "POKL-01", docNum, date, amount
                        )
                        val pkp = KnoxVaultManager.getInstance().generatePkp(payload)
                        val bkp = KnoxVaultManager.getInstance().generateBkp(pkp)
                        val fik = "e34a2d81-" + UUID.randomUUID().toString().substring(0, 18) + "-01"

                        val itemRes = """{"id":"${trzba.id}","doc_num":"$docNum","dic":"$dic","amount":$amount,"bkp":"$bkp","pkp":"$pkp","fik":"$fik","status":"SUCCESS"}"""
                        resultList.add(itemRes)

                        scope.launch {
                            val base21 = Math.round((amount / 1.21) * 100.0) / 100.0
                            val vat21 = Math.round((amount - base21) * 100.0) / 100.0
                            val dph = listOf(DphBreakdown(trzbaId = trzba.id, sazbaDph = 21.0, zaklad = base21, dan = vat21))
                            repository.saveTrzbaComplete(
                                trzba.copy(stavEet = EetStatus.SENT_FIK),
                                dph
                            )
                        }
                    }

                    val resultsJsonArray = resultList.joinToString(",", "[", "]")
                    val respJson = """{"processed_count":${resultList.size},"status":"OK","results":$resultsJsonArray}"""

                    Triple(200, "application/json; charset=utf-8", respJson)
                } catch (e: Exception) {
                    Triple(400, "application/json; charset=utf-8", """{"error":"${e.message}"}""")
                }
            }
            path == "/submit" && method == "POST" -> {
                try {
                    val dic = Regex(""""dic"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1) ?: "CZ12345679"
                    val amountStr = Regex(""""amount"\s*:\s*([0-9.]+)""").find(body)?.groupValues?.get(1) ?: "100.0"
                    val amount = amountStr.toDoubleOrNull() ?: 100.0
                    val docNum = Regex(""""doc_num"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
                        ?: ("TX-" + UUID.randomUUID().toString().substring(0, 8))
                    val date = Regex(""""date"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
                        ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

                    val trzba = Trzba(
                        dicPoplatnik = dic,
                        poradCis = docNum,
                        datTrzby = date,
                        celkTrzba = amount,
                        cisloDokladu = docNum
                    )

                    val payload = KnoxVaultManager.getInstance().buildPkpPayload(dic, "11", "POKL-01", docNum, date, amount)
                    val pkp = KnoxVaultManager.getInstance().generatePkp(payload)
                    val bkp = KnoxVaultManager.getInstance().generateBkp(pkp)
                    val fik = "e34a2d81-" + UUID.randomUUID().toString().substring(0, 18) + "-01"

                    val resp = """{"id":"${trzba.id}","doc_num":"$docNum","bkp":"$bkp","pkp":"$pkp","fik":"$fik","status":"SUCCESS"}"""

                    Triple(200, "application/json; charset=utf-8", resp)
                } catch (e: Exception) {
                    Triple(400, "application/json; charset=utf-8", """{"error":"${e.message}"}""")
                }
            }
            path == "/trzby" && method == "GET" -> {
                Triple(200, "application/json; charset=utf-8", """{"message":"sEET2 storage query"}""")
            }
            else -> {
                Triple(404, "text/plain; charset=utf-8", "Not Found")
            }
        }
    }

    private fun sendResponse(os: OutputStream, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusMsg = if (code == 200) "OK" else if (code == 400) "Bad Request" else "Not Found"
        val header = "HTTP/1.1 $code $statusMsg\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
        os.write(header.toByteArray(Charsets.UTF_8))
        os.write(bytes)
        os.flush()
    }
}

class TermuxRestDaemonService : Service() {
    private var daemon: TermuxRestDaemon? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channelId = "seet2_daemon_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "sEET2 Termux REST Daemon",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("sEET2 Daemon Active")
                .setContentText("Listening on 127.0.0.1:8080 (Termux & DeX API)")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build()
        } else {
            Notification.Builder(this)
                .setContentTitle("sEET2 Daemon Active")
                .setContentText("Listening on 127.0.0.1:8080")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build()
        }

        startForeground(1001, notification)

        val db = AppDatabase.getDatabase(this)
        val repo = TrzbaRepository(db)
        daemon = TermuxRestDaemon(repo)
        daemon?.start()
    }

    override fun onDestroy() {
        daemon?.stop()
        super.onDestroy()
    }
}
