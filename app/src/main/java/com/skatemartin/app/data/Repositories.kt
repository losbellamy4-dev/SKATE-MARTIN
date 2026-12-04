package com.skatemartin.app.data

import android.content.Context
import android.content.SharedPreferences
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.game.ProfileStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/** User settings (SharedPreferences: synchronous, tiny). */
data class AppSettings(
    val stance: Stance = Stance.REGULAR,
    val invertFlip: Boolean = false,
    val invertShove: Boolean = false,
    val sensitivity: Float = 1f,
    val difficulty: Float = 1f,
    val haptics: Boolean = true,
    val sound: Boolean = true,
    val simulation: Boolean = false,
    val tutorialSeen: Boolean = false,
    val playerName: String = "Rider",
)

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read() = AppSettings(
        stance = if (prefs.getString("stance", "REGULAR") == "GOOFY") Stance.GOOFY else Stance.REGULAR,
        invertFlip = prefs.getBoolean("invertFlip", false),
        invertShove = prefs.getBoolean("invertShove", false),
        sensitivity = prefs.getFloat("sensitivity", 1f),
        difficulty = prefs.getFloat("difficulty", 1f),
        haptics = prefs.getBoolean("haptics", true),
        sound = prefs.getBoolean("sound", true),
        simulation = prefs.getBoolean("simulation", false),
        tutorialSeen = prefs.getBoolean("tutorialSeen", false),
        playerName = prefs.getString("playerName", "Rider") ?: "Rider",
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = transform(_settings.value)
        prefs.edit()
            .putString("stance", s.stance.name)
            .putBoolean("invertFlip", s.invertFlip)
            .putBoolean("invertShove", s.invertShove)
            .putFloat("sensitivity", s.sensitivity)
            .putFloat("difficulty", s.difficulty)
            .putBoolean("haptics", s.haptics)
            .putBoolean("sound", s.sound)
            .putBoolean("simulation", s.simulation)
            .putBoolean("tutorialSeen", s.tutorialSeen)
            .putString("playerName", s.playerName)
            .apply()
        _settings.value = s
    }

    fun reset() {
        prefs.edit().clear().apply()
        _settings.value = read()
    }
}

/**
 * Profile (stats, achievements, challenges, XP) + board loadout, stored as JSON documents in Room.
 * The JSON shape is deliberately plain so it can later be synced to a backend.
 */
class ProfileRepository(private val db: AppDatabase) {
    val profile: Flow<ProfileStats> = db.kv().observe(KEY_PROFILE).map { it?.let(::profileFromJson) ?: ProfileStats() }
    val loadout: Flow<BoardLoadout> = db.kv().observe(KEY_LOADOUT).map { it?.let(::loadoutFromJson) ?: BoardLoadout() }
    val sessions: Flow<List<SessionEntity>> = db.sessions().recent(50)

    suspend fun currentProfile(): ProfileStats = db.kv().get(KEY_PROFILE)?.let(::profileFromJson) ?: ProfileStats()
    suspend fun saveProfile(p: ProfileStats) = db.kv().put(KeyValueEntity(KEY_PROFILE, profileToJson(p)))
    suspend fun saveLoadout(l: BoardLoadout) = db.kv().put(KeyValueEntity(KEY_LOADOUT, loadoutToJson(l)))
    suspend fun addSession(s: SessionEntity) = db.sessions().insert(s)

    suspend fun resetAll() {
        db.sessions().clear()
        db.kv().clear()
    }

    companion object {
        const val KEY_PROFILE = "profile"
        const val KEY_LOADOUT = "loadout"

        fun countsToJson(map: Map<TrickId, Int>): String = JSONObject().apply { map.forEach { (k, v) -> put(k.name, v) } }.toString()

        fun countsFromJson(s: String): Map<TrickId, Int> {
            val o = JSONObject(s)
            val out = HashMap<TrickId, Int>()
            o.keys().forEach { k -> TrickId.byName(k)?.let { out[it] = o.optInt(k) } }
            return out
        }

        fun profileToJson(p: ProfileStats): String = JSONObject().apply {
            put("v", 1)
            put("sessions", p.sessions); put("totalScore", p.totalScore); put("bestScore", p.bestScore)
            put("bestComboPoints", p.bestComboPoints); put("bestComboTricks", p.bestComboTricks)
            put("bestTrickPoints", p.bestTrickPoints); put("tricksLanded", p.tricksLanded)
            put("attempts", p.attempts); put("bails", p.bails); put("perfectCount", p.perfectCount)
            put("trickCounts", JSONObject(countsToJson(p.trickCounts)))
            put("challengesCompleted", JSONArray(p.challengesCompleted.toList()))
            put("achievements", JSONArray(p.achievements.toList()))
            put("skateGames", p.skateGames); put("xp", p.xp); put("playTimeMs", p.playTimeMs)
            put("calibrations", p.calibrations); put("simulatedSessions", p.simulatedSessions)
        }.toString()

        private fun JSONArray.strings(): Set<String> = (0 until length()).map { getString(it) }.toSet()

        fun profileFromJson(s: String): ProfileStats = try {
            val o = JSONObject(s)
            ProfileStats(
                sessions = o.optInt("sessions"), totalScore = o.optLong("totalScore"), bestScore = o.optInt("bestScore"),
                bestComboPoints = o.optInt("bestComboPoints"), bestComboTricks = o.optInt("bestComboTricks"),
                bestTrickPoints = o.optInt("bestTrickPoints"), tricksLanded = o.optInt("tricksLanded"),
                attempts = o.optInt("attempts"), bails = o.optInt("bails"), perfectCount = o.optInt("perfectCount"),
                trickCounts = o.optJSONObject("trickCounts")?.let { countsFromJson(it.toString()) } ?: emptyMap(),
                challengesCompleted = o.optJSONArray("challengesCompleted")?.strings() ?: emptySet(),
                achievements = o.optJSONArray("achievements")?.strings() ?: emptySet(),
                skateGames = o.optInt("skateGames"), xp = o.optInt("xp"), playTimeMs = o.optLong("playTimeMs"),
                calibrations = o.optInt("calibrations"), simulatedSessions = o.optInt("simulatedSessions"),
            )
        } catch (e: Exception) {
            ProfileStats()
        }

        fun loadoutToJson(l: BoardLoadout): String = JSONObject().apply {
            put("graphic", l.graphic); put("deckColor", l.deckColor); put("wheels", l.wheels)
            put("trucks", l.trucks); put("grip", l.grip); put("accessory", l.accessory); put("theme", l.theme)
        }.toString()

        fun loadoutFromJson(s: String): BoardLoadout = try {
            val o = JSONObject(s)
            val d = BoardLoadout()
            BoardLoadout(
                graphic = o.optString("graphic", d.graphic), deckColor = o.optString("deckColor", d.deckColor),
                wheels = o.optString("wheels", d.wheels), trucks = o.optString("trucks", d.trucks),
                grip = o.optString("grip", d.grip), accessory = o.optString("accessory", d.accessory),
                theme = o.optString("theme", d.theme),
            )
        } catch (e: Exception) {
            BoardLoadout()
        }
    }
}
