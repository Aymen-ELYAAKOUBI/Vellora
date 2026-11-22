package com.example.vellora

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "hydration_entries", indices = [Index(value = ["userId", "loggedAt"])])
data class HydrationEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMl: Int,
    val loggedAt: Long,
    @ColumnInfo(defaultValue = "1") val userId: Int = 1
)

@Entity(tableName = "goal_history", indices = [Index(value = ["userId", "createdAt"])])
data class GoalSnapshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetMl: Int,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "1") val userId: Int = 1
)

@Entity(tableName = "user_profile", indices = [Index(value = ["email"], unique = true)])
data class UserProfile(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val email: String,
    val birthDateMillis: Long,
    val passwordSalt: String,
    val passwordHash: String,
    val remindersEnabled: Boolean = false
)

@Dao
interface HydrationDao {
    @Insert
    fun insertEntry(entry: HydrationEntry)

    @Insert
    fun insertGoal(goal: GoalSnapshot)

    @Insert
    fun saveProfile(profile: UserProfile): Long

    @Query("SELECT * FROM hydration_entries WHERE userId = :userId AND loggedAt >= :start AND loggedAt < :end ORDER BY loggedAt DESC")
    fun getEntriesBetween(userId: Int, start: Long, end: Long): List<HydrationEntry>

    @Query("SELECT * FROM hydration_entries WHERE userId = :userId AND loggedAt >= :start ORDER BY loggedAt ASC")
    fun getEntriesSince(userId: Int, start: Long): List<HydrationEntry>

    @Query("SELECT * FROM goal_history WHERE userId = :userId ORDER BY createdAt DESC, id DESC")
    fun getGoals(userId: Int): List<GoalSnapshot>

    @Query("SELECT * FROM goal_history WHERE userId = :userId ORDER BY createdAt DESC, id DESC LIMIT 1")
    fun getLatestGoal(userId: Int): GoalSnapshot?

    @Query("SELECT * FROM user_profile ORDER BY id LIMIT 1")
    fun getProfile(): UserProfile?

    @Query("SELECT * FROM user_profile WHERE id = :id LIMIT 1")
    fun getProfileById(id: Int): UserProfile?

    @Query("SELECT * FROM user_profile WHERE email = :email COLLATE NOCASE LIMIT 1")
    fun getProfileByEmail(email: String): UserProfile?

    @Query("SELECT * FROM user_profile ORDER BY name COLLATE NOCASE")
    fun getProfiles(): List<UserProfile>

    @Query("UPDATE user_profile SET remindersEnabled = :enabled WHERE id = :userId")
    fun setRemindersEnabled(userId: Int, enabled: Boolean)
}

@Database(
    entities = [HydrationEntry::class, GoalSnapshot::class, UserProfile::class],
    version = 2,
    exportSchema = false
)
abstract class HydrationDatabase : RoomDatabase() {
    abstract fun hydrationDao(): HydrationDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE hydration_entries ADD COLUMN userId INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE goal_history ADD COLUMN userId INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE INDEX index_hydration_entries_userId_loggedAt ON hydration_entries(userId, loggedAt)")
                db.execSQL("CREATE INDEX index_goal_history_userId_createdAt ON goal_history(userId, createdAt)")
                db.execSQL("CREATE UNIQUE INDEX index_user_profile_email ON user_profile(email)")
            }
        }

        @Volatile
        private var instance: HydrationDatabase? = null

        fun getInstance(context: Context): HydrationDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                HydrationDatabase::class.java,
                "aquapulse.db"
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
