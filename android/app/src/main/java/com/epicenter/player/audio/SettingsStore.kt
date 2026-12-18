package com.epicenter.player.audio

import android.content.Context
import com.epicenter.player.dsp.CustomEqPreset
import com.epicenter.player.dsp.Eq
import com.epicenter.player.dsp.EqState
import com.epicenter.player.dsp.OutputKind
import com.epicenter.player.dsp.Settings
import org.json.JSONArray
import org.json.JSONObject

/** Guarda y lee los ajustes (y los perfiles por salida) como JSON. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("epicenter_settings", Context.MODE_PRIVATE)

    fun loadSettings(): Settings {
        val text = prefs.getString("settings", null) ?: return Settings()
        return try { fromJson(JSONObject(text), Settings()) } catch (_: Exception) { Settings() }
    }

    fun saveSettings(s: Settings) {
        prefs.edit().putString("settings", toJson(s).toString()).apply()
    }

    fun loadProfiles(): Map<OutputKind, Settings> {
        val text = prefs.getString("profiles", null) ?: return emptyMap()
        return try {
            val json = JSONObject(text)
            val map = HashMap<OutputKind, Settings>()
            for (kind in OutputKind.values()) {
                if (json.has(kind.key)) map[kind] = fromJson(json.getJSONObject(kind.key), Settings())
            }
            map
        } catch (_: Exception) { emptyMap() }
    }

    fun saveProfiles(map: Map<OutputKind, Settings>) {
        val json = JSONObject()
        for ((kind, s) in map) json.put(kind.key, toJson(s))
        prefs.edit().putString("profiles", json.toString()).apply()
    }

    fun loadCustomPresets(): List<CustomEqPreset> {
        val text = prefs.getString("eqPresets", null) ?: return emptyList()
        return try {
            val array = JSONArray(text)
            val list = ArrayList<CustomEqPreset>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val state = eqFromJson(item.getJSONObject("state"))
                if (state.isValid) list.add(CustomEqPreset(item.getString("id"), item.getString("name"), state))
            }
            list
        } catch (_: Exception) { emptyList() }
    }

    fun saveCustomPresets(list: List<CustomEqPreset>) {
        val array = JSONArray()
        for (p in list) array.put(JSONObject().put("id", p.id).put("name", p.name).put("state", eqToJson(p.state)))
        prefs.edit().putString("eqPresets", array.toString()).apply()
    }

    var exportFormat: Int
        get() = prefs.getInt("exportFormat", 0)
        set(value) { prefs.edit().putInt("exportFormat", value).apply() }

    private fun floats(list: List<Float>) = JSONArray().also { a -> list.forEach { a.put(it.toDouble()) } }
    private fun ints(list: List<Int>) = JSONArray().also { a -> list.forEach { a.put(it) } }
    private fun readFloats(a: JSONArray?): List<Float>? = a?.let { arr -> List(arr.length()) { arr.getDouble(it).toFloat() } }
    private fun readInts(a: JSONArray?): List<Int>? = a?.let { arr -> List(arr.length()) { arr.getInt(it) } }

    private fun eqToJson(e: EqState) = JSONObject()
        .put("gains", floats(e.gains)).put("freqs", floats(e.freqs))
        .put("widths", floats(e.widths)).put("types", ints(e.types))

    private fun eqFromJson(j: JSONObject): EqState {
        val flat = EqState.flat()
        return EqState(
            readFloats(j.optJSONArray("gains")) ?: flat.gains,
            readFloats(j.optJSONArray("freqs")) ?: flat.freqs,
            readFloats(j.optJSONArray("widths")) ?: flat.widths,
            readInts(j.optJSONArray("types")) ?: flat.types
        )
    }

    private fun toJson(s: Settings): JSONObject {
        val j = JSONObject()
        j.put("volume", s.volume.toDouble()).put("limiterEnabled", s.limiterEnabled).put("profilesEnabled", s.profilesEnabled)
        j.put("crossfadeEnabled", s.crossfadeEnabled).put("crossfadeDurationMs", s.crossfadeDurationMs)
        j.put("eqEnabled", s.eqEnabled)
        j.put("eqGains", floats(s.eqGains)).put("eqFreqs", floats(s.eqFreqs))
        j.put("eqWidths", floats(s.eqWidths)).put("eqTypes", ints(s.eqTypes))
        j.put("epEnabled", s.epEnabled)
        j.put("epPower", s.epPower.toDouble()).put("epSweep", s.epSweep.toDouble())
        j.put("epSub", s.epSub.toDouble()).put("epSubOct", s.epSubOct).put("epWave", s.epWave.toDouble())
        j.put("epFloor", s.epFloor.toDouble()).put("epHarm", s.epHarm.toDouble())
        j.put("epChar", s.epChar.toDouble()).put("epDrive", s.epDrive.toDouble())
        j.put("epCeil", s.epCeil.toDouble()).put("epPunch", s.epPunch.toDouble())
        j.put("epBody", s.epBody.toDouble()).put("epDens", s.epDens.toDouble())
        j.put("epClean", s.epClean.toDouble()).put("epHead", s.epHead.toDouble())
        j.put("wideEnabled", s.wideEnabled).put("wideAmount", s.wideAmount.toDouble())
        j.put("surEnabled", s.surEnabled).put("surMode", s.surMode)
        j.put("surAmount", s.surAmount.toDouble()).put("surAmbience", s.surAmbience.toDouble())
        j.put("surSpeed", s.surSpeed.toDouble())
        j.put("concertEnabled", s.concertEnabled).put("concertRow", s.concertRow.toDouble())
        j.put("concertRoom", s.concertRoom.toDouble()).put("concertCrowd", s.concertCrowd.toDouble())
        return j
    }

    private fun fromJson(j: JSONObject, d: Settings): Settings {
        fun f(key: String, def: Float) = j.optDouble(key, def.toDouble()).toFloat()
        fun b(key: String, def: Boolean) = j.optBoolean(key, def)
        fun i(key: String, def: Int) = j.optInt(key, def)

        var eqGains = readFloats(j.optJSONArray("eqGains")) ?: d.eqGains
        var eqFreqs = readFloats(j.optJSONArray("eqFreqs")) ?: d.eqFreqs
        var eqWidths = readFloats(j.optJSONArray("eqWidths")) ?: d.eqWidths
        var eqTypes = readInts(j.optJSONArray("eqTypes")) ?: d.eqTypes
        if (eqGains.size != Eq.BANDS || eqFreqs.size != Eq.BANDS || eqWidths.size != Eq.BANDS || eqTypes.size != Eq.BANDS) {
            eqGains = d.eqGains; eqFreqs = d.eqFreqs; eqWidths = d.eqWidths; eqTypes = d.eqTypes
        }
        return Settings(
            volume = f("volume", d.volume), limiterEnabled = b("limiterEnabled", d.limiterEnabled),
            profilesEnabled = b("profilesEnabled", d.profilesEnabled),
            crossfadeEnabled = b("crossfadeEnabled", d.crossfadeEnabled),
            crossfadeDurationMs = i("crossfadeDurationMs", d.crossfadeDurationMs).coerceIn(1000, 12000),
            eqEnabled = b("eqEnabled", d.eqEnabled),
            eqGains = eqGains, eqFreqs = eqFreqs, eqWidths = eqWidths, eqTypes = eqTypes,
            epEnabled = b("epEnabled", d.epEnabled), epPower = f("epPower", d.epPower),
            epSweep = f("epSweep", d.epSweep), epSub = f("epSub", d.epSub).let { if (it == 0.7f) 0.78f else it }, epSubOct = i("epSubOct", d.epSubOct),
            epWave = f("epWave", d.epWave).let { if (it == 0.25f) 0.12f else it }, epFloor = f("epFloor", d.epFloor).let { if (it == 22f) 10f else it.coerceIn(8f, 40f) }, epHarm = f("epHarm", d.epHarm),
            epChar = f("epChar", d.epChar), epDrive = f("epDrive", d.epDrive), epCeil = f("epCeil", d.epCeil),
            epPunch = f("epPunch", d.epPunch).let { if (it == 0.5f) 0.38f else it },
            epBody = f("epBody", d.epBody).let { if (it == 0.5f) 0.72f else it },
            epDens = f("epDens", d.epDens).let { if (it == 0.4f) 0.48f else it },
            epClean = f("epClean", d.epClean), epHead = f("epHead", d.epHead),
            wideEnabled = b("wideEnabled", d.wideEnabled), wideAmount = f("wideAmount", d.wideAmount),
            surEnabled = b("surEnabled", d.surEnabled), surMode = i("surMode", d.surMode),
            surAmount = f("surAmount", d.surAmount), surAmbience = f("surAmbience", d.surAmbience),
            surSpeed = f("surSpeed", d.surSpeed),
            concertEnabled = b("concertEnabled", d.concertEnabled), concertRow = f("concertRow", d.concertRow),
            concertRoom = f("concertRoom", d.concertRoom), concertCrowd = f("concertCrowd", d.concertCrowd)
        )
    }
}
