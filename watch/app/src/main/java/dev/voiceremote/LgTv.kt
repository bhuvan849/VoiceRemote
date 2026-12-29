package dev.voiceremote

import android.annotation.SuppressLint
import android.net.Network
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** What the watch remembers about your TV. [key] is the permission the TV gave when you pressed Accept. */
data class SavedTv(val host: String, val key: String, val certificate: String)

/**
 * A connection to one LG webOS TV.
 * Message names come from aiowebostv, the library Home Assistant uses (Apache 2.0).
 */
class LgTv private constructor(private val network: Network, private val host: String, expected: String?) {
    private val trust = OnlyThisTv(expected)
    private val client = OkHttpClient.Builder()
        .socketFactory(network.socketFactory)
        .sslSocketFactory(
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust)
        // The TV's certificate doesn't name its address. OnlyThisTv checks that it's the right TV.
        .hostnameVerifier { _, _ -> true }
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val opened = CompletableDeferred<Unit>()
    private val registered = CompletableDeferred<String>()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val following = ConcurrentHashMap<String, (JSONObject) -> Unit>()
    private val number = AtomicInteger()
    private lateinit var main: WebSocket
    @Volatile private var buttons: WebSocket? = null
    private val opening = Mutex() // so that two quick presses don't open it twice
    private var onAsk: () -> Unit = {}

    @Volatile var isOpen = false
        private set

    private suspend fun connect(key: String?, onAsk: () -> Unit): SavedTv {
        this.onAsk = onAsk
        main = client.newWebSocket(Request.Builder().url("wss://$host:3001").build(), Listener())
        withTimeoutOrNull(8_000) { opened.await() } ?: throw RemoteException("The TV didn't answer.")

        val payload = JSONObject()
            .put("forcePairing", false)
            .put("pairingType", "PROMPT")
            .put("manifest", JSONObject()
                .put("manifestVersion", 1)
                .put("appVersion", "1.0")
                .put("localizedAppNames", JSONObject().put("", "Voice Remote"))
                .put("permissions", JSONArray(PERMISSIONS)))
        if (key != null) payload.put("client-key", key)
        main.send(JSONObject().put("type", "register").put("id", REGISTER).put("payload", payload).toString())

        val given = withTimeoutOrNull(100_000) { registered.await() }
            ?: throw RemoteException("Nobody pressed Accept on the TV. Try again.")
        isOpen = true
        return SavedTv(host, given, trust.seen ?: throw RemoteException("The TV didn't identify itself."))
    }

    /** Asks the TV something and returns its answer. */
    suspend fun ask(what: String, details: JSONObject = JSONObject()): JSONObject {
        val id = "vr_${number.incrementAndGet()}"
        val answer = CompletableDeferred<JSONObject>()
        waiting[id] = answer
        try {
            main.send(JSONObject().put("type", "request").put("id", id).put("uri", "ssap://$what")
                .put("payload", details).toString())
            return withTimeoutOrNull(6_000) { answer.await() } ?: throw RemoteException("The TV didn't answer.")
        } finally {
            waiting.remove(id)
        }
    }

    /** Calls [onNews] now and whenever this changes. It runs on another thread. */
    fun follow(what: String, onNews: (JSONObject) -> Unit) {
        val id = "vr_${number.incrementAndGet()}"
        following[id] = onNews
        main.send(JSONObject().put("type", "subscribe").put("id", id).put("uri", "ssap://$what")
            .put("payload", JSONObject()).toString())
    }

    /** Presses a button, as if on LG's own remote. */
    suspend fun press(button: String) = input("type:button\nname:$button")

    /** Moves the pointer that LG's Magic Remote controls. */
    suspend fun move(dx: Int, dy: Int) = input("type:move\ndx:$dx\ndy:$dy\ndown:0")
    suspend fun click() = input("type:click")
    suspend fun scroll(amount: Int) = input("type:scroll\ndx:0\ndy:$amount")

    private suspend fun input(message: String) {
        val socket = opening.withLock { buttons ?: openButtons().also { buttons = it } }
        if (!socket.send("$message\n\n")) {
            buttons = null
            throw RemoteException("The TV disconnected. Try again.")
        }
    }

    private suspend fun openButtons(): WebSocket {
        val path = ask("com.webos.service.networkinput/getPointerInputSocket").getString("socketPath")
        // Only ever connect to the TV itself.
        if (runCatching { URI(path).host }.getOrNull() != host) throw RemoteException("Unexpected answer from the TV.")
        val ready = CompletableDeferred<Unit>()
        val socket = client.newWebSocket(Request.Builder().url(path).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                ready.complete(Unit)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                buttons = null
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                buttons = null
                ready.completeExceptionally(RemoteException("The TV isn't accepting button presses."))
            }
        })
        withTimeoutOrNull(5_000) { ready.await() } ?: throw RemoteException("The TV isn't accepting button presses.")
        return socket
    }

    fun close() {
        isOpen = false
        buttons?.cancel()
        if (::main.isInitialized) main.cancel()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            opened.complete(Unit)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = try { JSONObject(text) } catch (e: JSONException) { return }
            val payload = message.optJSONObject("payload") ?: JSONObject()
            val id = message.optString("id")
            val type = message.optString("type")
            when {
                type == "registered" -> registered.complete(payload.optString("client-key"))
                type == "error" && id == REGISTER ->
                    registered.completeExceptionally(RemoteException("The TV said no: ${message.optString("error")}"))
                id == REGISTER -> if (payload.optString("pairingType") == "PROMPT") onAsk()
                type == "error" ->
                    waiting[id]?.completeExceptionally(RemoteException("The TV can't do that: ${message.optString("error")}"))
                else -> {
                    waiting[id]?.complete(payload)
                    following[id]?.invoke(payload)
                }
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(null)
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(t)

        private fun lost(cause: Throwable?) {
            isOpen = false
            val problem = RemoteException(
                if (generateSequence(cause) { it.cause }.any { it is CertificateException })
                    "This isn't the TV you paired with. If you reset it, choose Forget this TV."
                else "The TV disconnected."
            )
            opened.completeExceptionally(problem)
            registered.completeExceptionally(problem)
            waiting.values.forEach { it.completeExceptionally(problem) }
        }
    }

    /**
     * LG TVs make their own certificate, which nobody else vouches for. So we remember it when you
     * press Accept, and from then on talk only to the TV that has it.
     */
    @SuppressLint("CustomX509TrustManager")
    private class OnlyThisTv(private val expected: String?) : X509TrustManager {
        @Volatile var seen: String? = null

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            val print = MessageDigest.getInstance("SHA-256").digest(chain[0].publicKey.encoded).toHex()
            if (expected != null && print != expected) throw CertificateException("Not the TV that was paired")
            seen = print
        }
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            throw CertificateException("Not used")
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private const val REGISTER = "register_0"
        private val PERMISSIONS = listOf(
            "LAUNCH", "CONTROL_AUDIO", "CONTROL_INPUT_JOYSTICK", "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_TV",
            "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD", "CONTROL_POWER", "READ_INSTALLED_APPS",
            "READ_INPUT_DEVICE_LIST", "READ_NETWORK_STATE",
        )

        /** Connects to [saved], or to the first LG TV that answers. [onAsk] runs when the TV shows its question. */
        suspend fun open(wifi: Wifi, saved: SavedTv?, onAsk: () -> Unit): Pair<LgTv, SavedTv> =
            withContext(Dispatchers.IO) {
                val network = wifi.network()
                // The TV's address can change, so search first and fall back to where it was.
                val host = search(network) ?: saved?.host
                    ?: throw RemoteException("Can't find an LG TV. Is it on, and on the same Wi-Fi?")
                val tv = LgTv(network, host, saved?.certificate)
                try {
                    tv to tv.connect(saved?.key, onAsk)
                } catch (e: Throwable) {
                    tv.close()
                    throw e
                }
            }

        /** Asks everything on the Wi-Fi whether it's a webOS TV. */
        private fun search(network: Network): String? = try {
            DatagramSocket().use { socket ->
                network.bindSocket(socket)
                socket.soTimeout = 900
                val question = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n" +
                    "MX: 1\r\nST: urn:lge-com:service:webos-second-screen:1\r\n\r\n").toByteArray()
                val everyone = InetAddress.getByName("239.255.255.250")
                repeat(3) {
                    socket.send(DatagramPacket(question, question.size, everyone, 1900))
                    val packet = DatagramPacket(ByteArray(2048), 2048)
                    try {
                        while (true) {
                            socket.receive(packet)
                            if ("webos-second-screen" in String(packet.data, 0, packet.length)) {
                                return packet.address.hostAddress
                            }
                        }
                    } catch (e: SocketTimeoutException) {
                        // Ask again.
                    }
                }
                null
            }
        } catch (e: IOException) {
            null
        }

        /** Wakes a TV that's in standby, if its settings allow it. */
        suspend fun wake(wifi: Wifi, addresses: List<String>) = withContext(Dispatchers.IO) {
            val network = wifi.network()
            try {
                DatagramSocket().use { socket ->
                    network.bindSocket(socket)
                    socket.broadcast = true
                    for (address in addresses) {
                        val mac = address.split(":", "-").map { it.toInt(16).toByte() }.toByteArray()
                        var data = ByteArray(6) { 0xFF.toByte() }
                        repeat(16) { data += mac }
                        for (target in wifi.broadcast(network)) {
                            repeat(3) { socket.send(DatagramPacket(data, data.size, target, 9)) }
                        }
                    }
                }
            } catch (e: IOException) {
                throw RemoteException("Couldn't reach the TV.")
            }
        }
    }
}
