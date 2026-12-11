package com.kerenarbel.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalTime
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.kerenarbel.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kerenarbel.app.App
import com.kerenarbel.app.data.MessageCheck
import com.kerenarbel.app.data.Event
import com.kerenarbel.app.data.FeedEntry
import com.kerenarbel.app.data.Message
import com.kerenarbel.app.data.Settings
import com.kerenarbel.app.library.Item
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class HomeData(val settings: Settings, val events: List<Event>, val feed: List<FeedEntry>)

const val WHATSAPP_FALLBACK = "https://kerenarbel.com/l/whatsapp"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val nav = LocalNav.current
    val (load, retry) = rememberLoad(Unit) {
        coroutineScope {
            val s = async { app.api.settings() }
            val e = async { app.api.events() }
            val f = async { app.api.feed(20) }
            HomeData(s.await(), e.await(), f.await())
        }
    }
    val lib by app.library.state.collectAsState()

    LoadBox(load, retry) { d ->
        val showTitles = d.settings.podcasts.associate { it.id to it.title }
        val whatsapp = d.settings.links["whatsapp"] ?: WHATSAPP_FALLBACK
        val portrait = d.settings.podcasts.firstOrNull()?.imageUrl
        val news = d.feed.filter { it.type != "message" }.mapNotNull { feedItem(app, it, showTitles) }
        val cont = app.library.continueListening(lib)
        PullToRefreshBox(isRefreshing = false, onRefresh = retry) {
            LazyColumn(Modifier.fillMaxSize()) {
                item { HomeHero() }

                // Keren, and one next step: where you stopped, or her newest episode
                item {
                    val resume = cont.firstOrNull()
                    val newest = news.firstOrNull { it.playable }
                    WelcomeCard(portrait, resume?.first ?: newest, resume?.second?.fraction, resumed = resume != null)
                }

                // Keren's newest message
                val msg = d.feed.firstOrNull { it.type == "message" }?.let { app.api.messageOf(it.item) }
                if (msg != null) item { MessageCard(msg, onClick = { nav.go(Screen.Messages) }) }

                // practice and study
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PracticeTile(R.drawable.art_bowl, "פעמון מדיטציה", "לשבת עכשיו", BiasAbsoluteAlignment(-0.6f, 0.4f), Modifier.weight(1f)) { nav.tab(Screen.Tab.Bell) }
                        PracticeTile(R.drawable.art_lotus, "מאמרים", "לקרוא בשקט", Alignment.Center, Modifier.weight(1f)) { nav.tab(Screen.Tab.Read) }
                    }
                }

                // more to continue
                if (cont.size > 1) {
                    item { SectionTitle("להמשיך להאזין") }
                    items(cont.drop(1).take(2), key = { "c" + it.first.id }) { (item, _) -> ItemRow(item, onOpen = { app.player.play(item) }) }
                }

                // events
                if (d.events.isNotEmpty()) {
                    item { SectionTitle("מפגשים קרובים", "כל המפגשים") { nav.go(Screen.Events) } }
                    items(d.events.take(3), key = { it.id }) { EventCard(it, whatsapp, featured = it == d.events.first()) }
                }

                // what's new
                if (news.isNotEmpty()) {
                    item { SectionTitle("חדש") }
                    items(news, key = { "n" + it.id }) { ItemRow(it, onOpen = { nav.open(it, app) }) }
                }

                item { WhatsAppCard(whatsapp) }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

/** The opening: the olive branch in the morning light, a greeting for the hour, Keren's name. */
@Composable
private fun HomeHero() {
    val bg = MaterialTheme.colorScheme.background
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "בוקר טוב"
            in 12..16 -> "צהריים טובים"
            in 17..21 -> "ערב טוב"
            else -> "לילה טוב"
        }
    }
    Box(Modifier.fillMaxWidth().height(300.dp)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.78f).align(AbsoluteAlignment.CenterLeft)) {
            Art(R.drawable.art_olive, Modifier.fillMaxSize(), AbsoluteAlignment.TopLeft)
            FadeInto(bg)
        }
        WaveEdge(Modifier.align(Alignment.BottomCenter))
        Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) { ThemeToggle() }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = 34.dp)) {
            Text(greeting, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.gold)
            Text("קרן ארבל", style = MaterialTheme.typography.displaySmall)
            Text("שיחות, מאמרים ומפגשים בדרך הבודהיסטית", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Keren's portrait and the one thing to do next: go on listening, or her newest episode. */
@Composable
private fun WelcomeCard(portrait: String?, item: Item?, fraction: Float?, resumed: Boolean) {
    val app = App.of(LocalContext.current)
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Box {
            // a soft terracotta glow behind the portrait
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 4.dp).size(140.dp)
                    .background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f), Color.Transparent))),
            )
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Portrait(portrait, 92.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    if (item == null) {
                        Text("ברוכים הבאים", style = MaterialTheme.typography.titleLarge)
                        Text("שיחות, מאמרים ומפגשים - כל מה שקרן מלמדת, במקום אחד.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        return@Column
                    }
                    Text(
                        if (resumed) "להמשיך מאיפה שעצרתם" else "השיחה החדשה",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.gold,
                    )
                    Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (fraction != null) LinearProgressIndicator(
                        progress = { fraction }, modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
                        color = MaterialTheme.colorScheme.gold, trackColor = MaterialTheme.colorScheme.outlineVariant, drawStopIndicator = {},
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { app.player.play(item) }, contentPadding = PaddingValues(horizontal = 18.dp), colors = accentButtonColors()) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (resumed) "המשך האזנה" else "האזנה")
                    }
                }
            }
        }
    }
}

/** A way into practice or study, shown by its artwork. Always drawn dark: it is a picture. */
@Composable
private fun PracticeTile(@DrawableRes art: Int, title: String, line: String, align: Alignment, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(150.dp).clip(MaterialTheme.shapes.medium).background(Palette.Background).clickable(onClick = onClick)) {
        Image(painterResource(art), null, Modifier.fillMaxSize(), alignment = align, contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xE6121813))))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Text(line, style = MaterialTheme.typography.bodySmall, color = Palette.Gold)
        }
    }
}

@Composable
private fun WhatsAppCard(whatsapp: String) {
    val ctx = LocalContext.current
    Card(
        Modifier.fillMaxWidth().padding(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Box {
            // an organic shape in the corner: a soft round glow
            Box(
                Modifier.align(Alignment.TopEnd).size(150.dp)
                    .background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f), Color.Transparent))),
            )
            Column(Modifier.padding(20.dp)) {
                Text("קבוצת הוואטסאפ השקטה", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("עדכונים על מפגשים וריטריטים, ופתיחת הרשמה", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { openUrl(ctx, whatsapp) }) {
                    Icon(Icons.Default.Forum, null)
                    Spacer(Modifier.width(8.dp))
                    Text("להצטרפות")
                }
            }
        }
    }
}

fun feedItem(app: App, e: FeedEntry, showTitles: Map<String, String>): Item? = runCatching {
    when (e.type) {
        "episode" -> app.api.episodeOf(e.item).let { Item.of(it, showTitles[it.showId]) }
        "article" -> Item.of(app.api.articleOf(e.item))
        else -> null
    }
}.getOrNull()

@Composable
private fun MessageCard(m: Message, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(16.dp)) {
            Icon(Icons.Default.Campaign, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(m.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(m.body, style = MaterialTheme.typography.bodyMedium, maxLines = 3, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

// ------------------------------------------------------------------ events

@Composable
fun EventCard(e: Event, whatsapp: String, featured: Boolean = false) {
    val ctx = LocalContext.current
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        // The next event opens with the misty hills - decorative, not the venue (ART_DIRECTION).
        if (featured) Box(Modifier.fillMaxWidth().height(120.dp)) {
            Art(R.drawable.art_mountain, Modifier.fillMaxSize(), BiasAbsoluteAlignment(0f, 0.1f))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to MaterialTheme.colorScheme.surfaceContainer)))
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = if (featured) 0.dp else 16.dp)) {
            Text(e.shownAs, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.gold)
            Spacer(Modifier.height(4.dp))
            Text(e.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            e.teachers?.let { Meta(Icons.Default.Person, it) }
            e.location?.let { Meta(Icons.Default.LocationOn, it) }
            e.time?.let { Meta(Icons.Default.Schedule, it) }
            e.requirements?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
            e.notes.forEach { n ->
                Text(
                    n.text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (n.kind == "whatsapp") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp).clickable(enabled = n.kind == "whatsapp") { openUrl(ctx, whatsapp) },
                )
            }
            if (e.url != null) {
                Spacer(Modifier.height(10.dp))
                if (featured) Button(onClick = { openUrl(ctx, e.url) }) { Text("פרטים והרשמה") }
                else OutlinedButton(onClick = { openUrl(ctx, e.url) }) { Text("פרטים והרשמה") }
            }
        }
    }
}

@Composable
private fun Meta(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String) {
    val nav = LocalNav.current
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") } },
    )
}

@Composable
fun EventsScreen() {
    val app = App.of(LocalContext.current)
    val (load, retry) = rememberLoad("events") { app.api.events() to (runCatching { app.api.settings().links["whatsapp"] }.getOrNull() ?: WHATSAPP_FALLBACK) }
    Column(Modifier.fillMaxSize()) {
        BackBar("מפגשים וריטריטים")
        LoadBox(load, retry) { (events, whatsapp) ->
            LazyColumn(Modifier.fillMaxSize()) {
                var year = ""
                events.forEach { e ->
                    val y = e.startDate?.take(4) ?: ""
                    if (y != year) {
                        year = y
                        item(key = "y$y") { SectionTitle(y) }
                    }
                    item(key = e.id) { EventCard(e, whatsapp) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
fun MessagesScreen() {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val nav = LocalNav.current
    val (load, retry) = rememberLoad("messages") { app.api.messages().also { MessageCheck.markSeen(ctx, it) } }
    Column(Modifier.fillMaxSize()) {
        BackBar("הודעות מקרן")
        LoadBox(load, retry) { list ->
            if (list.isEmpty()) {
                Text("אין הודעות עדיין", modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(list, key = { it.id }) { m ->
                    Column(
                        Modifier.fillMaxWidth().clickable(enabled = m.itemId != null || m.url != null) {
                            when {
                                m.itemId?.startsWith("event:") == true -> nav.go(Screen.Events)
                                m.itemId?.startsWith("playlist:") == true -> nav.go(Screen.PlaylistPage(m.itemId))
                                m.itemId?.startsWith("article:") == true -> nav.go(Screen.ArticlePage(m.itemId.removePrefix("article:")))
                                m.url != null -> openUrl(ctx, m.url)
                            }
                        }.padding(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        Text(hebrewDate(m.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(m.title, style = MaterialTheme.typography.titleMedium)
                        Text(m.body, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
