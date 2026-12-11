package com.kerenarbel.app.ui

import android.text.method.LinkMovementMethod
import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.BiasAbsoluteAlignment
import com.kerenarbel.app.R
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import com.kerenarbel.app.App
import com.kerenarbel.app.data.Article
import com.kerenarbel.app.library.Item

/**
 * קריאה: the newest article as a featured card, the next ones as picture cards to swipe, a way into the
 * meditation bell, then all of them. Articles have no images of their own: each gets one from the art set
 * (artFor), the same one everywhere.
 */
@Composable
fun ReadScreen() {
    val app = App.of(LocalContext.current)
    val nav = LocalNav.current
    val (load, retry) = rememberLoad("articles") { app.api.articles() }
    LoadBox(load, retry) { list ->
        val open: (Article) -> Unit = { nav.go(Screen.ArticlePage(it.slug)) }
        LazyColumn(Modifier.fillMaxSize()) {
            item { ReadHero(list.size) }
            list.firstOrNull()?.let { a -> item { FeaturedArticle(a) { open(a) } } }
            if (list.size > 1) {
                item { SectionTitle("מאמרים אחרונים") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(list.drop(1).take(6), key = { "r" + it.id }) { a -> ArticleTile(a) { open(a) } }
                    }
                }
            }
            item { PracticeBanner { nav.tab(Screen.Tab.Bell) } }
            item { SectionTitle("כל המאמרים (${list.size})") }
            items(list, key = { it.id }) { a -> ItemRow(Item.of(a), card = true, onOpen = { open(a) }) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** The olive branch over the misty hills, and the name of the room. */
@Composable
private fun ReadHero(count: Int) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(230.dp)) {
        Art(R.drawable.art_mountain, Modifier.fillMaxSize(), BiasAbsoluteAlignment(0f, 0.2f), alpha = 0.7f)
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(AbsoluteAlignment.TopLeft)) {
            Art(R.drawable.art_olive, Modifier.fillMaxSize(), AbsoluteAlignment.TopLeft, alpha = 0.85f)
            FadeInto(bg.copy(alpha = 0f))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to bg.copy(alpha = 0.15f), 0.6f to bg.copy(alpha = 0.45f), 1f to bg)))
        WaveEdge(Modifier.align(Alignment.BottomCenter))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = 32.dp)) {
            Text("קריאה", style = MaterialTheme.typography.headlineLarge)
            Text("$count מאמרים של קרן ארבל", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The newest article: its picture on the left, its words on the right, and the way in. */
@Composable
private fun FeaturedArticle(a: Article, onOpen: () -> Unit) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(250.dp).clip(MaterialTheme.shapes.large)
            .background(surface).border(1.dp, MaterialTheme.colorScheme.gold.copy(alpha = 0.35f), MaterialTheme.shapes.large).clickable(onClick = onOpen),
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.45f).align(AbsoluteAlignment.CenterLeft)) {
            Art(artFor(a.id), Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.45f to Color.Transparent, 1f to surface)))
        }
        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.68f).padding(start = 18.dp, top = 16.dp, bottom = 16.dp)) {
            Text(
                "מאמר חדש", style = MaterialTheme.typography.labelMedium, color = Palette.Text,
                modifier = Modifier.clip(MaterialTheme.shapes.small).background(Palette.Terracotta.copy(alpha = 0.9f)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(cleanTitle(a.title), style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                a.excerpt, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("לקריאה מלאה", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.gold)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.gold, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A recent article as a card: its picture on top, its title and reading time below. */
@Composable
private fun ArticleTile(a: Article, onOpen: () -> Unit) {
    Column(
        Modifier.width(176.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onOpen),
    ) {
        Art(artFor(a.id), Modifier.fillMaxWidth().height(104.dp))
        Column(Modifier.padding(12.dp).height(92.dp)) {
            Text(cleanTitle(a.title), style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("${a.readingMinutes} דק׳ קריאה", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** From reading to sitting: the bowl on terracotta, into the bell. */
@Composable
private fun PracticeBanner(onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp).height(108.dp).clip(MaterialTheme.shapes.large)
            .background(Brush.horizontalGradient(listOf(Color(0xFF8E5444), Palette.Terracotta))).clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.42f).align(AbsoluteAlignment.CenterLeft)) {
            Image(painterResource(R.drawable.art_bowl), null, Modifier.fillMaxSize(), alignment = BiasAbsoluteAlignment(-0.6f, 0.5f), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.4f to Color.Transparent, 1f to Palette.Terracotta)))
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp)) {
            Text("אחרי הקריאה, לשבת", style = MaterialTheme.typography.titleLarge, color = Palette.Text)
            Text("כמה דקות של שקט עם הפעמון", style = MaterialTheme.typography.bodyMedium, color = Palette.Text.copy(alpha = 0.85f))
        }
    }
}

/** Some titles carry their byline ("… - נכתב על ידי קרן ארבל"); the card says it anyway. */
private fun cleanTitle(t: String) = t.replace(Regex("\\s*[-–]\\s*נכתב על ידי קרן ארבל\\s*$"), "")

/**
 * An article: its clean HTML from the API in a TextView (links work, Hebrew flows right to left). A saved article
 * opens from the library with no network. When the API has its reading (ElevenLabs, phase 4), a listen button.
 */
@Composable
fun ArticleScreen(slug: String) {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val lib by app.library.state.collectAsState()
    val id = "article:$slug"
    val (load, retry) = rememberLoad(slug) {
        runCatching { app.api.article(slug) }.getOrElse { e -> app.library.state.value.articles[id] ?: throw e }
    }
    var size by remember { mutableFloatStateOf(ctx.getSharedPreferences("read", 0).getFloat("size", 18f)) }

    Column(Modifier.fillMaxSize()) {
        BackBar("מאמר")
        LoadBox(load, retry) { a: Article ->
            LaunchedEffect(a.id) { app.library.keepArticle(a) }
            val item = Item.of(a)
            val saved = lib.saved.any { it.id == a.id }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                // A quiet page: no artwork here, only the words (owner's notes, 2026-12-11).
                Text(a.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))
                GoldStroke(40.dp)
                Text(
                    "${hebrewDate(a.date)} · ${a.readingMinutes} דק׳ קריאה", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                )
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (a.audioUrl != null) {
                        FilledTonalButton(onClick = { app.player.play(item) }) {
                            Icon(Icons.Default.Headphones, null); Spacer(Modifier.width(6.dp)); Text("האזנה למאמר")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { size = (size - 2).coerceAtLeast(14f); ctx.getSharedPreferences("read", 0).edit().putFloat("size", size).apply() }) { Icon(Icons.Default.TextDecrease, "טקסט קטן") }
                    IconButton(onClick = { size = (size + 2).coerceAtMost(28f); ctx.getSharedPreferences("read", 0).edit().putFloat("size", size).apply() }) { Icon(Icons.Default.TextIncrease, "טקסט גדול") }
                    IconButton(onClick = { app.library.toggleSaved(item, a) }) {
                        Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, if (saved) "הסרה מהספרייה" else "שמירה בספרייה")
                    }
                    ThemeToggle()
                    IconButton(onClick = { openUrl(ctx, a.url) }) { Icon(Icons.Default.OpenInNew, "באתר") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(bottom = 16.dp))
                HtmlText(a.html ?: "", size)
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun HtmlText(html: String, sizeSp: Float) {
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val link = MaterialTheme.colorScheme.primary.toArgb()
    // Images need a loader the TextView does not have; the article's words are what matter here.
    val clean = remember(html) { html.replace(Regex("<img[^>]*>", RegexOption.IGNORE_CASE), "") }
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { c ->
            TextView(c).apply {
                movementMethod = LinkMovementMethod.getInstance()
                textDirection = TextView.TEXT_DIRECTION_ANY_RTL
                setLineSpacing(0f, 1.6f)
            }
        },
        update = { tv ->
            tv.setTextColor(color)
            tv.setLinkTextColor(link)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            tv.text = HtmlCompat.fromHtml(clean, HtmlCompat.FROM_HTML_MODE_LEGACY).trimEnd()
        },
    )
}
