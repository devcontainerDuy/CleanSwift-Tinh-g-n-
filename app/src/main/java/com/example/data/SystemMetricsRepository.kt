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
import com.example.model.CleanResult
import com.example.model.CleanSelection
import com.example.model.CpuReadSource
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

    // Previous /proc/stat snapshot for real CPU delta calculation on compatible kernels
    private var lastProcTotal: Long = 0L
    private var lastProcIdle: Long = 0L

    // Previous app-process CPU sample fallback (when SELinux blocks /proc/stat & cpufreq)
    private var lastProcessCpuMs: Long = Process.getElapsedCpuTime()
    private var lastWallClockMs: Long = SystemClock.elapsedRealtime()

    private val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    fun isLowRamHardware(): Boolean {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        return activityManager.isLowRamDevice || memInfo.totalMem <= LOW_RAM_BYTES_CUTOFF
    }

    suspend fun collectSnapshot(safTreeUri: String?): SystemSnapshot = withContext(Dispatchers.IO) {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val storagePair = readStorageInfo()
        val cacheInfo = scanOwnCache()
        val cpuReading = readCpuLoad()
        val tempCelsius = readBatteryTemperatureCelsius()
        val thermalLevel = readThermalLevel(tempCelsius)
        val appRamBytes = readOwnAppMemoryBytes()
        val safSummary = if (!safTreeUri.isNullOrBlank()) {
            scanSafFolderForJunk(safTreeUri)
        } else {
            null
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
            cleanableBytes = cacheInfo.second + (safSummary?.junkBytes ?: 0L)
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
            appCacheBytes = cacheInfo.second,
            appCacheFileCount = cacheInfo.first,
            cpuCores = cpuCores,
            cpuUsagePercent = cpuReading.usagePercent,
            cpuSource = cpuReading.source,
            cpuFreqMhz = cpuReading.curFreqMhz,
            cpuMaxFreqMhz = cpuReading.maxFreqMhz,
            batteryTempCelsius = tempCelsius,
            thermalLevel = thermalLevel,
            deviceModel = buildDeviceName(),
            androidVersionLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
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
        val beforeMem = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(beforeMem)

        var bytesFreed = 0L
        var filesDeleted = 0

        if (selection.includeAppCache) {
            val cacheResult = clearOwnCache()
            bytesFreed += cacheResult.second
            filesDeleted += cacheResult.first
        }

        if (selection.includeSafJunk && !safTreeUri.isNullOrBlank()) {
            val summary = safSummary ?: scanSafFolderForJunk(safTreeUri)
            if (summary != null && summary.junkDocUris.isNotEmpty()) {
                val safResult = deleteSafJunkFiles(summary)
                bytesFreed += safResult.second
                filesDeleted += safResult.first
            }
        }

        if (selection.includeRamBoost) {
            trimBackgroundMemory()
            // Brief yield so OS memory counters settle before re-reading
            delay(300L)
        }

        if (selection.includeCpuOptimize) {
            // Reset sampling baseline so post-clean CPU reading reflects settled state
            lastProcessCpuMs = Process.getElapsedCpuTime()
            lastWallClockMs = SystemClock.elapsedRealtime()
            System.runFinalization()
        }

        val afterMem = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(afterMem)
        val ramDelta = (afterMem.availMem - beforeMem.availMem).coerceAtLeast(0L)
        val tempAfter = readBatteryTemperatureCelsius()
        val thermalAfter = readThermalLevel(tempAfter)

        val note = when {
            bytesFreed == 0L && ramDelta < 1024L * 1024L && selection.includeCpuOptimize ->
                "Thiết bị đã khá gọn gàng. Nhịp quét đã được hạ nhẹ để CPU nghỉ ngơi."
            bytesFreed == 0L && ramDelta < 1024L * 1024L ->
                "Bộ nhớ đệm hiện đã sạch. Có thể mở Lối tắt hệ thống để dọn cache app khác."
            ramDelta > 0L && bytesFreed > 0L ->
                "Đã dọn sạch bộ nhớ đệm và thu hồi thêm RAM trống."
            ramDelta > 0L ->
                "Đã yêu cầu Android thu hồi tiến trình nền và tối ưu Heap."
            else ->
                "Đã xóa an toàn các tệp tạm đã chọn."
        }

        CleanResult(
            bytesFreed = bytesFreed,
            filesDeleted = filesDeleted,
            ramDeltaBytes = ramDelta,
            ramBeforeAvailBytes = beforeMem.availMem,
            ramAfterAvailBytes = afterMem.availMem,
            cpuOptimized = selection.includeCpuOptimize,
            tempAfterCelsius = tempAfter,
            thermalAfter = thermalAfter,
            summaryNoteVi = note,
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun autoTrimCacheIfNeeded(thresholdBytes: Long = 4L * 1024L * 1024L): Long =
        withContext(Dispatchers.IO) {
            val (_, currentBytes) = scanOwnCache()
            if (currentBytes >= thresholdBytes) {
                clearOwnCache().second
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

    private fun scanOwnCache(): Pair<Int, Long> {
        var count = 0
        var total = 0L
        for (root in getCacheRoots()) {
            if (!root.exists()) continue
            val (c, b) = measureDirectory(root, maxDepth = 4)
            count += c
            total += b
        }
        return count to total
    }

    private fun clearOwnCache(): Pair<Int, Long> {
        var deletedCount = 0
        var freedBytes = 0L
        for (root in getCacheRoots()) {
            if (!root.exists()) continue
            val children = root.listFiles() ?: continue
            for (child in children) {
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
        var maxSum = 0L
        var maxCount = 0

        for (i in 0 until cpuCores.coerceAtMost(8)) {
            val curFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            val maxFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            if (curFile.canRead()) {
                runCatching {
                    val khz = curFile.readText().trim().toLongOrNull()
                    if (khz != null && khz > 0L) {
                        curSum += khz / 1000L
                        curCount++
                    }
                }
            }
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

        val curAvg = if (curCount > 0) (curSum / curCount).toInt() else null
        val maxAvg = if (maxCount > 0) (maxSum / maxCount).toInt() else null
        return curAvg to maxAvg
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

            val junkUris = ArrayList<String>(32)
            var totalBytes = 0L
            var visited = 0

            fun walk(parentDocId: String, depth: Int) {
                if (depth > 2 || visited >= MAX_SAF_ITEMS) return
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
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(docId, depth + 1)
                        } else if (isSafeJunkFileName(name)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            junkUris.add(docUri.toString())
                            totalBytes += size.coerceAtLeast(0L)
                        }
                    }
                }
            }

            walk(rootDocId, 0)
            SafScanSummary(
                treeUri = treeUriString,
                folderName = rootName,
                junkFileCount = junkUris.size,
                junkBytes = totalBytes,
                junkDocUris = junkUris
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteSafJunkFiles(summary: SafScanSummary): Pair<Int, Long> {
        var deleted = 0
        var freed = 0L
        val perFileEst = if (summary.junkFileCount > 0) summary.junkBytes / summary.junkFileCount else 0L
        for (docUriStr in summary.junkDocUris) {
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

    private fun isSafeJunkFileName(name: String): Boolean {
        val lower = name.lowercase()
        return JUNK_EXTENSIONS.any { lower.endsWith(it) }
    }

    private fun buildDeviceName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model".trim()
    }

    companion object {
        // Treat devices <= 2.2 GB RAM as low-RAM friendly devices (catches 1GB, 1.5GB, 2GB phones)
        private const val LOW_RAM_BYTES_CUTOFF = 2_350L * 1024L * 1024L
        private const val MAX_SAF_ITEMS = 400
        private val JUNK_EXTENSIONS = listOf(".tmp", ".temp", ".log", ".bak", ".cache", ".old")
    }
}

enum class SystemShortcutType {
    STORAGE,
    APPS,
    BATTERY_SAVER,
    DISPLAY
}
