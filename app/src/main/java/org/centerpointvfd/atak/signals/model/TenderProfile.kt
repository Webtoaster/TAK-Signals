package org.centerpointvfd.atak.signals.model

/**
 * Local apparatus profile configured for this TAK device.
 */
data class TenderProfile(
    val uid: String = DEFAULT_UID,
    val callsign: String = DEFAULT_CALLSIGN,
    val shortTag: String = DEFAULT_SHORT_TAG,
    val tankCapacityGal: Int = DEFAULT_TANK_CAPACITY_GAL,
    val pumpGpm: Int = DEFAULT_PUMP_GPM,
    val personnelCount: Int = 1
) {
    companion object {
        const val DEFAULT_UID = "FIRE-TENDER-04"
        const val DEFAULT_CALLSIGN = "Tender 4"
        const val DEFAULT_SHORT_TAG = "T4"
        const val DEFAULT_TANK_CAPACITY_GAL = 2000
        const val DEFAULT_PUMP_GPM = 500

        fun deriveShortTag(callsign: String): String {
            val trimmed = callsign.trim()
            if (trimmed.isEmpty()) return DEFAULT_SHORT_TAG
            val parts = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                val first = parts.first().first().uppercaseChar()
                val last = parts.last()
                if (last.all { it.isDigit() }) {
                    return "$first$last"
                }
            }
            return trimmed.take(4).uppercase()
        }

        fun deriveUid(callsign: String): String {
            val cleaned = callsign.trim()
                .uppercase()
                .replace(Regex("[^A-Z0-9]+"), "-")
                .trim('-')
            return if (cleaned.isEmpty()) DEFAULT_UID else "FIRE-$cleaned"
        }
    }
}
