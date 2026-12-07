package com.upcpocket.app.lostfound.data

import android.content.Context
import androidx.room.ColumnInfo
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

@Entity(tableName = "lost_found_posts")
data class LostFoundPostEntity(
    @PrimaryKey
    val id: String,
    val type: String,
    val title: String,
    val description: String,
    val campus: String,
    val location: String,
    @ColumnInfo(name = "author_nickname")
    val authorNickname: String,
    @ColumnInfo(name = "images_json")
    val imagesJson: String,
    @ColumnInfo(name = "contact_type")
    val contactType: String,
    @ColumnInfo(name = "contact_value")
    val contactValue: String,
    @ColumnInfo(name = "contact_note")
    val contactNote: String,
    val status: String,
    @ColumnInfo(name = "like_count")
    val likeCount: Int,
    @ColumnInfo(name = "is_liked")
    val isLiked: Boolean,
    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
)

@Dao
interface LostFoundDao {
    @Query("SELECT * FROM lost_found_posts ORDER BY created_at_millis DESC")
    fun observeAll(): Flow<List<LostFoundPostEntity>>

    @Query("SELECT * FROM lost_found_posts WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<LostFoundPostEntity?>

    @Query("SELECT * FROM lost_found_posts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LostFoundPostEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LostFoundPostEntity)

    @Query("UPDATE lost_found_posts SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("UPDATE lost_found_posts SET is_liked = :liked, like_count = :likeCount WHERE id = :id")
    suspend fun updateLike(id: String, liked: Boolean, likeCount: Int)

    @Query("DELETE FROM lost_found_posts WHERE id = :id")
    suspend fun deleteById(id: String)
}

/**
 * 小石子失物招领本机数据库，独立于学校账号数据，换号或删号不会清除。
 */
@Database(
    entities = [LostFoundPostEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class LostFoundDatabase : RoomDatabase() {

    abstract fun postDao(): LostFoundDao

    companion object {
        const val DB_NAME = "upcpocket-lostfound.db"

        @Volatile
        private var instance: LostFoundDatabase? = null

        fun get(context: Context): LostFoundDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LostFoundDatabase::class.java,
                DB_NAME,
            ).build().also { instance = it }
        }
    }
}
