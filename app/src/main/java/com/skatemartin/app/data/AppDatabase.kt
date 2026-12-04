package com.skatemartin.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** One finished session (history + statistics source). */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val mode: String,
    val score: Int,
    val tricksLanded: Int,
    val attempts: Int,
    val bails: Int,
    val bestComboPoints: Int,
    val bestComboTricks: Int,
    val perfectCount: Int,
    val durationMs: Long,
    val simulated: Boolean,
    val xpGained: Int,
    val trickCountsJson: String,
    val challengeId: String? = null,
    val challengeCompleted: Boolean = false,
)

/** Small key/value store for the profile document (sync-ready JSON). */
@Entity(tableName = "kv")
data class KeyValueEntity(@PrimaryKey val key: String, val value: String)

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<SessionEntity>>

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun count(): Int

    @Query("DELETE FROM sessions")
    suspend fun clear()
}

@Dao
interface KeyValueDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: KeyValueEntity)

    @Query("SELECT value FROM kv WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM kv WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Query("DELETE FROM kv")
    suspend fun clear()
}

@Database(entities = [SessionEntity::class, KeyValueEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessions(): SessionDao
    abstract fun kv(): KeyValueDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "skatemartin.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
