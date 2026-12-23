package com.linguavision.ai.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_languages")
data class CachedLanguageEntity(
    @PrimaryKey val code: String,
    val nameEnglish: String,
    val nameNative: String,
    val script: String,
    val asrSupported: Boolean,
    val mtSupported: Boolean,
    val ttsSupported: Boolean,
    val isPremiumOnly: Boolean
)

@Entity(tableName = "cached_downloads")
data class CachedDownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val kind: String,
    val formatLabel: String,
    val localUri: String,
    val sizeBytes: Long,
    val savedAtEpochMs: Long
)

@Dao
interface LanguageDao {
    @Query("SELECT * FROM cached_languages ORDER BY nameEnglish ASC")
    fun observeAll(): Flow<List<CachedLanguageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedLanguageEntity>)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM cached_downloads ORDER BY savedAtEpochMs DESC")
    fun observeAll(): Flow<List<CachedDownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CachedDownloadEntity)

    @Query("DELETE FROM cached_downloads WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [CachedLanguageEntity::class, CachedDownloadEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun languageDao(): LanguageDao
    abstract fun downloadDao(): DownloadDao
}
