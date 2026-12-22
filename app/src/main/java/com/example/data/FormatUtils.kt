package com.example.data

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private const val KB = 1024L
    private const val MB = KB * 1024L
    private const val GB = MB * 1024L

    private val oneDecimal = DecimalFormat("0.0")
    private val timeFormat = SimpleDateFormat("HH:mm dd/MM", Locale.forLanguageTag("vi-VN"))

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= GB -> "${oneDecimal.format(safe.toDouble() / GB)} GB"
            safe >= MB -> {
                val mb = safe.toDouble() / MB
                if (mb >= 100.0) "${mb.toInt()} MB" else "${oneDecimal.format(mb)} MB"
            }
            safe >= KB -> "${(safe / KB)} KB"
            else -> "$safe B"
        }
    }

    fun formatCleanSizeVi(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe == 0L -> "0,00B"
            safe >= GB -> "${oneDecimal.format(safe.toDouble() / GB).replace('.', ',')}GB"
            safe >= MB -> {
                val mb = safe.toDouble() / MB
                if (mb >= 100.0) "${mb.toInt()}MB" else "${oneDecimal.format(mb).replace('.', ',')}MB"
            }
            safe >= KB -> "${(safe / KB)}KB"
            else -> "${safe}B"
        }
    }

    fun formatRamMbOrGb(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return if (safe >= GB) {
            "${oneDecimal.format(safe.toDouble() / GB)} GB"
        } else {
            "${(safe / MB)} MB"
        }
    }

    fun formatRelativeTimeVi(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "Chưa dọn"
        val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = diffMs / 3_600_000L
        val days = diffMs / 86_400_000L
        return when {
            minutes < 1 -> "Vừa xong"
            minutes < 60 -> "$minutes phút trước"
            hours < 24 -> "$hours giờ trước"
            days < 7 -> "$days ngày trước"
            else -> timeFormat.format(Date(timestampMs))
        }
    }

    fun formatTimestampShort(timestampMs: Long): String {
        if (timestampMs <= 0L) return "--"
        return timeFormat.format(Date(timestampMs))
    }

    fun formatTemp(celsius: Float?): String {
        return if (celsius == null) "-- °C" else "${oneDecimal.format(celsius)}°C"
    }
}
