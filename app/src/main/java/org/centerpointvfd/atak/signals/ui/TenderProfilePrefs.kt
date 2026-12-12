package org.centerpointvfd.atak.signals.ui

import android.content.Context
import android.content.SharedPreferences
import org.centerpointvfd.atak.signals.model.TenderProfile

/**
 * Persists the local apparatus profile under ATAK's host context SharedPreferences.
 */
class TenderProfilePrefs(atakContext: Context) {

    private val prefs: SharedPreferences =
        atakContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(fallbackCallsign: String? = null): TenderProfile {
        val defaultCallsign = fallbackCallsign?.takeIf { it.isNotBlank() }
            ?: TenderProfile.DEFAULT_CALLSIGN
        val callsign = prefs.getString(KEY_CALLSIGN, defaultCallsign) ?: defaultCallsign
        val uid = prefs.getString(KEY_UID, null)
            ?.takeIf { it.isNotBlank() }
            ?: TenderProfile.deriveUid(callsign)
        val shortTag = prefs.getString(KEY_SHORT_TAG, null)
            ?.takeIf { it.isNotBlank() }
            ?: TenderProfile.deriveShortTag(callsign)
        val capacity = prefs.getInt(KEY_TANK_GAL, TenderProfile.DEFAULT_TANK_CAPACITY_GAL)
            .coerceIn(100, 50_000)
        val pumpGpm = prefs.getInt(KEY_PUMP_GPM, TenderProfile.DEFAULT_PUMP_GPM)
            .coerceIn(50, 10_000)
        val personnel = prefs.getInt(KEY_PERSONNEL, 1).coerceIn(1, 20)

        return TenderProfile(
            uid = uid,
            callsign = callsign,
            shortTag = shortTag,
            tankCapacityGal = capacity,
            pumpGpm = pumpGpm,
            personnelCount = personnel
        )
    }

    fun save(profile: TenderProfile) {
        prefs.edit()
            .putString(KEY_UID, profile.uid)
            .putString(KEY_CALLSIGN, profile.callsign)
            .putString(KEY_SHORT_TAG, profile.shortTag)
            .putInt(KEY_TANK_GAL, profile.tankCapacityGal)
            .putInt(KEY_PUMP_GPM, profile.pumpGpm)
            .putInt(KEY_PERSONNEL, profile.personnelCount)
            .apply()
    }

    fun loadSelectedEtaMinutes(): Int {
        return prefs.getInt(KEY_ETA_MINUTES, 20)
    }

    fun saveSelectedEtaMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_ETA_MINUTES, minutes).apply()
    }

    companion object {
        private const val PREFS_NAME = "org_centerpointvfd_atak_signals_prefs"
        private const val KEY_UID = "tender_uid"
        private const val KEY_CALLSIGN = "tender_callsign"
        private const val KEY_SHORT_TAG = "tender_short_tag"
        private const val KEY_TANK_GAL = "tender_tank_gal"
        private const val KEY_PUMP_GPM = "tender_pump_gpm"
        private const val KEY_PERSONNEL = "tender_personnel"
        private const val KEY_ETA_MINUTES = "selected_eta_minutes"
    }
}
