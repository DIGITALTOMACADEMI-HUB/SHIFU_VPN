package com.spectre.vpn

enum class VpnStatus { IDLE, CONNECTING, CONNECTED, STOPPING, ERROR }

/**
 * État partagé entre le service VPN et l'écran. Le service est la seule source de vérité :
 * l'écran n'affiche "Connecté" que lorsque le moteur tourne réellement.
 */
object VpnState {

    @Volatile var status: VpnStatus = VpnStatus.IDLE
    @Volatile var message: String = ""
    @Volatile var connectedAtElapsed: Long = 0L
    @Volatile var sessionUp: Long = 0L
    @Volatile var sessionDown: Long = 0L
    @Volatile var lastStopReason: String? = null

    @Volatile var listener: (() -> Unit)? = null

    fun changed() {
        listener?.invoke()
    }

    fun resetSession() {
        sessionUp = 0L
        sessionDown = 0L
        connectedAtElapsed = 0L
    }

    val isActive: Boolean
        get() = status == VpnStatus.CONNECTING || status == VpnStatus.CONNECTED
}
