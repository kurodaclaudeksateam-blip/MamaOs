package com.mamaos.core

import com.mamaos.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Buzón en la nube (Supabase / PostgREST) que solo transporta mensajes cifrados.
 * El servidor nunca ve ubicación, audio ni texto: solo "pair_id", destinatario y una caja cifrada.
 * Esquema en docs/supabase.sql. Funciona igual por WiFi o datos móviles.
 *
 * Tipos de mensaje (campo "t" dentro del JSON cifrado):
 *  Mamá → Control: status, location, alert, install_request, installed, voice_ack, voice (respuesta de voz)
 *  Control → Mamá: voice, install_decision, settings, ping
 */
class Relay(private val prefs: Prefs) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val base = BuildConfig.RELAY_URL.trimEnd('/')
    private val json = "application/json".toMediaType()

    val configured get() = base.isNotEmpty() && BuildConfig.RELAY_KEY.isNotEmpty()

    private fun req(path: String) = Request.Builder()
        .url("$base/rest/v1/$path")
        .header("apikey", BuildConfig.RELAY_KEY)
        .header("Authorization", "Bearer ${BuildConfig.RELAY_KEY}")
        .header("x-pair-id", prefs.pairId) // las políticas RLS solo dejan ver este par

    private fun myRole() = if (prefs.role == Role.SENIOR) "senior" else "control"
    private fun otherRole() = if (prefs.role == Role.SENIOR) "control" else "senior"

    /** Cifra y envía un mensaje al otro dispositivo. */
    fun send(msg: JSONObject): Boolean {
        if (!configured || !prefs.isPaired) return false
        msg.put("ts", System.currentTimeMillis())
        val box = CryptoBox.encrypt(prefs.sharedKey!!, msg.toString().toByteArray(), prefs.pairId)
        val body = JSONObject().put("pair_id", prefs.pairId).put("to_role", otherRole()).put("box", box)
        return runCatching {
            http.newCall(req("mamaos_mailbox").header("Prefer", "return=minimal").post(body.toString().toRequestBody(json)).build())
                .execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /** Descarga, descifra y borra del servidor los mensajes pendientes para este dispositivo. */
    fun receive(): List<JSONObject> {
        if (!configured || !prefs.isPaired) return emptyList()
        val key = prefs.sharedKey ?: return emptyList()
        val pid = prefs.pairId
        val q = "mamaos_mailbox?select=id,box&pair_id=eq.$pid&to_role=eq.${myRole()}&id=gt.${prefs.lastInboxId}&order=id.asc&limit=50"
        val rows = runCatching {
            http.newCall(req(q).get().build()).execute().use { r ->
                if (!r.isSuccessful) return emptyList()
                JSONArray(r.body!!.string())
            }
        }.getOrNull() ?: return emptyList()

        val out = mutableListOf<JSONObject>()
        var maxId = prefs.lastInboxId
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            maxId = maxOf(maxId, row.getLong("id"))
            CryptoBox.decrypt(key, row.getString("box"), pid)?.let { out += JSONObject(String(it)) }
        }
        if (maxId > prefs.lastInboxId) {
            prefs.lastInboxId = maxId
            runCatching {
                http.newCall(req("mamaos_mailbox?pair_id=eq.$pid&to_role=eq.${myRole()}&id=lte.$maxId").delete().build())
                    .execute().close()
            }
        }
        return out
    }
}
