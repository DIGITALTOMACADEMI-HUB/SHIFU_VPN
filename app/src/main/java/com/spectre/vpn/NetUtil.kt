package com.spectre.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object NetUtil {

    /**
     * Vrai s'il existe un réseau physique (mobile, Wi-Fi...) capable de sortir sur Internet.
     * On ne demande PAS "VALIDATED" : sur un forfait vide, Android considère le réseau comme
     * non validé alors que le tunnel peut quand même fonctionner.
     */
    fun hasNetwork(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            for (network in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return true
            }
            false
        } catch (e: Exception) {
            false
        }
    }
}
