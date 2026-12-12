package org.centerpointvfd.atak.signals.atak

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import com.atakmap.android.maps.DefaultMapGroup
import com.atakmap.android.maps.MapGroup
import com.atakmap.android.maps.MapView
import com.atakmap.android.maps.Marker
import com.atakmap.coremap.log.Log
import com.atakmap.coremap.maps.assets.Icon
import com.atakmap.coremap.maps.coords.GeoPoint
import com.atakmap.map.CameraController
import org.centerpointvfd.atak.signals.model.TankFillLevel
import org.centerpointvfd.atak.signals.model.TenderStatus
import org.centerpointvfd.atak.signals.model.TrackerPhase
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Maintains one ATAK Marker per vehicle UID inside a dedicated "Fire Tenders" MapGroup,
 * rendering colorblind-safe tank fill graphics alongside compact status/ETA labels.
 */
class TenderMarkerManager(private val mapView: MapView) {

    private val markers = ConcurrentHashMap<String, Marker>()
    private val iconCache = ConcurrentHashMap<String, Icon>()
    private val lastLabelByUid = ConcurrentHashMap<String, String>()
    private val lastVisualKeyByUid = ConcurrentHashMap<String, String>()

    private val tenderGroup: MapGroup by lazy {
        val existing = mapView.rootGroup.findMapGroup(GROUP_NAME)
        if (existing != null) {
            existing
        } else {
            val created = DefaultMapGroup(GROUP_NAME)
            created.setMetaBoolean("addToObjList", true)
            mapView.rootGroup.addGroup(created)
            created
        }
    }

    fun syncAll(tenders: List<TenderStatus>, nowEpochMs: Long) {
        val activeUids = HashSet<String>(tenders.size)
        for (tender in tenders) {
            activeUids.add(tender.uid)
            upsertMarker(tender, nowEpochMs)
        }
        val toRemove = markers.keys.filter { it !in activeUids }
        for (uid in toRemove) {
            removeMarker(uid)
        }
    }

    fun upsertMarker(status: TenderStatus, nowEpochMs: Long) {
        val label = status.compactMapLabel(nowEpochMs)
        val phase = status.trackerPhase(nowEpochMs)
        val visualKey = "${status.shortTag}|${status.tankStatus.wireValue}|${phase.name}"

        val marker = markers[status.uid] ?: createMarker(status).also {
            markers[status.uid] = it
            tenderGroup.addItem(it)
        }

        val targetPoint = GeoPoint(status.lat, status.lon, status.hae)
        val currentPoint = marker.point
        if (currentPoint == null ||
            currentPoint.latitude != targetPoint.latitude ||
            currentPoint.longitude != targetPoint.longitude
        ) {
            marker.point = targetPoint
        }

        if (lastLabelByUid[status.uid] != label) {
            marker.title = label
            lastLabelByUid[status.uid] = label
        }

        marker.setMetaString("remarks", status.fallbackRemarks(nowEpochMs))
        marker.setMetaString("tenderState", status.status.wireValue)
        marker.setMetaString("tankStatus", status.tankStatus.wireValue)
        marker.setMetaInteger("tankCapacityGal", status.tankCapacityGal)

        if (lastVisualKeyByUid[status.uid] != visualKey) {
            val icon = iconCache.getOrPut(visualKey) {
                buildTankIcon(status.shortTag, status.tankStatus, phase)
            }
            marker.setIcon(icon)
            lastVisualKeyByUid[status.uid] = visualKey
        }
    }

    fun panTo(uid: String): Boolean {
        val marker = markers[uid] ?: return false
        val point = marker.point ?: return false
        return try {
            CameraController.Programmatic.panTo(mapView.renderer3, point, true)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to pan to tender $uid", t)
            false
        }
    }

    fun dispose() {
        for (uid in markers.keys.toList()) {
            removeMarker(uid)
        }
        markers.clear()
        iconCache.clear()
        lastLabelByUid.clear()
        lastVisualKeyByUid.clear()
        try {
            mapView.rootGroup.removeGroup(tenderGroup)
        } catch (t: Throwable) {
            Log.w(TAG, "Error removing Fire Tenders map group", t)
        }
    }

    private fun createMarker(status: TenderStatus): Marker {
        val marker = Marker(GeoPoint(status.lat, status.lon, status.hae), status.uid)
        marker.setType(TENDER_MARKER_TYPE)
        marker.setAlwaysShowText(true)
        marker.setClickable(true)
        marker.setMetaBoolean("nevercot", true)
        return marker
    }

    private fun removeMarker(uid: String) {
        val m = markers.remove(uid)
        lastLabelByUid.remove(uid)
        lastVisualKeyByUid.remove(uid)
        if (m != null) {
            tenderGroup.removeItem(m)
        }
    }

    private fun buildTankIcon(
        shortTag: String,
        tankLevel: TankFillLevel,
        phase: TrackerPhase
    ): Icon {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val borderColor = when (phase) {
            TrackerPhase.OVERDUE -> Color.parseColor("#EF4444")
            TrackerPhase.DUE_SOON -> Color.parseColor("#F59E0B")
            TrackerPhase.REFILLING -> Color.parseColor("#F59E0B")
            TrackerPhase.INBOUND -> Color.parseColor("#22C55E")
            TrackerPhase.ON_SCENE -> Color.parseColor("#00A8E8")
            TrackerPhase.STALE -> Color.parseColor("#94A3B8")
        }

        val fillColor = when {
            phase == TrackerPhase.STALE -> Color.parseColor("#64748B")
            tankLevel == TankFillLevel.EMPTY -> Color.TRANSPARENT
            phase == TrackerPhase.OVERDUE -> Color.parseColor("#DC2626")
            else -> Color.parseColor("#0099E5")
        }

        // Background badge
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E614181E")
            style = Paint.Style.FILL
        }
        val outerRect = RectF(3f, 3f, size - 3f, size - 3f)
        canvas.drawRoundRect(outerRect, 10f, 10f, bgPaint)

        // Border (dashed when EMPTY or STALE so shape encodes emptiness even without color)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 4f
            if (tankLevel == TankFillLevel.EMPTY || phase == TrackerPhase.STALE) {
                pathEffect = DashPathEffect(floatArrayOf(8f, 5f), 0f)
            }
        }
        canvas.drawRoundRect(outerRect, 10f, 10f, borderPaint)

        // Inner tank gauge box
        val tankRect = RectF(10f, 24f, size - 10f, size - 9f)
        val tankOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(tankRect, tankOutline)

        if (tankLevel.fraction > 0f) {
            val fillTop = tankRect.bottom - (tankRect.height() * tankLevel.fraction)
            val fillRect = RectF(tankRect.left + 1.5f, fillTop, tankRect.right - 1.5f, tankRect.bottom - 1.5f)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            canvas.drawRect(fillRect, fillPaint)
        }

        // Short tag header (e.g., "T4")
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(shortTag.take(5), size / 2f, 19f, textPaint)

        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val encoded = "base64://" + Base64.encodeToString(
            baos.toByteArray(),
            Base64.NO_WRAP or Base64.URL_SAFE
        )
        bitmap.recycle()

        return Icon.Builder()
            .setImageUri(Icon.STATE_DEFAULT, encoded)
            .build()
    }

    companion object {
        private const val TAG = "TenderMarkerManager"
        private const val GROUP_NAME = "Fire Tenders"
        private const val TENDER_MARKER_TYPE = "a-f-G-E-V-C-W-signals"
    }
}
