package org.centerpointvfd.atak.signals.model

/**
 * Classification used for UI badges, sorting, and marker styling.
 */
enum class TrackerPhase(val label: String) {
    REFILLING("REFILLING"),
    INBOUND("INBOUND"),
    DUE_SOON("DUE SOON"),
    OVERDUE("OVERDUE"),
    ON_SCENE("ON SCENE"),
    STALE("SIGNAL STALE")
}

/**
 * Immutable state snapshot for a water tender tracked on the fireground.
 */
data class TenderStatus(
    val uid: String,
    val callsign: String,
    val shortTag: String = TenderProfile.deriveShortTag(callsign),
    val eventId: String,
    val status: TenderOperationalState,
    val tankStatus: TankFillLevel,
    val tankCapacityGal: Int,
    val pumpGpm: Int = TenderProfile.DEFAULT_PUMP_GPM,
    val departedAtEpochMs: Long? = null,
    val etaEpochMs: Long? = null,
    val etaMinutes: Int? = null,
    val dumpedAtEpochMs: Long? = null,
    val lastUpdatedEpochMs: Long,
    val staleEpochMs: Long,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val hae: Double = 0.0,
    val acknowledged: Boolean = false
) {
    fun currentGallons(): Int = tankStatus.estimatedGallons(tankCapacityGal)

    fun isStale(nowEpochMs: Long): Boolean = nowEpochMs > staleEpochMs

    fun trackerPhase(nowEpochMs: Long): TrackerPhase {
        if (isStale(nowEpochMs)) return TrackerPhase.STALE
        val eta = etaEpochMs
        if (status.isEnrouteOrRefilling) {
            if (eta != null) {
                val remainingMs = eta - nowEpochMs
                if (remainingMs < 0L) return TrackerPhase.OVERDUE
                if (remainingMs <= DUE_SOON_THRESHOLD_MS) return TrackerPhase.DUE_SOON
            }
            return if (status == TenderOperationalState.INBOUND_FULL ||
                status == TenderOperationalState.RETURNING_FULL
            ) {
                TrackerPhase.INBOUND
            } else {
                TrackerPhase.REFILLING
            }
        }
        return TrackerPhase.ON_SCENE
    }

    /**
     * Compact map label readable at a glance without opening radial menus:
     * e.g., "T4 · FULL", "T4 · EMPTY (14m)", "T4 · +02:15", "T4 · STALE".
     */
    fun compactMapLabel(nowEpochMs: Long): String {
        val phase = trackerPhase(nowEpochMs)
        if (phase == TrackerPhase.STALE) {
            return "$shortTag · STALE"
        }
        val eta = etaEpochMs
        if (status.isEnrouteOrRefilling) {
            return if (eta != null) {
                val diffMs = eta - nowEpochMs
                if (diffMs < 0L) {
                    "$shortTag · ${CountdownFormatter.formatCountdown(eta, nowEpochMs)}"
                } else {
                    val mins = CountdownFormatter.remainingWholeMinutesCeil(eta, nowEpochMs)
                    "$shortTag · ${tankStatus.shortLabel} (${mins}m)"
                }
            } else {
                "$shortTag · ${tankStatus.shortLabel} (UNK)"
            }
        }
        return "$shortTag · ${tankStatus.shortLabel}"
    }

    /**
     * Human-readable sentence matching the proposal's 10 operational statuses.
     */
    fun humanReadableSummary(nowEpochMs: Long): String {
        val galStr = CountdownFormatter.formatGallons(
            if (tankStatus == TankFillLevel.EMPTY) tankCapacityGal else currentGallons()
        )
        val eta = etaEpochMs
        val etaMinStr = when {
            eta != null -> "${CountdownFormatter.remainingWholeMinutesCeil(eta, nowEpochMs).coerceAtLeast(0)} min"
            etaMinutes != null -> "$etaMinutes min"
            else -> null
        }

        return when (status) {
            TenderOperationalState.INBOUND_FULL,
            TenderOperationalState.RETURNING_FULL -> {
                if (etaMinStr != null && eta != null) {
                    "${tankStatus.proseLabel} and Inbound to Fireground with $galStr gal (ETA $etaMinStr, ${CountdownFormatter.formatClock(eta)})"
                } else {
                    "${tankStatus.proseLabel} and Inbound to Fireground with $galStr gal"
                }
            }
            TenderOperationalState.ON_SCENE_STAGED,
            TenderOperationalState.RETURNED -> {
                "${tankStatus.proseLabel} and Staged on Fireground with $galStr gal"
            }
            TenderOperationalState.SUPPLYING -> {
                "${tankStatus.proseLabel} and Supplying Water to Engine with $galStr gal"
            }
            TenderOperationalState.DUMPED_ON_SCENE -> {
                val dumpedMin = dumpedAtEpochMs?.let { CountdownFormatter.elapsedWholeMinutes(it, nowEpochMs) } ?: 0L
                "Empty, having Dumped $galStr gal ${dumpedMin}m ago and On Scene"
            }
            TenderOperationalState.REFILLING -> {
                val dumpedMin = dumpedAtEpochMs?.let { CountdownFormatter.elapsedWholeMinutes(it, nowEpochMs) }
                val dumpedPart = if (dumpedMin != null) "having Dumped $galStr gal ${dumpedMin}m ago and " else ""
                if (eta != null) {
                    val mins = CountdownFormatter.remainingWholeMinutesCeil(eta, nowEpochMs)
                    val etaPhrase = if (mins >= 0) "ETA ${mins}m (${CountdownFormatter.formatClock(eta)})" else "OVERDUE (${CountdownFormatter.formatCountdown(eta, nowEpochMs)})"
                    "Empty, ${dumpedPart}Enroute to Refill ($etaPhrase)"
                } else {
                    "Empty, ${dumpedPart}Enroute to Refill (unknown return ETA)"
                }
            }
        }
    }

    /**
     * Plain-text fallback <remarks> for non-plugin TAK clients.
     */
    fun fallbackRemarks(nowEpochMs: Long): String {
        return "$callsign (${CountdownFormatter.formatGallons(tankCapacityGal)} gal): ${humanReadableSummary(nowEpochMs)}"
    }

    companion object {
        const val DUE_SOON_THRESHOLD_MS = 3L * 60_000L
        const val MIN_STALE_WINDOW_MINUTES = 40
    }
}
