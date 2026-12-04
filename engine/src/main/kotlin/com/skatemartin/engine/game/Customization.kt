package com.skatemartin.engine.game

enum class CustomCategory(val labelEs: String) {
    DECK_GRAPHIC("Gráfico"),
    DECK_COLOR("Color de tabla"),
    WHEELS("Ruedas"),
    TRUCKS("Ejes"),
    GRIP("Lija"),
    ACCESSORY("Accesorio"),
    THEME("Tema visual"),
}

sealed class UnlockRule {
    data object Free : UnlockRule()
    data class Level(val level: Int) : UnlockRule()
    data class Achievement(val id: String) : UnlockRule()
    data class Challenge(val id: String) : UnlockRule()

    fun describeEs(): String = when (this) {
        Free -> "Disponible"
        is Level -> "Nivel $level"
        is Achievement -> "Logro: ${AchievementCatalog.byId(id)?.titleEs ?: id}"
        is Challenge -> "Desafío: ${ChallengeCatalog.byId(id)?.titleEs ?: id}"
    }
}

/**
 * A customization item. Colors are ARGB longs (0xFFRRGGBB). [pattern] names a procedural pattern the
 * renderers draw (all graphics are generated in code: no third-party art).
 */
data class CustomItem(
    val id: String,
    val category: CustomCategory,
    val nameEs: String,
    val colors: List<Long>,
    val unlock: UnlockRule = UnlockRule.Free,
    val pattern: String? = null,
)

data class BoardLoadout(
    val graphic: String = "gfx_stripes",
    val deckColor: String = "deck_lime",
    val wheels: String = "wheels_bone",
    val trucks: String = "trucks_raw",
    val grip: String = "grip_black",
    val accessory: String = "acc_none",
    val theme: String = "theme_asphalt",
) {
    fun idFor(c: CustomCategory): String = when (c) {
        CustomCategory.DECK_GRAPHIC -> graphic
        CustomCategory.DECK_COLOR -> deckColor
        CustomCategory.WHEELS -> wheels
        CustomCategory.TRUCKS -> trucks
        CustomCategory.GRIP -> grip
        CustomCategory.ACCESSORY -> accessory
        CustomCategory.THEME -> theme
    }

    fun with(item: CustomItem): BoardLoadout = when (item.category) {
        CustomCategory.DECK_GRAPHIC -> copy(graphic = item.id)
        CustomCategory.DECK_COLOR -> copy(deckColor = item.id)
        CustomCategory.WHEELS -> copy(wheels = item.id)
        CustomCategory.TRUCKS -> copy(trucks = item.id)
        CustomCategory.GRIP -> copy(grip = item.id)
        CustomCategory.ACCESSORY -> copy(accessory = item.id)
        CustomCategory.THEME -> copy(theme = item.id)
    }
}

object CustomizationCatalog {
    val items: List<CustomItem> = listOf(
        // Deck graphics (procedural patterns).
        CustomItem("gfx_stripes", CustomCategory.DECK_GRAPHIC, "Franjas", listOf(0xFF0E0F12, 0xFFF4F1EA), pattern = "stripes"),
        CustomItem("gfx_split", CustomCategory.DECK_GRAPHIC, "Partida", listOf(0xFF0E0F12, 0xFFFF4D5A), pattern = "split"),
        CustomItem("gfx_dots", CustomCategory.DECK_GRAPHIC, "Puntos", listOf(0xFF0E0F12, 0xFF3DD6FF), UnlockRule.Level(2), "dots"),
        CustomItem("gfx_chevron", CustomCategory.DECK_GRAPHIC, "Chevron", listOf(0xFF0E0F12, 0xFFC6FF3D), UnlockRule.Level(3), "chevron"),
        CustomItem("gfx_wave", CustomCategory.DECK_GRAPHIC, "Ola", listOf(0xFF1A1C21, 0xFF3DD6FF), UnlockRule.Achievement("combo_3"), "wave"),
        CustomItem("gfx_grid", CustomCategory.DECK_GRAPHIC, "Rejilla", listOf(0xFF0E0F12, 0xFFF4F1EA), UnlockRule.Level(5), "grid"),
        CustomItem("gfx_sunburst", CustomCategory.DECK_GRAPHIC, "Sol", listOf(0xFFFF8A3D, 0xFFFF4D5A), UnlockRule.Challenge("score_2k"), "sunburst"),
        CustomItem("gfx_mono", CustomCategory.DECK_GRAPHIC, "Monograma SM", listOf(0xFF0E0F12, 0xFFC6FF3D), UnlockRule.Achievement("required_all"), "mono"),
        // Deck base colors.
        CustomItem("deck_lime", CustomCategory.DECK_COLOR, "Lima ácida", listOf(0xFFC6FF3D)),
        CustomItem("deck_maple", CustomCategory.DECK_COLOR, "Arce natural", listOf(0xFFD9B98C)),
        CustomItem("deck_coral", CustomCategory.DECK_COLOR, "Coral", listOf(0xFFFF4D5A)),
        CustomItem("deck_cyan", CustomCategory.DECK_COLOR, "Cian eléctrico", listOf(0xFF3DD6FF), UnlockRule.Level(2)),
        CustomItem("deck_ink", CustomCategory.DECK_COLOR, "Tinta", listOf(0xFF23262D), UnlockRule.Level(4)),
        CustomItem("deck_violet", CustomCategory.DECK_COLOR, "Violeta", listOf(0xFF8B5CFF), UnlockRule.Level(6)),
        // Wheels.
        CustomItem("wheels_bone", CustomCategory.WHEELS, "Hueso", listOf(0xFFF4F1EA)),
        CustomItem("wheels_coral", CustomCategory.WHEELS, "Coral", listOf(0xFFFF4D5A)),
        CustomItem("wheels_lime", CustomCategory.WHEELS, "Lima", listOf(0xFFC6FF3D), UnlockRule.Level(2)),
        CustomItem("wheels_cyan", CustomCategory.WHEELS, "Cian", listOf(0xFF3DD6FF), UnlockRule.Achievement("first_trick")),
        CustomItem("wheels_black", CustomCategory.WHEELS, "Negro mate", listOf(0xFF1A1C21), UnlockRule.Level(4)),
        // Trucks.
        CustomItem("trucks_raw", CustomCategory.TRUCKS, "Aluminio", listOf(0xFFB8BCC4)),
        CustomItem("trucks_black", CustomCategory.TRUCKS, "Negro", listOf(0xFF2A2D33)),
        CustomItem("trucks_gold", CustomCategory.TRUCKS, "Oro", listOf(0xFFE2B84A), UnlockRule.Level(7)),
        // Grip.
        CustomItem("grip_black", CustomCategory.GRIP, "Negra clásica", listOf(0xFF15161A), pattern = "plain"),
        CustomItem("grip_cut", CustomCategory.GRIP, "Cortes", listOf(0xFF15161A, 0xFF2C2F36), UnlockRule.Level(3), "cuts"),
        CustomItem("grip_clear", CustomCategory.GRIP, "Transparente", listOf(0x9915161A), UnlockRule.Achievement("perfect_10"), "clear"),
        // Accessories.
        CustomItem("acc_none", CustomCategory.ACCESSORY, "Ninguno", emptyList()),
        CustomItem("acc_risers", CustomCategory.ACCESSORY, "Risers de color", listOf(0xFFFF4D5A), UnlockRule.Level(2)),
        CustomItem("acc_sticker", CustomCategory.ACCESSORY, "Pegatina SM", listOf(0xFFC6FF3D), UnlockRule.Achievement("tricks_50")),
        CustomItem("acc_glow", CustomCategory.ACCESSORY, "Luz inferior LED", listOf(0xFF3DD6FF), UnlockRule.Level(8)),
        // UI themes.
        CustomItem("theme_asphalt", CustomCategory.THEME, "Asfalto", listOf(0xFF0E0F12, 0xFFC6FF3D, 0xFFF4F1EA)),
        CustomItem("theme_concrete", CustomCategory.THEME, "Hormigón", listOf(0xFFE9E6DF, 0xFF0E0F12, 0xFFFF4D5A)),
        CustomItem("theme_neon", CustomCategory.THEME, "Neón", listOf(0xFF0B0820, 0xFF3DD6FF, 0xFFFF4DD8), UnlockRule.Level(3)),
        CustomItem("theme_sunset", CustomCategory.THEME, "Atardecer", listOf(0xFF1C0F14, 0xFFFF8A3D, 0xFFFFE3C2), UnlockRule.Level(5)),
    )

    fun item(id: String): CustomItem? = items.firstOrNull { it.id == id }
    fun byCategory(c: CustomCategory): List<CustomItem> = items.filter { it.category == c }

    fun isUnlocked(item: CustomItem, stats: ProfileStats): Boolean = when (val u = item.unlock) {
        UnlockRule.Free -> true
        is UnlockRule.Level -> stats.level >= u.level
        is UnlockRule.Achievement -> u.id in stats.achievements
        is UnlockRule.Challenge -> u.id in stats.challengesCompleted
    }
}
