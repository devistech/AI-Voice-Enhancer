package com.example.ui.components

import android.content.Context
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

object AdMobInitializer {
    private val mutex = Mutex()
    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    suspend fun ensureInitialized(context: Context): Boolean {
        if (_isInitialized.value) return true
        return mutex.withLock {
            if (_isInitialized.value) return@withLock true
            withContext(Dispatchers.IO) {
                runCatching {
                    withTimeoutOrNull(10_000L) {
                        suspendCancellableCoroutine { cont ->
                            MobileAds.initialize(context.applicationContext) {
                                _isInitialized.value = true
                                if (cont.isActive) cont.resume(true)
                            }
                        }
                    } ?: false
                }.getOrDefault(false)
            }
        }
    }
}
