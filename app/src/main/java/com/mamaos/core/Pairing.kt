package com.mamaos.core

import android.net.Uri

/**
 * Emparejamiento por QR: Control genera un pairId y una clave AES-256 aleatorios y los muestra en un QR.
 * El teléfono de Mamá lo escanea. La clave nunca viaja por internet.
 */
object Pairing {
    fun createAsControl(prefs: Prefs, caregiverName: String): String {
        if (!prefs.isPaired) {
            prefs.pairId = CryptoBox.b64(CryptoBox.randomBytes(16)).trimEnd('=')
            prefs.sharedKey = CryptoBox.randomBytes(32)
            prefs.lastInboxId = 0
        }
        prefs.caregiverName = caregiverName
        return Uri.Builder().scheme("mamaos").authority("pair")
            .appendQueryParameter("v", "1")
            .appendQueryParameter("id", prefs.pairId)
            .appendQueryParameter("k", CryptoBox.b64(prefs.sharedKey!!))
            .appendQueryParameter("n", caregiverName)
            .build().toString()
    }

    /** Devuelve true si el QR era válido y quedó emparejado. */
    fun acceptAsSenior(prefs: Prefs, qr: String): Boolean = runCatching {
        val u = Uri.parse(qr)
        require(u.scheme == "mamaos" && u.authority == "pair")
        val id = u.getQueryParameter("id")!!
        val key = CryptoBox.unb64(u.getQueryParameter("k")!!)
        require(id.length >= 16 && key.size == 32)
        prefs.pairId = id
        prefs.sharedKey = key
        prefs.lastInboxId = 0
        prefs.caregiverName = u.getQueryParameter("n") ?: "Familia"
        true
    }.getOrDefault(false)
}
