package org.centerpointvfd.atak.signals.model

/**
 * Operational states for fireground water tenders.
 */
enum class TenderOperationalState(
    val wireValue: String,
    val badgeLabel: String,
    val isEnrouteOrRefilling: Boolean,
    val isOnScene: Boolean
) {
    INBOUND_FULL("inbound_full", "INBOUND", true, false),
    ON_SCENE_STAGED("staged", "STAGED", false, true),
    SUPPLYING("supplying", "SUPPLYING", false, true),
    DUMPED_ON_SCENE("dumped_on_scene", "DUMPED", false, true),
    REFILLING("refilling", "REFILLING", true, false),
    RETURNING_FULL("returning_full", "RETURNING", true, false),
    RETURNED("returned", "RETURNED", false, true);

    companion object {
        fun fromWire(value: String?): TenderOperationalState {
            if (value.isNullOrBlank()) return ON_SCENE_STAGED
            val normalized = value.trim().lowercase()
            return values().firstOrNull { it.wireValue == normalized } ?: when (normalized) {
                "inbound" -> INBOUND_FULL
                "on_scene" -> ON_SCENE_STAGED
                "enroute_refill" -> REFILLING
                else -> ON_SCENE_STAGED
            }
        }
    }
}
