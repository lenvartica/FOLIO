package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface FolioRoute {
    @Serializable data object Splash : FolioRoute
    @Serializable data object Home : FolioRoute
    @Serializable data object Library : FolioRoute
    @Serializable data object Bookmarks : FolioRoute
    @Serializable data object Settings : FolioRoute
    @Serializable data object RecentDocuments : FolioRoute
    @Serializable data object Favorites : FolioRoute
    @Serializable data object About : FolioRoute
    @Serializable data object Viewer : FolioRoute
    @Serializable data object FileInfo : FolioRoute
    @Serializable data object Unsupported : FolioRoute
}
