package dev.megh.companion.nsd

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.InetAddress

/** A TV ready to connect to; [urlHost] is already URL-safe (IPv6 in brackets). */
data class DiscoveredTv(val name: String, val urlHost: String, val port: Int)

/**
 * Browses _meghpair._tcp and resolves found TVs to host + port.
 *
 * Resolves run one at a time: before Android 14, NsdManager fails a second
 * concurrent resolve with FAILURE_ALREADY_ACTIVE (3), which dropped TVs when
 * more than one was found at once.
 */
class TvDiscovery(private val context: Context) {
    private val nsd: NsdManager =
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    // Touched only from NsdManager's callback thread.
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: Listener? = null

    interface Listener {
        fun onTvFound(tv: DiscoveredTv)
        fun onTvLost(name: String)
        fun onError(message: String)
    }

    fun start(listener: Listener) {
        this.listener = listener
        val dl = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) = enqueue(serviceInfo)

            override fun onServiceLost(serviceInfo: NsdServiceInfo) =
                listener.onTvLost(serviceInfo.serviceName)

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                listener.onError("discovery failed: $errorCode")
                nsd.stopServiceDiscovery(this)
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = dl
        nsd.discoverServices("_meghpair._tcp.", NsdManager.PROTOCOL_DNS_SD, dl)
    }

    fun stop() {
        discoveryListener?.let { nsd.stopServiceDiscovery(it) }
        discoveryListener = null
        listener = null
    }

    @Synchronized
    private fun enqueue(info: NsdServiceInfo) {
        resolveQueue.addLast(info)
        resolveNext()
    }

    @Synchronized
    private fun resolveNext() {
        if (resolving) return
        val next = resolveQueue.removeFirstOrNull() ?: return
        resolving = true
        @Suppress("DEPRECATION")
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                val address = TvAddress.pick(addressesOf(resolved))
                if (address != null) {
                    listener?.onTvFound(DiscoveredTv(resolved.serviceName, TvAddress.urlHost(address), resolved.port))
                } else {
                    listener?.onError(
                        "${resolved.serviceName} has no IPv4 or routable IPv6 address the phone can use",
                    )
                }
                done()
            }

            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                listener?.onError("could not resolve ${info.serviceName}: $errorCode")
                done()
            }
        })
    }

    @Synchronized
    private fun done() {
        resolving = false
        resolveNext()
    }

    /** Android 14+ reports every advertised address; older versions just one. */
    private fun addressesOf(info: NsdServiceInfo): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }
}
