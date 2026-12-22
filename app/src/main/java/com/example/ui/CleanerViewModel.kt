package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SystemMetricsRepository
import com.example.data.SystemPreferences
import com.example.data.SystemShortcutType
import com.example.model.AppPreferences
import com.example.model.AppTab
import com.example.model.ChargeChartMode
import com.example.model.CleanHistoryEntry
import com.example.model.CleanItemCategory
import com.example.model.CleanResult
import com.example.model.CleanSelection
import com.example.model.MetricSample
import com.example.model.SystemSnapshot
import com.example.model.ThemeMode
import com.example.worker.HealthCheckWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CleanerUiState(
    val activeTab: AppTab = AppTab.DASHBOARD,
    val snapshot: SystemSnapshot = SystemSnapshot(),
    val preferences: AppPreferences = AppPreferences(),
    val selection: CleanSelection = CleanSelection(),
    val isInitialLoading: Boolean = true,
    val isScanning: Boolean = false,
    val isCleaning: Boolean = false,
    val cleanProgressLabel: String = "",
    val latestResult: CleanResult? = null,
    val showResultDialog: Boolean = false,
    val snackMessage: String? = null,
    val telemetrySamples: List<MetricSample> = emptyList(),
    val chargeChartMode: ChargeChartMode = ChargeChartMode.CURRENT_MA
)

class CleanerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SystemMetricsRepository(application)
    private val preferencesStore = SystemPreferences(application)

    private val _uiState = MutableStateFlow(CleanerUiState())
    val uiState: StateFlow<CleanerUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null
    private var isForeground: Boolean = false

    init {
        val defaultLowRam = repository.isLowRamHardware()
        val loadedPrefs = preferencesStore.load(defaultLowRam)
        _uiState.update { it.copy(preferences = loadedPrefs) }
        if (loadedPrefs.smartAlertsEnabled) {
            HealthCheckWorker.schedule(application)
        }

        viewModelScope.launch {
            if (loadedPrefs.autoTrimCacheOnLaunch) {
                repository.autoTrimCacheIfNeeded()
            }
            refreshSnapshot(showSpinner = false)
            _uiState.update { it.copy(isInitialLoading = false) }
        }
    }

    fun onStart() {
        isForeground = true
        restartPolling()
    }

    fun onStop() {
        isForeground = false
        pollingJob?.cancel()
        pollingJob = null
    }

    fun selectTab(tab: AppTab) {
        val previous = _uiState.value.activeTab
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == AppTab.CLEAN && previous != AppTab.CLEAN) {
            // Refresh storage & SAF once when entering Clean tab instead of polling every 2.5s
            refreshSnapshot(showSpinner = false, includeStorageScan = true, includeSafScan = true)
        }
        restartPolling()
    }

    fun setChargeChartMode(mode: ChargeChartMode) {
        _uiState.update { it.copy(chargeChartMode = mode) }
    }

    fun refreshSnapshot(
        showSpinner: Boolean = true,
        includeStorageScan: Boolean = true,
        includeSafScan: Boolean = true
    ) {
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isScanning = true) }
            }
            val current = _uiState.value
            val safUri = current.preferences.selectedSafUri
            val snap = repository.collectSnapshot(
                safTreeUri = safUri,
                includeStorageScan = includeStorageScan,
                includeSafScan = includeSafScan,
                previousSnapshot = current.snapshot
            )
            _uiState.update { state ->
                val nextSelection = if (includeStorageScan || includeSafScan) {
                    buildAutoSelection(snap, state.selection)
                } else {
                    state.selection
                }
                state.copy(
                    snapshot = snap,
                    selection = nextSelection,
                    isScanning = false,
                    isInitialLoading = false,
                    telemetrySamples = appendSample(state.telemetrySamples, snap)
                )
            }
        }
    }

    private fun buildAutoSelection(snap: SystemSnapshot, current: CleanSelection): CleanSelection {
        val saf = snap.safSummary
        val validIds = buildSet {
            snap.cacheItems.forEach { add(it.id) }
            saf?.junkBucket?.items?.forEach { add(it.id) }
            saf?.apkBucket?.items?.forEach { add(it.id) }
            saf?.residualBucket?.items?.forEach { add(it.id) }
        }
        return current.copy(
            includeAppCache = snap.appCacheBytes > 0L,
            includeSafJunk = (saf?.junkBucket?.fileCount ?: 0) > 0,
            includeSafApk = (saf?.apkBucket?.fileCount ?: 0) > 0,
            includeSafResidual = (saf?.residualBucket?.fileCount ?: 0) > 0,
            excludedItemIds = current.excludedItemIds.intersect(validIds)
        )
    }

    fun clearTelemetrySamples() {
        val currentSnap = _uiState.value.snapshot
        _uiState.update {
            it.copy(
                telemetrySamples = if (currentSnap.timestampMs > 0L) {
                    listOf(snapshotToSample(currentSnap))
                } else {
                    emptyList()
                },
                snackMessage = "Đã đặt lại biểu đồ theo dõi"
            )
        }
    }

    private fun snapshotToSample(snap: SystemSnapshot): MetricSample = MetricSample(
        timestampMs = snap.timestampMs,
        ramPercent = snap.ramUsedFraction * 100f,
        tempCelsius = snap.battery.temperatureCelsius,
        currentMa = snap.battery.currentNowMa,
        voltageMv = snap.battery.voltageMv,
        powerWatts = snap.battery.powerWatts
    )

    private fun appendSample(existing: List<MetricSample>, snap: SystemSnapshot): List<MetricSample> {
        if (snap.timestampMs <= 0L) return existing
        val next = snapshotToSample(snap)
        val combined = existing + next
        return if (combined.size > MAX_TELEMETRY_SAMPLES) {
            combined.takeLast(MAX_TELEMETRY_SAMPLES)
        } else {
            combined
        }
    }

    fun runQuickClean() {
        val hasSaf = !_uiState.value.preferences.selectedSafUri.isNullOrBlank()
        val saf = _uiState.value.snapshot.safSummary
        val selection = CleanSelection(
            includeAppCache = true,
            includeSafJunk = hasSaf && (saf?.junkBucket?.fileCount ?: 0) > 0,
            includeSafApk = false, // Never auto-delete APK installers in 1-tap quick clean without user review
            includeSafResidual = hasSaf && (saf?.residualBucket?.fileCount ?: 0) > 0,
            includeRamBoost = true,
            includeCpuOptimize = true
        )
        executeClean(selection, label = "Dọn nhanh tổng hợp")
    }

    /** Cleans ONLY checked storage categories — never touches RAM or CPU. */
    fun runStorageClean() {
        val raw = _uiState.value.selection
        val selection = raw.copy(includeRamBoost = false, includeCpuOptimize = false)
        if (!selection.anyStorageSelected) {
            _uiState.update { it.copy(snackMessage = "Vui lòng chọn ít nhất một mục bộ nhớ để dọn") }
            return
        }
        val parts = mutableListOf<String>()
        if (selection.includeAppCache) parts.add("Cache")
        if (selection.includeSafJunk) parts.add("Rác tạm")
        if (selection.includeSafApk) parts.add("APK")
        if (selection.includeSafResidual) parts.add("Rác thừa")
        executeClean(selection, label = "Bộ nhớ (${parts.joinToString(" + ")})")
    }

    fun runTargetedClean(includeCache: Boolean = false, includeRam: Boolean = false, includeCpu: Boolean = false) {
        val label = when {
            includeRam -> "Giải phóng RAM"
            includeCpu -> "Tối ưu CPU & Nhiệt"
            else -> "Dọn bộ nhớ"
        }
        executeClean(
            CleanSelection(
                includeAppCache = includeCache,
                includeSafJunk = includeCache && !_uiState.value.preferences.selectedSafUri.isNullOrBlank(),
                includeSafApk = false,
                includeSafResidual = false,
                includeRamBoost = includeRam,
                includeCpuOptimize = includeCpu
            ),
            label = label
        )
    }

    private fun executeClean(selection: CleanSelection, label: String) {
        if (_uiState.value.isCleaning) return
        viewModelScope.launch {
            val initialProgress = when {
                selection.anyStorageSelected && selection.includeRamBoost -> "Đang dọn bộ nhớ…"
                selection.anyStorageSelected -> "Đang dọn tệp rác & bộ nhớ đệm…"
                selection.includeRamBoost -> "Đang giải phóng RAM nền…"
                else -> "Đang tối ưu CPU & nhiệt độ…"
            }
            _uiState.update {
                it.copy(
                    isCleaning = true,
                    cleanProgressLabel = initialProgress
                )
            }

            if (selection.anyStorageSelected && selection.includeRamBoost) {
                delay(180L)
                _uiState.update { it.copy(cleanProgressLabel = "Đang giải phóng RAM & tối ưu CPU…") }
            }

            val prefs = _uiState.value.preferences
            val result = repository.performClean(
                selection = selection,
                safTreeUri = prefs.selectedSafUri,
                safSummary = _uiState.value.snapshot.safSummary
            )

            val entry = CleanHistoryEntry(
                timestampMs = result.timestampMs,
                typeLabel = label,
                bytesFreed = result.bytesFreed,
                ramDeltaBytes = result.ramDeltaBytes
            )
            val (newTotal, newHistory) = preferencesStore.recordClean(entry, prefs.totalFreedBytes)
            val freshSnapshot = repository.collectSnapshot(
                safTreeUri = prefs.selectedSafUri,
                includeStorageScan = selection.anyStorageSelected,
                includeSafScan = selection.anySafSelected,
                previousSnapshot = _uiState.value.snapshot
            )

            _uiState.update { state ->
                state.copy(
                    isCleaning = false,
                    cleanProgressLabel = "",
                    snapshot = freshSnapshot,
                    selection = buildAutoSelection(freshSnapshot, state.selection),
                    telemetrySamples = appendSample(state.telemetrySamples, freshSnapshot),
                    latestResult = result,
                    showResultDialog = true,
                    preferences = state.preferences.copy(
                        lastCleanTimestampMs = result.timestampMs,
                        totalFreedBytes = newTotal,
                        history = newHistory
                    )
                )
            }
        }
    }

    fun dismissResultDialog() {
        _uiState.update { it.copy(showResultDialog = false) }
    }

    fun clearSnackMessage() {
        _uiState.update { it.copy(snackMessage = null) }
    }

    fun toggleAppCacheSelection() {
        _uiState.update { state ->
            val ids = state.snapshot.cacheItems.map { it.id }.toSet()
            state.copy(
                selection = state.selection.copy(
                    includeAppCache = !state.selection.includeAppCache,
                    excludedItemIds = state.selection.excludedItemIds - ids
                )
            )
        }
    }

    fun toggleSafJunkSelection() {
        _uiState.update { state ->
            val ids = state.snapshot.safSummary?.junkBucket?.items?.map { it.id }?.toSet().orEmpty()
            state.copy(
                selection = state.selection.copy(
                    includeSafJunk = !state.selection.includeSafJunk,
                    excludedItemIds = state.selection.excludedItemIds - ids
                )
            )
        }
    }

    fun toggleSafApkSelection() {
        _uiState.update { state ->
            val ids = state.snapshot.safSummary?.apkBucket?.items?.map { it.id }?.toSet().orEmpty()
            state.copy(
                selection = state.selection.copy(
                    includeSafApk = !state.selection.includeSafApk,
                    excludedItemIds = state.selection.excludedItemIds - ids
                )
            )
        }
    }

    fun toggleSafResidualSelection() {
        _uiState.update { state ->
            val ids = state.snapshot.safSummary?.residualBucket?.items?.map { it.id }?.toSet().orEmpty()
            state.copy(
                selection = state.selection.copy(
                    includeSafResidual = !state.selection.includeSafResidual,
                    excludedItemIds = state.selection.excludedItemIds - ids
                )
            )
        }
    }

    fun toggleCleanItem(category: CleanItemCategory, itemId: String) {
        _uiState.update { state ->
            val sel = state.selection
            val categoryItems = when (category) {
                CleanItemCategory.CACHE -> state.snapshot.cacheItems
                CleanItemCategory.JUNK -> state.snapshot.safSummary?.junkBucket?.items.orEmpty()
                CleanItemCategory.APK -> state.snapshot.safSummary?.apkBucket?.items.orEmpty()
                CleanItemCategory.RESIDUAL -> state.snapshot.safSummary?.residualBucket?.items.orEmpty()
            }
            val categoryIds = categoryItems.map { it.id }.toSet()
            val isCatChecked = when (category) {
                CleanItemCategory.CACHE -> sel.includeAppCache
                CleanItemCategory.JUNK -> sel.includeSafJunk
                CleanItemCategory.APK -> sel.includeSafApk
                CleanItemCategory.RESIDUAL -> sel.includeSafResidual
            }

            val nextChecked: Boolean
            val nextExcluded: Set<String>
            if (!isCatChecked) {
                // Turning one item ON from an unchecked category selects only that item
                nextChecked = true
                nextExcluded = (sel.excludedItemIds - itemId) + (categoryIds - itemId)
            } else if (itemId in sel.excludedItemIds) {
                nextChecked = true
                nextExcluded = sel.excludedItemIds - itemId
            } else {
                val updated = sel.excludedItemIds + itemId
                if (categoryIds.isNotEmpty() && categoryIds.all { it in updated }) {
                    nextChecked = false
                    nextExcluded = updated - categoryIds
                } else {
                    nextChecked = true
                    nextExcluded = updated
                }
            }

            val nextSel = when (category) {
                CleanItemCategory.CACHE -> sel.copy(includeAppCache = nextChecked, excludedItemIds = nextExcluded)
                CleanItemCategory.JUNK -> sel.copy(includeSafJunk = nextChecked, excludedItemIds = nextExcluded)
                CleanItemCategory.APK -> sel.copy(includeSafApk = nextChecked, excludedItemIds = nextExcluded)
                CleanItemCategory.RESIDUAL -> sel.copy(includeSafResidual = nextChecked, excludedItemIds = nextExcluded)
            }
            state.copy(selection = nextSel)
        }
    }

    fun toggleRamSelection() {
        _uiState.update { it.copy(selection = it.selection.copy(includeRamBoost = !it.selection.includeRamBoost)) }
    }

    fun toggleCpuSelection() {
        _uiState.update { it.copy(selection = it.selection.copy(includeCpuOptimize = !it.selection.includeCpuOptimize)) }
    }

    fun onSafFolderPicked(uri: Uri?) {
        if (uri == null) return
        repository.persistSafFolderPermission(uri)
        val uriStr = uri.toString()
        preferencesStore.setSafUri(uriStr)
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(selectedSafUri = uriStr),
                snackMessage = "Đã thêm thư mục quét tệp tạm an toàn"
            )
        }
        refreshSnapshot(showSpinner = true, includeStorageScan = true, includeSafScan = true)
    }

    fun clearSafFolder() {
        val current = _uiState.value.preferences.selectedSafUri ?: return
        repository.releaseSafFolderPermission(current)
        preferencesStore.setSafUri(null)
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(selectedSafUri = null),
                snapshot = it.snapshot.copy(safSummary = null),
                selection = it.selection.copy(
                    includeSafJunk = false,
                    includeSafApk = false,
                    includeSafResidual = false
                )
            )
        }
    }

    fun setUltraLiteMode(enabled: Boolean) {
        preferencesStore.setUltraLiteMode(enabled)
        _uiState.update { it.copy(preferences = it.preferences.copy(ultraLiteMode = enabled)) }
        restartPolling()
    }

    fun setAutoTrimOnLaunch(enabled: Boolean) {
        preferencesStore.setAutoTrimOnLaunch(enabled)
        _uiState.update { it.copy(preferences = it.preferences.copy(autoTrimCacheOnLaunch = enabled)) }
    }

    fun setSmartAlertsEnabled(enabled: Boolean) {
        preferencesStore.setSmartAlertsEnabled(enabled)
        if (enabled) {
            HealthCheckWorker.schedule(getApplication())
        } else {
            HealthCheckWorker.cancel(getApplication())
        }
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(smartAlertsEnabled = enabled),
                snackMessage = if (enabled) {
                    "Đã bật nhắc nhở kiểm tra định kỳ mỗi 3 giờ"
                } else {
                    null
                }
            )
        }
    }

    fun showSnackMessage(message: String) {
        _uiState.update { it.copy(snackMessage = message) }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferencesStore.setThemeMode(mode)
        _uiState.update { it.copy(preferences = it.preferences.copy(themeMode = mode)) }
    }

    fun clearHistory() {
        preferencesStore.clearHistory()
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(history = emptyList()),
                snackMessage = "Đã xóa lịch sử dọn dẹp"
            )
        }
    }

    fun buildShortcutIntent(type: SystemShortcutType): Intent {
        return repository.createSettingsIntent(type)
    }

    private fun restartPolling() {
        pollingJob?.cancel()
        val tab = _uiState.value.activeTab
        // Pause continuous polling completely on Clean & Settings tabs to save CPU/RAM/battery
        if (!isForeground || (tab != AppTab.DASHBOARD && tab != AppTab.MONITOR)) return
        pollingJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val intervalMs = if (_uiState.value.preferences.ultraLiteMode) 4500L else 2500L
                delay(intervalMs)
                tick++
                val current = _uiState.value
                if (!current.isCleaning && !current.isScanning) {
                    // Only re-scan internal storage & cache every 5th tick; NEVER walk SAF in timer loop
                    val doStorageRefresh = (tick % 5 == 0)
                    val snap = repository.collectSnapshot(
                        safTreeUri = current.preferences.selectedSafUri,
                        includeStorageScan = doStorageRefresh,
                        includeSafScan = false,
                        previousSnapshot = current.snapshot
                    )
                    _uiState.update { state ->
                        state.copy(
                            snapshot = snap,
                            telemetrySamples = appendSample(state.telemetrySamples, snap)
                        )
                    }
                }
            }
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val MAX_TELEMETRY_SAMPLES = 36
    }
}
