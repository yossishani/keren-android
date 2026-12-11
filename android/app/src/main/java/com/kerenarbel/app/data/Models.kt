package com.kerenarbel.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * The Keren API's shapes (keren-app/api, see api/index.php's header). Field names are the API's snake_case,
 * mapped by Api.json's naming strategy. Unknown fields are ignored, so the API can grow without breaking the app.
 * Ids are permanent and prefixed ("episode:…", "talk:…", "article:…", "event:…", "playlist:…"): the library keeps them.
 */

@Serializable
data class Envelope<T>(val data: T, val meta: Meta? = null)

@Serializable
data class Meta(val total: Int? = null)

@Serializable
data class Settings(
    val apiVersion: String = "",
    val minAppVersion: Int = 1,
    val siteUrl: String = "https://kerenarbel.com",
    val links: Map<String, String> = emptyMap(),
    val podcasts: List<Show> = emptyList(),
)

@Serializable
data class Show(
    val id: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val spotifyUrl: String? = null,
    val episodeCount: Int = 0,
    val latestDate: String? = null,
    val episodes: List<Episode> = emptyList(),
)

@Serializable
data class Episode(
    val id: String,
    val guid: String = "",
    val showId: String = "",
    val title: String,
    val date: String,
    val description: String = "",
    val audioUrl: String,
    val audioBytes: Long? = null,
    val duration: Int? = null,
    val number: Int? = null,
    val imageUrl: String? = null,
    val link: String? = null,
)

@Serializable
data class Talk(
    val id: String,
    val title: String,
    val description: String? = null,
    val audioUrl: String,
    val duration: Int? = null,
    val recordedOn: String? = null,
    val teachers: String? = null,
    val sourceUrl: String? = null,
    val youtubeId: String? = null,
    val imageUrl: String? = null,
)

@Serializable
data class Article(
    val id: String,
    val slug: String,
    val title: String,
    val date: String,
    val excerpt: String = "",
    val imageUrl: String? = null,
    val url: String = "",
    val readingMinutes: Int = 1,
    val audioUrl: String? = null,
    val html: String? = null,
    val text: String? = null,
)

@Serializable
data class EventNote(val kind: String, val html: String = "", val text: String = "")

@Serializable
data class Event(
    val id: String,
    val title: String,
    val startDate: String? = null,
    val endDate: String? = null,
    val shownAs: String = "",
    val time: String? = null,
    val teachers: String? = null,
    val location: String? = null,
    val requirements: String? = null,
    val url: String? = null,
    val notes: List<EventNote> = emptyList(),
    val past: Boolean = false,
    val featured: Boolean = false,
)

@Serializable
data class PlaylistEntry(val id: String, val note: String? = null, val type: String = "", val item: JsonObject? = null)

@Serializable
data class Playlist(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    val kind: String = "retreat",
    val itemCount: Int = 0,
    val items: List<PlaylistEntry> = emptyList(),
)

@Serializable
data class Message(
    val id: String,
    val title: String,
    val body: String,
    val url: String? = null,
    val itemId: String? = null,
    val date: String,
)

@Serializable
data class FeedEntry(val type: String, val date: String, val item: JsonObject)
