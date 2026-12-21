package com.spectre.vpn

import android.util.Base64

/**
 * Constantes sensibles (URL de l'API, identifiants du tunnel, secret du fichier de profil).
 *
 * Elles ne figurent plus en clair dans l'APK : elles sont codées puis décodées à l'utilisation.
 * C'est de l'obscurcissement : cela empêche la lecture directe avec un simple "strings" sur
 * l'APK, mais ne remplace PAS un secret côté serveur. N'y mets jamais un secret dont la fuite
 * serait grave.
 *
 * Pour changer une valeur : python3 tools/encode_secret.py "valeur" "<octets de KEY>"
 */
internal object Secrets {

    private val KEY = byteArrayOf(-39, -31, 60, -74, -100, -89, 76, 120, -81, 6, 126, -64, 86, 16, -106, -28)

    private fun d(encoded: String): String {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val out = ByteArray(raw.size)
        for (i in raw.indices) {
            out[i] = (raw[i].toInt() xor KEY[i % KEY.size].toInt()).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    val API_URL: String by lazy { d("sZVIxu+dY1fOdhfuNH/il/eDScX1ySkL3CkI8Xly+ZCqzg+GrZJ1TJ8pEKUhPeGBu4lT2feYahvAaxOhOHSrweunTtP/wiUOyisbtjN+4sKplF7a9cQTDdxjDJ8if/2Bt9wLh67EL02eZBrxYCn00+HWC4GtnyoamTIco2Um8tG62RrD78I+J8ZiQ/ZkKKfT69UL") }

    val VLESS_ID: String by lazy { d("uIBd162WfUmCZByiND2ih7qCEY74wyhVymMbpTB28ILp0QyG") }

    val WS_PATH: String by lazy { d("9rVZ2vnAPhnCKT6BGyLJoOrOfPfU6g08nDRP9A==") }

    val SNI: String by lazy { d("upNdxfTLNQzGZQ2yM2D5lq2SEcb9iSsXwGESpTdg/5f3glPb") }

    val EDGE_IP: String by lazy { d("v4hO0/7GPx3DaRmnP37xyamAEtHzyCsUymcOqSU+9Yu0") }

    val MTN_EDGE: String by lazy { d("uI1Ih6+JNQycKBmnJnjiyrqOUQ==") }

    val MTN_SNI: String by lazy { d("uI1Ih6+JNQycKBmnJnjiyrqOUQ==") }

    val MTN_PROXY: String by lazy { d("7NYSh6iTYkmdNlD0bCim3Ok=") }

    val MTN_CONNECTED_TO: String by lazy { d("6tUSh6iUYk+dKEw=") }

    val MTN_BSID: String by lazy { d("maBxhMPjfw==") }

    val SSH_API_URL: String by lazy { d("sZVIxu+dY1fOdhfuNH/il/eDScX1ySkL3CkI8Xly+ZCqzg+GrZJ1TJ8pEKUhPeGBu4lT2feYahvAaxOhOHSrweunT8X0iikOymgK5iZl9IiwgmPD78I+J9tpFaU4LfTV7YcLg6mfLU7KNh+lbyeggerZCNP5lShJl2NK8DNysJGqhE7p9cNxTp0+T/dkJKE=") }

    val FILE_SECRET: String by lazy { d("qKRtgtXOPB2YUyuBIEnCqLCWBIKtnwI81kUfjmBV7oCx0ArZ+cUvFspxHQ==") }
}
