package com.example.worker

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.FormatUtils
import com.example.data.SystemPreferences
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Lightweight periodic device health checker using WorkManager (no persistent service).
 * Posts a single gentle notification (with 6-hour cooldown) only when temperature is high,
 * free internal storage is low, or Android reports low-memory pressure.
 */
class HealthCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = SystemPreferences(applicationContext)
        val loaded = prefs.load(defaultLowRam = false)
        if (!loaded.smartAlertsEnabled) return Result.success()

        if (!canPostNotifications(applicationContext)) return Result.success()

        val now = System.currentTimeMillis()
        val lastAlert = prefs.getLastAlertTimestampMs()
        if (lastAlert > 0L && (now - lastAlert) < ALERT_COOLDOWN_MS) {
            return Result.success()
        }

        val tempCelsius = readBatteryTemperatureCelsius()
        val freeStorageInfo = readFreeStorageInfo()
        val isLowMemory = isSystemLowMemory()

        val alertMessage: String? = when {
            tempCelsius != null && tempCelsius >= TEMP_ALERT_CELSIUS -> {
                applicationContext.getString(
                    R.string.alert_msg_temp_high,
                    FormatUtils.formatTemp(tempCelsius)
                )
            }
            freeStorageInfo != null && freeStorageInfo.first < STORAGE_FREE_RATIO_ALERT -> {
                val pctFree = (freeStorageInfo.first * 100f).roundToInt().coerceAtLeast(1)
                applicationContext.getString(
                    R.string.alert_msg_storage_low,
                    FormatUtils.formatBytes(freeStorageInfo.second),
                    pctFree
                )
            }
            isLowMemory -> {
                applicationContext.getString(R.string.alert_msg_ram_low)
            }
            else -> null
        }

        if (alertMessage != null) {
            postGentleAlert(alertMessage)
            prefs.setLastAlertTimestampMs(now)
        }

        return Result.success()
    }

    private fun readBatteryTemperatureCelsius(): Float? {
        return try {
            val intent = applicationContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val rawTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?: Int.MIN_VALUE
            if (rawTenths == Int.MIN_VALUE || rawTenths <= 0) null else rawTenths / 10f
        } catch (_: Exception) {
            null
        }
    }

    private fun readFreeStorageInfo(): Pair<Float, Long>? {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            if (total <= 0L) null else (avail.toFloat() / total.toFloat()) to avail
        } catch (_: Exception) {
            null
        }
    }

    private fun isSystemLowMemory(): Boolean {
        return try {
            val am = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            memInfo.lowMemory
        } catch (_: Exception) {
            false
        }
    }

    private fun postGentleAlert(message: String) {
        ensureNotificationChannel(applicationContext)
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            openIntent,
            pendingFlags
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tinhgon)
            .setContentTitle(applicationContext.getString(R.string.alert_notif_title))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (canPostNotifications(applicationContext)) {
            runCatching {
                NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
            }
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "tinh_gon_health_check"
        private const val CHANNEL_ID = "tinh_gon_alerts"
        private const val NOTIFICATION_ID = 1001
        private const val CHECK_INTERVAL_HOURS = 3L
        private const val ALERT_COOLDOWN_MS = 6L * 60L * 60L * 1000L
        private const val TEMP_ALERT_CELSIUS = 42.0f
        private const val STORAGE_FREE_RATIO_ALERT = 0.12f

        fun schedule(context: Context) {
            val appCtx = context.applicationContext
            ensureNotificationChannel(appCtx)
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(false)
                .build()
            val request = PeriodicWorkRequestBuilder<HealthCheckWorker>(
                CHECK_INTERVAL_HOURS,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setInitialDelay(1L, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(UNIQUE_WORK_NAME)
        }

        private fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.alert_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.alert_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }
}
