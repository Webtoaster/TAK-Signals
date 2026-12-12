package org.centerpointvfd.atak.signals

import org.centerpointvfd.atak.signals.cot.TenderCotCodec
import org.centerpointvfd.atak.signals.model.CountdownFormatter
import org.centerpointvfd.atak.signals.model.TankFillLevel
import org.centerpointvfd.atak.signals.model.TenderOperationalState
import org.centerpointvfd.atak.signals.model.TenderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TenderCotCodecTest {

    @Test
    fun detailAttributesRoundTrip() {
        val now = 1_765_283_820_000L
        val eta = now + 20 * 60_000L
        val stale = now + 40 * 60_000L

        val original = TenderStatus(
            uid = "FIRE-TENDER-04",
            callsign = "Tender 4",
            shortTag = "T4",
            eventId = "refill-20261209-123700-t4",
            status = TenderOperationalState.REFILLING,
            tankStatus = TankFillLevel.EMPTY,
            tankCapacityGal = 2000,
            pumpGpm = 500,
            departedAtEpochMs = now,
            etaEpochMs = eta,
            etaMinutes = 20,
            dumpedAtEpochMs = now,
            lastUpdatedEpochMs = now,
            staleEpochMs = stale,
            lat = 30.2672,
            lon = -97.7431,
            hae = 150.0
        )

        val attrs = TenderCotCodec.buildDetailAttributes(original)
        assertEquals("refilling", attrs["status"])
        assertEquals("empty", attrs["tankStatus"])
        assertEquals("2000", attrs["tankCapacityGal"])
        assertEquals("20", attrs["etaMinutes"])
        assertEquals(CountdownFormatter.formatIsoUtc(eta), attrs["eta"])

        val parsed = TenderCotCodec.parseDetailAttributes(
            uid = "FIRE-TENDER-04",
            callsign = "Tender 4",
            attrs = attrs,
            eventTimeMs = now,
            eventStaleMs = stale,
            lat = 30.2672,
            lon = -97.7431,
            hae = 150.0
        )

        assertEquals(original.uid, parsed.uid)
        assertEquals(original.callsign, parsed.callsign)
        assertEquals(original.status, parsed.status)
        assertEquals(original.tankStatus, parsed.tankStatus)
        assertEquals(original.tankCapacityGal, parsed.tankCapacityGal)
        assertEquals(original.etaEpochMs, parsed.etaEpochMs)
        assertEquals(original.etaMinutes, parsed.etaMinutes)
    }

    @Test
    fun fallbackRemarksAreReadableForNonPluginClients() {
        val now = 1_765_283_820_000L
        val status = TenderStatus(
            uid = "FIRE-TENDER-04",
            callsign = "Tender 4",
            eventId = "e1",
            status = TenderOperationalState.REFILLING,
            tankStatus = TankFillLevel.EMPTY,
            tankCapacityGal = 2000,
            departedAtEpochMs = now,
            etaEpochMs = now + 20 * 60_000L,
            etaMinutes = 20,
            dumpedAtEpochMs = now,
            lastUpdatedEpochMs = now,
            staleEpochMs = now + 40 * 60_000L
        )
        val remarks = status.fallbackRemarks(now)
        assertTrue(remarks.contains("Tender 4"))
        assertTrue(remarks.contains("2,000 gal"))
        assertTrue(remarks.contains("Refill"))
    }
}
