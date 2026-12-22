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
import com.example.model.CleanHistoryEntry
import com.example.model.CleanResult
import com.example.model.CleanSelection
import com.example.model.SystemSnapshot
import com.example.model.ThemeMode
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
    val snackMessage: String? = null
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
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun refreshSnapshot(showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isScanning = true) }
            }
            val safUri = _uiState.value.preferences.selectedSafUri
            val snap = repository.collectSnapshot(safUri)
            _uiState.update {
                it.copy(
                    snapshot = snap,
                    isScanning = false,
                    isInitialLoading = false
                )
            }
        }
    }

    fun runQuickClean() {
        val selection = CleanSelection(
            includeAppCache = true,
            includeSafJunk = !_uiState.value.preferences.selectedSafUri.isNullOrBlank(),
            includeRamBoost = true,
            includeCpuOptimize = true
        )
        executeClean(selection, label = "Dọn nhanh toàn diện")
    }

    fun runSelectedClean() {
        val selection = _uiState.value.selection
        if (selection.selectedCount == 0) {
            _uiState.update { it.copy(snackMessage = "Vui lòng chọn ít nhất một mục để dọn") }
            return
        }
        val parts = mutableListOf<String>()
        if (selection.includeAppCache) parts.add("Cache")
        if (selection.includeSafJunk && !_uiState.value.preferences.selectedSafUri.isNullOrBlank()) parts.add("Tệp tạm")
        if (selection.includeRamBoost) parts.add("RAM")
        if (selection.includeCpuOptimize) parts.add("CPU")
        val label = if (parts.isEmpty()) "Tối ưu nhẹ" else "Dọn ${parts.joinToString(" + ")}"
        executeClean(selection, label = label)
    }

    fun runTargetedClean(includeCache: Boolean = false, includeRam: Boolean = false, includeCpu: Boolean = false) {
        val label = when {
            includeRam -> "Giải phóng RAM"
            includeCpu -> "Tối ưu CPU & Nhiệt"
            else -> "Dọn bộ nhớ đệm"
        }
        executeClean(
            CleanSelection(
                includeAppCache = includeCache,
                includeSafJunk = includeCache && !_uiState.value.preferences.selectedSafUri.isNullOrBlank(),
                includeRamBoost = includeRam,
                includeCpuOptimize = includeCpu
            ),
            label = label
        )
    }

    private fun executeClean(selection: CleanSelection, label: String) {
        if (_uiState.value.isCleaning) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCleaning = true,
                    cleanProgressLabel = if (selection.includeAppCache) "Đang quét bộ nhớ đệm…" else "Đang thu hồi RAM…"
                )
            }

            if (selection.includeRamBoost) {
                delay(220L)
                _uiState.update { it.copy(cleanProgressLabel = "Đang tối ưu tiến trình nền & CPU…") }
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
            val freshSnapshot = repository.collectSnapshot(prefs.selectedSafUri)

            _uiState.update { state ->
                state.copy(
                    isCleaning = false,
                    cleanProgressLabel = "",
                    snapshot = freshSnapshot,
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
        _uiState.update { it.copy(selection = it.selection.copy(includeAppCache = !it.selection.includeAppCache)) }
    }

    fun toggleSafJunkSelection() {
        _uiState.update { it.copy(selection = it.selection.copy(includeSafJunk = !it.selection.includeSafJunk)) }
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
                selection = it.selection.copy(includeSafJunk = true),
                snackMessage = "Đã thêm thư mục quét tệp tạm an toàn"
            )
        }
        refreshSnapshot(showSpinner = true)
    }

    fun clearSafFolder() {
        val current = _uiState.value.preferences.selectedSafUri ?: return
        repository.releaseSafFolderPermission(current)
        preferencesStore.setSafUri(null)
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(selectedSafUri = null),
                snapshot = it.snapshot.copy(safSummary = null)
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
        if (!isForeground) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val intervalMs = if (_uiState.value.preferences.ultraLiteMode) 4500L else 2500L
                delay(intervalMs)
                if (!_uiState.value.isCleaning && !_uiState.value.isScanning) {
                    val safUri = _uiState.value.preferences.selectedSafUri
                    val snap = repository.collectSnapshot(safUri)
                    _uiState.update { it.copy(snapshot = snap) }
                }
            }
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        super.onCleared()
    }
}
