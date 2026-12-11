package app.halte.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Friction settings for one guarded app. No row = app is not guarded. */
@Entity(tableName = "app_rule")
data class AppRule(
    @PrimaryKey val packageName: String,
    val enabled: Boolean = true,
    val timerSeconds: Int = 10,
    val askQuestion: Boolean = true,
    val question: String = "",
    /** Choices separated by ';'. Blank = free-text answer. */
    val answerOptions: String = "",
    val confirmBeforeOpen: Boolean = true,
    /** After "open anyway", the app is not intercepted again for this long. */
    val graceMinutes: Int = 5,
) {
    val options: List<String>
        get() = answerOptions.split(';').map { it.trim() }.filter { it.isNotEmpty() }

    val hasQuestion: Boolean get() = askQuestion && question.isNotBlank()

    companion object {
        /** What a new rule starts with: the friction the user described, ready to tweak. */
        fun defaultsFor(pkg: String, label: String) = AppRule(
            packageName = pkg,
            question = "Pourquoi tu ouvres $label, là ?",
            answerOptions = "Par réflexe ; Je m'ennuie ; Un message à lire ; Poster quelque chose",
        )
    }
}

object Outcome {
    const val OPENED = "OPENED"
    const val ABANDONED = "ABANDONED"
}

/** One interception: the user tried to open a guarded app. */
@Entity(tableName = "open_attempt")
data class OpenAttempt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val timestamp: Long,
    /** [Outcome.OPENED] or [Outcome.ABANDONED]. */
    val outcome: String,
    val answer: String? = null,
    val secondsOnScreen: Int,
)

@Dao
interface HalteDao {
    @Query("SELECT * FROM app_rule")
    fun observeRules(): Flow<List<AppRule>>

    @Query("SELECT * FROM app_rule WHERE packageName = :pkg")
    suspend fun getRule(pkg: String): AppRule?

    @Upsert
    suspend fun upsertRule(rule: AppRule)

    @Query("DELETE FROM app_rule WHERE packageName = :pkg")
    suspend fun deleteRule(pkg: String)

    @Insert
    suspend fun insertAttempt(attempt: OpenAttempt)

    @Query("SELECT COUNT(*) FROM open_attempt WHERE packageName = :pkg AND timestamp >= :since")
    suspend fun countAttemptsSince(pkg: String, since: Long): Int

    @Query("SELECT COUNT(*) FROM open_attempt WHERE outcome = 'ABANDONED' AND timestamp >= :since")
    suspend fun countAbandonedSince(since: Long): Int

    @Query("SELECT * FROM open_attempt WHERE timestamp >= :since ORDER BY timestamp DESC")
    fun observeAttemptsSince(since: Long): Flow<List<OpenAttempt>>
}

@Database(entities = [AppRule::class, OpenAttempt::class], version = 1, exportSchema = false)
abstract class HalteDatabase : RoomDatabase() {
    abstract fun dao(): HalteDao

    companion object {
        @Volatile private var instance: HalteDatabase? = null

        fun get(context: Context): HalteDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, HalteDatabase::class.java, "halte.db"
                ).build().also { instance = it }
            }
    }
}
