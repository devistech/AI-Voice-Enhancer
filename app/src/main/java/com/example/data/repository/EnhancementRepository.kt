package com.example.data.repository

import com.example.data.local.EnhancementDao
import com.example.data.local.EnhancementEntity
import com.example.data.local.EnhancementStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class EnhancementRepository(private val dao: EnhancementDao) {
    val allEnhancements: Flow<List<EnhancementEntity>> = dao.getAllEnhancements()
    val recentEnhancements: Flow<List<EnhancementEntity>> = dao.getRecentEnhancements(5)
    val stats: Flow<EnhancementStats> = dao.getStats()

    fun getEnhancementById(id: Long): Flow<EnhancementEntity?> = dao.getEnhancementById(id)

    suspend fun saveEnhancement(entity: EnhancementEntity): Long {
        return dao.insert(entity)
    }

    suspend fun deleteEnhancement(entity: EnhancementEntity) {
        dao.deleteById(entity.id)
        withContext(Dispatchers.IO) {
            runCatching { File(entity.outputFilePath).delete() }
            runCatching { File(entity.originalFilePath).delete() }
        }
    }

    suspend fun deleteEnhancementById(id: Long) {
        val existing = dao.getEnhancementByIdOnce(id)
        if (existing != null) {
            deleteEnhancement(existing)
        }
    }

    suspend fun resetAll(filesDir: File) {
        dao.deleteAll()
        withContext(Dispatchers.IO) {
            runCatching { File(filesDir, "enhanced").deleteRecursively() }
            runCatching { File(filesDir, "originals").deleteRecursively() }
        }
    }
}
