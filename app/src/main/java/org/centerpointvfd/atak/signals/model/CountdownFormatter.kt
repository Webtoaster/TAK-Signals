package org.centerpointvfd.atak.signals.model

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Pure-JVM formatting helpers for UTC ISO-8601 CoT timestamps, MM:SS countdowns,
 * local arrival clock display, and compact map marker labels.
 */
object CountdownFormatter {

    private val isoUtcMillisFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
        }
    }

    private val isoUtcSecFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
        }
    }

    private val localClockFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("HH:mm", Locale.US)
        }
    }

    fun formatIsoUtc(epochMs: Long): String {
        return isoUtcSecFormat.get()!!.format(Date(epochMs))
    }

    fun parseIsoUtc(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        return try {
            isoUtcMillisFormat.get()!!.parse(trimmed)?.time
        } catch (_: Exception) {
            try {
                isoUtcSecFormat.get()!!.parse(trimmed)?.time
            } catch (_: Exception) {
                null
            }
        }
    }

    fun formatClock(epochMs: Long): String {
        return localClockFormat.get()!!.format(Date(epochMs))
    }

    fun formatGallons(gallons: Int): String {
        return NumberFormat.getIntegerInstance(Locale.US).format(gallons.coerceAtLeast(0))
    }

    /**
     * Formats remaining time against an ETA timestamp:
     * - Positive remaining -> "MM:SS" (e.g., "06:40")
     * - Past ETA -> "+MM:SS" (e.g., "+02:15")
     */
    fun formatCountdown(etaEpochMs: Long, nowEpochMs: Long): String {
        val diffMs = etaEpochMs - nowEpochMs
        val totalSeconds = abs(diffMs) / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val base = String.format(Locale.US, "%02d:%02d", minutes, seconds)
        return if (diffMs < 0L) "+$base" else base
    }

    fun remainingWholeMinutesCeil(etaEpochMs: Long, nowEpochMs: Long): Long {
        val diffMs = etaEpochMs - nowEpochMs
        return if (diffMs >= 0L) {
            ceil(diffMs / 60_000.0).toLong().coerceAtLeast(0L)
        } else {
            -(abs(diffMs) / 60_000L)
        }
    }

    fun elapsedWholeMinutes(sinceEpochMs: Long, nowEpochMs: Long): Long {
        if (sinceEpochMs <= 0L || nowEpochMs <= sinceEpochMs) return 0L
        return (nowEpochMs - sinceEpochMs) / 60_000L
    }
}
