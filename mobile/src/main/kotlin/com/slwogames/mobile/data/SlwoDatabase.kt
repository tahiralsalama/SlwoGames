package com.slwogames.mobile.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "translations")
data class TranslationItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameTitle: String,
    val originalEnglish: String,
    val translatedArabic: String,
    val slotName: String,
    val providerName: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Dao
interface TranslationDao {
    @Query("SELECT * FROM translations ORDER BY timestampMs DESC LIMIT 200")
    fun observeAll(): Flow<List<TranslationItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: TranslationItem): Long

    @Query("UPDATE translations SET translatedArabic = :arabic, providerName = :provider, timestampMs = :ts WHERE id = :id")
    suspend fun updateArabic(id: Long, arabic: String, provider: String, ts: Long = System.currentTimeMillis())

    @Query("DELETE FROM translations")
    suspend fun clearAll()
}

@Database(entities = [TranslationItem::class], version = 1, exportSchema = false)
abstract class SlwoDatabase : RoomDatabase() {
    abstract fun dao(): TranslationDao

    companion object {
        @Volatile private var INSTANCE: SlwoDatabase? = null
        fun get(ctx: Context): SlwoDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(ctx.applicationContext, SlwoDatabase::class.java, "slwo_games.db")
                .build().also { INSTANCE = it }
        }
    }
}
