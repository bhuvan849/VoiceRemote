package dev.voiceremote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID

/** A problem whose message can be shown to the user as it is. */
class RemoteException(message: String) : IOException(message)

/** Finds the laptop on the Wi-Fi and sends it commands. */
class Laptop(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    @Volatile private var wifi = CompletableDeferred<Network>()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!wifi.complete(network)) wifi = CompletableDeferred(network)
        }
        override fun onLost(network: Network) {
            wifi = CompletableDeferred()
        }
    }

    init {
        // Watches turn Wi-Fi off while the phone is connected. Asking for it turns it back on.
        manager.requestNetwork(
            NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build(),
            callback,
        )
    }

    fun close() = manager.unregisterNetworkCallback(callback)

    /** Sends [text] and returns the laptop's answer. [address] is null to search for it. */
    suspend fun send(text: String, key: String, address: String?): Answer = withContext(Dispatchers.IO) {
        val network = withTimeoutOrNull(20_000) { wifi.await() }
            ?: throw RemoteException("The watch isn't on Wi-Fi. Connect it to the same Wi-Fi as the laptop.")
        val host = address ?: find(network)
            ?: throw RemoteException("Can't find the laptop. Is server.py running, on the same Wi-Fi?")
        try {
            post(network, host, text, key)
        } catch (e: RemoteException) {
            throw e
        } catch (e: IOException) {
            throw RemoteException("No answer from $host. Check that server.py is running.")
        }
    }

    class Answer(val message: String, val host: String)

    private fun post(network: Network, host: String, text: String, key: String): Answer {
        val body = JSONObject()
            .put("text", text)
            .put("time", System.currentTimeMillis() / 1000.0)
            .put("nonce", UUID.randomUUID().toString())
            .toString().toByteArray()
        val connection = network.openConnection(URL("http://$host:$PORT/command")) as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 4_000
            connection.readTimeout = 6_000
            connection.doOutput = true
            connection.setRequestProperty("X-Signature", Signer.sign(key, body))
            connection.outputStream.use { it.write(body) }
            val ok = connection.responseCode == 200
            val stream = (if (ok) connection.inputStream else connection.errorStream)
                ?: throw RemoteException("The laptop sent an empty answer.")
            val reply = stream.use { it.readBytes() }.decodeToString()
            val message = runCatching { JSONObject(reply).getString("message") }.getOrDefault("Unexpected answer")
            // The laptop answered, but refused or didn't understand.
            if (!ok) throw RemoteException(message)
            return Answer(message, host)
        } finally {
            connection.disconnect()
        }
    }

    /** Shouts "voice-remote?" to everything on the Wi-Fi and returns whoever answers. */
    private fun find(network: Network): String? = try {
        DatagramSocket().use { socket ->
            network.bindSocket(socket)
            socket.broadcast = true
            socket.soTimeout = 700
            val hello = "voice-remote?".toByteArray()
            val targets = manager.getLinkProperties(network)?.linkAddresses.orEmpty()
                .mapNotNull { broadcastAddress(it.address, it.prefixLength) } +
                InetAddress.getByName("255.255.255.255")
            repeat(4) {
                for (target in targets) runCatching { socket.send(DatagramPacket(hello, hello.size, target, PORT)) }
                val packet = DatagramPacket(ByteArray(100), 100)
                try {
                    socket.receive(packet)
                    if (String(packet.data, 0, packet.length) == "voice-remote!") {
                        return packet.address.hostAddress
                    }
                } catch (e: SocketTimeoutException) {
                    // Try again.
                }
            }
            null
        }
    } catch (e: IOException) {
        null
    }

    /** For example 192.168.0.3 with prefix 24 gives 192.168.0.255. */
    private fun broadcastAddress(address: InetAddress, prefix: Int): InetAddress? {
        if (address !is Inet4Address || prefix !in 1..30) return null
        val bytes = address.address
        for (bit in prefix until 32) bytes[bit / 8] = (bytes[bit / 8].toInt() or (0x80 shr (bit % 8))).toByte()
        return InetAddress.getByAddress(bytes)
    }

    private companion object {
        const val PORT = 8765
    }
}
