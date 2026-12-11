package com.kerenarbel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.kerenarbel.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kerenarbel.app.App
import com.kerenarbel.app.data.Playlist
import com.kerenarbel.app.data.Show
import com.kerenarbel.app.data.Talk
import com.kerenarbel.app.library.Downloads
import com.kerenarbel.app.library.Item
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class ListenData(val shows: List<Show>, val playlists: List<Playlist>, val talks: List<Talk>)

@Composable
fun ListenScreen() {
    val app = App.of(LocalContext.current)
    val nav = LocalNav.current
    val (load, retry) = rememberLoad("listen") {
        coroutineScope {
            val s = async { app.api.shows() }
            val p = async { runCatching { app.api.playlists() }.getOrDefault(emptyList()) }
            val t = async { runCatching { app.api.talks() }.getOrDefault(emptyList()) }
            ListenData(s.await(), p.await(), t.await())
        }
    }
    LoadBox(load, retry) { d ->
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                val episodes = d.shows.sumOf { it.episodeCount }
                ArtHeader(R.drawable.art_mountain, "האזנה", "${d.shows.size} פודקאסטים · $episodes שיחות", align = BiasAbsoluteAlignment(0.2f, 0f), artWidthFraction = 0.8f)
            }

            if (d.playlists.isNotEmpty()) {
                item { SectionTitle("אוספים של קרן") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(d.playlists, key = { it.id }) { p ->
                            Column(Modifier.width(150.dp).clickable { nav.go(Screen.PlaylistPage(p.id)) }) {
                                Cover(p.imageUrl, "playlist", 150.dp, 14.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${p.itemCount} פריטים", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item { SectionTitle("פודקאסטים") }
            items(d.shows, key = { it.id }) { s ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainer).clickable { nav.go(Screen.ShowPage(s.id)) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(s.imageUrl, "episode", 92.dp, 14.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(s.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${s.episodeCount} פרקים · אחרון ${hebrewDate(s.latestDate)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (d.talks.isNotEmpty()) {
                item { SectionTitle("שיחות") }
                items(d.talks, key = { it.id }) { t -> Item.of(t).let { ItemRow(it, onOpen = { app.player.play(it) }) } }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun ShowScreen(id: String) {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val (load, retry) = rememberLoad(id) { app.api.show(id) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    Box(Modifier.fillMaxSize()) {
        LoadBox(load, retry) { show ->
            val items = show.episodes.map { Item.of(it, show.title) }.let { if (newestFirst) it else it.reversed() }
            var more by rememberSaveable { mutableStateOf(false) }
            LazyColumn(Modifier.fillMaxSize()) {
                item { ShowHero(show) }
                item {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        if (show.description.isNotBlank()) {
                            Text(
                                show.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (more) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp).clickable { more = !more },
                            )
                        }
                        Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(selected = newestFirst, onClick = { newestFirst = true }, label = { Text("מהחדש") }, colors = goldChipColors())
                            FilterChip(selected = !newestFirst, onClick = { newestFirst = false }, label = { Text("מהראשון") }, colors = goldChipColors())
                            Spacer(Modifier.weight(1f))
                            if (show.spotifyUrl != null) TextButton(onClick = { openUrl(ctx, show.spotifyUrl) }) {
                                Icon(Icons.Default.OpenInNew, null)
                                Spacer(Modifier.width(4.dp))
                                Text("ספוטיפיי")
                            }
                        }
                    }
                }
                item { SectionTitle("כל הפרקים (${show.episodeCount})") }
                itemsIndexed(items, key = { _, it -> it.id }) { i, it -> ItemRow(it, showCover = false, onOpen = { app.player.play(items, i) }) }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
        FloatingBack()
    }
}

/** The show's own cover, large, fading into the page, and its name over it. */
@Composable
private fun ShowHero(show: Show) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(380.dp)) {
        AsyncImage(show.imageUrl, null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.3f), modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 0.92f to bg)))
        WaveEdge(Modifier.align(Alignment.BottomCenter).padding(bottom = 0.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 34.dp)) {
            Text("פודקאסט", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.gold)
            Text(show.title, style = MaterialTheme.typography.headlineSmall)
            Text(show.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PlaylistScreen(id: String) {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val nav = LocalNav.current
    val lib by app.library.state.collectAsState()
    val (load, retry) = rememberLoad(id) { app.api.playlist(id) }
    Column(Modifier.fillMaxSize()) {
        BackBar("אוסף")
        LoadBox(load, retry) { p ->
            val entries = p.items.mapNotNull { e ->
                val o = e.item ?: return@mapNotNull null
                runCatching {
                    when (e.type) {
                        "episode" -> Item.of(app.api.episodeOf(o))
                        "talk" -> Item.of(app.api.talkOf(o))
                        "article" -> Item.of(app.api.articleOf(o))
                        else -> null
                    }
                }.getOrNull()?.let { it to e.note }
            }
            val playable = entries.map { it.first }.filter { it.playable }
            val saved = lib.saved.any { it.id == p.id }
            val onPhone = playable.count { lib.downloads[it.id]?.state == "done" }
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Cover(p.imageUrl, "playlist", 160.dp, 16.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(p.title, style = MaterialTheme.typography.headlineSmall)
                        p.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        p.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
                        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = playable.isNotEmpty(), onClick = { app.player.play(playable, 0) }) {
                                Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("האזנה לכל האוסף")
                            }
                            OutlinedButton(onClick = { app.library.toggleSaved(Item.of(p)) }) {
                                Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, if (saved) "שמור" else "שמירה")
                            }
                        }
                        if (playable.isNotEmpty()) {
                            TextButton(enabled = onPhone < playable.size, onClick = { Downloads.startAll(ctx, playable) }) {
                                Icon(Icons.Default.Download, null); Spacer(Modifier.width(4.dp))
                                Text(if (onPhone == playable.size) "כל האוסף במכשיר" else "הורדת כל האוסף ($onPhone/${playable.size} במכשיר)")
                            }
                        }
                    }
                }
                items(entries, key = { it.first.id }) { (item, note) ->
                    ItemRow(item, note = note, onOpen = {
                        if (item.playable) app.player.play(playable, playable.indexOfFirst { it.id == item.id }.coerceAtLeast(0)) else nav.open(item, app)
                    })
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
