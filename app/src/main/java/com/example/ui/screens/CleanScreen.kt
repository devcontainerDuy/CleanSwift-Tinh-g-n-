package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FormatUtils
import com.example.data.SystemShortcutType
import com.example.model.CleanSelection
import com.example.model.SystemSnapshot
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TinhGonTheme

@Composable
fun CleanScreen(
    snapshot: SystemSnapshot,
    selection: CleanSelection,
    hasSafFolder: Boolean,
    isCleaning: Boolean,
    onToggleAppCache: () -> Unit,
    onToggleSafJunk: () -> Unit,
    onToggleRam: () -> Unit,
    onToggleCpu: () -> Unit,
    onSafFolderPicked: (android.net.Uri?) -> Unit,
    onClearSafFolder: () -> Unit,
    onCleanSelected: () -> Unit,
    onOpenShortcut: (SystemShortcutType) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = TinhGonTheme.semantic
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = onSafFolderPicked
    )

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "clean_header") {
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = stringResource(R.string.clean_screen_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.clean_screen_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // App Cache
            item(key = "item_cache") {
                CleanOptionCard(
                    icon = Icons.Rounded.DeleteSweep,
                    accent = semantic.storageAccent,
                    accentContainer = semantic.storageContainer,
                    title = stringResource(R.string.clean_cache_title),
                    description = stringResource(R.string.clean_cache_desc),
                    badgeValue = FormatUtils.formatBytes(snapshot.appCacheBytes),
                    checked = selection.includeAppCache,
                    onToggle = onToggleAppCache,
                    testTag = "clean_cache_card"
                )
            }

            // SAF Folder Junk (Zero-permission compliant Storage Access Framework)
            item(key = "item_saf") {
                val safSummary = snapshot.safSummary
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clean_saf_card"),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    tonalElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = hasSafFolder, onClick = onToggleSafJunk),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.moderateContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = semantic.moderate,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.clean_saf_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (safSummary != null) {
                                        stringResource(
                                            R.string.clean_saf_selected_desc,
                                            safSummary.folderName,
                                            safSummary.junkFileCount
                                        )
                                    } else {
                                        stringResource(R.string.clean_saf_empty_desc)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (hasSafFolder) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = FormatUtils.formatBytes(safSummary?.junkBytes ?: 0L),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = semantic.moderate
                                )
                                Checkbox(
                                    checked = selection.includeSafJunk,
                                    onCheckedChange = { onToggleSafJunk() },
                                    modifier = Modifier.testTag("clean_saf_checkbox")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { folderPickerLauncher.launch(null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pick_saf_folder_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        if (hasSafFolder) R.string.action_change_folder else R.string.action_choose_folder
                                    ),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            if (hasSafFolder) {
                                TextButton(
                                    onClick = onClearSafFolder,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("clear_saf_folder_button")
                                ) {
                                    Text(text = stringResource(R.string.action_clear_folder))
                                }
                            }
                        }
                    }
                }
            }

            // RAM Boost
            item(key = "item_ram") {
                CleanOptionCard(
                    icon = Icons.Rounded.Memory,
                    accent = MaterialTheme.colorScheme.primary,
                    accentContainer = MaterialTheme.colorScheme.primaryContainer,
                    title = stringResource(R.string.clean_ram_title),
                    description = stringResource(R.string.clean_ram_desc),
                    badgeValue = "Trống ${FormatUtils.formatRamMbOrGb(snapshot.availableRamBytes)}",
                    checked = selection.includeRamBoost,
                    onToggle = onToggleRam,
                    testTag = "clean_ram_card"
                )
            }

            // CPU Optimize
            item(key = "item_cpu") {
                CleanOptionCard(
                    icon = Icons.Rounded.Speed,
                    accent = semantic.cpuAccent,
                    accentContainer = semantic.cpuContainer,
                    title = stringResource(R.string.clean_cpu_title),
                    description = stringResource(R.string.clean_cpu_desc),
                    badgeValue = FormatUtils.formatTemp(snapshot.batteryTempCelsius),
                    checked = selection.includeCpuOptimize,
                    onToggle = onToggleCpu,
                    testTag = "clean_cpu_card"
                )
            }

            // Native Android Shortcuts (100% honest, Play-compliant way to clean other apps' cache)
            item(key = "shortcuts_header") {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = stringResource(R.string.shortcuts_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.shortcuts_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "shortcuts_list") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    tonalElevation = 0.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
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

            item(key = "clean_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // Sticky bottom action bar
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
                val activeCount = selection.selectedCount
                Button(
                    onClick = onCleanSelected,
                    enabled = !isCleaning && activeCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("clean_selected_button"),
                    shape = RoundedCornerShape(14.dp),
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
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (activeCount > 0) {
                                stringResource(R.string.action_clean_selected, activeCount)
                            } else {
                                stringResource(R.string.clean_nothing_selected)
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanOptionCard(
    icon: ImageVector,
    accent: Color,
    accentContainer: Color,
    title: String,
    description: String,
    badgeValue: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    val semantic = TinhGonTheme.semantic
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onToggle)
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (checked) 1.5.dp else 1.dp,
            color = if (checked) MaterialTheme.colorScheme.primary else semantic.cardBorder
        ),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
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
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = badgeValue,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = accent
                )
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onToggle() }
                )
            }
        }
    }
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
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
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
