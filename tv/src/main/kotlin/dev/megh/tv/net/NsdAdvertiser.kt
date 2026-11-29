package dev.megh.tv.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

/** Advertises the pairing server as _meghpair._tcp via framework NsdManager. */
class NsdAdvertiser(private val context: Context) {
    private val nsd: NsdManager =
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null

    fun register(port: Int, onRegistered: (serviceName: String) -> Unit, onError: (String) -> Unit) {
        val suffix = (0 until 4)
            .map { "0123456789abcdef".random() }
            .joinToString("")
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "Megh-$suffix"
            serviceType = "_meghpair._tcp."
            setPort(port)
            setAttribute("v", "1")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) =
                onRegistered(info.serviceName)

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) =
                onError("NSD registration failed: $errorCode")

            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        nsd.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun unregister() {
        registrationListener?.let { nsd.unregisterService(it) }
        registrationListener = null
    }
}
