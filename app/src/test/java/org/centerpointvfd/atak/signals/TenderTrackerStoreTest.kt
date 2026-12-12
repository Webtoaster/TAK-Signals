package org.centerpointvfd.atak.signals

import org.centerpointvfd.atak.signals.model.TankFillLevel
import org.centerpointvfd.atak.signals.model.TenderOperationalState
import org.centerpointvfd.atak.signals.model.TenderStatus
import org.centerpointvfd.atak.signals.model.TenderTrackerStore
import org.junit.Assert.assertEquals
import org.junit.Test

class TenderTrackerStoreTest {

    @Test
    fun sortedSnapshot_ordersSoonestEtaFirstAndOnSceneLast() {
        val now = 1_700_000_000_000L
        val store = TenderTrackerStore()

        store.upsert(
            TenderStatus(
                uid = "T1",
                callsign = "Tender 1",
                eventId = "e1",
                status = TenderOperationalState.ON_SCENE_STAGED,
                tankStatus = TankFillLevel.FULL,
                tankCapacityGal = 2500,
                lastUpdatedEpochMs = now,
                staleEpochMs = now + 40 * 60_000L
            )
        )
        store.upsert(
            TenderStatus(
                uid = "T4",
                callsign = "Tender 4",
                eventId = "e4",
                status = TenderOperationalState.REFILLING,
                tankStatus = TankFillLevel.EMPTY,
                tankCapacityGal = 2000,
                etaEpochMs = now + 18 * 60_000L,
                etaMinutes = 18,
                lastUpdatedEpochMs = now,
                staleEpochMs = now + 40 * 60_000L
            )
        )
        store.upsert(
            TenderStatus(
                uid = "T2",
                callsign = "Tender 2",
                eventId = "e2",
                status = TenderOperationalState.INBOUND_FULL,
                tankStatus = TankFillLevel.FULL,
                tankCapacityGal = 3000,
                etaEpochMs = now + 5 * 60_000L,
                etaMinutes = 5,
                lastUpdatedEpochMs = now,
                staleEpochMs = now + 40 * 60_000L
            )
        )

        val sorted = store.sortedSnapshot(now)
        assertEquals(listOf("T2", "T4", "T1"), sorted.map { it.uid })
        assertEquals(2500, store.totalOnSceneGallons(now))
        assertEquals(2, store.activeEnrouteCount())
    }

    @Test
    fun ignoresOutOfOrderOlderUpdates() {
        val now = 1_700_000_000_000L
        val store = TenderTrackerStore()

        val newer = TenderStatus(
            uid = "T4",
            callsign = "Tender 4",
            eventId = "e2",
            status = TenderOperationalState.RETURNED,
            tankStatus = TankFillLevel.FULL,
            tankCapacityGal = 2000,
            lastUpdatedEpochMs = now + 10_000L,
            staleEpochMs = now + 40 * 60_000L
        )
        val older = TenderStatus(
            uid = "T4",
            callsign = "Tender 4",
            eventId = "e1",
            status = TenderOperationalState.REFILLING,
            tankStatus = TankFillLevel.EMPTY,
            tankCapacityGal = 2000,
            etaEpochMs = now + 10 * 60_000L,
            lastUpdatedEpochMs = now,
            staleEpochMs = now + 40 * 60_000L
        )

        store.upsert(newer)
        store.upsert(older)

        assertEquals(TenderOperationalState.RETURNED, store.get("T4")?.status)
    }
}
