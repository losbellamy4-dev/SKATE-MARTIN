package com.skatemartin.engine.detection

/**
 * Catalog of tricks. Each trick has its own documented definition (gesture + rotation signature).
 * Sign conventions (rider axes): flips > 0 = kickflip direction, shoveDeg > 0 = backside,
 * pitchDeg > 0 = nose-up rotation. See docs/ENGINE_SPEC.md §5 and docs/TRICKS.md.
 */
enum class TrickId(
    val displayName: String,
    val basePoints: Int,
    val required: Boolean,
    val difficulty: Int,
    val flips: Int,
    val shoveDeg: Int,
    val pitchDeg: Int,
    val gestureEs: String,
    val descriptionEs: String,
) {
    OLLIE(
        "Ollie", 100, false, 1, 0, 0, 0,
        "Golpe corto de muñeca levantando la punta (nose) unos 25–40° y vuelve a plano.",
        "El truco base: la tabla salta sin girar.",
    ),
    NOLLIE(
        "Nollie", 120, false, 1, 0, 0, 0,
        "Golpe corto bajando la punta (levanta la tail) 25–40° y vuelve.",
        "Ollie desde la punta de la tabla.",
    ),
    SHUVIT(
        "Shuvit", 150, true, 2, 0, 180, 0,
        "Gira el móvil en plano (como un volante) llevando la tail hacia ti 45–110° y vuelve.",
        "Pop shove-it backside: la tabla gira 180° en horizontal sin voltear.",
    ),
    FS_SHUVIT(
        "Frontside Shuvit", 175, true, 2, 0, -180, 0,
        "Gira en plano llevando la tail lejos de ti 45–110° y vuelve.",
        "Shove-it frontside: 180° en horizontal hacia el lado de las puntas.",
    ),
    SHUVIT_360(
        "360 Shuvit", 300, false, 3, 0, 360, 0,
        "Como el Shuvit pero con un giro en plano amplio (más de 120°).",
        "La tabla da una vuelta completa en horizontal (backside).",
    ),
    FS_SHUVIT_360(
        "FS 360 Shuvit", 325, false, 3, 0, -360, 0,
        "Como el Frontside Shuvit pero con un giro en plano amplio (más de 120°).",
        "Vuelta completa en horizontal hacia el lado frontside.",
    ),
    KICKFLIP(
        "Kickflip", 300, true, 2, 1, 0, 0,
        "Gira la muñeca sobre el eje largo levantando el borde cercano (talones) 55–150° y vuelve.",
        "La tabla da una vuelta completa sobre su eje largo hacia el lado de las puntas.",
    ),
    HEELFLIP(
        "Heelflip", 300, true, 2, -1, 0, 0,
        "Gira la muñeca sobre el eje largo levantando el borde lejano (puntas) 55–150° y vuelve.",
        "Vuelta completa sobre el eje largo en sentido contrario al kickflip.",
    ),
    DOUBLE_KICKFLIP(
        "Double Kickflip", 550, false, 4, 2, 0, 0,
        "Kickflip con un giro de muñeca muy amplio (más de 170°).",
        "Dos vueltas sobre el eje largo.",
    ),
    DOUBLE_HEELFLIP(
        "Double Heelflip", 550, false, 4, -2, 0, 0,
        "Heelflip con un giro de muñeca muy amplio (más de 170°).",
        "Dos vueltas de heelflip.",
    ),
    VARIAL_KICKFLIP(
        "Varial Kickflip", 500, true, 3, 1, 180, 0,
        "Combina el giro de kickflip con un giro en plano llevando la tail hacia ti, a la vez.",
        "Kickflip + shove-it backside 180°.",
    ),
    TRE_FLIP(
        "360 Flip", 750, false, 5, 1, 360, 0,
        "Kickflip + giro en plano backside amplio (más de 120°) a la vez.",
        "Kickflip + 360 shove-it backside (tre flip).",
    ),
    HARDFLIP(
        "Hardflip", 600, true, 4, 1, -180, 0,
        "Combina el giro de kickflip con un giro en plano llevando la tail lejos de ti.",
        "Kickflip + shove-it frontside: la tabla pasa vertical entre las piernas.",
    ),
    VARIAL_HEELFLIP(
        "Varial Heelflip", 550, false, 3, -1, -180, 0,
        "Heelflip + giro en plano frontside moderado, a la vez.",
        "Heelflip + shove-it frontside 180°.",
    ),
    LASER_FLIP(
        "Laser Flip", 800, true, 5, -1, -360, 0,
        "Heelflip + giro en plano frontside amplio (más de 120°) a la vez.",
        "Heelflip + 360 shove-it frontside.",
    ),
    INWARD_HEELFLIP(
        "Inward Heelflip", 550, false, 4, -1, 180, 0,
        "Heelflip + giro en plano backside, a la vez.",
        "Heelflip + shove-it backside.",
    ),
    IMPOSSIBLE(
        "Impossible", 700, true, 4, 0, 0, 360,
        "Golpe muy marcado levantando la punta: más de 110° sobre el eje corto, sin giro lateral.",
        "La tabla da una vuelta vertical completa alrededor del pie trasero.",
    ),
    ;

    companion object {
        val requiredTricks: List<TrickId> = entries.filter { it.required }
        fun byName(name: String): TrickId? = entries.firstOrNull { it.name == name }
    }
}

/** Execution quality labels (see spec §5). */
enum class QualityLabel(val labelEs: String) {
    SLOPPY("Sucio"), CLEAN("Limpio"), SMOOTH("Fluido"), PERFECT("Perfecto");

    companion object {
        fun of(q: Float): QualityLabel = when {
            q < 0.40f -> SLOPPY
            q < 0.70f -> CLEAN
            q < 0.88f -> SMOOTH
            else -> PERFECT
        }
    }
}
