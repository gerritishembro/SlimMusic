package com.example.echomusic.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object LibraryRoute

@Serializable
data object DiscoverRoute

@Serializable
data object SettingsRoute

@Serializable
data class PlaylistDetailRoute(val playlistId: String)

@Serializable
data class RemoteCollectionRoute(val title: String, val url: String)
