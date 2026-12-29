package dev.voiceremote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress

/** Turns the watch's Wi-Fi on and keeps it on until [close]. [onLost] is called if it drops. */
class Wifi(context: Context, private val onLost: () -> Unit) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    @Volatile private var current = CompletableDeferred<Network>()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!current.complete(network)) current = CompletableDeferred(network)
        }
        override fun onLost(network: Network) {
            current = CompletableDeferred()
            this@Wifi.onLost()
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

    val isReady get() = current.isCompleted

    /** Waits for the Wi-Fi to connect. */
    suspend fun network(): Network = withTimeoutOrNull(20_000) { current.await() }
        ?: throw RemoteException("The watch isn't on Wi-Fi. Connect it to your home Wi-Fi.")

    /** Addresses that reach everything on the Wi-Fi. */
    fun broadcast(network: Network): List<InetAddress> =
        manager.getLinkProperties(network)?.linkAddresses.orEmpty()
            .mapNotNull { broadcastAddress(it.address, it.prefixLength) } + InetAddress.getByName("255.255.255.255")

    fun close() = manager.unregisterNetworkCallback(callback)

    /** For example 192.168.0.3 with prefix 24 gives 192.168.0.255. */
    private fun broadcastAddress(address: InetAddress, prefix: Int): InetAddress? {
        if (address !is Inet4Address || prefix !in 1..30) return null
        val bytes = address.address
        for (bit in prefix until 32) bytes[bit / 8] = (bytes[bit / 8].toInt() or (0x80 shr (bit % 8))).toByte()
        return InetAddress.getByAddress(bytes)
    }
}
