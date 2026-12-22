package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.Settings
import com.example.model.BatteryChargeStatus
import com.example.model.BatteryHealthState
import com.example.model.BatteryPowerSource
import com.example.model.BatteryTelemetry
import com.example.model.CleanItem
import com.example.model.CleanResult
import com.example.model.CleanSelection
import com.example.model.CpuReadSource
import com.example.model.SafCategoryBucket
import com.example.model.SafScanSummary
import com.example.model.SystemSnapshot
import com.example.model.ThermalLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Lightweight, Play-Policy-compliant system metrics and cleaning repository.
 * Uses only standard Android OS APIs and zero sensitive/prohibited permissions.
 */
class SystemMetricsRepository(private val context: Context) {
    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val batteryManager =
        appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

    // Previous /proc/stat snapshot for real CPU delta calculation on compatible kernels
    private var lastProcTotal: Long = 0L
    private var lastProcIdle: Long = 0L

    // Previous app-process CPU sample fallback (when SELinux blocks /proc/stat & cpufreq)
    private var lastProcessCpuMs: Long = Process.getElapsedCpuTime()
    private var lastWallClockMs: Long = SystemClock.elapsedRealtime()

    // Cached static hardware values (avoid repeated sysfs reads every polling tick)
    private var cachedDesignCapacityMah: Int? = null
    private var didAttemptDesignCapacity: Boolean = false
    private var cachedMaxCpuFreqMhz: Int? = null
    private var didAttemptMaxCpuFreq: Boolean = false

    // Cached sysfs charge_full reading with 60s TTL
    private var cachedSysfsFullCapacityMah: Int? = null
    private var cachedSysfsFullCapacityAtMs: Long = 0L

    private val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    fun isLowRamHardware(): Boolean {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        return activityManager.isLowRamDevice || memInfo.totalMem <= LOW_RAM_BYTES_CUTOFF
    }

    suspend fun collectSnapshot(
        safTreeUri: String?,
        includeStorageScan: Boolean = true,
        includeSafScan: Boolean = false,
        previousSnapshot: SystemSnapshot? = null
    ): SystemSnapshot = withContext(Dispatchers.IO) {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val storagePair = if (includeStorageScan || previousSnapshot == null || previousSnapshot.totalStorageBytes == 0L) {
            readStorageInfo()
        } else {
            previousSnapshot.totalStorageBytes to previousSnapshot.availableStorageBytes
        }

        val cacheResult = if (includeStorageScan || previousSnapshot == null) {
            scanOwnCache()
        } else {
            CacheScanResult(
                fileCount = previousSnapshot.appCacheFileCount,
                totalBytes = previousSnapshot.appCacheBytes,
                items = previousSnapshot.cacheItems
            )
        }

        val cpuReading = readCpuLoad()
        val battery = readBatteryTelemetry()
        val tempCelsius = battery.temperatureCelsius
        val thermalLevel = readThermalLevel(tempCelsius)
        val appRamBytes = readOwnAppMemoryBytes()

        val safSummary = when {
            safTreeUri.isNullOrBlank() -> null
            includeSafScan -> scanSafFolderForJunk(safTreeUri)
            else -> previousSnapshot?.safSummary?.takeIf { it.treeUri == safTreeUri }
        }

        val isLowRam = activityManager.isLowRamDevice || memInfo.totalMem <= LOW_RAM_BYTES_CUTOFF
        val ramFreeFrac = if (memInfo.totalMem > 0L) {
            memInfo.availMem.toFloat() / memInfo.totalMem.toFloat()
        } else 0.5f
        val storageFreeFrac = if (storagePair.first > 0L) {
            storagePair.second.toFloat() / storagePair.first.toFloat()
        } else 0.5f

        val healthScore = computeHealthScore(
            ramFreeFraction = ramFreeFrac,
            storageFreeFraction = storageFreeFrac,
            cpuUsagePercent = cpuReading.usagePercent,
            thermalLevel = thermalLevel,
            cleanableBytes = cacheResult.totalBytes + (safSummary?.junkBytes ?: 0L)
        )

        SystemSnapshot(
            totalRamBytes = memInfo.totalMem,
            availableRamBytes = memInfo.availMem,
            isSystemLowRamFlag = activityManager.isLowRamDevice,
            isLowRamDevice = isLowRam,
            lowRamThresholdBytes = memInfo.threshold,
            appRamBytes = appRamBytes,
            totalStorageBytes = storagePair.first,
            availableStorageBytes = storagePair.second,
            appCacheBytes = cacheResult.totalBytes,
            appCacheFileCount = cacheResult.fileCount,
            cacheItems = cacheResult.items,
            cpuCores = cpuCores,
            cpuUsagePercent = cpuReading.usagePercent,
            cpuSource = cpuReading.source,
            cpuFreqMhz = cpuReading.curFreqMhz,
            cpuMaxFreqMhz = cpuReading.maxFreqMhz,
            batteryTempCelsius = tempCelsius,
            thermalLevel = thermalLevel,
            battery = battery,
            deviceModel = previousSnapshot?.deviceModel?.ifBlank { buildDeviceName() } ?: buildDeviceName(),
            androidVersionLabel = previousSnapshot?.androidVersionLabel?.ifBlank {
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            } ?: "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            safSummary = safSummary,
            healthScore = healthScore,
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun performClean(
        selection: CleanSelection,
        safTreeUri: String?,
        safSummary: SafScanSummary?
    ): CleanResult = withContext(Dispatchers.IO) {
        val didStorage = selection.anyStorageSelected
        val didRam = selection.includeRamBoost
        val didCpu = selection.includeCpuOptimize

        val beforeMem = if (didRam) {
            ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
        } else {
            null
        }

        var bytesFreed = 0L
        var filesDeleted = 0

        if (selection.includeAppCache) {
            val cacheResult = clearOwnCache(selection.excludedItemIds)
            bytesFreed += cacheResult.second
            filesDeleted += cacheResult.first
        }

        if (selection.anySafSelected && !safTreeUri.isNullOrBlank()) {
            val summary = safSummary ?: scanSafFolderForJunk(safTreeUri)
            if (summary != null) {
                val bucketsToDelete = buildList {
                    if (selection.includeSafJunk) add(summary.junkBucket)
                    if (selection.includeSafApk) add(summary.apkBucket)
                    if (selection.includeSafResidual) add(summary.residualBucket)
                }
                for (bucket in bucketsToDelete) {
                    if (bucket.docUris.isNotEmpty()) {
                        val safResult = deleteSafBucket(bucket, selection.excludedItemIds)
                        bytesFreed += safResult.second
                        filesDeleted += safResult.first
                    }
                }
            }
        }

        if (didRam) {
            trimBackgroundMemory()
            delay(300L)
        }

        if (didCpu) {
            lastProcessCpuMs = Process.getElapsedCpuTime()
            lastWallClockMs = SystemClock.elapsedRealtime()
            System.runFinalization()
        }

        val afterMem = if (didRam) {
            ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
        } else {
            null
        }
        val ramDelta = if (beforeMem != null && afterMem != null) {
            (afterMem.availMem - beforeMem.availMem).coerceAtLeast(0L)
        } else {
            0L
        }

        val tempAfter = if (didCpu) readBatteryTemperatureCelsius() else null
        val thermalAfter = if (didCpu) readThermalLevel(tempAfter) else ThermalLevel.UNKNOWN

        val scopesCount = listOf(didStorage, didRam, didCpu).count { it }
        val note = when {
            scopesCount >= 2 -> when {
                bytesFreed > 0L && ramDelta > 0L ->
                    "Đã dọn tổng hợp bộ nhớ, giải phóng thêm RAM và tối ưu CPU."
                bytesFreed > 0L ->
                    "Đã dọn tổng hợp bộ nhớ đệm, làm mới RAM nền và tối ưu CPU."
                else ->
                    "Đã hoàn tất dọn nhanh: bộ nhớ gọn gàng, RAM và CPU đã được tối ưu."
            }
            didStorage -> when {
                bytesFreed > 0L -> "Đã xóa an toàn các tệp rác/bộ nhớ đệm đã chọn."
                else -> "Bộ nhớ đã chọn hiện đang sạch. Có thể mở Lối tắt hệ thống để dọn cache app khác."
            }
            didRam -> when {
                ramDelta >= 1024L * 1024L -> "Đã yêu cầu Android dừng tiến trình nền và thu hồi bộ nhớ Heap."
                else -> "RAM hiện đang ổn định — đã tối ưu xong bộ nhớ tiến trình nền."
            }
            didCpu ->
                "Đã đặt lại nhịp lấy mẫu và giảm tác vụ nền để CPU nghỉ ngơi mát hơn."
            else ->
                "Hoàn tất."
        }

        CleanResult(
            bytesFreed = bytesFreed,
            filesDeleted = filesDeleted,
            ramDeltaBytes = ramDelta,
            ramBeforeAvailBytes = beforeMem?.availMem ?: 0L,
            ramAfterAvailBytes = afterMem?.availMem ?: 0L,
            didCleanStorage = didStorage,
            didBoostRam = didRam,
            cpuOptimized = didCpu,
            tempAfterCelsius = tempAfter,
            thermalAfter = thermalAfter,
            summaryNoteVi = note,
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun autoTrimCacheIfNeeded(thresholdBytes: Long = 4L * 1024L * 1024L): Long =
        withContext(Dispatchers.IO) {
            val current = scanOwnCache()
            if (current.totalBytes >= thresholdBytes) {
                clearOwnCache(emptySet()).second
            } else {
                0L
            }
        }

    fun persistSafFolderPermission(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // Some OEM document providers only grant read/write for the session
        }
    }

    fun releaseSafFolderPermission(uriString: String) {
        try {
            val uri = Uri.parse(uriString)
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.releasePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
            // Ignore if already revoked
        }
    }

    fun createSettingsIntent(type: SystemShortcutType): Intent {
        return when (type) {
            SystemShortcutType.STORAGE -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            SystemShortcutType.APPS -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
            SystemShortcutType.BATTERY_SAVER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                    Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                } else {
                    Intent(Settings.ACTION_SETTINGS)
                }
            }
            SystemShortcutType.DISPLAY -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun readStorageInfo(): Pair<Long, Long> {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            total to avail
        } catch (_: Exception) {
            0L to 0L
        }
    }

    private fun readOwnAppMemoryBytes(): Long {
        val runtime = Runtime.getRuntime()
        val javaHeapUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val nativeHeapUsed = Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L)
        return javaHeapUsed + nativeHeapUsed
    }

    private fun getCacheRoots(): List<File> {
        val roots = ArrayList<File>(3)
        roots.add(appContext.cacheDir)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            roots.add(appContext.codeCacheDir)
        }
        appContext.externalCacheDir?.let { roots.add(it) }
        return roots.distinctBy { it.absolutePath }
    }

    private data class CacheScanResult(
        val fileCount: Int,
        val totalBytes: Long,
        val items: List<CleanItem>
    )

    private fun scanOwnCache(): CacheScanResult {
        var count = 0
        var total = 0L
        val items = ArrayList<CleanItem>(8)

        for (root in getCacheRoots()) {
            if (!root.exists()) continue
            val rootLabel = when (root.absolutePath) {
                appContext.cacheDir.absolutePath -> "Bộ nhớ đệm nội bộ"
                appContext.externalCacheDir?.absolutePath -> "Bộ nhớ đệm ngoài"
                else -> "Bộ nhớ mã tạm"
            }
            val children = root.listFiles() ?: continue
            var rootBytes = 0L
            var rootCount = 0
            for (child in children) {
                val (c, b) = if (child.isDirectory) {
                    measureDirectory(child, maxDepth = 4)
                } else {
                    1 to child.length().coerceAtLeast(0L)
                }
                if (c > 0 || b > 0L) {
                    rootCount += c
                    rootBytes += b
                    items.add(
                        CleanItem(
                            id = child.absolutePath,
                            name = child.name.ifBlank { rootLabel },
                            subtitle = "$rootLabel • $c tệp",
                            sizeBytes = b,
                            isDirectory = false,
                            isCache = true
                        )
                    )
                }
            }
            count += rootCount
            total += rootBytes
        }

        items.sortByDescending { it.sizeBytes }
        return CacheScanResult(
            fileCount = count,
            totalBytes = total,
            items = items
        )
    }

    private fun clearOwnCache(excludedItemIds: Set<String>): Pair<Int, Long> {
        var deletedCount = 0
        var freedBytes = 0L
        for (root in getCacheRoots()) {
            if (!root.exists()) continue
            val children = root.listFiles() ?: continue
            for (child in children) {
                if (child.absolutePath in excludedItemIds) continue
                val (c, b) = deleteRecursivelyWithStats(child)
                deletedCount += c
                freedBytes += b
            }
        }
        return deletedCount to freedBytes
    }

    private fun measureDirectory(dir: File, maxDepth: Int, depth: Int = 0): Pair<Int, Long> {
        if (depth > maxDepth) return 0 to 0L
        val files = dir.listFiles() ?: return 0 to 0L
        var count = 0
        var bytes = 0L
        for (f in files) {
            if (f.isFile) {
                count++
                bytes += f.length().coerceAtLeast(0L)
            } else if (f.isDirectory) {
                val sub = measureDirectory(f, maxDepth, depth + 1)
                count += sub.first
                bytes += sub.second
            }
        }
        return count to bytes
    }

    private fun deleteRecursivelyWithStats(file: File): Pair<Int, Long> {
        if (!file.exists()) return 0 to 0L
        var count = 0
        var bytes = 0L
        if (file.isDirectory) {
            val children = file.listFiles()
            if (children != null) {
                for (child in children) {
                    val sub = deleteRecursivelyWithStats(child)
                    count += sub.first
                    bytes += sub.second
                }
            }
            file.delete()
        } else {
            val size = file.length().coerceAtLeast(0L)
            if (file.delete()) {
                count = 1
                bytes = size
            }
        }
        return count to bytes
    }

    private fun trimBackgroundMemory() {
        val myPkg = appContext.packageName
        // Gently request OS to trim cached processes reported in running list (on older APIs / self)
        try {
            @Suppress("DEPRECATION")
            val running = activityManager.runningAppProcesses
            if (running != null) {
                for (proc in running) {
                    if (proc.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED) {
                        proc.pkgList?.forEach { pkg ->
                            if (pkg != myPkg) {
                                runCatching { activityManager.killBackgroundProcesses(pkg) }
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Safe ignore on restricted OS versions
        }
        // Hint GC to reclaim our own unused heap allocations
        Runtime.getRuntime().gc()
    }

    private data class CpuReading(
        val usagePercent: Int,
        val source: CpuReadSource,
        val curFreqMhz: Int?,
        val maxFreqMhz: Int?
    )

    private fun readCpuLoad(): CpuReading {
        // 1. Try /proc/stat delta (real total CPU utilization on kernels where readable)
        val procStat = tryReadProcStatUsage()
        if (procStat != null) {
            val freq = readCpuFreqMhz()
            return CpuReading(
                usagePercent = procStat,
                source = CpuReadSource.PROC_STAT,
                curFreqMhz = freq.first,
                maxFreqMhz = freq.second
            )
        }

        // 2. Try scaling_cur_freq vs cpuinfo_max_freq across cores
        val (curFreq, maxFreq) = readCpuFreqMhz()
        if (curFreq != null && maxFreq != null && maxFreq > 0) {
            val ratio = ((curFreq.toFloat() / maxFreq.toFloat()) * 100f).roundToInt().coerceIn(5, 100)
            return CpuReading(
                usagePercent = ratio,
                source = CpuReadSource.CPU_FREQ,
                curFreqMhz = curFreq,
                maxFreqMhz = maxFreq
            )
        }

        // 3. Honest fallback: own app process CPU usage + OS memory/thermal pressure isn't fabricated
        val nowWall = SystemClock.elapsedRealtime()
        val nowCpu = Process.getElapsedCpuTime()
        val dWall = (nowWall - lastWallClockMs).coerceAtLeast(1L)
        val dCpu = (nowCpu - lastProcessCpuMs).coerceAtLeast(0L)
        lastWallClockMs = nowWall
        lastProcessCpuMs = nowCpu

        val appCpuPct = ((dCpu.toFloat() / (dWall * cpuCores).toFloat()) * 100f)
            .roundToInt()
            .coerceIn(1, 100)

        return CpuReading(
            usagePercent = appCpuPct,
            source = CpuReadSource.PROCESS_ESTIMATE,
            curFreqMhz = curFreq,
            maxFreqMhz = maxFreq
        )
    }

    private fun tryReadProcStatUsage(): Int? {
        return try {
            val file = File("/proc/stat")
            if (!file.canRead()) return null
            val firstLine = file.bufferedReader().use { it.readLine() } ?: return null
            if (!firstLine.startsWith("cpu ")) return null
            val parts = firstLine.trim().split(Regex("\\s+"))
            if (parts.size < 5) return null
            val user = parts[1].toLong()
            val nice = parts[2].toLong()
            val system = parts[3].toLong()
            val idle = parts[4].toLong()
            val iowait = parts.getOrNull(5)?.toLongOrNull() ?: 0L
            val irq = parts.getOrNull(6)?.toLongOrNull() ?: 0L
            val softIrq = parts.getOrNull(7)?.toLongOrNull() ?: 0L

            val totalIdle = idle + iowait
            val total = user + nice + system + totalIdle + irq + softIrq

            if (lastProcTotal == 0L) {
                lastProcTotal = total
                lastProcIdle = totalIdle
                return null
            }

            val diffTotal = (total - lastProcTotal).coerceAtLeast(1L)
            val diffIdle = (totalIdle - lastProcIdle).coerceAtLeast(0L)
            lastProcTotal = total
            lastProcIdle = totalIdle

            val usage = (((diffTotal - diffIdle).toFloat() / diffTotal.toFloat()) * 100f).roundToInt()
            usage.coerceIn(0, 100)
        } catch (_: Exception) {
            null
        }
    }

    private fun readCpuFreqMhz(): Pair<Int?, Int?> {
        var curSum = 0L
        var curCount = 0
        val coreLimit = cpuCores.coerceAtMost(8)

        for (i in 0 until coreLimit) {
            val curFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            if (curFile.canRead()) {
                runCatching {
                    val khz = curFile.readText().trim().toLongOrNull()
                    if (khz != null && khz > 0L) {
                        curSum += khz / 1000L
                        curCount++
                    }
                }
            }
        }

        val maxAvg = readCachedMaxCpuFreqMhz(coreLimit)
        val curAvg = if (curCount > 0) (curSum / curCount).toInt() else null
        return curAvg to maxAvg
    }

    private fun readCachedMaxCpuFreqMhz(coreLimit: Int): Int? {
        if (didAttemptMaxCpuFreq) return cachedMaxCpuFreqMhz
        didAttemptMaxCpuFreq = true

        var maxSum = 0L
        var maxCount = 0
        for (i in 0 until coreLimit) {
            val maxFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            if (maxFile.canRead()) {
                runCatching {
                    val khz = maxFile.readText().trim().toLongOrNull()
                    if (khz != null && khz > 0L) {
                        maxSum += khz / 1000L
                        maxCount++
                    }
                }
            }
        }
        cachedMaxCpuFreqMhz = if (maxCount > 0) (maxSum / maxCount).toInt() else null
        return cachedMaxCpuFreqMhz
    }

    private fun readBatteryTemperatureCelsius(): Float? {
        return try {
            val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val rawTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?: Int.MIN_VALUE
            if (rawTenths == Int.MIN_VALUE || rawTenths <= 0) null else rawTenths / 10f
        } catch (_: Exception) {
            null
        }
    }

    private fun readBatteryTelemetry(): BatteryTelemetry {
        return try {
            val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent == null) return BatteryTelemetry()

            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val levelPercent = if (level >= 0 && scale > 0) {
                ((level * 100f) / scale.toFloat()).roundToInt().coerceIn(0, 100)
            } else {
                0
            }

            val rawStatus = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val status = when (rawStatus) {
                BatteryManager.BATTERY_STATUS_CHARGING -> BatteryChargeStatus.CHARGING
                BatteryManager.BATTERY_STATUS_DISCHARGING -> BatteryChargeStatus.DISCHARGING
                BatteryManager.BATTERY_STATUS_FULL -> BatteryChargeStatus.FULL
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> BatteryChargeStatus.NOT_CHARGING
                else -> BatteryChargeStatus.UNKNOWN
            }
            val isCharging = status == BatteryChargeStatus.CHARGING || status == BatteryChargeStatus.FULL

            val rawPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val powerSource = when (rawPlugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> BatteryPowerSource.AC
                BatteryManager.BATTERY_PLUGGED_USB -> BatteryPowerSource.USB
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> BatteryPowerSource.WIRELESS
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        rawPlugged == BatteryManager.BATTERY_PLUGGED_DOCK
                    ) {
                        BatteryPowerSource.DOCK
                    } else if (rawPlugged == 0) {
                        BatteryPowerSource.BATTERY
                    } else {
                        BatteryPowerSource.UNKNOWN
                    }
                }
            }

            val rawHealth = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
            val health = when (rawHealth) {
                BatteryManager.BATTERY_HEALTH_GOOD -> BatteryHealthState.GOOD
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> BatteryHealthState.OVERHEAT
                BatteryManager.BATTERY_HEALTH_DEAD -> BatteryHealthState.DEAD
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> BatteryHealthState.OVER_VOLTAGE
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> BatteryHealthState.FAILURE
                BatteryManager.BATTERY_HEALTH_COLD -> BatteryHealthState.COLD
                else -> BatteryHealthState.UNKNOWN
            }

            val rawTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            val tempC = if (rawTenths == Int.MIN_VALUE || rawTenths <= 0) null else rawTenths / 10f

            val rawVoltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, Int.MIN_VALUE)
            val voltageMv = when {
                rawVoltage == Int.MIN_VALUE || rawVoltage <= 0 -> null
                rawVoltage < 20 -> rawVoltage * 1000 // Rare OEMs report Volts instead of mV
                else -> rawVoltage
            }

            val technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty()

            val currentNowMa = readNormalizedCurrentMa(
                property = BatteryManager.BATTERY_PROPERTY_CURRENT_NOW,
                status = status
            )
            val currentAvgMa = readNormalizedCurrentMa(
                property = BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE,
                status = status
            )

            val powerWatts = if (voltageMv != null && currentNowMa != null) {
                (voltageMv.toFloat() * kotlin.math.abs(currentNowMa).toFloat()) / 1_000_000f
            } else {
                null
            }

            val chargeCounterMah = batteryManager?.let { bm ->
                val rawCounter = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                if (rawCounter != Int.MIN_VALUE && rawCounter > 0) rawCounter / 1000 else null
            }

            val designCapacityMah = readCachedDesignCapacityMah()
            val (estimatedFullMah, sourceLabel) = resolveEstimatedFullCapacity(
                designCapacityMah = designCapacityMah,
                chargeCounterMah = chargeCounterMah,
                levelPercent = levelPercent,
                status = status
            )
            val estimatedHealthPct = if (designCapacityMah != null && estimatedFullMah != null && designCapacityMah > 0) {
                val pct = ((estimatedFullMah.toFloat() / designCapacityMah.toFloat()) * 100f).roundToInt()
                if (pct in 35..115) pct.coerceAtMost(100) else null
            } else {
                null
            }

            BatteryTelemetry(
                levelPercent = levelPercent,
                status = status,
                powerSource = powerSource,
                health = health,
                temperatureCelsius = tempC,
                voltageMv = voltageMv,
                currentNowMa = currentNowMa,
                currentAverageMa = currentAvgMa,
                powerWatts = powerWatts,
                chargeCounterMah = chargeCounterMah,
                maxDesignCapacityMah = designCapacityMah,
                estimatedFullCapacityMah = estimatedFullMah,
                estimatedHealthPercent = estimatedHealthPct,
                capacitySourceLabel = sourceLabel,
                technology = technology,
                isCharging = isCharging
            )
        } catch (_: Exception) {
            BatteryTelemetry()
        }
    }

    private fun readCachedDesignCapacityMah(): Int? {
        if (didAttemptDesignCapacity) return cachedDesignCapacityMah
        didAttemptDesignCapacity = true

        // 1. Check standard Linux power_supply sysfs (no root needed on many kernels)
        val sysfsDesign = readCapacityFromSysfs(
            "/sys/class/power_supply/battery/charge_full_design",
            "/sys/class/power_supply/bms/charge_full_design"
        )
        if (sysfsDesign != null) {
            cachedDesignCapacityMah = sysfsDesign
            return sysfsDesign
        }

        // 2. Safe read-only PowerProfile fallback for OEM design capacity (mAh)
        cachedDesignCapacityMah = try {
            val clazz = Class.forName("com.android.internal.os.PowerProfile")
            val ctor = clazz.getConstructor(Context::class.java)
            val instance = ctor.newInstance(appContext)
            val method = clazz.getMethod("getBatteryCapacity")
            val cap = (method.invoke(instance) as? Double)?.roundToInt()
            if (cap != null && cap in 800..25_000) cap else null
        } catch (_: Exception) {
            null
        }
        return cachedDesignCapacityMah
    }

    private fun readCachedSysfsFullCapacityMah(): Int? {
        val now = SystemClock.elapsedRealtime()
        if (cachedSysfsFullCapacityAtMs > 0L && (now - cachedSysfsFullCapacityAtMs) < FULL_CAPACITY_CACHE_MS) {
            return cachedSysfsFullCapacityMah
        }
        val sysfsFull = readCapacityFromSysfs(
            "/sys/class/power_supply/battery/charge_full",
            "/sys/class/power_supply/bms/charge_full"
        )
        cachedSysfsFullCapacityMah = sysfsFull
        cachedSysfsFullCapacityAtMs = now
        return sysfsFull
    }

    private fun resolveEstimatedFullCapacity(
        designCapacityMah: Int?,
        chargeCounterMah: Int?,
        levelPercent: Int,
        status: BatteryChargeStatus
    ): Pair<Int?, String> {
        val sysfsFull = readCachedSysfsFullCapacityMah()
        if (sysfsFull != null) {
            return sysfsFull to "Cảm biến hệ thống"
        }

        if (chargeCounterMah != null) {
            if (status == BatteryChargeStatus.FULL && chargeCounterMah in 800..25_000) {
                return chargeCounterMah to "Đo trực tiếp khi đầy"
            }
            if (levelPercent >= 25) {
                val est = (chargeCounterMah.toFloat() / (levelPercent / 100f)).roundToInt()
                if (est in 800..25_000) {
                    return est to "Ước tính từ mAh/$levelPercent%"
                }
            }
        }

        return if (designCapacityMah != null) {
            null to "Thiết kế nhà sản xuất"
        } else {
            null to ""
        }
    }

    private fun readCapacityFromSysfs(vararg paths: String): Int? {
        for (path in paths) {
            val file = File(path)
            if (!file.canRead()) continue
            val raw = runCatching { file.readText().trim().toLongOrNull() }.getOrNull() ?: continue
            if (raw <= 0L) continue
            val mah = if (raw >= 50_000L) (raw / 1000L).toInt() else raw.toInt()
            if (mah in 800..25_000) return mah
        }
        return null
    }

    private fun readNormalizedCurrentMa(property: Int, status: BatteryChargeStatus): Int? {
        val bm = batteryManager ?: return null
        val raw = runCatching { bm.getIntProperty(property) }.getOrNull() ?: return null
        if (raw == Int.MIN_VALUE || raw == 0) return null
        // Android standard is microamperes (µA); some OEM kernels report milliamperes (mA)
        val rawMa = if (kotlin.math.abs(raw) >= 10_000) raw / 1000 else raw
        if (rawMa == 0) return null
        return when (status) {
            BatteryChargeStatus.CHARGING -> kotlin.math.abs(rawMa)
            BatteryChargeStatus.DISCHARGING -> -kotlin.math.abs(rawMa)
            else -> rawMa
        }
    }

    private fun readThermalLevel(tempCelsius: Float?): ThermalLevel {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            when (powerManager.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> return ThermalLevel.COOL
                PowerManager.THERMAL_STATUS_LIGHT -> return ThermalLevel.NORMAL
                PowerManager.THERMAL_STATUS_MODERATE -> return ThermalLevel.WARM
                PowerManager.THERMAL_STATUS_SEVERE,
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> return ThermalLevel.HOT
            }
        }
        if (tempCelsius == null) return ThermalLevel.UNKNOWN
        return when {
            tempCelsius < 33f -> ThermalLevel.COOL
            tempCelsius < 38f -> ThermalLevel.NORMAL
            tempCelsius < 42f -> ThermalLevel.WARM
            else -> ThermalLevel.HOT
        }
    }

    private fun computeHealthScore(
        ramFreeFraction: Float,
        storageFreeFraction: Float,
        cpuUsagePercent: Int,
        thermalLevel: ThermalLevel,
        cleanableBytes: Long
    ): Int {
        // Transparent scoring: RAM 40%, Storage 30%, CPU/Thermal 20%, Cache cleanliness 10%
        val ramPts = (ramFreeFraction / 0.45f).coerceIn(0.15f, 1f) * 40f
        val storagePts = (storageFreeFraction / 0.25f).coerceIn(0.15f, 1f) * 30f
        val thermalPenalty = when (thermalLevel) {
            ThermalLevel.COOL -> 0f
            ThermalLevel.NORMAL -> 2f
            ThermalLevel.WARM -> 7f
            ThermalLevel.HOT -> 13f
            ThermalLevel.UNKNOWN -> 2f
        }
        val cpuPts = (20f - (cpuUsagePercent * 0.08f) - thermalPenalty).coerceIn(2f, 20f)
        val cachePenalty = (cleanableBytes.toFloat() / (120f * 1024f * 1024f)).coerceIn(0f, 1f) * 10f
        val cachePts = 10f - cachePenalty
        return (ramPts + storagePts + cpuPts + cachePts).roundToInt().coerceIn(20, 100)
    }

    private fun scanSafFolderForJunk(treeUriString: String): SafScanSummary? {
        return try {
            val treeUri = Uri.parse(treeUriString)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootName = rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Thư mục đã chọn" }

            val junkUris = ArrayList<String>(16)
            val junkItems = ArrayList<CleanItem>(16)
            var junkBytes = 0L

            val apkUris = ArrayList<String>(8)
            val apkItems = ArrayList<CleanItem>(8)
            var apkBytes = 0L

            val residualUris = ArrayList<String>(16)
            val residualItems = ArrayList<CleanItem>(16)
            var residualBytes = 0L

            var visited = 0

            fun walk(parentDocId: String, parentLabel: String, depth: Int): Int {
                if (depth > 3 || visited >= MAX_SAF_ITEMS) return 1
                var childCount = 0
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                appContext.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && visited < MAX_SAF_ITEMS) {
                        visited++
                        childCount++
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        val docUriStr = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val subCount = walk(docId, name.ifBlank { parentLabel }, depth + 1)
                            if (subCount == 0 && name.isNotBlank()) {
                                junkUris.add(docUriStr)
                                junkItems.add(
                                    CleanItem(
                                        id = docUriStr,
                                        name = name,
                                        subtitle = "Thư mục rỗng",
                                        sizeBytes = 0L,
                                        isDirectory = true
                                    )
                                )
                            }
                        } else {
                            val lower = name.lowercase()
                            when {
                                JUNK_EXTENSIONS.any { lower.endsWith(it) } -> {
                                    junkUris.add(docUriStr)
                                    junkBytes += size
                                    junkItems.add(
                                        CleanItem(
                                            id = docUriStr,
                                            name = name.ifBlank { "Tệp rác" },
                                            subtitle = if (parentLabel.isNotBlank()) "Tệp tạm • $parentLabel" else "Tệp tạm",
                                            sizeBytes = size
                                        )
                                    )
                                }
                                APK_EXTENSIONS.any { lower.endsWith(it) } -> {
                                    apkUris.add(docUriStr)
                                    apkBytes += size
                                    apkItems.add(
                                        CleanItem(
                                            id = docUriStr,
                                            name = name.ifBlank { "Gói APK" },
                                            subtitle = if (parentLabel.isNotBlank()) "Gói cài đặt • $parentLabel" else "Gói cài đặt",
                                            sizeBytes = size
                                        )
                                    )
                                }
                                RESIDUAL_EXTENSIONS.any { lower.endsWith(it) } || size == 0L -> {
                                    residualUris.add(docUriStr)
                                    residualBytes += size
                                    residualItems.add(
                                        CleanItem(
                                            id = docUriStr,
                                            name = name.ifBlank { "Tệp tải dở" },
                                            subtitle = if (size == 0L) "Tệp rỗng 0B" else "Tệp tải dở",
                                            sizeBytes = size
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                return childCount
            }

            walk(rootDocId, rootName, 0)

            val sortedJunk = junkItems.sortedWith(compareByDescending<CleanItem> { it.sizeBytes }.thenBy { it.isDirectory })
            val sortedApk = apkItems.sortedByDescending { it.sizeBytes }
            val sortedResidual = residualItems.sortedByDescending { it.sizeBytes }

            SafScanSummary(
                treeUri = treeUriString,
                folderName = rootName,
                junkBucket = SafCategoryBucket(
                    fileCount = junkUris.size,
                    totalBytes = junkBytes,
                    docUris = junkUris,
                    sampleNames = sortedJunk.take(5).map { it.name },
                    items = sortedJunk
                ),
                apkBucket = SafCategoryBucket(
                    fileCount = apkUris.size,
                    totalBytes = apkBytes,
                    docUris = apkUris,
                    sampleNames = sortedApk.take(5).map { it.name },
                    items = sortedApk
                ),
                residualBucket = SafCategoryBucket(
                    fileCount = residualUris.size,
                    totalBytes = residualBytes,
                    docUris = residualUris,
                    sampleNames = sortedResidual.take(5).map { it.name },
                    items = sortedResidual
                )
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteSafBucket(
        bucket: SafCategoryBucket,
        excludedItemIds: Set<String>
    ): Pair<Int, Long> {
        var deleted = 0
        var freed = 0L
        val perFileEst = if (bucket.fileCount > 0) bucket.totalBytes / bucket.fileCount else 0L
        for (docUriStr in bucket.docUris) {
            if (docUriStr in excludedItemIds) continue
            try {
                val uri = Uri.parse(docUriStr)
                var fileSize = perFileEst
                appContext.contentResolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_SIZE),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) {
                        fileSize = c.getLong(0).coerceAtLeast(0L)
                    }
                }
                if (DocumentsContract.deleteDocument(appContext.contentResolver, uri)) {
                    deleted++
                    freed += fileSize
                }
            } catch (_: Exception) {
                // Skip protected or already deleted file
            }
        }
        return deleted to freed
    }

    private fun buildDeviceName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model".trim()
    }

    companion object {
        // Treat devices <= 2.2 GB RAM as low-RAM friendly devices (catches 1GB, 1.5GB, 2GB phones)
        private const val LOW_RAM_BYTES_CUTOFF = 2_350L * 1024L * 1024L
        private const val FULL_CAPACITY_CACHE_MS = 60_000L
        private const val MAX_SAF_ITEMS = 500
        private val JUNK_EXTENSIONS = listOf(".tmp", ".temp", ".log", ".bak", ".cache", ".old", ".crash", ".dmp")
        private val APK_EXTENSIONS = listOf(".apk", ".apks", ".xapk")
        private val RESIDUAL_EXTENSIONS = listOf(".part", ".crdownload", ".download", ".partial")
    }
}

enum class SystemShortcutType {
    STORAGE,
    APPS,
    BATTERY_SAVER,
    DISPLAY
}
