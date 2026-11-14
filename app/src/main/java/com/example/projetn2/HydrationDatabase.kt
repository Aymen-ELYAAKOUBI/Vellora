package com.example.projetn2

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

@Entity(tableName = "hydration_entries")
data class HydrationEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMl: Int,
    val loggedAt: Long
)

@Entity(tableName = "goal_history")
data class GoalSnapshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetMl: Int,
    val createdAt: Long
)

@Entity(tableName = "user_profile")
data class UserProfile(
    @PrimaryKey val id: Int = 1,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveProfile(profile: UserProfile)

    @Query("SELECT * FROM hydration_entries WHERE loggedAt >= :start AND loggedAt < :end ORDER BY loggedAt DESC")
    fun getEntriesBetween(start: Long, end: Long): List<HydrationEntry>

    @Query("SELECT * FROM hydration_entries WHERE loggedAt >= :start ORDER BY loggedAt ASC")
    fun getEntriesSince(start: Long): List<HydrationEntry>

    @Query("SELECT * FROM goal_history ORDER BY createdAt DESC, id DESC")
    fun getGoals(): List<GoalSnapshot>

    @Query("SELECT * FROM goal_history ORDER BY createdAt DESC, id DESC LIMIT 1")
    fun getLatestGoal(): GoalSnapshot?

    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    fun getProfile(): UserProfile?

    @Query("UPDATE user_profile SET remindersEnabled = :enabled WHERE id = 1")
    fun setRemindersEnabled(enabled: Boolean)
}

@Database(
    entities = [HydrationEntry::class, GoalSnapshot::class, UserProfile::class],
    version = 1,
    exportSchema = false
)
abstract class HydrationDatabase : RoomDatabase() {
    abstract fun hydrationDao(): HydrationDao

    companion object {
        @Volatile
        private var instance: HydrationDatabase? = null

        fun getInstance(context: Context): HydrationDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                HydrationDatabase::class.java,
                "aquapulse.db"
            ).build().also { instance = it }
        }
    }
}
