package org.centerpointvfd.atak.signals.model

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Thread-safe store holding all tracked water tenders (local + remote CoT),
 * producing a sorted queue for Incident Command:
 * 1) Active enroute/refilling tenders sorted by earliest ETA first (soonest/most-overdue at top).
 * 2) Enroute tenders with unknown ETA.
 * 3) On-scene / supplying / staged / returned tenders.
 */
class TenderTrackerStore {

    fun interface Listener {
        fun onTendersUpdated()
    }

    private val entries = ConcurrentHashMap<String, TenderStatus>()
    private val listeners = CopyOnWriteArrayList<Listener>()

    fun addListener(listener: Listener) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun upsert(status: TenderStatus) {
        val existing = entries[status.uid]
        if (existing != null && status.lastUpdatedEpochMs < existing.lastUpdatedEpochMs) {
            return
        }
        entries[status.uid] = status
        notifyListeners()
    }

    fun get(uid: String): TenderStatus? = entries[uid]

    fun acknowledge(uid: String): TenderStatus? {
        val current = entries[uid] ?: return null
        val updated = current.copy(acknowledged = true)
        entries[uid] = updated
        notifyListeners()
        return updated
    }

    fun remove(uid: String) {
        if (entries.remove(uid) != null) {
            notifyListeners()
        }
    }

    fun clear() {
        entries.clear()
        notifyListeners()
    }

    fun sortedSnapshot(nowEpochMs: Long = System.currentTimeMillis()): List<TenderStatus> {
        return entries.values.sortedWith(
            Comparator { a, b ->
                val aGroup = sortBucket(a, nowEpochMs)
                val bGroup = sortBucket(b, nowEpochMs)
                if (aGroup != bGroup) return@Comparator aGroup.compareTo(bGroup)

                val aEta = a.etaEpochMs
                val bEta = b.etaEpochMs
                if (aEta != null && bEta != null) {
                    val etaCmp = aEta.compareTo(bEta)
                    if (etaCmp != 0) return@Comparator etaCmp
                } else if (aEta != null) {
                    return@Comparator -1
                } else if (bEta != null) {
                    return@Comparator 1
                }
                a.callsign.compareTo(b.callsign, ignoreCase = true)
            }
        )
    }

    fun totalOnSceneGallons(nowEpochMs: Long = System.currentTimeMillis()): Int {
        return entries.values
            .filter { !it.status.isEnrouteOrRefilling && !it.isStale(nowEpochMs) }
            .sumOf { it.currentGallons() }
    }

    fun activeEnrouteCount(): Int {
        return entries.values.count { it.status.isEnrouteOrRefilling }
    }

    fun overdueCount(nowEpochMs: Long = System.currentTimeMillis()): Int {
        return entries.values.count { it.trackerPhase(nowEpochMs) == TrackerPhase.OVERDUE }
    }

    private fun sortBucket(status: TenderStatus, nowEpochMs: Long): Int {
        return when {
            status.status.isEnrouteOrRefilling && !status.isStale(nowEpochMs) -> 0
            status.status.isEnrouteOrRefilling && status.isStale(nowEpochMs) -> 1
            !status.isStale(nowEpochMs) -> 2
            else -> 3
        }
    }

    private fun notifyListeners() {
        for (listener in listeners) {
            listener.onTendersUpdated()
        }
    }
}
