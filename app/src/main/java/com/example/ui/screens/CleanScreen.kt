package com.example.ui.screens

import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FormatUtils
import com.example.data.SystemShortcutType
import com.example.model.CleanItem
import com.example.model.CleanItemCategory
import com.example.model.CleanSelection
import com.example.model.SafCategoryBucket
import com.example.model.SystemSnapshot
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TinhGonTheme

private enum class CleanRowId {
    CACHE,
    JUNK,
    APK,
    RESIDUAL
}

@Composable
fun CleanScreen(
    snapshot: SystemSnapshot,
    selection: CleanSelection,
    hasSafFolder: Boolean,
    ultraLiteMode: Boolean,
    isCleaning: Boolean,
    onToggleAppCache: () -> Unit,
    onToggleSafJunk: () -> Unit,
    onToggleSafApk: () -> Unit,
    onToggleSafResidual: () -> Unit,
    onToggleCleanItem: (CleanItemCategory, String) -> Unit,
    onSafFolderPicked: (Uri?) -> Unit,
    onClearSafFolder: () -> Unit,
    onCleanStorageOnly: () -> Unit,
    onBoostRamOnly: () -> Unit,
    onOptimizeCpuOnly: () -> Unit,
    onOpenShortcut: (SystemShortcutType) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = TinhGonTheme.semantic
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = onSafFolderPicked
    )
    // Open the system folder picker initially at /storage/emulated/0/ (primary external storage)
    val initialStorageUri = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:"
                )
            }.getOrNull()
        } else {
            null
        }
    }

    var expandedRow by remember { mutableStateOf<CleanRowId?>(null) }
    var showShortcuts by remember { mutableStateOf(false) }

    val saf = snapshot.safSummary
    val junkBucket = saf?.junkBucket ?: SafCategoryBucket()
    val apkBucket = saf?.apkBucket ?: SafCategoryBucket()
    val residualBucket = saf?.residualBucket ?: SafCategoryBucket()

    fun selectedBytesFor(checked: Boolean, items: List<CleanItem>, fallbackTotal: Long): Long {
        if (!checked) return 0L
        if (items.isEmpty()) return fallbackTotal
        return items.sumOf { if (it.id !in selection.excludedItemIds) it.sizeBytes else 0L }
    }

    val cacheSelectedBytes = remember(snapshot.cacheItems, snapshot.appCacheBytes, selection.includeAppCache, selection.excludedItemIds) {
        selectedBytesFor(selection.includeAppCache, snapshot.cacheItems, snapshot.appCacheBytes)
    }
    val junkSelectedBytes = remember(junkBucket.items, junkBucket.totalBytes, selection.includeSafJunk, selection.excludedItemIds) {
        selectedBytesFor(selection.includeSafJunk, junkBucket.items, junkBucket.totalBytes)
    }
    val apkSelectedBytes = remember(apkBucket.items, apkBucket.totalBytes, selection.includeSafApk, selection.excludedItemIds) {
        selectedBytesFor(selection.includeSafApk, apkBucket.items, apkBucket.totalBytes)
    }
    val residualSelectedBytes = remember(residualBucket.items, residualBucket.totalBytes, selection.includeSafResidual, selection.excludedItemIds) {
        selectedBytesFor(selection.includeSafResidual, residualBucket.items, residualBucket.totalBytes)
    }
    val selectedStorageBytes = cacheSelectedBytes + junkSelectedBytes + apkSelectedBytes + residualSelectedBytes

    fun toggleExpand(id: CleanRowId) {
        expandedRow = if (expandedRow == id) null else id
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Compact summary header
            item(key = "clean_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = FormatUtils.formatCleanSizeVi(snapshot.totalCleanableBytes),
                                style = MaterialTheme.typography.displayLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.clean_total_cleanable_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedButton(
                            onClick = { folderPickerLauncher.launch(initialStorageUri) },
                            shape = RoundedCornerShape(50.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("pick_saf_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (hasSafFolder) R.string.action_change_folder else R.string.action_choose_folder
                                ),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    if (saf != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.clean_saf_folder_badge, saf.folderName),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TextButton(
                                onClick = onClearSafFolder,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .testTag("clear_saf_folder_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.action_clear_folder),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }

            // Section 1: Storage-only checklist
            item(key = "storage_section_label") {
                Text(
                    text = stringResource(R.string.clean_section_storage),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            item(key = "clean_checklist") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    tonalElevation = 0.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ExpandableCleanRow(
                            title = stringResource(R.string.clean_cat_cache),
                            sizeText = FormatUtils.formatCleanSizeVi(
                                if (selection.includeAppCache) cacheSelectedBytes else snapshot.appCacheBytes
                            ),
                            checked = selection.includeAppCache,
                            expanded = expandedRow == CleanRowId.CACHE,
                            ultraLiteMode = ultraLiteMode,
                            items = snapshot.cacheItems,
                            category = CleanItemCategory.CACHE,
                            excludedItemIds = selection.excludedItemIds,
                            emptyNote = stringResource(R.string.clean_cache_empty_note),
                            needsFolderPrompt = false,
                            onPickFolder = { folderPickerLauncher.launch(initialStorageUri) },
                            onToggleExpand = { toggleExpand(CleanRowId.CACHE) },
                            onToggleCheck = onToggleAppCache,
                            onToggleItem = { itemId -> onToggleCleanItem(CleanItemCategory.CACHE, itemId) },
                            rowTestTag = "clean_cache_card"
                        )
                        HairlineInsetDivider()

                        ExpandableCleanRow(
                            title = stringResource(R.string.clean_cat_junk),
                            sizeText = FormatUtils.formatCleanSizeVi(
                                if (selection.includeSafJunk) junkSelectedBytes else junkBucket.totalBytes
                            ),
                            checked = selection.includeSafJunk,
                            expanded = expandedRow == CleanRowId.JUNK,
                            ultraLiteMode = ultraLiteMode,
                            items = junkBucket.items,
                            category = CleanItemCategory.JUNK,
                            excludedItemIds = selection.excludedItemIds,
                            emptyNote = if (hasSafFolder) {
                                stringResource(R.string.clean_item_empty_note)
                            } else {
                                stringResource(R.string.clean_saf_root_hint)
                            },
                            needsFolderPrompt = !hasSafFolder,
                            onPickFolder = { folderPickerLauncher.launch(initialStorageUri) },
                            onToggleExpand = { toggleExpand(CleanRowId.JUNK) },
                            onToggleCheck = {
                                if (hasSafFolder) onToggleSafJunk() else folderPickerLauncher.launch(initialStorageUri)
                            },
                            onToggleItem = { itemId -> onToggleCleanItem(CleanItemCategory.JUNK, itemId) },
                            rowTestTag = "clean_saf_card"
                        )
                        HairlineInsetDivider()

                        ExpandableCleanRow(
                            title = stringResource(R.string.clean_cat_apk),
                            sizeText = FormatUtils.formatCleanSizeVi(
                                if (selection.includeSafApk) apkSelectedBytes else apkBucket.totalBytes
                            ),
                            checked = selection.includeSafApk,
                            expanded = expandedRow == CleanRowId.APK,
                            ultraLiteMode = ultraLiteMode,
                            items = apkBucket.items,
                            category = CleanItemCategory.APK,
                            excludedItemIds = selection.excludedItemIds,
                            emptyNote = if (hasSafFolder) {
                                stringResource(R.string.clean_item_empty_note)
                            } else {
                                stringResource(R.string.clean_saf_root_hint)
                            },
                            needsFolderPrompt = !hasSafFolder,
                            onPickFolder = { folderPickerLauncher.launch(initialStorageUri) },
                            onToggleExpand = { toggleExpand(CleanRowId.APK) },
                            onToggleCheck = {
                                if (hasSafFolder) onToggleSafApk() else folderPickerLauncher.launch(initialStorageUri)
                            },
                            onToggleItem = { itemId -> onToggleCleanItem(CleanItemCategory.APK, itemId) },
                            rowTestTag = "clean_apk_card"
                        )
                        HairlineInsetDivider()

                        ExpandableCleanRow(
                            title = stringResource(R.string.clean_cat_residual),
                            sizeText = FormatUtils.formatCleanSizeVi(
                                if (selection.includeSafResidual) residualSelectedBytes else residualBucket.totalBytes
                            ),
                            checked = selection.includeSafResidual,
                            expanded = expandedRow == CleanRowId.RESIDUAL,
                            ultraLiteMode = ultraLiteMode,
                            items = residualBucket.items,
                            category = CleanItemCategory.RESIDUAL,
                            excludedItemIds = selection.excludedItemIds,
                            emptyNote = if (hasSafFolder) {
                                stringResource(R.string.clean_item_empty_note)
                            } else {
                                stringResource(R.string.clean_saf_root_hint)
                            },
                            needsFolderPrompt = !hasSafFolder,
                            onPickFolder = { folderPickerLauncher.launch(initialStorageUri) },
                            onToggleExpand = { toggleExpand(CleanRowId.RESIDUAL) },
                            onToggleCheck = {
                                if (hasSafFolder) onToggleSafResidual() else folderPickerLauncher.launch(initialStorageUri)
                            },
                            onToggleItem = { itemId -> onToggleCleanItem(CleanItemCategory.RESIDUAL, itemId) },
                            rowTestTag = "clean_residual_card"
                        )
                    }
                }
            }

            // Section 2: Standalone single-purpose RAM & CPU tools
            item(key = "tools_section_label") {
                Text(
                    text = stringResource(R.string.clean_section_tools),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)
                )
            }

            item(key = "standalone_tools") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    tonalElevation = 0.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        StandaloneToolRow(
                            icon = Icons.Rounded.Memory,
                            accent = MaterialTheme.colorScheme.primary,
                            accentContainer = MaterialTheme.colorScheme.primaryContainer,
                            title = stringResource(R.string.clean_ram_title),
                            subtitle = "Trống ${FormatUtils.formatRamMbOrGb(snapshot.availableRamBytes)} / ${FormatUtils.formatRamMbOrGb(snapshot.totalRamBytes)}",
                            actionLabel = stringResource(R.string.clean_ram_action),
                            enabled = !isCleaning,
                            onClick = onBoostRamOnly,
                            testTag = "boost_ram_button"
                        )
                        HairlineInsetDivider()
                        StandaloneToolRow(
                            icon = Icons.Rounded.Speed,
                            accent = semantic.cpuAccent,
                            accentContainer = semantic.cpuContainer,
                            title = stringResource(R.string.clean_cpu_title),
                            subtitle = "${snapshot.cpuCores} nhân • ${snapshot.cpuUsagePercent}% • ${FormatUtils.formatTemp(snapshot.batteryTempCelsius)}",
                            actionLabel = stringResource(R.string.clean_cpu_action),
                            enabled = !isCleaning,
                            onClick = onOptimizeCpuOnly,
                            testTag = "optimize_cpu_button"
                        )
                    }
                }
            }

            // Collapsible Android Native Shortcuts
            item(key = "shortcuts_accordion") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    tonalElevation = 0.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val chevronRotation by if (ultraLiteMode) {
                            androidx.compose.runtime.rememberUpdatedState(if (showShortcuts) 180f else 0f)
                        } else {
                            animateFloatAsState(
                                targetValue = if (showShortcuts) 180f else 0f,
                                animationSpec = tween(180),
                                label = "shortcuts_chevron"
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showShortcuts = !showShortcuts }
                                .padding(horizontal = 20.dp, vertical = 16.dp)
                                .testTag("toggle_shortcuts_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.shortcuts_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.shortcuts_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = stringResource(R.string.clean_cd_toggle_expand),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(24.dp)
                                    .rotate(chevronRotation)
                            )
                        }

                        if (showShortcuts) {
                            HairlineInsetDivider()
                            ShortcutRow(
                                icon = Icons.Rounded.Storage,
                                title = stringResource(R.string.shortcut_storage_title),
                                description = stringResource(R.string.shortcut_storage_desc),
                                onClick = { onOpenShortcut(SystemShortcutType.STORAGE) },
                                testTag = "shortcut_storage"
                            )
                            ShortcutRow(
                                icon = Icons.Rounded.Apps,
                                title = stringResource(R.string.shortcut_apps_title),
                                description = stringResource(R.string.shortcut_apps_desc),
                                onClick = { onOpenShortcut(SystemShortcutType.APPS) },
                                testTag = "shortcut_apps"
                            )
                            ShortcutRow(
                                icon = Icons.Rounded.BatterySaver,
                                title = stringResource(R.string.shortcut_battery_title),
                                description = stringResource(R.string.shortcut_battery_desc),
                                onClick = { onOpenShortcut(SystemShortcutType.BATTERY_SAVER) },
                                testTag = "shortcut_battery"
                            )
                            ShortcutRow(
                                icon = Icons.Rounded.BrightnessLow,
                                title = stringResource(R.string.shortcut_display_title),
                                description = stringResource(R.string.shortcut_display_desc),
                                onClick = { onOpenShortcut(SystemShortcutType.DISPLAY) },
                                testTag = "shortcut_display"
                            )
                        }
                    }
                }
            }

            item(key = "clean_bottom_spacer") {
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // Sticky bottom action bar strictly for Storage cleaning
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, semantic.cardBorder),
            tonalElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                val storageCount = selection.storageSelectedCount
                val buttonLabel = when {
                    storageCount == 0 -> stringResource(R.string.clean_nothing_selected)
                    selectedStorageBytes > 0L -> stringResource(
                        R.string.clean_storage_action_size,
                        FormatUtils.formatCleanSizeVi(selectedStorageBytes)
                    )
                    else -> stringResource(R.string.clean_storage_action)
                }

                Button(
                    onClick = onCleanStorageOnly,
                    enabled = !isCleaning && storageCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("clean_selected_button"),
                    shape = RoundedCornerShape(50.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    if (isCleaning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.action_cleaning))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = buttonLabel,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandaloneToolRow(
    icon: ImageVector,
    accent: Color,
    accentContainer: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = accentContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.padding(10.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(50.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag(testTag)
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ExpandableCleanRow(
    title: String,
    sizeText: String,
    checked: Boolean,
    expanded: Boolean,
    ultraLiteMode: Boolean,
    items: List<CleanItem>,
    category: CleanItemCategory,
    excludedItemIds: Set<String>,
    emptyNote: String,
    needsFolderPrompt: Boolean,
    onPickFolder: () -> Unit,
    onToggleExpand: () -> Unit,
    onToggleCheck: () -> Unit,
    onToggleItem: (String) -> Unit,
    rowTestTag: String
) {
    val rotation by if (ultraLiteMode) {
        androidx.compose.runtime.rememberUpdatedState(if (expanded) 180f else 0f)
    } else {
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = tween(160),
            label = "row_chevron"
        )
    }
    val expandCd = stringResource(R.string.clean_cd_toggle_expand)
    val selectCd = stringResource(R.string.clean_cd_toggle_select)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTestTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp)
                    .semantics { contentDescription = "$title, $expandCd" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(rotation)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = sizeText,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (checked) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleCheck)
                    .semantics { contentDescription = "$selectCd: $title" },
                contentAlignment = Alignment.Center
            ) {
                CircularCheckIndicator(checked = checked)
            }
        }

        if (ultraLiteMode) {
            if (expanded) {
                CleanRowItemsList(
                    items = items,
                    category = category,
                    categoryChecked = checked,
                    excludedItemIds = excludedItemIds,
                    emptyNote = emptyNote,
                    needsFolderPrompt = needsFolderPrompt,
                    onPickFolder = onPickFolder,
                    onToggleItem = onToggleItem
                )
            }
        } else {
            AnimatedVisibility(visible = expanded) {
                CleanRowItemsList(
                    items = items,
                    category = category,
                    categoryChecked = checked,
                    excludedItemIds = excludedItemIds,
                    emptyNote = emptyNote,
                    needsFolderPrompt = needsFolderPrompt,
                    onPickFolder = onPickFolder,
                    onToggleItem = onToggleItem
                )
            }
        }
    }
}

@Composable
private fun CleanRowItemsList(
    items: List<CleanItem>,
    category: CleanItemCategory,
    categoryChecked: Boolean,
    excludedItemIds: Set<String>,
    emptyNote: String,
    needsFolderPrompt: Boolean,
    onPickFolder: () -> Unit,
    onToggleItem: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        if (items.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = emptyNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (needsFolderPrompt) {
                    TextButton(
                        onClick = onPickFolder,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_choose_folder),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        } else {
            items.forEach { item ->
                val itemChecked = categoryChecked && item.id !in excludedItemIds
                CleanSubItemRow(
                    item = item,
                    category = category,
                    checked = itemChecked,
                    onToggle = { onToggleItem(item.id) }
                )
            }
        }
    }
}

@Composable
private fun CleanSubItemRow(
    item: CleanItem,
    category: CleanItemCategory,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val semantic = TinhGonTheme.semantic
    val selectCd = stringResource(R.string.clean_cd_toggle_select)

    val (icon, iconTint, iconBg) = when {
        item.isDirectory -> Triple(Icons.Rounded.Folder, semantic.moderate, semantic.moderateContainer)
        item.isCache -> Triple(Icons.Rounded.Cached, semantic.healthy, semantic.healthyContainer)
        category == CleanItemCategory.APK -> Triple(
            Icons.Rounded.Android,
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer
        )
        category == CleanItemCategory.JUNK -> Triple(
            Icons.AutoMirrored.Rounded.InsertDriveFile,
            semantic.storageAccent,
            semantic.storageContainer
        )
        else -> Triple(
            Icons.Rounded.DeleteOutline,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 24.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconBg,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (item.sizeBytes > 0L || !item.isDirectory) {
            Text(
                text = FormatUtils.formatCleanSizeVi(item.sizeBytes),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                color = if (checked) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggle)
                .semantics { contentDescription = "$selectCd: ${item.name}" },
            contentAlignment = Alignment.Center
        ) {
            CircularCheckIndicator(checked = checked)
        }
    }
}

@Composable
private fun CircularCheckIndicator(checked: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val outlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .then(
                if (checked) {
                    Modifier.background(primary)
                } else {
                    Modifier.border(width = 1.6.dp, color = outlineColor, shape = CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = onPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun HairlineInsetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        thickness = 0.75.dp,
        color = TinhGonTheme.semantic.cardBorder.copy(alpha = 0.7f)
    )
}

@Composable
private fun ShortcutRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = stringResource(R.string.action_open),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}
