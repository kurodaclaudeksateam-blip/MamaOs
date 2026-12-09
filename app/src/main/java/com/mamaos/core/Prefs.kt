package com.mamaos.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class Role { NONE, SENIOR, CONTROL }

/** Estilos del launcher (ver docs/referencias). */
enum class LauncherStyle(val label: String) {
    COLORES("Botones de colores"),        // Opción 1: alto contraste con colores vivos
    CLARO("Claro y limpio"),              // Opción 2: tarjetas blancas
    OSCURO("Oscuro con letras amarillas"),// Opción 3: fondo negro, texto amarillo
    UN_BOTON("Un solo botón"),            // Opción 4: un botón gigante con la app elegida
}

data class Favorite(val name: String, val phone: String, val relation: String)

class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("mamaos", Context.MODE_PRIVATE)

    var role: Role
        get() = Role.valueOf(sp.getString("role", Role.NONE.name)!!)
        set(v) = sp.edit().putString("role", v.name).apply()

    // ---- Emparejamiento ----
    var pairId: String
        get() = sp.getString("pair_id", "")!!
        set(v) = sp.edit().putString("pair_id", v).apply()

    var sharedKey: ByteArray?
        get() = sp.getString("key_sealed", null)?.let { CryptoBox.unseal(it) }
        set(v) = sp.edit().putString("key_sealed", v?.let { CryptoBox.seal(it) }).apply()

    val isPaired get() = pairId.isNotEmpty() && sharedKey != null

    /** Versión test (sin Control): el asistente inicial ya se completó. */
    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(v) = sp.edit().putBoolean("setup_done", v).apply()

    var lastInboxId: Long
        get() = sp.getLong("last_inbox_id", 0)
        set(v) = sp.edit().putLong("last_inbox_id", v).apply()

    // ---- Rol Mamá ----
    var style: LauncherStyle
        get() = runCatching { LauncherStyle.valueOf(sp.getString("style", null)!!) }.getOrDefault(LauncherStyle.OSCURO)
        set(v) = sp.edit().putString("style", v.name).apply()

    /** Paquete de la app que abre el botón único (estilo UN_BOTON). */
    var singleButtonPackage: String
        get() = sp.getString("single_pkg", "com.whatsapp")!!
        set(v) = sp.edit().putString("single_pkg", v).apply()

    var singleButtonLabel: String
        get() = sp.getString("single_label", "WhatsApp")!!
        set(v) = sp.edit().putString("single_label", v).apply()

    var pin: String
        get() = sp.getString("pin", "1234")!!
        set(v) = sp.edit().putString("pin", v).apply()

    var caregiverName: String
        get() = sp.getString("caregiver_name", "Familia")!!
        set(v) = sp.edit().putString("caregiver_name", v).apply()

    /** Hasta cuándo (epoch ms) se permite instalar apps tras una aprobación de Control. */
    var installUnlockedUntil: Long
        get() = sp.getLong("install_until", 0)
        set(v) = sp.edit().putLong("install_until", v).apply()

    var favorites: List<Favorite>
        get() {
            val arr = JSONArray(sp.getString("favorites", "[]"))
            return (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Favorite(o.getString("name"), o.getString("phone"), o.optString("relation"))
            }
        }
        set(v) {
            val arr = JSONArray()
            v.forEach { arr.put(JSONObject().put("name", it.name).put("phone", it.phone).put("relation", it.relation)) }
            sp.edit().putString("favorites", arr.toString()).apply()
        }

    var pendingVoice: String?
        get() = sp.getString("pending_voice", null)
        set(v) = sp.edit().putString("pending_voice", v).apply()

    // ---- Rol Control ----
    var seniorName: String
        get() = sp.getString("senior_name", "Mamá")!!
        set(v) = sp.edit().putString("senior_name", v).apply()

    /** Último estado recibido del teléfono de Mamá, como JSON. */
    var lastStatus: JSONObject
        get() = JSONObject(sp.getString("last_status", "{}")!!)
        set(v) = sp.edit().putString("last_status", v.toString()).apply()

    var lastSeen: Long
        get() = sp.getLong("last_seen", 0)
        set(v) = sp.edit().putLong("last_seen", v).apply()

    var offlineAlerted: Boolean
        get() = sp.getBoolean("offline_alerted", false)
        set(v) = sp.edit().putBoolean("offline_alerted", v).apply()

    var events: List<JSONObject>
        get() {
            val arr = JSONArray(sp.getString("events", "[]"))
            return (0 until arr.length()).map { arr.getJSONObject(it) }
        }
        set(v) {
            val arr = JSONArray()
            v.takeLast(60).forEach { arr.put(it) }
            sp.edit().putString("events", arr.toString()).apply()
        }

    fun addEvent(e: JSONObject) { events = events + e }

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)
}
