package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Delete
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "coaching_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val coachId: String,
    val sender: String, // "user" or "coach"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "coaching_goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val coachId: String,
    val title: String,
    val isCompleted: Boolean = false,
    val dateAdded: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM coaching_messages WHERE coachId = :coachId ORDER BY timestamp ASC")
    fun getMessagesForCoach(coachId: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM coaching_messages WHERE coachId = :coachId")
    suspend fun clearMessagesForCoach(coachId: String)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM coaching_goals WHERE coachId = :coachId ORDER BY dateAdded DESC")
    fun getGoalsForCoach(coachId: String): Flow<List<GoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(goal: GoalEntity)

    @Update
    suspend fun updateGoal(goal: GoalEntity)

    @Delete
    suspend fun deleteGoal(goal: GoalEntity)

    @Query("DELETE FROM coaching_goals WHERE coachId = :coachId")
    suspend fun clearGoalsForCoach(coachId: String)
}

@Database(entities = [ChatMessageEntity::class, GoalEntity::class], version = 1, exportSchema = false)
abstract class CoachingDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun goalDao(): GoalDao

    companion object {
        @Volatile
        private var INSTANCE: CoachingDatabase? = null

        fun getDatabase(context: Context): CoachingDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CoachingDatabase::class.java,
                    "coaching_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
