package com.example.pdfreader.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object FilesRoute

@Serializable
data object FavoritesRoute

@Serializable
data object StatisticsRoute

@Serializable
data object SettingsRoute

@Serializable
data class ReaderRoute(val documentId: Long)

// Kept for backward compatibility if referenced
@Serializable
data object ToolsRoute

@Serializable
data class PageOrganizerRoute(val documentId: Long)
