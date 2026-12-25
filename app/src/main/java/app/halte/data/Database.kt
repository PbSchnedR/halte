package app.halte.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    /** While the app is open, interrupt every this many minutes. 0 = never. */
    val interruptMinutes: Int = 5,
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

/** Something to do instead, offered at random when the user gets interrupted. Not tied to an app. */
@Entity(tableName = "idea")
data class Idea(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
)

private val DEFAULT_IDEAS = listOf(
    "Boire un grand verre d'eau",
    "Sortir marcher dix minutes",
    "Écrire à quelqu'un qui te manque",
    "Lire quelques pages d'un livre",
    "Ranger une seule chose autour de toi",
    "T'étirer cinq minutes",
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

    @Query("SELECT * FROM idea ORDER BY id DESC")
    fun observeIdeas(): Flow<List<Idea>>

    @Query("SELECT * FROM idea")
    suspend fun getIdeas(): List<Idea>

    @Insert
    suspend fun insertIdea(idea: Idea)

    @Delete
    suspend fun deleteIdea(idea: Idea)
}

private fun insertDefaultIdeas(db: SupportSQLiteDatabase) =
    DEFAULT_IDEAS.forEach { db.execSQL("INSERT INTO idea (text) VALUES (?)", arrayOf(it)) }

/** graceMinutes gives way to interruptMinutes, and the ideas list appears. Keeps rules and history. */
private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Rebuilt rather than altered: DROP COLUMN needs a newer SQLite than most phones have.
        db.execSQL(
            "CREATE TABLE app_rule_new (packageName TEXT NOT NULL, enabled INTEGER NOT NULL, timerSeconds INTEGER NOT NULL, " +
                "askQuestion INTEGER NOT NULL, question TEXT NOT NULL, answerOptions TEXT NOT NULL, " +
                "confirmBeforeOpen INTEGER NOT NULL, interruptMinutes INTEGER NOT NULL, PRIMARY KEY(packageName))"
        )
        db.execSQL(
            "INSERT INTO app_rule_new SELECT packageName, enabled, timerSeconds, askQuestion, question, answerOptions, " +
                "confirmBeforeOpen, 5 FROM app_rule"
        )
        db.execSQL("DROP TABLE app_rule")
        db.execSQL("ALTER TABLE app_rule_new RENAME TO app_rule")
        db.execSQL("CREATE TABLE idea (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, text TEXT NOT NULL)")
        insertDefaultIdeas(db)
    }
}

@Database(entities = [AppRule::class, OpenAttempt::class, Idea::class], version = 2, exportSchema = false)
abstract class HalteDatabase : RoomDatabase() {
    abstract fun dao(): HalteDao

    companion object {
        @Volatile private var instance: HalteDatabase? = null

        fun get(context: Context): HalteDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, HalteDatabase::class.java, "halte.db"
                ).addMigrations(MIGRATION_1_2).addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) = insertDefaultIdeas(db)
                }).build().also { instance = it }
            }
    }
}
