package com.mamaos.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado de extremo a extremo entre el teléfono de Mamá y Control MamaOS.
 *
 * - Ambos dispositivos comparten una clave AES-256 que se genera en Control y viaja
 *   solo dentro del código QR de emparejamiento (nunca pasa por internet).
 * - Cada mensaje se cifra con AES-256-GCM (confidencialidad + integridad) y un IV aleatorio.
 *   El "pairId" va como dato autenticado (AAD): un mensaje de otro par no se puede reutilizar.
 * - En disco, la clave compartida se guarda envuelta con una clave del Android Keystore
 *   (hardware cuando el teléfono lo soporta), así no queda en texto plano.
 */
object CryptoBox {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val WRAP_ALIAS = "mamaos_wrap_key"
    private val rng = SecureRandom()

    fun randomBytes(n: Int) = ByteArray(n).also { rng.nextBytes(it) }

    fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
    fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP or Base64.URL_SAFE)

    fun encrypt(key: ByteArray, plain: ByteArray, aad: String): String {
        val iv = randomBytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad.toByteArray())
        return b64(iv + c.doFinal(plain))
    }

    /** Devuelve null si el mensaje fue alterado o no es de este par. */
    fun decrypt(key: ByteArray, box: String, aad: String): ByteArray? = runCatching {
        val all = unb64(box)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, all, 0, 12))
        c.updateAAD(aad.toByteArray())
        c.doFinal(all, 12, all.size - 12)
    }.getOrNull()

    // ---- Envoltura con Android Keystore ----

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(WRAP_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(WRAP_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun seal(secret: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrapKey())
        return b64(c.iv + c.doFinal(secret))
    }

    fun unseal(sealed: String): ByteArray? = runCatching {
        val all = unb64(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, all, 0, 12))
        c.doFinal(all, 12, all.size - 12)
    }.getOrNull()
}
