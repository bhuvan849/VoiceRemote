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

/** A problem whose message can be shown to the user as it is. */
class RemoteException(message: String) : IOException(message)

/** What the laptop says about itself. [battery] is -1 if it doesn't have one. */
class LaptopStatus(json: JSONObject) {
    val name: String = json.optString("name")
    val battery = json.optInt("battery", -1)
    val charging = json.optBoolean("charging")
    val window: String = json.optString("window")
    val routines = json.optJSONArray("routines")?.let { list -> List(list.length()) { list.getString(it) } }.orEmpty()
}

/** Finds the laptop on the Wi-Fi and sends it commands. */
class Laptop(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    @Volatile private var wifi = CompletableDeferred<Network>()

    /** Where the laptop was last found. */
    @Volatile private var host: String? = null
    @Volatile private var pointer: DatagramSocket? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!wifi.complete(network)) wifi = CompletableDeferred(network)
        }
        override fun onLost(network: Network) {
            wifi = CompletableDeferred()
            host = null
            pointer?.close()
            pointer = null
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

    fun close() {
        manager.unregisterNetworkCallback(callback)
        pointer?.close()
    }

    /**
     * Sends one message and returns the laptop's answer.
     * [address] is what you typed, or null to search for the laptop.
     */
    suspend fun send(kind: String, value: Any, key: String, address: String?): String = withContext(Dispatchers.IO) {
        val network = withTimeoutOrNull(20_000) { wifi.await() }
            ?: throw RemoteException("The watch isn't on Wi-Fi. Connect it to the same Wi-Fi as the laptop.")
        val target = address ?: host ?: find(network)
            ?: throw RemoteException("Can't find the laptop. Is Voice Remote running on it, on the same Wi-Fi?")
        try {
            post(network, target, kind, value, key).also { host = target }
        } catch (e: RemoteException) {
            throw e
        } catch (e: IOException) {
            host = null // search again next time
            throw RemoteException("No answer from the laptop. Check that Voice Remote is running on it.")
        }
    }

    private fun post(network: Network, target: String, kind: String, value: Any, key: String): String {
        val message = JSONObject().put("kind", kind).put("value", value).put("time", now())
        val sealed = Sealer.seal(key, Sealer.WATCH, message.toString().toByteArray())
        val connection = network.openConnection(URL("http://$target:$PORT/v2")) as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 4_000
            connection.readTimeout = 6_000
            connection.doOutput = true
            connection.outputStream.use { it.write(sealed) }
            if (connection.responseCode != 200) {
                val reply = connection.errorStream?.use { it.readBytes() }?.decodeToString().orEmpty()
                throw RemoteException(
                    runCatching { JSONObject(reply).getString("message") }
                        .getOrDefault("Update Voice Remote on the laptop")
                )
            }
            val answer = Sealer.unseal(key, Sealer.LAPTOP, connection.inputStream.use { it.readBytes() })
                ?.let { JSONObject(it.decodeToString()) }
            if (answer == null || answer.getString("to") != sealed.copyOf(Sealer.NONCE).toHex()) {
                throw RemoteException("That answer didn't come from your laptop.")
            }
            return answer.get("message").toString()
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Moves the pointer. Uses UDP, which is quicker because nothing waits for a reply.
     * Losing one now and then doesn't matter. Call [send] once first, so the laptop is known.
     */
    suspend fun point(dx: Int, dy: Int, wheel: Int, key: String, address: String?) = withContext(Dispatchers.IO) {
        val target = address ?: host ?: return@withContext
        if (!wifi.isCompleted) return@withContext
        val message = JSONObject().put("dx", dx).put("dy", dy).put("wheel", wheel).put("time", now())
        val data = "VR2".toByteArray() + Sealer.seal(key, Sealer.WATCH, message.toString().toByteArray())
        try {
            val socket = pointer ?: DatagramSocket().also {
                wifi.await().bindSocket(it)
                pointer = it
            }
            // The address is all digits, so this doesn't look anything up.
            socket.send(DatagramPacket(data, data.size, InetAddress.getByName(target), PORT))
        } catch (e: IOException) {
            pointer?.close()
            pointer = null // make a new one next time
        }
    }

    private fun now() = System.currentTimeMillis() / 1000.0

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
