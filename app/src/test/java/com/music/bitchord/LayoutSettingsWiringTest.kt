package com.music.bitchord

import android.content.SharedPreferences
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.NowPlayingLayout
import com.music.bitchord.data.settings.PlayerTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutSettingsWiringTest {

    private class MemoryPrefs : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { map.clear() }
            override fun commit(): Boolean {
                map.putAll(pending)
                return true
            }
            override fun apply() {
                map.putAll(pending)
            }
        }
    }

    @Test
    fun `applyNowPlayingLayoutSettings updates effectiveSpotifyCanvasAutoHide live`() {
        val prefsField = AppSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }
        val prevPrefs = runCatching { prefsField.get(AppSettings) }.getOrNull()
        val prevLayout = AppSettings.nowPlayingLayout.value
        val prevAutoHide = AppSettings.spotifyCanvasAutoHide.value
        val prevEffective = AppSettings.effectiveSpotifyCanvasAutoHide.value
        val prevDisable = AppSettings.disableSpotifyCanvas.value
        val prevFullBleed = AppSettings.fullBleedArtwork.value
        val prevTheme = AppSettings.playerTheme.value
        val prevCellular = AppSettings.canvasOverCellular.value
        try {
            prefsField.set(AppSettings, MemoryPrefs())
            AppSettings.disableSpotifyCanvas.value = false

            AppSettings.applyNowPlayingLayoutSettings(
                layout = NowPlayingLayout.DEFAULT,
                defaultHideVolume = false,
                vinylHideVolume = false,
                posterHideVolume = false,
                fullBleed = true,
                theme = PlayerTheme.DEFAULT,
                coverOverCellular = false,
                canvasAutoHide = false,
            )
            assertFalse(AppSettings.spotifyCanvasAutoHide.value)
            assertFalse(AppSettings.effectiveSpotifyCanvasAutoHide.value)

            AppSettings.applyNowPlayingLayoutSettings(
                layout = NowPlayingLayout.DEFAULT,
                defaultHideVolume = false,
                vinylHideVolume = false,
                posterHideVolume = false,
                fullBleed = true,
                theme = PlayerTheme.DEFAULT,
                coverOverCellular = false,
                canvasAutoHide = true,
            )
            assertTrue(AppSettings.spotifyCanvasAutoHide.value)
            assertTrue(AppSettings.effectiveSpotifyCanvasAutoHide.value)
        } finally {
            if (prevPrefs != null) prefsField.set(AppSettings, prevPrefs)
            AppSettings.nowPlayingLayout.value = prevLayout
            AppSettings.spotifyCanvasAutoHide.value = prevAutoHide
            AppSettings.effectiveSpotifyCanvasAutoHide.value = prevEffective
            AppSettings.disableSpotifyCanvas.value = prevDisable
            AppSettings.fullBleedArtwork.value = prevFullBleed
            AppSettings.playerTheme.value = prevTheme
            AppSettings.canvasOverCellular.value = prevCellular
        }
    }
}
