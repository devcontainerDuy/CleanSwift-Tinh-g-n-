package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.FormatUtils
import com.example.model.CleanResult
import com.example.model.ThermalLevel
import com.example.ui.theme.TinhGonTheme

@Composable
fun CleanResultDialog(
    result: CleanResult,
    onDismiss: () -> Unit
) {
    val semantic = TinhGonTheme.semantic

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("clean_result_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = semantic.healthyContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.cd_status_icon),
                        tint = semantic.healthy,
                        modifier = Modifier.padding(14.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                val scopesCount = listOf(result.didCleanStorage, result.didBoostRam, result.cpuOptimized).count { it }
                val dialogTitle = when {
                    scopesCount >= 2 -> "Hoàn tất dọn nhanh"
                    result.didCleanStorage -> "Đã dọn bộ nhớ"
                    result.didBoostRam -> "Đã giải phóng RAM"
                    result.cpuOptimized -> "Đã tối ưu CPU"
                    else -> stringResource(R.string.result_dialog_title)
                }

                Text(
                    text = dialogTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = result.summaryNoteVi,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (result.didCleanStorage) {
                        ResultStatRow(
                            icon = Icons.Rounded.DeleteSweep,
                            tint = semantic.storageAccent,
                            label = stringResource(R.string.result_storage_freed),
                            value = FormatUtils.formatBytes(result.bytesFreed)
                        )
                        ResultStatRow(
                            icon = Icons.Rounded.Speed,
                            tint = semantic.cpuAccent,
                            label = stringResource(R.string.result_files_removed),
                            value = "${result.filesDeleted} tệp"
                        )
                    }
                    if (result.didBoostRam) {
                        ResultStatRow(
                            icon = Icons.Rounded.Memory,
                            tint = MaterialTheme.colorScheme.primary,
                            label = stringResource(R.string.result_ram_delta),
                            value = if (result.ramDeltaBytes > 0L) "+${FormatUtils.formatBytes(result.ramDeltaBytes)}" else "Ổn định"
                        )
                        if (result.ramAfterAvailBytes > 0L) {
                            ResultStatRow(
                                icon = Icons.Rounded.Memory,
                                tint = semantic.healthy,
                                label = "RAM trống hiện tại",
                                value = FormatUtils.formatRamMbOrGb(result.ramAfterAvailBytes)
                            )
                        }
                    }
                    if (result.cpuOptimized) {
                        val thermalText = when (result.thermalAfter) {
                            ThermalLevel.COOL -> stringResource(R.string.thermal_cool)
                            ThermalLevel.NORMAL -> stringResource(R.string.thermal_normal)
                            ThermalLevel.WARM -> stringResource(R.string.thermal_warm)
                            ThermalLevel.HOT -> stringResource(R.string.thermal_hot)
                            ThermalLevel.UNKNOWN -> stringResource(R.string.thermal_unknown)
                        }
                        ResultStatRow(
                            icon = Icons.Rounded.Thermostat,
                            tint = when (result.thermalAfter) {
                                ThermalLevel.HOT -> semantic.heavy
                                ThermalLevel.WARM -> semantic.moderate
                                else -> semantic.healthy
                            },
                            label = stringResource(R.string.result_thermal_now),
                            value = "${FormatUtils.formatTemp(result.tempAfterCelsius)} • $thermalText"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("result_done_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultStatRow(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
