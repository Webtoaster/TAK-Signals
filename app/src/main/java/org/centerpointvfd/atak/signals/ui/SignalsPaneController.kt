package org.centerpointvfd.atak.signals.ui

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.atak.plugins.impl.PluginLayoutInflater
import com.atakmap.android.maps.MapView
import com.atakmap.android.util.ATAKUtilities
import org.centerpointvfd.atak.signals.R
import org.centerpointvfd.atak.signals.atak.SignalsCotBridge
import org.centerpointvfd.atak.signals.atak.TenderMarkerManager
import org.centerpointvfd.atak.signals.model.CountdownFormatter
import org.centerpointvfd.atak.signals.model.TankFillLevel
import org.centerpointvfd.atak.signals.model.TenderOperationalState
import org.centerpointvfd.atak.signals.model.TenderProfile
import org.centerpointvfd.atak.signals.model.TenderStatus
import org.centerpointvfd.atak.signals.model.TenderTrackerStore
import org.centerpointvfd.atak.signals.model.TrackerPhase
import java.util.UUID
import kotlin.math.max

/**
 * Controls the 3-tab TAK Signals pane (Tender Ops, IC Board, Profile)
 * and drives the 1-second countdown & map-marker sync ticker.
 */
class SignalsPaneController(
    private val pluginContext: Context,
    private val atakContext: Context,
    private val mapView: MapView,
    private val store: TenderTrackerStore,
    private val cotBridge: SignalsCotBridge,
    private val markerManager: TenderMarkerManager,
    private val prefs: TenderProfilePrefs
) {
    val rootView: View = PluginLayoutInflater.inflate(pluginContext, R.layout.signals_main_pane, null)

    private val mainHandler = Handler(Looper.getMainLooper())

    private var profile: TenderProfile = prefs.load(mapView.deviceCallsign)
    private var selectedTankLevel: TankFillLevel = TankFillLevel.FULL
    private var selectedEtaMinutes: Int? = prefs.loadSelectedEtaMinutes().takeIf { it > 0 }
    private var lastDumpedEpochMs: Long? = null
    private var activeTab: Tab = Tab.OPS

    // Tab views
    private val btnTabOps: Button = rootView.findViewById(R.id.btnTabOps)
    private val btnTabBoard: Button = rootView.findViewById(R.id.btnTabBoard)
    private val btnTabProfile: Button = rootView.findViewById(R.id.btnTabProfile)
    private val panelOps: View = rootView.findViewById(R.id.panelOps)
    private val panelBoard: View = rootView.findViewById(R.id.panelBoard)
    private val panelProfile: View = rootView.findViewById(R.id.panelProfile)

    // Ops status banner
    private val tvOpsRigTitle: TextView = rootView.findViewById(R.id.tvOpsRigTitle)
    private val tvOpsBadge: TextView = rootView.findViewById(R.id.tvOpsBadge)
    private val tvOpsStatusDetail: TextView = rootView.findViewById(R.id.tvOpsStatusDetail)
    private val tvOpsCountdown: TextView = rootView.findViewById(R.id.tvOpsCountdown)

    // Tank level buttons
    private val btnTankFull: Button = rootView.findViewById(R.id.btnTankFull)
    private val btnTankThreeQuarter: Button = rootView.findViewById(R.id.btnTankThreeQuarter)
    private val btnTankHalf: Button = rootView.findViewById(R.id.btnTankHalf)
    private val btnTankQuarter: Button = rootView.findViewById(R.id.btnTankQuarter)
    private val btnTankEmpty: Button = rootView.findViewById(R.id.btnTankEmpty)

    // ETA buttons & stepper
    private val btnEta10: Button = rootView.findViewById(R.id.btnEta10)
    private val btnEta15: Button = rootView.findViewById(R.id.btnEta15)
    private val btnEta20: Button = rootView.findViewById(R.id.btnEta20)
    private val btnEta30: Button = rootView.findViewById(R.id.btnEta30)
    private val btnEtaUnknown: Button = rootView.findViewById(R.id.btnEtaUnknown)
    private val btnEtaMinus: Button = rootView.findViewById(R.id.btnEtaMinus)
    private val btnEtaPlus: Button = rootView.findViewById(R.id.btnEtaPlus)
    private val tvSelectedEta: TextView = rootView.findViewById(R.id.tvSelectedEta)

    // Action buttons
    private val btnDepartForWater: Button = rootView.findViewById(R.id.btnDepartForWater)
    private val btnInboundFull: Button = rootView.findViewById(R.id.btnInboundFull)
    private val btnReturnedOnScene: Button = rootView.findViewById(R.id.btnReturnedOnScene)
    private val btnSupplying: Button = rootView.findViewById(R.id.btnSupplying)
    private val btnStaged: Button = rootView.findViewById(R.id.btnStaged)
    private val btnDumpedOnScene: Button = rootView.findViewById(R.id.btnDumpedOnScene)
    private val btnDelay5Min: Button = rootView.findViewById(R.id.btnDelay5Min)

    // IC Board views
    private val tvBoardSummary: TextView = rootView.findViewById(R.id.tvBoardSummary)
    private val boardListContainer: LinearLayout = rootView.findViewById(R.id.boardListContainer)

    // Profile views
    private val etProfileCallsign: EditText = rootView.findViewById(R.id.etProfileCallsign)
    private val etProfileShortTag: EditText = rootView.findViewById(R.id.etProfileShortTag)
    private val etProfileUid: EditText = rootView.findViewById(R.id.etProfileUid)
    private val etProfileTankGal: EditText = rootView.findViewById(R.id.etProfileTankGal)
    private val etProfilePumpGpm: EditText = rootView.findViewById(R.id.etProfilePumpGpm)
    private val btnSaveProfile: Button = rootView.findViewById(R.id.btnSaveProfile)

    private val storeListener = TenderTrackerStore.Listener {
        mainHandler.post { refreshAll(System.currentTimeMillis()) }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            refreshAll(System.currentTimeMillis())
            mainHandler.postDelayed(this, 1000L)
        }
    }

    init {
        wireTabs()
        wireTankButtons()
        wireEtaControls()
        wireActionButtons()
        wireProfileControls()
        populateProfileFields()
        updateTankButtonHighlights()
        updateEtaHighlights()
    }

    fun start() {
        store.addListener(storeListener)
        mainHandler.removeCallbacks(tickRunnable)
        mainHandler.post(tickRunnable)
    }

    fun onPaneShown() {
        refreshAll(System.currentTimeMillis())
    }

    fun dispose() {
        mainHandler.removeCallbacks(tickRunnable)
        store.removeListener(storeListener)
    }

    private fun wireTabs() {
        btnTabOps.setOnClickListener { switchTab(Tab.OPS) }
        btnTabBoard.setOnClickListener { switchTab(Tab.BOARD) }
        btnTabProfile.setOnClickListener { switchTab(Tab.PROFILE) }
        switchTab(Tab.OPS)
    }

    private fun switchTab(tab: Tab) {
        activeTab = tab
        panelOps.visibility = if (tab == Tab.OPS) View.VISIBLE else View.GONE
        panelBoard.visibility = if (tab == Tab.BOARD) View.VISIBLE else View.GONE
        panelProfile.visibility = if (tab == Tab.PROFILE) View.VISIBLE else View.GONE

        btnTabOps.setBackgroundResource(
            if (tab == Tab.OPS) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral
        )
        btnTabBoard.setBackgroundResource(
            if (tab == Tab.BOARD) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral
        )
        btnTabProfile.setBackgroundResource(
            if (tab == Tab.PROFILE) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral
        )
        if (tab == Tab.BOARD || tab == Tab.OPS) {
            refreshAll(System.currentTimeMillis())
        }
    }

    private fun wireTankButtons() {
        val mapping = listOf(
            btnTankFull to TankFillLevel.FULL,
            btnTankThreeQuarter to TankFillLevel.THREE_QUARTERS,
            btnTankHalf to TankFillLevel.HALF,
            btnTankQuarter to TankFillLevel.ONE_QUARTER,
            btnTankEmpty to TankFillLevel.EMPTY
        )
        for ((btn, level) in mapping) {
            btn.setOnClickListener {
                selectedTankLevel = level
                updateTankButtonHighlights()
                val existing = store.get(profile.uid)
                val targetState = when {
                    level == TankFillLevel.EMPTY && existing?.status?.isEnrouteOrRefilling == true ->
                        TenderOperationalState.REFILLING
                    level == TankFillLevel.EMPTY ->
                        TenderOperationalState.DUMPED_ON_SCENE
                    existing?.status == TenderOperationalState.SUPPLYING ||
                        level == TankFillLevel.THREE_QUARTERS ||
                        level == TankFillLevel.HALF ||
                        level == TankFillLevel.ONE_QUARTER ->
                        TenderOperationalState.SUPPLYING
                    else -> TenderOperationalState.ON_SCENE_STAGED
                }
                if (level == TankFillLevel.EMPTY && lastDumpedEpochMs == null) {
                    lastDumpedEpochMs = System.currentTimeMillis()
                }
                publishLocalStatus(targetState, level, includeEta = targetState.isEnrouteOrRefilling)
            }
        }
    }

    private fun wireEtaControls() {
        btnEta10.setOnClickListener { setSelectedEta(10) }
        btnEta15.setOnClickListener { setSelectedEta(15) }
        btnEta20.setOnClickListener { setSelectedEta(20) }
        btnEta30.setOnClickListener { setSelectedEta(30) }
        btnEtaUnknown.setOnClickListener { setSelectedEta(null) }

        btnEtaMinus.setOnClickListener {
            val current = selectedEtaMinutes ?: 10
            setSelectedEta((current - 1).coerceAtLeast(1))
        }
        btnEtaPlus.setOnClickListener {
            val current = selectedEtaMinutes ?: 10
            setSelectedEta((current + 1).coerceAtMost(180))
        }
    }

    private fun setSelectedEta(minutes: Int?) {
        selectedEtaMinutes = minutes
        prefs.saveSelectedEtaMinutes(minutes ?: 0)
        updateEtaHighlights()
    }

    private fun wireActionButtons() {
        btnDepartForWater.setOnClickListener {
            val now = System.currentTimeMillis()
            if (lastDumpedEpochMs == null) {
                lastDumpedEpochMs = now
            }
            selectedTankLevel = TankFillLevel.EMPTY
            updateTankButtonHighlights()
            publishLocalStatus(
                state = TenderOperationalState.REFILLING,
                tankLevel = TankFillLevel.EMPTY,
                includeEta = true,
                departedAtMs = now
            )
        }

        btnInboundFull.setOnClickListener {
            val now = System.currentTimeMillis()
            lastDumpedEpochMs = null
            selectedTankLevel = TankFillLevel.FULL
            updateTankButtonHighlights()
            publishLocalStatus(
                state = TenderOperationalState.INBOUND_FULL,
                tankLevel = TankFillLevel.FULL,
                includeEta = true,
                departedAtMs = now
            )
        }

        btnReturnedOnScene.setOnClickListener {
            lastDumpedEpochMs = null
            selectedTankLevel = TankFillLevel.FULL
            updateTankButtonHighlights()
            publishLocalStatus(
                state = TenderOperationalState.RETURNED,
                tankLevel = TankFillLevel.FULL,
                includeEta = false
            )
        }

        btnSupplying.setOnClickListener {
            if (selectedTankLevel == TankFillLevel.EMPTY) {
                selectedTankLevel = TankFillLevel.FULL
                updateTankButtonHighlights()
            }
            publishLocalStatus(
                state = TenderOperationalState.SUPPLYING,
                tankLevel = selectedTankLevel,
                includeEta = false
            )
        }

        btnStaged.setOnClickListener {
            if (selectedTankLevel == TankFillLevel.EMPTY) {
                selectedTankLevel = TankFillLevel.FULL
                updateTankButtonHighlights()
            }
            publishLocalStatus(
                state = TenderOperationalState.ON_SCENE_STAGED,
                tankLevel = selectedTankLevel,
                includeEta = false
            )
        }

        btnDumpedOnScene.setOnClickListener {
            val now = System.currentTimeMillis()
            lastDumpedEpochMs = now
            selectedTankLevel = TankFillLevel.EMPTY
            updateTankButtonHighlights()
            publishLocalStatus(
                state = TenderOperationalState.DUMPED_ON_SCENE,
                tankLevel = TankFillLevel.EMPTY,
                includeEta = false
            )
        }

        btnDelay5Min.setOnClickListener {
            extendEtaByMinutes(5)
        }
    }

    private fun wireProfileControls() {
        btnSaveProfile.setOnClickListener {
            val callsign = etProfileCallsign.text.toString().trim()
                .ifEmpty { TenderProfile.DEFAULT_CALLSIGN }
            val shortTag = etProfileShortTag.text.toString().trim()
                .ifEmpty { TenderProfile.deriveShortTag(callsign) }
            val uid = etProfileUid.text.toString().trim()
                .ifEmpty { TenderProfile.deriveUid(callsign) }
            val tankGal = etProfileTankGal.text.toString().trim().toIntOrNull()
                ?.coerceIn(100, 50_000) ?: TenderProfile.DEFAULT_TANK_CAPACITY_GAL
            val pumpGpm = etProfilePumpGpm.text.toString().trim().toIntOrNull()
                ?.coerceIn(50, 10_000) ?: TenderProfile.DEFAULT_PUMP_GPM

            val oldUid = profile.uid
            profile = TenderProfile(
                uid = uid,
                callsign = callsign,
                shortTag = shortTag,
                tankCapacityGal = tankGal,
                pumpGpm = pumpGpm
            )
            prefs.save(profile)
            populateProfileFields()

            if (oldUid != uid) {
                store.remove(oldUid)
            }
            val existing = store.get(uid)
            if (existing != null) {
                val updated = existing.copy(
                    callsign = profile.callsign,
                    shortTag = profile.shortTag,
                    tankCapacityGal = profile.tankCapacityGal,
                    pumpGpm = profile.pumpGpm,
                    lastUpdatedEpochMs = System.currentTimeMillis()
                )
                cotBridge.broadcastStatus(updated)
            }
            refreshAll(System.currentTimeMillis())
            Toast.makeText(atakContext, pluginContext.getString(R.string.toast_profile_saved), Toast.LENGTH_SHORT).show()
        }
    }

    private fun populateProfileFields() {
        etProfileCallsign.setText(profile.callsign)
        etProfileShortTag.setText(profile.shortTag)
        etProfileUid.setText(profile.uid)
        etProfileTankGal.setText(profile.tankCapacityGal.toString())
        etProfilePumpGpm.setText(profile.pumpGpm.toString())
    }

    private fun publishLocalStatus(
        state: TenderOperationalState,
        tankLevel: TankFillLevel,
        includeEta: Boolean,
        departedAtMs: Long? = null
    ) {
        val now = System.currentTimeMillis()
        val coords = currentLocation()
        val etaMin = if (includeEta) selectedEtaMinutes else null
        val etaEpoch = etaMin?.let { now + it * 60_000L }
        val staleWindowMin = max(TenderStatus.MIN_STALE_WINDOW_MINUTES, (etaMin ?: 20) + 20)
        val staleEpoch = now + staleWindowMin * 60_000L

        val status = TenderStatus(
            uid = profile.uid,
            callsign = profile.callsign,
            shortTag = profile.shortTag,
            eventId = "sig-${UUID.randomUUID().toString().take(8)}",
            status = state,
            tankStatus = tankLevel,
            tankCapacityGal = profile.tankCapacityGal,
            pumpGpm = profile.pumpGpm,
            departedAtEpochMs = departedAtMs ?: if (state.isEnrouteOrRefilling) now else null,
            etaEpochMs = etaEpoch,
            etaMinutes = etaMin,
            dumpedAtEpochMs = if (tankLevel == TankFillLevel.EMPTY) (lastDumpedEpochMs ?: now) else null,
            lastUpdatedEpochMs = now,
            staleEpochMs = staleEpoch,
            lat = coords.first,
            lon = coords.second,
            hae = coords.third
        )

        cotBridge.broadcastStatus(status)
        Toast.makeText(
            atakContext,
            pluginContext.getString(R.string.toast_signal_sent, state.badgeLabel),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun extendEtaByMinutes(addMinutes: Int) {
        val now = System.currentTimeMillis()
        val existing = store.get(profile.uid)
        if (existing == null || !existing.status.isEnrouteOrRefilling) {
            val base = selectedEtaMinutes ?: 10
            setSelectedEta((base + addMinutes).coerceAtMost(180))
            return
        }
        val coords = currentLocation()
        val baseEta = existing.etaEpochMs?.coerceAtLeast(now) ?: now
        val newEta = baseEta + addMinutes * 60_000L
        val newEtaMin = CountdownFormatter.remainingWholeMinutesCeil(newEta, now).toInt().coerceAtLeast(1)
        val newStale = max(existing.staleEpochMs, newEta + 20L * 60_000L)

        val revised = existing.copy(
            eventId = "sig-${UUID.randomUUID().toString().take(8)}",
            etaEpochMs = newEta,
            etaMinutes = newEtaMin,
            lastUpdatedEpochMs = now,
            staleEpochMs = newStale,
            lat = coords.first,
            lon = coords.second,
            hae = coords.third
        )
        cotBridge.broadcastStatus(revised)
        Toast.makeText(
            atakContext,
            pluginContext.getString(R.string.toast_signal_sent, "+$addMinutes min"),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun currentLocation(): Triple<Double, Double, Double> {
        val self = ATAKUtilities.findSelf(mapView)?.point
        val point = self ?: mapView.centerPoint.get()
        val lat = point?.latitude?.takeIf { !it.isNaN() } ?: 0.0
        val lon = point?.longitude?.takeIf { !it.isNaN() } ?: 0.0
        val hae = point?.altitude?.takeIf { !it.isNaN() } ?: 0.0
        return Triple(lat, lon, hae)
    }

    private fun updateTankButtonHighlights() {
        val mapping = listOf(
            btnTankFull to TankFillLevel.FULL,
            btnTankThreeQuarter to TankFillLevel.THREE_QUARTERS,
            btnTankHalf to TankFillLevel.HALF,
            btnTankQuarter to TankFillLevel.ONE_QUARTER,
            btnTankEmpty to TankFillLevel.EMPTY
        )
        for ((btn, level) in mapping) {
            btn.setBackgroundResource(
                if (selectedTankLevel == level) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral
            )
        }
    }

    private fun updateEtaHighlights() {
        btnEta10.setBackgroundResource(if (selectedEtaMinutes == 10) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral)
        btnEta15.setBackgroundResource(if (selectedEtaMinutes == 15) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral)
        btnEta20.setBackgroundResource(if (selectedEtaMinutes == 20) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral)
        btnEta30.setBackgroundResource(if (selectedEtaMinutes == 30) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral)
        btnEtaUnknown.setBackgroundResource(if (selectedEtaMinutes == null) R.drawable.bg_btn_selected else R.drawable.bg_btn_neutral)

        tvSelectedEta.text = selectedEtaMinutes?.let { "Selected ETA: $it min" } ?: "Selected ETA: Unknown"
    }

    private fun refreshAll(nowEpochMs: Long) {
        val snapshot = store.sortedSnapshot(nowEpochMs)
        markerManager.syncAll(snapshot, nowEpochMs)
        updateOpsBanner(nowEpochMs)
        if (activeTab == Tab.BOARD) {
            renderIcBoard(snapshot, nowEpochMs)
        }
    }

    private fun updateOpsBanner(nowEpochMs: Long) {
        val capStr = CountdownFormatter.formatGallons(profile.tankCapacityGal)
        tvOpsRigTitle.text = "${profile.callsign} ($capStr gal · ${profile.pumpGpm} GPM)"

        val local = store.get(profile.uid)
        if (local == null) {
            tvOpsBadge.text = selectedTankLevel.shortLabel
            tvOpsBadge.setBackgroundColor(Color.parseColor("#006FA8"))
            tvOpsStatusDetail.text = "Ready to signal status for ${profile.callsign}"
            tvOpsCountdown.visibility = View.GONE
            return
        }

        val phase = local.trackerPhase(nowEpochMs)
        tvOpsBadge.text = "${local.tankStatus.shortLabel} · ${phase.label}"
        tvOpsBadge.setBackgroundColor(badgeColorForPhase(phase))
        tvOpsStatusDetail.text = local.humanReadableSummary(nowEpochMs)

        val eta = local.etaEpochMs
        if (local.status.isEnrouteOrRefilling && eta != null) {
            tvOpsCountdown.visibility = View.VISIBLE
            val countdown = CountdownFormatter.formatCountdown(eta, nowEpochMs)
            val clock = CountdownFormatter.formatClock(eta)
            tvOpsCountdown.text = if (phase == TrackerPhase.OVERDUE) {
                "OVERDUE $countdown (Scheduled $clock)"
            } else {
                "ETA Countdown: $countdown (Arrives $clock)"
            }
            tvOpsCountdown.setTextColor(
                if (phase == TrackerPhase.OVERDUE) Color.parseColor("#FCA5A5") else Color.parseColor("#7DD3FC")
            )
        } else {
            tvOpsCountdown.visibility = View.GONE
        }
    }

    private fun renderIcBoard(tenders: List<TenderStatus>, nowEpochMs: Long) {
        val onSceneGal = CountdownFormatter.formatGallons(store.totalOnSceneGallons(nowEpochMs))
        val enrouteCount = store.activeEnrouteCount()
        val overdueCount = store.overdueCount(nowEpochMs)
        tvBoardSummary.text =
            "Tenders: ${tenders.size} | Enroute: $enrouteCount | Overdue: $overdueCount | On-Scene: $onSceneGal gal"

        boardListContainer.removeAllViews()
        if (tenders.isEmpty()) {
            val emptyTv = TextView(atakContext).apply {
                text = "No water tenders reported yet.\nTap a status button in Tender Ops or wait for CoT traffic."
                setTextColor(Color.parseColor("#8A99AD"))
                textSize = 14f
                setPadding(16, 24, 16, 24)
            }
            boardListContainer.addView(emptyTv)
            return
        }

        for (tender in tenders) {
            val card = PluginLayoutInflater.inflate(pluginContext, R.layout.item_tender_card, null)
            val tvCallsign: TextView = card.findViewById(R.id.tvCardCallsign)
            val tvBadge: TextView = card.findViewById(R.id.tvCardBadge)
            val tvCountdown: TextView = card.findViewById(R.id.tvCardCountdown)
            val tvEtaClock: TextView = card.findViewById(R.id.tvCardEtaClock)
            val tvStatusText: TextView = card.findViewById(R.id.tvCardStatusText)
            val btnPan: Button = card.findViewById(R.id.btnCardPan)
            val btnAck: Button = card.findViewById(R.id.btnCardAck)

            val phase = tender.trackerPhase(nowEpochMs)
            val capStr = CountdownFormatter.formatGallons(tender.tankCapacityGal)
            val curStr = CountdownFormatter.formatGallons(tender.currentGallons())

            tvCallsign.text = "${tender.callsign} ($capStr gal)"
            tvBadge.text = phase.label
            tvBadge.setBackgroundColor(badgeColorForPhase(phase))

            val eta = tender.etaEpochMs
            if (tender.status.isEnrouteOrRefilling && eta != null) {
                tvCountdown.text = CountdownFormatter.formatCountdown(eta, nowEpochMs)
                tvCountdown.setTextColor(
                    when (phase) {
                        TrackerPhase.OVERDUE -> Color.parseColor("#F87171")
                        TrackerPhase.DUE_SOON -> Color.parseColor("#FBBF24")
                        else -> Color.parseColor("#7DD3FC")
                    }
                )
                tvEtaClock.text = "ETA ${CountdownFormatter.formatClock(eta)} · ${tender.tankStatus.proseLabel} ($curStr gal)"
            } else if (tender.status.isEnrouteOrRefilling) {
                tvCountdown.text = "--:--"
                tvCountdown.setTextColor(Color.parseColor("#FBBF24"))
                tvEtaClock.text = "ETA Unknown · ${tender.tankStatus.proseLabel}"
            } else {
                tvCountdown.text = tender.tankStatus.shortLabel
                tvCountdown.setTextColor(Color.parseColor("#4ADE80"))
                tvEtaClock.text = "$curStr / $capStr gal available on scene"
            }

            tvStatusText.text = tender.humanReadableSummary(nowEpochMs)

            btnPan.setOnClickListener {
                markerManager.panTo(tender.uid)
            }

            if (tender.status.isOnScene && tender.acknowledged) {
                btnAck.text = "ACKNOWLEDGED"
                btnAck.isEnabled = false
                btnAck.setBackgroundResource(R.drawable.bg_btn_neutral)
            } else {
                btnAck.text = pluginContext.getString(R.string.btn_ack_clear)
                btnAck.isEnabled = true
                btnAck.setBackgroundResource(R.drawable.bg_btn_success)
                btnAck.setOnClickListener {
                    val now = System.currentTimeMillis()
                    if (tender.uid == profile.uid) {
                        lastDumpedEpochMs = null
                        selectedTankLevel = TankFillLevel.FULL
                        updateTankButtonHighlights()
                        publishLocalStatus(TenderOperationalState.RETURNED, TankFillLevel.FULL, includeEta = false)
                    } else {
                        val updated = tender.copy(
                            status = TenderOperationalState.RETURNED,
                            tankStatus = TankFillLevel.FULL,
                            etaEpochMs = null,
                            etaMinutes = null,
                            lastUpdatedEpochMs = now,
                            staleEpochMs = now + TenderStatus.MIN_STALE_WINDOW_MINUTES * 60_000L,
                            acknowledged = true
                        )
                        store.upsert(updated)
                    }
                }
            }

            boardListContainer.addView(card)
        }
    }

    private fun badgeColorForPhase(phase: TrackerPhase): Int {
        return when (phase) {
            TrackerPhase.OVERDUE -> Color.parseColor("#C81E1E")
            TrackerPhase.DUE_SOON -> Color.parseColor("#D97706")
            TrackerPhase.REFILLING -> Color.parseColor("#B45309")
            TrackerPhase.INBOUND -> Color.parseColor("#0284C7")
            TrackerPhase.ON_SCENE -> Color.parseColor("#1B8E4B")
            TrackerPhase.STALE -> Color.parseColor("#5A6573")
        }
    }

    private enum class Tab {
        OPS, BOARD, PROFILE
    }
}
