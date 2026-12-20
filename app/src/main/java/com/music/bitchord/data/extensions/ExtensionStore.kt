package com.music.bitchord.data.extensions

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent registry for installed Mornye extensions and per-extension refusal reports.
 */
object ExtensionStore {
    private const val PREFS_NAME = "mornye_extensions"
    private const val KEY_INSTALLED = "installed_json"

    private var prefs: SharedPreferences? = null

    private val _installed = MutableStateFlow<List<InstalledExtension>>(emptyList())
    val installed: StateFlow<List<InstalledExtension>> = _installed.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _installed.value = load(p.getString(KEY_INSTALLED, null))
    }

    fun install(manifest: ExtensionManifest) {
        val current = _installed.value.filterNot { it.manifest.id == manifest.id }
        _installed.value = current + InstalledExtension(manifest = manifest, enabled = true)
        persist()
    }

    fun uninstall(id: String) {
        _installed.value = _installed.value.filterNot { it.manifest.id == id }
        persist()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        _installed.value = _installed.value.map {
            if (it.manifest.id == id) it.copy(enabled = enabled) else it
        }
        persist()
    }

    fun reportRefusal(id: String, reason: String) {
        _installed.value = _installed.value.map {
            if (it.manifest.id == id) it.copy(lastRefusalReason = reason) else it
        }
        persist()
    }

    private fun persist() {
        val p = prefs ?: return
        val array = JSONArray()
        for (ext in _installed.value) {
            val caps = JSONObject()
                .put("source", ext.manifest.capabilities.source)
                .put("lyrics", ext.manifest.capabilities.lyrics)
                .put("lossless", ext.manifest.capabilities.lossless)
                .put("hiRes", ext.manifest.capabilities.hiRes)
                .put("atmos", ext.manifest.capabilities.atmos)
            val manifest = JSONObject()
                .put("id", ext.manifest.id)
                .put("name", ext.manifest.name)
                .put("version", ext.manifest.version)
                .put("description", ext.manifest.description)
                .put("author", ext.manifest.author)
                .put("verificationUrl", ext.manifest.verificationUrl ?: JSONObject.NULL)
                .put("capabilities", caps)
            array.put(
                JSONObject()
                    .put("manifest", manifest)
                    .put("enabled", ext.enabled)
                    .put("lastRefusalReason", ext.lastRefusalReason ?: JSONObject.NULL),
            )
        }
        p.edit().putString(KEY_INSTALLED, array.toString()).apply()
    }

    private fun load(raw: String?): List<InstalledExtension> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val m = obj.optJSONObject("manifest") ?: continue
                    val c = m.optJSONObject("capabilities") ?: JSONObject()
                    add(
                        InstalledExtension(
                            manifest = ExtensionManifest(
                                id = m.optString("id"),
                                name = m.optString("name"),
                                version = m.optString("version"),
                                description = m.optString("description"),
                                author = m.optString("author"),
                                verificationUrl = m.optString("verificationUrl").ifBlank { null },
                                capabilities = ExtensionCapabilities(
                                    source = c.optBoolean("source"),
                                    lyrics = c.optBoolean("lyrics"),
                                    lossless = c.optBoolean("lossless"),
                                    hiRes = c.optBoolean("hiRes"),
                                    atmos = c.optBoolean("atmos"),
                                ),
                            ),
                            enabled = obj.optBoolean("enabled", true),
                            lastRefusalReason = obj.optString("lastRefusalReason").ifBlank { null },
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
