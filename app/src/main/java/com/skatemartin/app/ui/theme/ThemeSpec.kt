package com.skatemartin.app.ui.theme

/**
 * Visual themes (original palettes). Shared by the Compose UI and the OpenGL scene, so plain ARGB ints.
 */
data class ThemeSpec(
    val id: String,
    val dark: Boolean,
    val bg: Int,
    val surface: Int,
    val surface2: Int,
    val accent: Int,
    val accent2: Int,
    val text: Int,
    val muted: Int,
    val skyTop: Int,
    val horizon: Int,
    val ground: Int,
    val groundLine: Int,
) {
    companion object {
        val ASPHALT = ThemeSpec(
            "theme_asphalt", true,
            bg = 0xFF0E0F12.toInt(), surface = 0xFF17191E.toInt(), surface2 = 0xFF22252C.toInt(),
            accent = 0xFFC6FF3D.toInt(), accent2 = 0xFFFF4D5A.toInt(), text = 0xFFF4F1EA.toInt(), muted = 0xFF8C9099.toInt(),
            skyTop = 0xFF15171C.toInt(), horizon = 0xFF2B2F37.toInt(), ground = 0xFF34373E.toInt(), groundLine = 0xFF4A4E57.toInt(),
        )
        val CONCRETE = ThemeSpec(
            "theme_concrete", false,
            bg = 0xFFE9E6DF.toInt(), surface = 0xFFF7F5F0.toInt(), surface2 = 0xFFDAD6CD.toInt(),
            accent = 0xFFFF4D5A.toInt(), accent2 = 0xFF0E0F12.toInt(), text = 0xFF0E0F12.toInt(), muted = 0xFF6B6F78.toInt(),
            skyTop = 0xFFF4F2EC.toInt(), horizon = 0xFFD9D5CC.toInt(), ground = 0xFFBFBAB0.toInt(), groundLine = 0xFFA29D93.toInt(),
        )
        val NEON = ThemeSpec(
            "theme_neon", true,
            bg = 0xFF0B0820.toInt(), surface = 0xFF151033.toInt(), surface2 = 0xFF1F1846.toInt(),
            accent = 0xFF3DD6FF.toInt(), accent2 = 0xFFFF4DD8.toInt(), text = 0xFFF1EEFF.toInt(), muted = 0xFF8E87B5.toInt(),
            skyTop = 0xFF0D0926.toInt(), horizon = 0xFF31206B.toInt(), ground = 0xFF1C1640.toInt(), groundLine = 0xFF3DD6FF.toInt(),
        )
        val SUNSET = ThemeSpec(
            "theme_sunset", true,
            bg = 0xFF1C0F14.toInt(), surface = 0xFF2A161D.toInt(), surface2 = 0xFF3A1F28.toInt(),
            accent = 0xFFFF8A3D.toInt(), accent2 = 0xFFFFE3C2.toInt(), text = 0xFFFFF1E6.toInt(), muted = 0xFFB89A8E.toInt(),
            skyTop = 0xFF2B1222.toInt(), horizon = 0xFFB4544A.toInt(), ground = 0xFF3B2329.toInt(), groundLine = 0xFF6A3B3F.toInt(),
        )

        val all = listOf(ASPHALT, CONCRETE, NEON, SUNSET)
        fun of(id: String): ThemeSpec = all.firstOrNull { it.id == id } ?: ASPHALT
    }
}
