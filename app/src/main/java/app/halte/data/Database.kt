package app.halte.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** What the user has to do during the pause. Names are stored in the database: do not rename. */
enum class Challenge { BREATH, SHAKE, MEMORY, GRATITUDE }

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
    /** [Challenge] names separated by ';'. One is picked at random for each pause. */
    @ColumnInfo(defaultValue = "BREATH") val challenges: String = Challenge.BREATH.name,
    /** Ask "for how long?" when opening. The answer replaces [interruptMinutes] for that session. */
    @ColumnInfo(defaultValue = "1") val askDuration: Boolean = true,
    /** Only matters for apps with a short-video feed. Needs the user's consent, see [SettingKey.READ_SCREEN]. */
    @ColumnInfo(defaultValue = "0") val blockShorts: Boolean = false,
    /** Offer to go straight to a useful part of the app from the pause screen. */
    @ColumnInfo(defaultValue = "1") val showShortcuts: Boolean = true,
    /** Cover the suggested feed, leaving the way to the accounts the user follows. Same consent as [blockShorts]. */
    @ColumnInfo(defaultValue = "0") val hideFeed: Boolean = false,
    /** Once this many minutes are used, the app stays closed until tomorrow. 0 = no limit. */
    @ColumnInfo(defaultValue = "0") val dailyLimitMinutes: Int = 0,
    /** With [enabled] off: when to turn it back on by itself. 0 = never. */
    @ColumnInfo(defaultValue = "0") val pausedUntil: Long = 0,
    /** With [askDuration]: offer up to two hours, for apps with long videos. */
    @ColumnInfo(defaultValue = "0") val longStays: Boolean = false,
) {
    val challengeList: List<Challenge>
        get() = challenges.split(';').mapNotNull { name -> Challenge.entries.firstOrNull { it.name == name } }
            .ifEmpty { listOf(Challenge.BREATH) }

    val options: List<String>
        get() = answerOptions.split(';').map { it.trim() }.filter { it.isNotEmpty() }

    val hasQuestion: Boolean get() = askQuestion && question.isNotBlank()

    companion object {
        /** What a new rule starts with: the friction the user described, ready to tweak. */
        fun defaultsFor(pkg: String, label: String) = AppRule(
            packageName = pkg,
            question = "Pourquoi tu ouvres $label, là ?",
            answerOptions = "Par réflexe ; Je m'ennuie ; Un message à lire ; Poster quelque chose",
            longStays = pkg in LONG_VIDEO_APPS,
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

/** What the user wrote for [Challenge.GRATITUDE]. */
@Entity(tableName = "gratitude")
data class Gratitude(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val timestamp: Long,
)

/** App-wide settings, stored as text. */
@Entity(tableName = "setting")
data class Setting(@PrimaryKey val key: String, val value: String)

object SettingKey {
    /** Minutes a day on all guarded apps together. Absent or "0" = no goal. */
    const val DAILY_GOAL = "daily_goal_minutes"
    /** "1" once the user agreed to let the service look at the screen to spot Reels and Shorts. */
    const val READ_SCREEN = "read_screen"
    /** Until when (epoch ms) no rule may be made easier. */
    const val STRICT_UNTIL = "strict_until"
    /** Until when (epoch ms) every guarded app stays closed. */
    const val FOCUS_UNTIL = "focus_until"
    /** Hours when every guarded app stays closed, see [RestHours]. */
    const val REST_HOURS = "rest_hours"
    /** Packages to offer instead of a guarded app, separated by ';'. */
    const val INSTEAD_APPS = "instead_apps"
}

/** Time spent in one app on one day. Kept here because the system forgets its own events after a few days. */
@Entity(tableName = "day_usage", primaryKeys = ["day", "packageName"])
data class DayUsage(
    /** LocalDate.toEpochDay(). */
    val day: Long,
    val packageName: String,
    val ms: Long,
)

/** A finished day measured against the goal that was set at the time. */
@Entity(tableName = "day_result")
data class DayResult(
    /** LocalDate.toEpochDay(). */
    @PrimaryKey val day: Long,
    val goalMinutes: Int,
    val usedMs: Long,
) {
    val met: Boolean get() = usedMs <= goalMinutes * 60_000L
}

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

    @Query("SELECT * FROM gratitude ORDER BY timestamp DESC")
    fun observeGratitudes(): Flow<List<Gratitude>>

    @Insert
    suspend fun insertGratitude(entry: Gratitude)

    @Delete
    suspend fun deleteGratitude(entry: Gratitude)

    @Query("SELECT value FROM setting WHERE `key` = :key")
    fun observeSetting(key: String): Flow<String?>

    @Query("SELECT value FROM setting WHERE `key` = :key")
    suspend fun getSetting(key: String): String?

    @Query("SELECT * FROM setting")
    fun observeSettings(): Flow<List<Setting>>

    @Query("SELECT * FROM setting")
    suspend fun getSettings(): List<Setting>

    @Query("UPDATE app_rule SET enabled = 1, pausedUntil = 0 WHERE enabled = 0 AND pausedUntil > 0 AND pausedUntil <= :now")
    suspend fun endPauses(now: Long)

    @Upsert
    suspend fun putSetting(setting: Setting)

    @Upsert
    suspend fun upsertDayUsage(rows: List<DayUsage>)

    @Query("SELECT * FROM day_usage WHERE day >= :fromDay ORDER BY day")
    fun observeDayUsage(fromDay: Long): Flow<List<DayUsage>>

    @Query("SELECT MAX(day) FROM day_usage")
    suspend fun lastUsageDay(): Long?

    @Query("SELECT * FROM day_result ORDER BY day DESC")
    fun observeDayResults(): Flow<List<DayResult>>

    @Query("SELECT MAX(day) FROM day_result")
    suspend fun lastResultDay(): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDayResult(result: DayResult)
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

/** Challenges, chosen duration, short videos, shortcuts, daily goal and long-term history. */
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE app_rule ADD COLUMN challenges TEXT NOT NULL DEFAULT 'BREATH'")
        db.execSQL("ALTER TABLE app_rule ADD COLUMN askDuration INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE app_rule ADD COLUMN blockShorts INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE app_rule ADD COLUMN showShortcuts INTEGER NOT NULL DEFAULT 1")
        db.execSQL("CREATE TABLE setting (`key` TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(`key`))")
        db.execSQL("CREATE TABLE day_usage (day INTEGER NOT NULL, packageName TEXT NOT NULL, ms INTEGER NOT NULL, PRIMARY KEY(day, packageName))")
        db.execSQL("CREATE TABLE day_result (day INTEGER NOT NULL, goalMinutes INTEGER NOT NULL, usedMs INTEGER NOT NULL, PRIMARY KEY(day))")
    }
}

/** Suggested feed, daily limit, pauses that end by themselves. */
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE app_rule ADD COLUMN hideFeed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE app_rule ADD COLUMN dailyLimitMinutes INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE app_rule ADD COLUMN pausedUntil INTEGER NOT NULL DEFAULT 0")
    }
}

/** Long stays, on at once where long videos are the point, and the gratitude journal. */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE app_rule ADD COLUMN longStays INTEGER NOT NULL DEFAULT 0")
        LONG_VIDEO_APPS.forEach { db.execSQL("UPDATE app_rule SET longStays = 1 WHERE packageName = ?", arrayOf(it)) }
        db.execSQL("CREATE TABLE gratitude (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, text TEXT NOT NULL, timestamp INTEGER NOT NULL)")
    }
}

@Database(
    entities = [AppRule::class, OpenAttempt::class, Idea::class, Setting::class, DayUsage::class, DayResult::class, Gratitude::class],
    version = 5,
    exportSchema = false,
)
abstract class HalteDatabase : RoomDatabase() {
    abstract fun dao(): HalteDao

    companion object {
        @Volatile private var instance: HalteDatabase? = null

        fun get(context: Context): HalteDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, HalteDatabase::class.java, "halte.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) = insertDefaultIdeas(db)
                }).build().also { instance = it }
            }
    }
}
