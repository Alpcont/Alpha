package com.alp.alpha.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Foreground time of one app in one local hour. Primary key makes re-syncs overwrite, never add. */
@Entity(tableName = "usage_bucket", primaryKeys = ["hourStart", "packageName"], indices = [Index("epochDay")])
data class BucketEntity(
    val hourStart: Long,
    val packageName: String,
    val epochDay: Long,
    val hour: Int,
    val ms: Long,
)

/** Every app Alpha knows about, with its class. `userSet` = the user picked the class. */
@Entity(tableName = "app_info")
data class AppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val appClass: String,
    val userSet: Boolean,
    val isGame: Boolean,
)

@Entity(tableName = "budget_history")
data class BudgetEntity(
    @PrimaryKey val effectiveDay: Long,
    val minutes: Int,
    val changedAt: Long,
)

/** Pause-screen outcomes: AVOIDED ("Close app") or INTENTIONAL ("Open anyway"). */
@Entity(tableName = "friction_log", indices = [Index("epochDay")])
data class FrictionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val epochDay: Long,
    val packageName: String,
    val action: String,
)

@Entity(tableName = "policy_decision")
data class PolicyDecisionEntity(
    @PrimaryKey val weekStart: Long,
    /** ACCEPTED or HELD */
    val decision: String,
    /** TIGHTEN / HOLD / LOOSEN — what was proposed */
    val proposal: String,
    val fromBudget: Int,
    val toBudget: Int,
    val decidedAt: Long,
)

data class ClassHourRow(val epochDay: Long, val hour: Int, val appClass: String, val ms: Long)

data class AppDayRow(val packageName: String, val epochDay: Long, val ms: Long)

data class AppTotalRow(val packageName: String, val ms: Long)

@Dao
abstract class UsageDao {
    @Query("DELETE FROM usage_bucket WHERE hourStart >= :from AND hourStart < :to")
    abstract fun deleteRange(from: Long, to: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun insertAll(rows: List<BucketEntity>)

    /** Atomic replace of a window: the heart of the idempotent sync. */
    @Transaction
    open fun replaceRange(from: Long, to: Long, rows: List<BucketEntity>) {
        deleteRange(from, to)
        insertAll(rows)
    }

    @Query(
        """SELECT b.epochDay AS epochDay, b.hour AS hour, COALESCE(a.appClass, 'NEUTRAL') AS appClass, SUM(b.ms) AS ms
           FROM usage_bucket b LEFT JOIN app_info a ON a.packageName = b.packageName
           GROUP BY b.epochDay, b.hour, COALESCE(a.appClass, 'NEUTRAL')""",
    )
    abstract fun classHours(): Flow<List<ClassHourRow>>

    @Query(
        """SELECT b.epochDay AS epochDay, b.hour AS hour, COALESCE(a.appClass, 'NEUTRAL') AS appClass, SUM(b.ms) AS ms
           FROM usage_bucket b LEFT JOIN app_info a ON a.packageName = b.packageName
           GROUP BY b.epochDay, b.hour, COALESCE(a.appClass, 'NEUTRAL')""",
    )
    abstract suspend fun classHoursOnce(): List<ClassHourRow>

    @Query(
        """SELECT b.packageName AS packageName, b.epochDay AS epochDay, SUM(b.ms) AS ms
           FROM usage_bucket b JOIN app_info a ON a.packageName = b.packageName
           WHERE a.appClass = :appClass AND b.epochDay >= :fromDay
           GROUP BY b.packageName, b.epochDay""",
    )
    abstract fun appDays(appClass: String, fromDay: Long): Flow<List<AppDayRow>>

    @Query(
        """SELECT b.packageName AS packageName, b.epochDay AS epochDay, SUM(b.ms) AS ms
           FROM usage_bucket b JOIN app_info a ON a.packageName = b.packageName
           WHERE a.appClass = :appClass AND b.epochDay >= :fromDay
           GROUP BY b.packageName, b.epochDay""",
    )
    abstract suspend fun appDaysOnce(appClass: String, fromDay: Long): List<AppDayRow>

    /** Total foreground time per app (any class) since a day — used to sort the classification list. */
    @Query("SELECT packageName, SUM(ms) AS ms FROM usage_bucket WHERE epochDay >= :fromDay GROUP BY packageName")
    abstract suspend fun totalsSince(fromDay: Long): List<AppTotalRow>

    @Query("SELECT * FROM usage_bucket ORDER BY hourStart, packageName")
    abstract suspend fun all(): List<BucketEntity>

    @Query("SELECT DISTINCT packageName FROM usage_bucket")
    abstract suspend fun packages(): List<String>

    @Query("DELETE FROM usage_bucket")
    abstract suspend fun clear()
}

@Dao
interface AppDao {
    @Query("SELECT * FROM app_info ORDER BY label COLLATE NOCASE")
    fun all(): Flow<List<AppEntity>>

    @Query("SELECT * FROM app_info")
    suspend fun allOnce(): List<AppEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(rows: List<AppEntity>)

    @Query("UPDATE app_info SET label = :label, isGame = :isGame WHERE packageName = :packageName")
    suspend fun updateLabel(packageName: String, label: String, isGame: Boolean)

    @Query("UPDATE app_info SET appClass = :appClass, userSet = 1 WHERE packageName = :packageName")
    suspend fun setClass(packageName: String, appClass: String)

    @Query("DELETE FROM app_info")
    suspend fun clear()
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budget_history ORDER BY effectiveDay")
    fun all(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budget_history ORDER BY effectiveDay")
    suspend fun allOnce(): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: BudgetEntity)

    @Query("DELETE FROM budget_history")
    suspend fun clear()
}

@Dao
interface FrictionDao {
    @Insert
    suspend fun insert(row: FrictionEntity)

    @Query("SELECT COUNT(*) FROM friction_log WHERE epochDay = :day AND action = :action")
    suspend fun countOnDay(day: Long, action: String): Int

    @Query("SELECT COUNT(*) FROM friction_log WHERE epochDay >= :fromDay AND epochDay <= :toDay AND action = :action")
    suspend fun countBetween(fromDay: Long, toDay: Long, action: String): Int

    @Query("SELECT * FROM friction_log ORDER BY time")
    suspend fun all(): List<FrictionEntity>

    @Query("SELECT COUNT(*) FROM friction_log")
    fun changes(): Flow<Int>

    @Query("DELETE FROM friction_log")
    suspend fun clear()
}

@Dao
interface PolicyDao {
    @Query("SELECT * FROM policy_decision ORDER BY weekStart DESC")
    fun all(): Flow<List<PolicyDecisionEntity>>

    @Query("SELECT * FROM policy_decision ORDER BY weekStart DESC")
    suspend fun allOnce(): List<PolicyDecisionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: PolicyDecisionEntity)

    @Query("DELETE FROM policy_decision")
    suspend fun clear()
}

@Database(
    entities = [BucketEntity::class, AppEntity::class, BudgetEntity::class, FrictionEntity::class, PolicyDecisionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AlphaDb : RoomDatabase() {
    abstract fun usage(): UsageDao
    abstract fun apps(): AppDao
    abstract fun budgets(): BudgetDao
    abstract fun friction(): FrictionDao
    abstract fun policy(): PolicyDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): AlphaDb =
            if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, AlphaDb::class.java).allowMainThreadQueries().build()
            } else {
                Room.databaseBuilder(context, AlphaDb::class.java, "alpha.db").build()
            }
    }
}
