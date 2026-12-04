package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object SplashRoute

@Serializable
object HomeRoute

@Serializable
object ProcessingRoute

@Serializable
data class ResultsRoute(val enhancementId: Long)

@Serializable
object RecentEnhancementsRoute

@Serializable
object SettingsRoute

@Serializable
object DebugRoute
