package app.rynpace.github.shared

expect fun rynpacePlatformName(): String

/**
 * Shared brand palette tokens matching Rynpace's Forged Titanium Dark / Forged Chalk Light
 * design system across Android and iOS.
 */
object RynpaceBrandTokens {
    const val DARK_CANVAS_HEX: Long = 0x090A0E
    const val DARK_SURFACE_HEX: Long = 0x11131A
    const val DARK_BORDER_HEX: Long = 0x222634
    const val LIGHT_CANVAS_HEX: Long = 0xF4F5F8
    const val LIGHT_SURFACE_HEX: Long = 0xFFFFFF
    const val PLASMA_MAGENTA_HEX: Long = 0xFF2A81
    const val PLASMA_CRIMSON_HEX: Long = 0xD80860
    const val PROTEIN_EMERALD_HEX: Long = 0x34D399
    const val CARBS_AMBER_HEX: Long = 0xF59E0B
    const val HYDRATION_SKY_HEX: Long = 0x38BDF8
}
