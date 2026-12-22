package com.example.model

enum class AppTab {
    DASHBOARD,
    CLEAN,
    SETTINGS
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class ThermalLevel {
    COOL,
    NORMAL,
    WARM,
    HOT,
    UNKNOWN
}

enum class CpuReadSource(val labelVi: String) {
    PROC_STAT("Nhân Linux (/proc/stat)"),
    CPU_FREQ("Xung nhịp CPU (cpufreq)"),
    PROCESS_ESTIMATE("Tải tiến trình thực tế")
}

data class SafScanSummary(
    val treeUri: String,
    val folderName: String,
    val junkFileCount: Int,
    val junkBytes: Long,
    val junkDocUris: List<String>
)

data class SystemSnapshot(
    val totalRamBytes: Long = 0L,
    val availableRamBytes: Long = 0L,
    val isSystemLowRamFlag: Boolean = false,
    val isLowRamDevice: Boolean = false,
    val lowRamThresholdBytes: Long = 0L,
    val appRamBytes: Long = 0L,

    val totalStorageBytes: Long = 0L,
    val availableStorageBytes: Long = 0L,
    val appCacheBytes: Long = 0L,
    val appCacheFileCount: Int = 0,

    val cpuCores: Int = 1,
    val cpuUsagePercent: Int = 0,
    val cpuSource: CpuReadSource = CpuReadSource.PROCESS_ESTIMATE,
    val cpuFreqMhz: Int? = null,
    val cpuMaxFreqMhz: Int? = null,

    val batteryTempCelsius: Float? = null,
    val thermalLevel: ThermalLevel = ThermalLevel.UNKNOWN,

    val deviceModel: String = "",
    val androidVersionLabel: String = "",
    val safSummary: SafScanSummary? = null,

    val healthScore: Int = 85,
    val timestampMs: Long = 0L
) {
    val usedRamBytes: Long get() = (totalRamBytes - availableRamBytes).coerceAtLeast(0L)
    val ramUsedFraction: Float
        get() = if (totalRamBytes > 0L) (usedRamBytes.toFloat() / totalRamBytes).coerceIn(0f, 1f) else 0f

    val usedStorageBytes: Long get() = (totalStorageBytes - availableStorageBytes).coerceAtLeast(0L)
    val storageUsedFraction: Float
        get() = if (totalStorageBytes > 0L) (usedStorageBytes.toFloat() / totalStorageBytes).coerceIn(0f, 1f) else 0f

    val totalCleanableBytes: Long
        get() = appCacheBytes + (safSummary?.junkBytes ?: 0L)
}

data class CleanSelection(
    val includeAppCache: Boolean = true,
    val includeSafJunk: Boolean = true,
    val includeRamBoost: Boolean = true,
    val includeCpuOptimize: Boolean = true
) {
    val selectedCount: Int
        get() = listOf(includeAppCache, includeSafJunk, includeRamBoost, includeCpuOptimize).count { it }
}

data class CleanResult(
    val bytesFreed: Long,
    val filesDeleted: Int,
    val ramDeltaBytes: Long,
    val ramBeforeAvailBytes: Long,
    val ramAfterAvailBytes: Long,
    val cpuOptimized: Boolean,
    val tempAfterCelsius: Float?,
    val thermalAfter: ThermalLevel,
    val summaryNoteVi: String,
    val timestampMs: Long
)

data class CleanHistoryEntry(
    val timestampMs: Long,
    val typeLabel: String,
    val bytesFreed: Long,
    val ramDeltaBytes: Long
)

data class AppPreferences(
    val ultraLiteMode: Boolean = false,
    val autoTrimCacheOnLaunch: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val lastCleanTimestampMs: Long = 0L,
    val totalFreedBytes: Long = 0L,
    val selectedSafUri: String? = null,
    val history: List<CleanHistoryEntry> = emptyList()
)
