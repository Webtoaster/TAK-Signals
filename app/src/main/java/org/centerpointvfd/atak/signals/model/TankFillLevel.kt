package org.centerpointvfd.atak.signals.model

/**
 * Discrete water-tank fill levels matching the fireground tender proposal.
 */
enum class TankFillLevel(
    val wireValue: String,
    val shortLabel: String,
    val proseLabel: String,
    val fraction: Float
) {
    FULL("full", "FULL", "Full", 1.0f),
    THREE_QUARTERS("three_quarters", "3/4", "3/4 Full", 0.75f),
    HALF("half", "1/2", "1/2 Full", 0.50f),
    ONE_QUARTER("one_quarter", "1/4", "1/4 Full", 0.25f),
    EMPTY("empty", "EMPTY", "Empty", 0.0f);

    fun estimatedGallons(capacityGal: Int): Int {
        return (capacityGal.coerceAtLeast(0) * fraction).toInt()
    }

    companion object {
        fun fromWire(value: String?): TankFillLevel {
            if (value.isNullOrBlank()) return FULL
            val normalized = value.trim().lowercase()
            return values().firstOrNull { it.wireValue == normalized } ?: when (normalized) {
                "100%", "100" -> FULL
                "75%", "3/4", "partial" -> THREE_QUARTERS
                "50%", "1/2" -> HALF
                "25%", "1/4" -> ONE_QUARTER
                "0%", "0" -> EMPTY
                else -> FULL
            }
        }
    }
}
