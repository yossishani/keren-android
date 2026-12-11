package com.kerenarbel.app.library

import android.content.Context
import com.kerenarbel.app.data.Article
import com.kerenarbel.app.data.Episode
import com.kerenarbel.app.data.Playlist
import com.kerenarbel.app.data.Talk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Anything the library can hold, described well enough to show and play it offline (no API call needed).
 * type: episode | talk | article | playlist.
 */
@Serializable
data class Item(
    val id: String,
    val type: String,
    val title: String,
    val subtitle: String? = null,
    val imageUrl: String? = null,
    val audioUrl: String? = null,
    val durationSec: Int? = null,
    val date: String? = null,
    val youtubeId: String? = null,                      // a talk taken from a YouTube video: it can be watched there too
) {
    val playable get() = audioUrl != null
    val youtubeUrl get() = youtubeId?.let { "https://www.youtube.com/watch?v=$it" }

    companion object {
        fun of(e: Episode, showTitle: String? = null) = Item(e.id, "episode", e.title, showTitle, e.imageUrl, e.audioUrl, e.duration, e.date)
        fun of(t: Talk) = Item(t.id, "talk", t.title, t.teachers, t.imageUrl, t.audioUrl, t.duration, t.recordedOn, t.youtubeId)
        fun of(a: Article) = Item(a.id, "article", a.title.withoutByline(), "${a.readingMinutes} דק׳ קריאה", a.imageUrl, a.audioUrl, null, a.date)
        fun of(p: Playlist) = Item(p.id, "playlist", p.title, p.subtitle, p.imageUrl, null, null, null)
    }
}

/** Some article titles carry their byline ("… - נכתב על ידי קרן ארבל"); every screen says it anyway. */
fun String.withoutByline() = replace(Regex("\\s*[-–]\\s*נכתב על ידי קרן ארבל\\s*$"), "")

@Serializable
data class UserList(val id: String, val name: String, val itemIds: List<String> = emptyList(), val createdAt: Long)

@Serializable
data class Progress(val positionMs: Long, val durationMs: Long, val updatedAt: Long, val finished: Boolean = false) {
    val fraction get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

@Serializable
data class Download(val file: String, val bytes: Long = 0, val state: String = "queued", val progress: Float = 0f)

@Serializable
data class Saved(val id: String, val at: Long)

@Serializable
data class Played(val id: String, val at: Long)

@Serializable
data class LibraryState(
    val items: Map<String, Item> = emptyMap(),          // what every id below looks like
    val saved: List<Saved> = emptyList(),               // newest first
    val lists: List<UserList> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val downloads: Map<String, Download> = emptyMap(),
    val history: List<Played> = emptyList(),            // newest first, at most 100
    val articles: Map<String, Article> = emptyMap(),    // saved articles, whole, readable offline
    val bellSessions: Int = 0,
    val bellMinutes: Int = 0,
)

/**
 * "הספרייה שלי" (owner 2026-12-11: Keren likes a library "that people can collect to their area the various things
 * to listen to"). Kept on the phone only - no login (item 8). One JSON file, written whole after each change
 * (it stays small: metadata, not audio). Survives app updates; a reinstall starts empty (sync code: later).
 */
class Library(context: Context) {
    private val file = File(context.filesDir, "library.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private fun load(): LibraryState = runCatching { json.decodeFromString(LibraryState.serializer(), file.readText()) }.getOrElse { LibraryState() }

    private fun change(f: (LibraryState) -> LibraryState) {
        _state.update(f)
        val snapshot = _state.value
        scope.launch {
            writeLock.withLock {
                val tmp = File(file.parentFile, "library.json.tmp")
                tmp.writeText(json.encodeToString(LibraryState.serializer(), snapshot))
                tmp.renameTo(file)
            }
        }
    }

    private fun LibraryState.know(item: Item) = copy(items = items + (item.id to item))

    // ---- saved
    fun isSaved(id: String) = state.value.saved.any { it.id == id }

    fun toggleSaved(item: Item, article: Article? = null) = change { s ->
        if (s.saved.any { it.id == item.id }) {
            s.copy(saved = s.saved.filterNot { it.id == item.id }, articles = s.articles - item.id)
        } else {
            s.know(item).copy(
                saved = listOf(Saved(item.id, now())) + s.saved,
                articles = if (article?.html != null) s.articles + (item.id to article) else s.articles,
            )
        }
    }

    /** Keep a saved article's full text up to date (it was saved from the list, without its body). */
    fun keepArticle(a: Article) {
        if (a.html != null && isSaved(a.id)) change { it.copy(articles = it.articles + (a.id to a)) }
    }

    // ---- personal lists
    fun createList(name: String): String {
        val id = UUID.randomUUID().toString()
        change { it.copy(lists = it.lists + UserList(id, name.trim(), emptyList(), now())) }
        return id
    }

    fun renameList(id: String, name: String) = change { s -> s.copy(lists = s.lists.map { if (it.id == id) it.copy(name = name.trim()) else it }) }
    fun deleteList(id: String) = change { s -> s.copy(lists = s.lists.filterNot { it.id == id }) }

    fun addToList(listId: String, item: Item) = change { s ->
        s.know(item).copy(lists = s.lists.map { if (it.id == listId && item.id !in it.itemIds) it.copy(itemIds = it.itemIds + item.id) else it })
    }

    fun removeFromList(listId: String, itemId: String) = change { s ->
        s.copy(lists = s.lists.map { if (it.id == listId) it.copy(itemIds = it.itemIds - itemId) else it })
    }

    fun moveInList(listId: String, from: Int, to: Int) = change { s ->
        s.copy(lists = s.lists.map { l ->
            if (l.id != listId || from !in l.itemIds.indices || to !in l.itemIds.indices) l
            else l.copy(itemIds = l.itemIds.toMutableList().apply { add(to, removeAt(from)) })
        })
    }

    // ---- listening progress and history
    fun progress(id: String) = state.value.progress[id]

    fun saveProgress(item: Item, positionMs: Long, durationMs: Long, finished: Boolean = false) = change { s ->
        val done = finished || (durationMs > 0 && durationMs - positionMs < 30_000)
        s.know(item).copy(progress = s.progress + (item.id to Progress(if (done) 0 else positionMs, durationMs, now(), done)))
    }

    fun markPlayed(item: Item) = change { s ->
        s.know(item).copy(history = (listOf(Played(item.id, now())) + s.history.filterNot { it.id == item.id }).take(100))
    }

    /** Started, not finished, most recent first. */
    fun continueListening(s: LibraryState = state.value): List<Pair<Item, Progress>> = s.let { s ->
        s.progress.filter { !it.value.finished && it.value.positionMs > 5_000 }
            .entries.sortedByDescending { it.value.updatedAt }
            .mapNotNull { (id, p) -> s.items[id]?.let { it to p } }
    }

    // ---- downloads (the files themselves: Downloads.kt)
    fun setDownload(item: Item, d: Download?) = change { s ->
        if (d == null) s.copy(downloads = s.downloads - item.id) else s.know(item).copy(downloads = s.downloads + (item.id to d))
    }

    fun localFile(id: String): File? = state.value.downloads[id]?.takeIf { it.state == "done" }?.let { File(it.file) }?.takeIf { it.exists() }

    // ---- the bell
    fun countBell(minutes: Int) = change { it.copy(bellSessions = it.bellSessions + 1, bellMinutes = it.bellMinutes + minutes) }

    private fun now() = System.currentTimeMillis()
}
