package com.kerenarbel.app.ui

import android.text.method.LinkMovementMethod
import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.layout.Column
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

@Composable
fun ReadScreen() {
    val app = App.of(LocalContext.current)
    val nav = LocalNav.current
    val (load, retry) = rememberLoad("articles") { app.api.articles() }
    LoadBox(load, retry) { list ->
        LazyColumn(Modifier.fillMaxSize()) {
            item { ArtHeader(R.drawable.art_lotus, "קריאה", "${list.size} מאמרים של קרן", align = BiasAbsoluteAlignment(0f, -0.6f), artWidthFraction = 0.72f) }
            items(list, key = { it.id }) { a ->
                val item = Item.of(a)
                ItemRow(item, showCover = a.imageUrl != null, onOpen = { nav.go(Screen.ArticlePage(a.slug)) })
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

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
