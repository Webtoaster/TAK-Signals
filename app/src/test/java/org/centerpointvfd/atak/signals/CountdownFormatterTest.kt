package org.centerpointvfd.atak.signals

import org.centerpointvfd.atak.signals.model.CountdownFormatter
import org.centerpointvfd.atak.signals.model.TankFillLevel
import org.centerpointvfd.atak.signals.model.TenderOperationalState
import org.centerpointvfd.atak.signals.model.TenderStatus
import org.centerpointvfd.atak.signals.model.TrackerPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CountdownFormatterTest {

    @Test
    fun formatCountdown_positiveAndOverdue() {
        val now = 1_700_000_000_000L
        val etaFuture = now + (6 * 60 + 40) * 1000L
        assertEquals("06:40", CountdownFormatter.formatCountdown(etaFuture, now))

        val etaPast = now - (2 * 60 + 15) * 1000L
        assertEquals("+02:15", CountdownFormatter.formatCountdown(etaPast, now))
    }

    @Test
    fun isoUtcRoundTrip() {
        val epoch = 1_796_820_420_000L
        val iso = CountdownFormatter.formatIsoUtc(epoch)
        val parsed = CountdownFormatter.parseIsoUtc(iso)
        assertNotNull(parsed)
        assertEquals(epoch, parsed)
    }

    @Test
    fun compactMapLabel_andPhaseTransitions() {
        val now = 1_700_000_000_000L
        val refilling = TenderStatus(
            uid = "FIRE-TENDER-04",
            callsign = "Tender 4",
            shortTag = "T4",
            eventId = "e1",
            status = TenderOperationalState.REFILLING,
            tankStatus = TankFillLevel.EMPTY,
            tankCapacityGal = 2000,
            etaEpochMs = now + 14 * 60_000L,
            etaMinutes = 14,
            lastUpdatedEpochMs = now,
            staleEpochMs = now + 40 * 60_000L
        )
        assertEquals("T4 · EMPTY (14m)", refilling.compactMapLabel(now))
        assertEquals(TrackerPhase.REFILLING, refilling.trackerPhase(now))

        val dueSoonNow = now + 12 * 60_000L
        assertEquals(TrackerPhase.DUE_SOON, refilling.trackerPhase(dueSoonNow))

        val overdueNow = now + 16 * 60_000L + 15_000L
        assertEquals(TrackerPhase.OVERDUE, refilling.trackerPhase(overdueNow))
        assertEquals("T4 · +02:15", refilling.compactMapLabel(overdueNow))

        val staleNow = now + 45 * 60_000L
        assertEquals(TrackerPhase.STALE, refilling.trackerPhase(staleNow))
        assertEquals("T4 · STALE", refilling.compactMapLabel(staleNow))
    }
}
