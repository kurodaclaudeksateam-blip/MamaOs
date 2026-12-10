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
    UN_BOTON("Botones gigantes (1 a 4)"), // Opción 4: de 1 a 4 botones gigantes con las apps elegidas
}

/** Claro / oscuro. AUTO = el que trae cada estilo (Colores y Claro: claro; Oscuro y Botones gigantes: oscuro). */
enum class ThemeMode(val label: String) { AUTO("Según el estilo"), CLARO("Claro"), OSCURO("Oscuro") }

/** Tamaño de iconos y letras del launcher. */
enum class UiSize(val label: String, val scale: Float) {
    CHICO("Pequeño", 0.85f), NORMAL("Normal", 1f), GRANDE("Grande", 1.15f), ENORME("Muy grande", 1.3f)
}

/** Un botón de la pantalla de inicio. id = "b:phone" (botón integrado) o "app:com.paquete" (cualquier app). */
data class HomeItem(val id: String, val label: String)

object HomeDefaults {
    val TILES = listOf(
        HomeItem("b:phone", "TELÉFONO"), HomeItem("b:whatsapp", "WHATSAPP"), HomeItem("b:messages", "MENSAJES"),
        HomeItem("b:camera", "CÁMARA"), HomeItem("b:photos", "FOTOS"), HomeItem("b:display", "PANTALLA"),
        HomeItem("b:sos", "S.O.S."),
    ).let { if (com.mamaos.BuildConfig.STANDALONE) it else it.toMutableList().apply { add(size - 1, HomeItem("b:voice", "MENSAJE DE VOZ")) } }
    const val MAX_TILES = 12
    const val MAX_BUTTONS = 4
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

    // ---- Apariencia (la puede cambiar Mamá desde el botón PANTALLA) ----
    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString("theme_mode", null)!!) }.getOrDefault(ThemeMode.AUTO)
        set(v) = sp.edit().putString("theme_mode", v.name).apply()

    var uiSize: UiSize
        get() = runCatching { UiSize.valueOf(sp.getString("ui_size", null)!!) }.getOrDefault(UiSize.NORMAL)
        set(v) = sp.edit().putString("ui_size", v.name).apply()

    var highContrast: Boolean
        get() = sp.getBoolean("high_contrast", false)
        set(v) = sp.edit().putBoolean("high_contrast", v).apply()

    /** Botones que muestra cada estilo (cada estilo guarda su propia lista). */
    fun homeItems(style: LauncherStyle): List<HomeItem> {
        val raw = sp.getString("items_${style.name}", null)
            ?: return if (style == LauncherStyle.UN_BOTON) listOf(HomeItem("app:$singleButtonPackage", singleButtonLabel))
                      else HomeDefaults.TILES
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> HomeItem(o.getString("id"), o.getString("label")) } }
    }

    fun setHomeItems(style: LauncherStyle, items: List<HomeItem>) {
        val max = if (style == LauncherStyle.UN_BOTON) HomeDefaults.MAX_BUTTONS else HomeDefaults.MAX_TILES
        val arr = JSONArray()
        items.take(max).forEach { arr.put(JSONObject().put("id", it.id).put("label", it.label)) }
        sp.edit().putString("items_${style.name}", arr.toString()).apply()
    }

    fun resetHomeItems(style: LauncherStyle) = sp.edit().remove("items_${style.name}").apply()

    /** Pantalla grande para llamadas entrantes (activada por defecto). */
    var bigCallScreen: Boolean
        get() = sp.getBoolean("big_call", true)
        set(v) = sp.edit().putBoolean("big_call", v).apply()

    var lastCallNumber: String
        get() = sp.getString("last_call_number", "")!!
        set(v) = sp.edit().putString("last_call_number", v).apply()

    var lastCallAt: Long
        get() = sp.getLong("last_call_at", 0)
        set(v) = sp.edit().putLong("last_call_at", v).apply()

    val pinIsDefault get() = pin == DEFAULT_PIN

    var pin: String
        get() = sp.getString("pin", DEFAULT_PIN)!!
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

    companion object { const val DEFAULT_PIN = "1234" }

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)
}
