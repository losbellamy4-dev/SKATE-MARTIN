package com.skatemartin.engine.game

import com.skatemartin.engine.detection.TrickId

class AchievementDef(
    val id: String,
    val titleEs: String,
    val descriptionEs: String,
    val progress: (ProfileStats) -> Float,
) {
    fun isMet(stats: ProfileStats) = progress(stats) >= 1f
}

private fun ratio(v: Number, target: Number) = (v.toFloat() / target.toFloat()).coerceIn(0f, 1f)

object AchievementCatalog {
    val all: List<AchievementDef> = listOf(
        AchievementDef("first_trick", "Primer truco", "Aterriza tu primer truco.") { ratio(it.tricksLanded, 1) },
        AchievementDef("tricks_50", "Calentando", "Aterriza 50 trucos.") { ratio(it.tricksLanded, 50) },
        AchievementDef("tricks_250", "Rodado", "Aterriza 250 trucos.") { ratio(it.tricksLanded, 250) },
        AchievementDef("tricks_1000", "Mil batallas", "Aterriza 1.000 trucos.") { ratio(it.tricksLanded, 1000) },
        AchievementDef("required_all", "Los básicos", "Aterriza los 8 trucos básicos al menos una vez.") { ratio(it.requiredTricksLanded, TrickId.requiredTricks.size) },
        AchievementDef("all_tricks", "Enciclopedia", "Aterriza todos los trucos del índice.") { ratio(it.distinctTricks, TrickId.entries.size) },
        AchievementDef("combo_3", "Combo x3", "Encadena 3 trucos en un combo.") { ratio(it.bestComboTricks, 3) },
        AchievementDef("combo_5", "Combo x5", "Encadena 5 trucos en un combo.") { ratio(it.bestComboTricks, 5) },
        AchievementDef("combo_8", "Imparable", "Encadena 8 trucos en un combo.") { ratio(it.bestComboTricks, 8) },
        AchievementDef("score_5k", "5K", "Consigue 5.000 puntos en una sesión.") { ratio(it.bestScore, 5000) },
        AchievementDef("score_20k", "20K", "Consigue 20.000 puntos en una sesión.") { ratio(it.bestScore, 20000) },
        AchievementDef("perfect_10", "Perfeccionista", "Aterriza 10 trucos Perfectos.") { ratio(it.perfectCount, 10) },
        AchievementDef("accuracy_80", "Precisión", "Mantén un 80 % de precisión con al menos 50 intentos.") {
            if (it.attempts < 50) ratio(it.attempts, 50) * 0.99f else ratio(it.accuracy, 0.8f)
        },
        AchievementDef("challenges_5", "Retador", "Completa 5 desafíos.") { ratio(it.challengesCompleted.size, 5) },
        AchievementDef("skate_first", "S.K.A.T.E.", "Juega una partida de S.K.A.T.E.") { ratio(it.skateGames, 1) },
        AchievementDef("level_5", "Nivel 5", "Alcanza el nivel 5.") { ratio(it.level, 5) },
        AchievementDef("level_10", "Nivel 10", "Alcanza el nivel 10.") { ratio(it.level, 10) },
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }

    /** Achievements met by [stats] that are not yet in `stats.achievements`. */
    fun newlyUnlocked(stats: ProfileStats): List<AchievementDef> = all.filter { it.id !in stats.achievements && it.isMet(stats) }
}
