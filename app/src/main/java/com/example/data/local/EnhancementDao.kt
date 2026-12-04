package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EnhancementDao {
    @Query("SELECT * FROM enhancements ORDER BY createdAtMillis DESC")
    fun getAllEnhancements(): Flow<List<EnhancementEntity>>

    @Query("SELECT * FROM enhancements ORDER BY createdAtMillis DESC LIMIT :limit")
    fun getRecentEnhancements(limit: Int = 5): Flow<List<EnhancementEntity>>

    @Query("SELECT * FROM enhancements WHERE id = :id LIMIT 1")
    fun getEnhancementById(id: Long): Flow<EnhancementEntity?>

    @Query("SELECT * FROM enhancements WHERE id = :id LIMIT 1")
    suspend fun getEnhancementByIdOnce(id: Long): EnhancementEntity?

    @Query("SELECT COUNT(*) AS totalFiles, COALESCE(SUM(durationMs), 0) AS totalDurationMs FROM enhancements")
    fun getStats(): Flow<EnhancementStats>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: EnhancementEntity): Long

    @Query("DELETE FROM enhancements WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM enhancements")
    suspend fun deleteAll()
}
