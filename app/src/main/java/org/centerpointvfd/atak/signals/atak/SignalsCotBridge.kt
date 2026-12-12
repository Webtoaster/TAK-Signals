package org.centerpointvfd.atak.signals.atak

import android.os.Bundle
import com.atakmap.android.cot.CotMapComponent
import com.atakmap.comms.CommsMapComponent
import com.atakmap.comms.CotServiceRemote
import com.atakmap.coremap.cot.event.CotEvent
import com.atakmap.coremap.log.Log
import org.centerpointvfd.atak.signals.cot.TenderCotCodec
import org.centerpointvfd.atak.signals.model.TenderStatus
import org.centerpointvfd.atak.signals.model.TenderTrackerStore

/**
 * Bridges ATAK's CoT inbound listener and external dispatcher with [TenderTrackerStore].
 */
class SignalsCotBridge(
    private val store: TenderTrackerStore
) {
    private var registered = false

    private val cotListener = CotServiceRemote.CotEventListener { event: CotEvent?, _: Bundle? ->
        if (event == null) return@CotEventListener
        try {
            val parsed = TenderCotCodec.fromCotEvent(event) ?: return@CotEventListener
            store.upsert(parsed)
        } catch (t: Throwable) {
            Log.w(TAG, "Ignoring malformed tender CoT event", t)
        }
    }

    fun register() {
        if (registered) return
        try {
            CommsMapComponent.getInstance()?.addOnCotEventListener(cotListener)
            registered = true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to register CoT event listener", t)
        }
    }

    fun unregister() {
        if (!registered) return
        registered = false
        try {
            CommsMapComponent.getInstance()?.removeOnCotEventListener(cotListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister CoT event listener", t)
        }
    }

    fun broadcastStatus(status: TenderStatus) {
        // Update local store immediately so operator & IC views reflect it without waiting for loopback.
        store.upsert(status)

        try {
            val cotEvent = TenderCotCodec.toCotEvent(status)
            CotMapComponent.getExternalDispatcher().dispatch(cotEvent)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to dispatch outbound tender CoT event", t)
        }
    }

    companion object {
        private const val TAG = "SignalsCotBridge"
    }
}
