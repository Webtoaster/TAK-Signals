package org.centerpointvfd.atak.signals.cot

import com.atakmap.coremap.cot.event.CotDetail
import com.atakmap.coremap.cot.event.CotEvent
import com.atakmap.coremap.cot.event.CotPoint
import com.atakmap.coremap.maps.time.CoordinatedTime
import org.centerpointvfd.atak.signals.model.CountdownFormatter
import org.centerpointvfd.atak.signals.model.TankFillLevel
import org.centerpointvfd.atak.signals.model.TenderOperationalState
import org.centerpointvfd.atak.signals.model.TenderProfile
import org.centerpointvfd.atak.signals.model.TenderStatus

/**
 * Serializes and parses CoT <event> payloads carrying the custom <tenderRefill />
 * detail block alongside standard <contact /> and human-readable <remarks />.
 */
object TenderCotCodec {

    const val TENDER_COT_TYPE = "a-f-G-E-V-C-W"
    const val DETAIL_ELEMENT_NAME = "tenderRefill"
    const val ALT_DETAIL_ELEMENT_NAME = "tenderStatus"

    fun toCotEvent(status: TenderStatus): CotEvent {
        val event = CotEvent()
        event.setUID(status.uid)
        event.setType(TENDER_COT_TYPE)
        event.setVersion(CotEvent.VERSION_2_0)
        event.setHow(CotEvent.HOW_MACHINE_GENERATED)

        val time = CoordinatedTime(status.lastUpdatedEpochMs)
        event.setTime(time)
        event.setStart(time)
        event.setStale(CoordinatedTime(status.staleEpochMs))

        event.setPoint(CotPoint(status.lat, status.lon, status.hae, 10.0, 15.0))

        val detail = CotDetail("detail")

        val contact = CotDetail("contact")
        contact.setAttribute("callsign", status.callsign)
        contact.setAttribute("endpoint", "*:-1:stcp")
        detail.addChild(contact)

        val remarks = CotDetail("remarks")
        remarks.setInnerText(status.fallbackRemarks(status.lastUpdatedEpochMs))
        detail.addChild(remarks)

        val refill = CotDetail(DETAIL_ELEMENT_NAME)
        for ((k, v) in buildDetailAttributes(status)) {
            refill.setAttribute(k, v)
        }
        detail.addChild(refill)

        event.setDetail(detail)
        return event
    }

    fun fromCotEvent(event: CotEvent, nowEpochMs: Long = System.currentTimeMillis()): TenderStatus? {
        if (!event.isValid) return null
        val uid = event.uid?.trim() ?: return null
        val refill = event.findDetail(DETAIL_ELEMENT_NAME)
            ?: event.findDetail(ALT_DETAIL_ELEMENT_NAME)
            ?: return null

        val contact = event.findDetail("contact")
        val callsign = contact?.getAttribute("callsign")?.takeIf { it.isNotBlank() }
            ?: refill.getAttribute("callsign")?.takeIf { it.isNotBlank() }
            ?: uid

        val point = event.cotPoint
        val lat = point?.lat ?: 0.0
        val lon = point?.lon ?: 0.0
        val hae = point?.hae ?: 0.0
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return null

        val timeMs = event.time?.milliseconds ?: nowEpochMs
        val staleMs = event.stale?.milliseconds
            ?: (timeMs + TenderStatus.MIN_STALE_WINDOW_MINUTES * 60_000L)

        val attrs = HashMap<String, String>()
        for (attr in refill.attributes) {
            attrs[attr.name] = attr.value
        }

        return parseDetailAttributes(
            uid = uid,
            callsign = callsign,
            attrs = attrs,
            eventTimeMs = timeMs,
            eventStaleMs = staleMs,
            lat = lat,
            lon = lon,
            hae = hae
        )
    }

    /**
     * Pure-JVM helper building the <tenderRefill /> attribute map so XML codec logic
     * can be unit-tested independently of Android / ATAK runtime classes.
     */
    fun buildDetailAttributes(status: TenderStatus): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["eventId"] = status.eventId
        map["status"] = status.status.wireValue
        map["tankStatus"] = status.tankStatus.wireValue
        map["shortTag"] = status.shortTag
        map["tankCapacityGal"] = status.tankCapacityGal.toString()
        map["pumpGpm"] = status.pumpGpm.toString()
        status.departedAtEpochMs?.let {
            map["departedAt"] = CountdownFormatter.formatIsoUtc(it)
        }
        status.etaEpochMs?.let {
            map["eta"] = CountdownFormatter.formatIsoUtc(it)
            map["etaEpochMs"] = it.toString()
        }
        status.etaMinutes?.let {
            map["etaMinutes"] = it.toString()
        }
        status.dumpedAtEpochMs?.let {
            map["dumpedAt"] = CountdownFormatter.formatIsoUtc(it)
        }
        return map
    }

    /**
     * Pure-JVM helper parsing <tenderRefill /> attributes defensively.
     */
    fun parseDetailAttributes(
        uid: String,
        callsign: String,
        attrs: Map<String, String>,
        eventTimeMs: Long,
        eventStaleMs: Long,
        lat: Double,
        lon: Double,
        hae: Double
    ): TenderStatus {
        val statusStr = attrs["status"] ?: attrs["state"]
        val opState = TenderOperationalState.fromWire(statusStr)
        val tankLevel = TankFillLevel.fromWire(attrs["tankStatus"])
        val shortTag = attrs["shortTag"]?.takeIf { it.isNotBlank() }
            ?: TenderProfile.deriveShortTag(callsign)

        val capacityGal = attrs["tankCapacityGal"]?.toIntOrNull()?.coerceIn(100, 50_000)
            ?: TenderProfile.DEFAULT_TANK_CAPACITY_GAL
        val pumpGpm = attrs["pumpGpm"]?.toIntOrNull()?.coerceIn(50, 10_000)
            ?: TenderProfile.DEFAULT_PUMP_GPM

        val departedAtMs = CountdownFormatter.parseIsoUtc(attrs["departedAt"])
        val dumpedAtMs = CountdownFormatter.parseIsoUtc(attrs["dumpedAt"])
        val etaMinutes = attrs["etaMinutes"]?.toIntOrNull()?.coerceIn(0, 1440)
        val etaEpochMs = attrs["etaEpochMs"]?.toLongOrNull()
            ?: CountdownFormatter.parseIsoUtc(attrs["eta"])
            ?: etaMinutes?.let { mins ->
                val base = departedAtMs ?: eventTimeMs
                base + mins * 60_000L
            }

        val eventId = attrs["eventId"]?.takeIf { it.isNotBlank() }
            ?: "tender-$uid-$eventTimeMs"

        val safeStaleMs = if (eventStaleMs >= eventTimeMs) {
            eventStaleMs
        } else {
            eventTimeMs + TenderStatus.MIN_STALE_WINDOW_MINUTES * 60_000L
        }

        return TenderStatus(
            uid = uid,
            callsign = callsign,
            shortTag = shortTag,
            eventId = eventId,
            status = opState,
            tankStatus = tankLevel,
            tankCapacityGal = capacityGal,
            pumpGpm = pumpGpm,
            departedAtEpochMs = departedAtMs,
            etaEpochMs = etaEpochMs,
            etaMinutes = etaMinutes,
            dumpedAtEpochMs = dumpedAtMs,
            lastUpdatedEpochMs = eventTimeMs,
            staleEpochMs = safeStaleMs,
            lat = lat,
            lon = lon,
            hae = hae
        )
    }
}
