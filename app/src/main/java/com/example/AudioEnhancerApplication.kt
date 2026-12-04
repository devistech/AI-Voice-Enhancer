package com.example

import android.app.Application
import com.example.audio.PipelineLogger
import com.example.data.local.AppDatabase
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.EnhancementRepository

class AudioEnhancerApplication : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var enhancementRepository: EnhancementRepository
        private set

    lateinit var preferencesRepository: UserPreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PipelineLogger.init(this)
        database = AppDatabase.getInstance(this)
        enhancementRepository = EnhancementRepository(database.enhancementDao())
        preferencesRepository = UserPreferencesRepository(this)
    }
}
