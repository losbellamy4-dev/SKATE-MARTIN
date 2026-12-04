package com.skatemartin.app

import com.skatemartin.app.data.ProfileRepository
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.game.ProfileStats
import org.junit.Assert.assertEquals
import org.junit.Test

/** Round-trips of the sync-ready JSON documents stored in Room. */
class PersistenceJsonTest {

    @Test
    fun profileRoundTrip() {
        val p = ProfileStats(
            sessions = 12, totalScore = 123_456L, bestScore = 9_870, bestComboPoints = 4_000, bestComboTricks = 6,
            bestTrickPoints = 1_200, tricksLanded = 88, attempts = 100, bails = 12, perfectCount = 7,
            trickCounts = mapOf(TrickId.KICKFLIP to 30, TrickId.LASER_FLIP to 2),
            challengesCompleted = setOf("kickflip_5", "combo_3"), achievements = setOf("first_trick", "combo_3"),
            skateGames = 3, xp = 2_345, playTimeMs = 3_600_000L, calibrations = 4, simulatedSessions = 2,
        )
        val back = ProfileRepository.profileFromJson(ProfileRepository.profileToJson(p))
        assertEquals(p, back)
    }

    @Test
    fun loadoutRoundTrip() {
        val l = BoardLoadout(graphic = "gfx_wave", deckColor = "deck_cyan", wheels = "wheels_lime", trucks = "trucks_gold", grip = "grip_cut", accessory = "acc_glow", theme = "theme_neon")
        assertEquals(l, ProfileRepository.loadoutFromJson(ProfileRepository.loadoutToJson(l)))
    }

    @Test
    fun corruptedDocumentsFallBackToDefaults() {
        assertEquals(ProfileStats(), ProfileRepository.profileFromJson("{not json"))
        assertEquals(BoardLoadout(), ProfileRepository.loadoutFromJson(""))
        // Unknown trick names (e.g. from a newer version) are ignored, known ones kept.
        val counts = ProfileRepository.countsFromJson("""{"KICKFLIP":3,"FUTURE_TRICK":9}""")
        assertEquals(mapOf(TrickId.KICKFLIP to 3), counts)
    }
}
