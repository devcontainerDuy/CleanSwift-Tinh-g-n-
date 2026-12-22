package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FormatUtils
import com.example.model.AppPreferences
import com.example.model.SystemSnapshot
import com.example.model.ThermalLevel
import com.example.ui.components.HealthGaugeCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TinhGonTheme

@Composable
fun DashboardScreen(
    snapshot: SystemSnapshot,
    preferences: AppPreferences,
    isCleaning: Boolean,
    isScanning: Boolean,
    cleanProgressLabel: String,
    onQuickClean: () -> Unit,
    onRescan: () -> Unit,
    onBoostRam: () -> Unit,
    onCleanStorage: () -> Unit,
    onOptimizeCpu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = TinhGonTheme.semantic

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row with lightweight badges
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Proof-of-lightness badge showing this app's own real memory footprint
                Surface(
                    shape = RoundedCornerShape(50.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Eco,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(
                                R.string.badge_app_ram,
                                FormatUtils.formatBytes(snapshot.appRamBytes)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (snapshot.isLowRamDevice || preferences.ultraLiteMode) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (snapshot.isLowRamDevice) {
                        CompactPillBadge(
                            icon = Icons.Rounded.Memory,
                            text = stringResource(R.string.badge_low_ram),
                            container = semantic.moderateContainer,
                            tint = semantic.moderate
                        )
                    }
                    if (preferences.ultraLiteMode) {
                        CompactPillBadge(
                            icon = Icons.Rounded.Bolt,
                            text = stringResource(R.string.badge_lite_mode),
                            container = semantic.healthyContainer,
                            tint = semantic.healthy
                        )
                    }
                }
            }
        }

        // Hero Health Score Card
        item(key = "hero") {
            HealthGaugeCard(
                snapshot = snapshot,
                isCleaning = isCleaning,
                isScanning = isScanning,
                cleanProgressLabel = cleanProgressLabel,
                ultraLiteMode = preferences.ultraLiteMode,
                onQuickClean = onQuickClean,
                onRescan = onRescan
            )
        }

        // Real RAM & Storage Cards side-by-side
        item(key = "ram_storage_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val ramColor = when {
                    snapshot.ramUsedFraction >= 0.85f -> semantic.heavy
                    snapshot.ramUsedFraction >= 0.70f -> semantic.moderate
                    else -> MaterialTheme.colorScheme.primary
                }
                MetricGridCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ram_metric_card"),
                    icon = Icons.Rounded.Memory,
                    accent = ramColor,
                    accentContainer = if (snapshot.ramUsedFraction >= 0.85f) {
                        semantic.heavyContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    title = stringResource(R.string.metric_ram_title),
                    primaryValue = "${(snapshot.ramUsedFraction * 100).toInt()}%",
                    detailLine = stringResource(
                        R.string.metric_used_of_fmt,
                        FormatUtils.formatRamMbOrGb(snapshot.usedRamBytes),
                        FormatUtils.formatRamMbOrGb(snapshot.totalRamBytes)
                    ),
                    subHint = stringResource(R.string.metric_ram_boost_hint),
                    progress = snapshot.ramUsedFraction,
                    onClick = onBoostRam
                )

                val storageColor = when {
                    snapshot.storageUsedFraction >= 0.90f -> semantic.heavy
                    snapshot.storageUsedFraction >= 0.78f -> semantic.moderate
                    else -> semantic.storageAccent
                }
                MetricGridCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("storage_metric_card"),
                    icon = Icons.Rounded.Storage,
                    accent = storageColor,
                    accentContainer = semantic.storageContainer,
                    title = stringResource(R.string.metric_storage_title),
                    primaryValue = "${(snapshot.storageUsedFraction * 100).toInt()}%",
                    detailLine = stringResource(
                        R.string.metric_free_fmt,
                        FormatUtils.formatBytes(snapshot.availableStorageBytes)
                    ),
                    subHint = stringResource(R.string.metric_storage_clean_hint),
                    progress = snapshot.storageUsedFraction,
                    onClick = onCleanStorage
                )
            }
        }

        // Full-width CPU & Thermal Card
        item(key = "cpu_card") {
            val thermalRes = when (snapshot.thermalLevel) {
                ThermalLevel.COOL -> R.string.thermal_cool
                ThermalLevel.NORMAL -> R.string.thermal_normal
                ThermalLevel.WARM -> R.string.thermal_warm
                ThermalLevel.HOT -> R.string.thermal_hot
                ThermalLevel.UNKNOWN -> R.string.thermal_unknown
            }
            val thermalColor = when (snapshot.thermalLevel) {
                ThermalLevel.HOT -> semantic.heavy
                ThermalLevel.WARM -> semantic.moderate
                else -> semantic.healthy
            }
            val thermalContainer = when (snapshot.thermalLevel) {
                ThermalLevel.HOT -> semantic.heavyContainer
                ThermalLevel.WARM -> semantic.moderateContainer
                else -> semantic.healthyContainer
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClick = onOptimizeCpu)
                    .testTag("cpu_metric_card"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantic.cardBorder),
                tonalElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.cpuContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    tint = semantic.cpuAccent,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.metric_cpu_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val freqText = if (snapshot.cpuFreqMhz != null) {
                                    "${stringResource(R.string.metric_cores_fmt, snapshot.cpuCores)} • ${snapshot.cpuFreqMhz} MHz"
                                } else {
                                    "${stringResource(R.string.metric_cores_fmt, snapshot.cpuCores)} • ${snapshot.cpuSource.labelVi}"
                                }
                                Text(
                                    text = freqText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50.dp),
                            color = thermalContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Thermostat,
                                    contentDescription = null,
                                    tint = thermalColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = FormatUtils.formatTemp(snapshot.batteryTempCelsius),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = thermalColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${snapshot.cpuUsagePercent}%",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${stringResource(thermalRes)} • ${stringResource(R.string.metric_cpu_cool_hint)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LinearProgressIndicator(
                        progress = { (snapshot.cpuUsagePercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50.dp)),
                        color = semantic.cpuAccent,
                        trackColor = semantic.trackBackground,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
        }

        // Bottom clean history strip
        item(key = "summary_strip") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantic.cardBorder),
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.last_clean_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FormatUtils.formatRelativeTimeVi(preferences.lastCleanTimestampMs),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.total_freed_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FormatUtils.formatBytes(preferences.totalFreedBytes),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MetricGridCard(
    icon: ImageVector,
    accent: Color,
    accentContainer: Color,
    title: String,
    primaryValue: String,
    detailLine: String,
    subHint: String,
    progress: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = TinhGonTheme.semantic
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Text(
                    text = primaryValue,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detailLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50.dp)),
                color = accent,
                trackColor = semantic.trackBackground,
                strokeCap = StrokeCap.Round
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = subHint,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactPillBadge(
    icon: ImageVector,
    text: String,
    container: Color,
    tint: Color
) {
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = container
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = tint
            )
        }
    }
}
