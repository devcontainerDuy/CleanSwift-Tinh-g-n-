package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AppPreferences
import com.example.model.CleanHistoryEntry
import com.example.model.ThemeMode

class SystemPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(defaultLowRam: Boolean): AppPreferences {
        val themeStr = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
        val theme = runCatching { ThemeMode.valueOf(themeStr ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)

        val ultraLite = if (prefs.contains(KEY_ULTRA_LITE)) {
            prefs.getBoolean(KEY_ULTRA_LITE, defaultLowRam)
        } else {
            defaultLowRam
        }

        return AppPreferences(
            ultraLiteMode = ultraLite,
            autoTrimCacheOnLaunch = prefs.getBoolean(KEY_AUTO_TRIM, true),
            smartAlertsEnabled = prefs.getBoolean(KEY_SMART_ALERTS, false),
            themeMode = theme,
            lastCleanTimestampMs = prefs.getLong(KEY_LAST_CLEAN, 0L),
            totalFreedBytes = prefs.getLong(KEY_TOTAL_FREED, 0L),
            selectedSafUri = prefs.getString(KEY_SAF_URI, null),
            history = decodeHistory(prefs.getString(KEY_HISTORY, ""))
        )
    }

    fun setUltraLiteMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ULTRA_LITE, enabled).apply()
    }

    fun setAutoTrimOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_TRIM, enabled).apply()
    }

    fun setSmartAlertsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_ALERTS, enabled).apply()
    }

    fun getLastAlertTimestampMs(): Long = prefs.getLong(KEY_LAST_ALERT_TS, 0L)

    fun setLastAlertTimestampMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_LAST_ALERT_TS, timestampMs).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setSafUri(uriString: String?) {
        val editor = prefs.edit()
        if (uriString.isNullOrBlank()) {
            editor.remove(KEY_SAF_URI)
        } else {
            editor.putString(KEY_SAF_URI, uriString)
        }
        editor.apply()
    }

    fun recordClean(entry: CleanHistoryEntry, currentTotalFreed: Long): Pair<Long, List<CleanHistoryEntry>> {
        val newTotal = (currentTotalFreed + entry.bytesFreed + entry.ramDeltaBytes.coerceAtLeast(0L))
        val updatedHistory = (listOf(entry) + decodeHistory(prefs.getString(KEY_HISTORY, "")))
            .take(MAX_HISTORY_ITEMS)
        prefs.edit()
            .putLong(KEY_LAST_CLEAN, entry.timestampMs)
            .putLong(KEY_TOTAL_FREED, newTotal)
            .putString(KEY_HISTORY, encodeHistory(updatedHistory))
            .apply()
        return newTotal to updatedHistory
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun encodeHistory(list: List<CleanHistoryEntry>): String {
        return list.joinToString(ENTRY_SEP) { entry ->
            val safeLabel = entry.typeLabel.replace(FIELD_SEP, " ").replace(ENTRY_SEP, " ")
            "${entry.timestampMs}$FIELD_SEP$safeLabel$FIELD_SEP${entry.bytesFreed}$FIELD_SEP${entry.ramDeltaBytes}"
        }
    }

    private fun decodeHistory(raw: String?): List<CleanHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(ENTRY_SEP).mapNotNull { chunk ->
            val parts = chunk.split(FIELD_SEP)
            if (parts.size < 4) return@mapNotNull null
            val ts = parts[0].toLongOrNull() ?: return@mapNotNull null
            val label = parts[1]
            val bytes = parts[2].toLongOrNull() ?: 0L
            val ram = parts[3].toLongOrNull() ?: 0L
            CleanHistoryEntry(ts, label, bytes, ram)
        }
    }

    companion object {
        private const val PREFS_NAME = "tinh_gon_prefs"
        private const val KEY_ULTRA_LITE = "ultra_lite_mode"
        private const val KEY_AUTO_TRIM = "auto_trim_cache"
        private const val KEY_SMART_ALERTS = "smart_alerts_enabled"
        private const val KEY_LAST_ALERT_TS = "last_alert_ts"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_LAST_CLEAN = "last_clean_ts"
        private const val KEY_TOTAL_FREED = "total_freed_bytes"
        private const val KEY_SAF_URI = "selected_saf_uri"
        private const val KEY_HISTORY = "clean_history"
        private const val ENTRY_SEP = "\n"
        private const val FIELD_SEP = "|"
        private const val MAX_HISTORY_ITEMS = 12
    }
}
