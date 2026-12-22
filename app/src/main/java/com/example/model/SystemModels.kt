package com.example.model

enum class AppTab {
    DASHBOARD,
    MONITOR,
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

data class CleanItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val sizeBytes: Long,
    val isDirectory: Boolean = false,
    val isCache: Boolean = false
)

enum class CleanItemCategory {
    CACHE,
    JUNK,
    APK,
    RESIDUAL
}

data class SafCategoryBucket(
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val docUris: List<String> = emptyList(),
    val sampleNames: List<String> = emptyList(),
    val items: List<CleanItem> = emptyList()
)

data class SafScanSummary(
    val treeUri: String,
    val folderName: String,
    val junkBucket: SafCategoryBucket = SafCategoryBucket(),
    val apkBucket: SafCategoryBucket = SafCategoryBucket(),
    val residualBucket: SafCategoryBucket = SafCategoryBucket()
) {
    val junkFileCount: Int
        get() = junkBucket.fileCount + apkBucket.fileCount + residualBucket.fileCount
    val junkBytes: Long
        get() = junkBucket.totalBytes + apkBucket.totalBytes + residualBucket.totalBytes
}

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
    val cacheItems: List<CleanItem> = emptyList(),

    val cpuCores: Int = 1,
    val cpuUsagePercent: Int = 0,
    val cpuSource: CpuReadSource = CpuReadSource.PROCESS_ESTIMATE,
    val cpuFreqMhz: Int? = null,
    val cpuMaxFreqMhz: Int? = null,

    val batteryTempCelsius: Float? = null,
    val thermalLevel: ThermalLevel = ThermalLevel.UNKNOWN,
    val battery: BatteryTelemetry = BatteryTelemetry(),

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
    val includeAppCache: Boolean = false,
    val includeSafJunk: Boolean = false,
    val includeSafApk: Boolean = false,
    val includeSafResidual: Boolean = false,
    val includeRamBoost: Boolean = false,
    val includeCpuOptimize: Boolean = false,
    val excludedItemIds: Set<String> = emptySet()
) {
    fun isItemSelected(categoryChecked: Boolean, itemId: String): Boolean =
        categoryChecked && itemId !in excludedItemIds

    val anySafSelected: Boolean
        get() = includeSafJunk || includeSafApk || includeSafResidual

    val anyStorageSelected: Boolean
        get() = includeAppCache || anySafSelected

    val storageSelectedCount: Int
        get() = listOf(includeAppCache, includeSafJunk, includeSafApk, includeSafResidual).count { it }

    val selectedCount: Int
        get() = listOf(
            includeAppCache,
            includeSafJunk,
            includeSafApk,
            includeSafResidual,
            includeRamBoost,
            includeCpuOptimize
        ).count { it }
}

data class CleanResult(
    val bytesFreed: Long,
    val filesDeleted: Int,
    val ramDeltaBytes: Long,
    val ramBeforeAvailBytes: Long,
    val ramAfterAvailBytes: Long,
    val didCleanStorage: Boolean,
    val didBoostRam: Boolean,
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
    val smartAlertsEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val lastCleanTimestampMs: Long = 0L,
    val totalFreedBytes: Long = 0L,
    val selectedSafUri: String? = null,
    val history: List<CleanHistoryEntry> = emptyList()
)

enum class BatteryChargeStatus {
    CHARGING,
    DISCHARGING,
    FULL,
    NOT_CHARGING,
    UNKNOWN
}

enum class BatteryPowerSource {
    AC,
    USB,
    WIRELESS,
    DOCK,
    BATTERY,
    UNKNOWN
}

enum class BatteryHealthState {
    GOOD,
    OVERHEAT,
    DEAD,
    OVER_VOLTAGE,
    FAILURE,
    COLD,
    UNKNOWN
}

data class BatteryTelemetry(
    val levelPercent: Int = 0,
    val status: BatteryChargeStatus = BatteryChargeStatus.UNKNOWN,
    val powerSource: BatteryPowerSource = BatteryPowerSource.UNKNOWN,
    val health: BatteryHealthState = BatteryHealthState.UNKNOWN,
    val temperatureCelsius: Float? = null,
    val voltageMv: Int? = null,
    val currentNowMa: Int? = null,
    val currentAverageMa: Int? = null,
    val powerWatts: Float? = null,
    val chargeCounterMah: Int? = null,
    val maxDesignCapacityMah: Int? = null,
    val estimatedFullCapacityMah: Int? = null,
    val estimatedHealthPercent: Int? = null,
    val capacitySourceLabel: String = "",
    val technology: String = "",
    val isCharging: Boolean = false
)

enum class ChargeChartMode {
    CURRENT_MA,
    POWER_W
}

data class MetricSample(
    val timestampMs: Long,
    val ramPercent: Float,
    val tempCelsius: Float?,
    val currentMa: Int?,
    val voltageMv: Int?,
    val powerWatts: Float? = null
)

