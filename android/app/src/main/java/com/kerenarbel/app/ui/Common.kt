package com.kerenarbel.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import com.kerenarbel.app.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kerenarbel.app.App
import com.kerenarbel.app.library.Downloads
import com.kerenarbel.app.library.Item
import java.time.LocalDate
import java.time.OffsetDateTime

// ------------------------------------------------------------------ loading

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String) : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

/** Runs [block] once per [key] (and again on retry); the answer survives recomposition, not process death. */
@Composable
fun <T> rememberLoad(key: Any?, block: suspend () -> T): Pair<Load<T>, () -> Unit> {
    val api = App.of(LocalContext.current).api
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(key) { mutableStateOf<Load<T>>(Load.Loading) }
    LaunchedEffect(key, attempt) {
        if (state !is Load.Ready) state = Load.Loading
        state = try {
            Load.Ready(block())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Load.Failed(if (api.online()) "משהו השתבש בטעינה" else "אין חיבור לרשת, והעמוד הזה עוד לא נשמר במכשיר")
        }
    }
    return state to { attempt++ }
}

@Composable
fun <T> LoadBox(load: Load<T>, retry: () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        is Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is Load.Failed -> Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text(load.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = retry) { Text("לנסות שוב") }
        }
        is Load.Ready -> content(load.value)
    }
}

// ------------------------------------------------------------------ formatting

private val MONTHS = listOf("ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר")

fun hebrewDate(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val d = runCatching { OffsetDateTime.parse(iso).toLocalDate() }.getOrNull()
        ?: runCatching { LocalDate.parse(iso.take(10)) }.getOrNull() ?: return ""
    return "${d.dayOfMonth} ב${MONTHS[d.monthValue - 1]} ${d.year}"
}

fun duration(sec: Int?): String {
    if (sec == null || sec <= 0) return ""
    val m = (sec + 30) / 60
    return if (m < 60) "$m דק׳" else "${m / 60}:${"%02d".format(m % 60)} ש׳"
}

fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun openUrl(ctx: Context, url: String?) {
    if (url.isNullOrBlank()) return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun typeIcon(type: String): ImageVector = when (type) {
    "article" -> Icons.Default.MenuBook
    "playlist" -> Icons.Default.QueueMusic
    else -> Icons.Default.Headphones
}

// ------------------------------------------------------------------ pieces

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.titleLarge)
            GoldStroke()
        }
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** [art]: a picture from the art set for things that have none of their own (the articles). */
@Composable
fun Cover(url: String?, type: String, size: Dp, corner: Dp = 10.dp, @DrawableRes art: Int? = null) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(typeIcon(type), null, tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f), modifier = Modifier.size(size / 2.4f))
        if (url != null) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else if (art != null) Image(painterResource(art), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private val ART_SET = listOf(R.drawable.art_lotus, R.drawable.art_olive, R.drawable.art_mountain, R.drawable.art_enso, R.drawable.art_bowl, R.drawable.art_watercolor)

/** The same picture for the same article, everywhere (its id decides). */
@DrawableRes
fun artFor(id: String): Int = artAssigned[id] ?: ART_SET[(java.util.zip.CRC32().apply { update(id.toByteArray()) }.value % ART_SET.size).toInt()]

private val artAssigned = java.util.concurrent.ConcurrentHashMap<String, Int>()

/** Gives a list's articles the art set in turn (no two neighbours alike); artFor then answers the same for them. */
fun assignArt(ids: List<String>) = ids.forEachIndexed { i, id -> artAssigned[id] = ART_SET[i % ART_SET.size] }

/**
 * Fades what it draws to nothing toward the right (absolute right, where Hebrew text starts): a true transparency
 * mask, so a picture melts into whatever is behind it - no seam, no grey band.
 */
fun Modifier.fadeToRight(from: Float = 0.35f): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(from to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/** The main action's colour: luminous gold with a dark mark, by night and by day (play, start sitting). */
@Composable
fun accentButtonColors() = ButtonDefaults.buttonColors(containerColor = Palette.Gold, contentColor = Color(0xFF2B2310))

/**
 * One episode / talk / article / playlist in a list: tap opens or plays; the menu saves it, adds it to a personal
 * list, downloads it. Shows how far it was listened to and whether it is on the phone.
 */
@Composable
fun ItemRow(
    item: Item, onOpen: () -> Unit, showCover: Boolean = true, note: String? = null, card: Boolean = false,
    extraMenu: (@Composable (close: () -> Unit) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val lib by app.library.state.collectAsState()
    val progress = lib.progress[item.id]
    val download = lib.downloads[item.id]
    val saved = lib.saved.any { it.id == item.id }
    var menu by remember { mutableStateOf(false) }
    var listDialog by remember { mutableStateOf(false) }

    val shape = Modifier.let {
        if (card) it.padding(horizontal = 20.dp, vertical = 5.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
        else it
    }
    Row(
        Modifier.fillMaxWidth().then(shape).clickable(onClick = onOpen)
            .padding(start = if (card) 10.dp else 20.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCover) {
            Cover(item.imageUrl, item.type, if (card) 76.dp else 56.dp, 14.dp, art = if (item.type == "article") artFor(item.id) else null)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                item.subtitle?.takeIf { item.type != "article" },
                hebrewDate(item.date).takeIf { it.isNotEmpty() },
                if (item.type == "article") item.subtitle else duration(item.durationSec).takeIf { it.isNotEmpty() },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (progress?.finished == true) {
                    Text("הושלם", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                } else if (progress != null && progress.positionMs > 5_000) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.width(80.dp).padding(top = 6.dp))
                }
                if (download?.state == "done") {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.CheckCircle, "במכשיר", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                } else if (download?.state == "downloading" || download?.state == "queued") {
                    Spacer(Modifier.width(8.dp))
                    LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.width(40.dp).padding(top = 6.dp), color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
        if (item.playable) {
            FilledTonalIconButton(
                onClick = { app.player.play(item) },
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Palette.Gold.copy(alpha = 0.9f), contentColor = Color(0xFF2B2310)),
            ) { Icon(Icons.Default.PlayArrow, "האזנה") }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "עוד") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(if (saved) "הסרה מהספרייה" else "שמירה בספרייה") },
                    leadingIcon = { Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, null) },
                    onClick = { app.library.toggleSaved(item); menu = false },
                )
                if (item.type != "playlist") DropdownMenuItem(
                    text = { Text("הוספה לרשימה שלי") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                    onClick = { menu = false; listDialog = true },
                )
                if (item.playable) {
                    if (download == null || download.state == "failed") DropdownMenuItem(
                        text = { Text("הורדה להאזנה בלי רשת") },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = { Downloads.start(ctx, item); menu = false },
                    ) else DropdownMenuItem(
                        text = { Text(if (download.state == "done") "מחיקה מהמכשיר" else "ביטול ההורדה") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { Downloads.remove(ctx, item); menu = false },
                    )
                }
                item.youtubeUrl?.let { yt ->
                    DropdownMenuItem(
                        text = { Text("צפייה ביוטיוב") },
                        leadingIcon = { Icon(Icons.Default.OndemandVideo, null) },
                        onClick = { openUrl(ctx, yt); menu = false },
                    )
                }
                extraMenu?.invoke { menu = false }
            }
        }
    }
    if (listDialog) AddToListDialog(item) { listDialog = false }
}

/** Pick one of your lists, or name a new one. */
@Composable
fun AddToListDialog(item: Item, onDone: () -> Unit) {
    val lib = App.of(LocalContext.current).library
    val state by lib.state.collectAsState()
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("הוספה לרשימה") },
        text = {
            Column {
                LazyColumn(Modifier.fillMaxWidth().height((state.lists.size.coerceAtMost(5) * 52).dp)) {
                    items(state.lists, key = { it.id }) { l ->
                        val has = item.id in l.itemIds
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !has) { lib.addToList(l.id, item); onDone() }.padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(l.name, modifier = Modifier.weight(1f))
                            if (has) Text("כבר ברשימה", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(newName, { newName = it }, label = { Text("רשימה חדשה") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = newName.isNotBlank(), onClick = {
                val id = lib.createList(newName)
                lib.addToList(id, item)
                onDone()
            }) { Text("יצירה והוספה") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("ביטול") } },
    )
}

// ------------------------------------------------------------------ artwork (art package, ART_DIRECTION.md)

/**
 * A decorative picture from res/drawable-nodpi (art_*): never a claim about a real place. [align] is absolute
 * (left is left, also in RTL), so the motif stays where the artwork put it. By day it is drawn softer, as a wash.
 */
@Composable
fun Art(@DrawableRes res: Int, modifier: Modifier = Modifier, align: Alignment = Alignment.Center, alpha: Float = 1f) {
    val a = if (LocalDark.current) alpha else alpha * 0.72f
    Image(painterResource(res), null, modifier, alignment = align, contentScale = ContentScale.Crop, alpha = a)
}

/** Fades a picture into [to]: toward the text side (right) and toward the bottom. */
@Composable
fun FadeInto(to: Color, horizontal: Boolean = true, vertical: Boolean = true, modifier: Modifier = Modifier.fillMaxSize()) {
    if (horizontal) Box(modifier.background(Brush.horizontalGradient(0.3f to Color.Transparent, 1f to to)))
    if (vertical) Box(modifier.background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to to)))
}

/**
 * The organic edge that ends a picture: the page's colour rises in a soft wave over it, with a fine gold line
 * along the crest (the hand-drawn stroke of the mockups).
 */
@Composable
fun WaveEdge(modifier: Modifier = Modifier, fill: Color = MaterialTheme.colorScheme.background, line: Color = MaterialTheme.colorScheme.gold.copy(alpha = 0.3f)) {
    Canvas(modifier.fillMaxWidth().height(44.dp)) {
        val w = size.width
        val h = size.height
        val crest = Path().apply {
            moveTo(0f, h * 0.78f)
            cubicTo(w * 0.28f, h * 0.05f, w * 0.62f, h * 1.05f, w, h * 0.22f)
        }
        val body = Path().apply {
            addPath(crest)
            lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(body, fill)
        // owner 2026-12-11: "the line separator is too strong" - thin, and fading out at both ends
        drawPath(crest, Brush.horizontalGradient(0f to Color.Transparent, 0.3f to line, 0.7f to line, 1f to Color.Transparent), style = Stroke(width = 0.8.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * A screen's opening: the artwork on the left, fading into the background toward the text on the right and
 * ending in the wave, so the Hebrew always reads on a quiet surface.
 */
@Composable
fun ArtHeader(
    @DrawableRes res: Int,
    title: String,
    subtitle: String? = null,
    height: Dp = 210.dp,
    artWidthFraction: Float = 0.66f,
    align: Alignment = AbsoluteAlignment.TopLeft,
    alpha: Float = 0.95f,
    corner: (@Composable () -> Unit)? = null,
) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(artWidthFraction).align(AbsoluteAlignment.CenterLeft)) {
            Art(res, Modifier.fillMaxSize(), align, alpha)
            FadeInto(bg)
        }
        WaveEdge(Modifier.align(Alignment.BottomCenter))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = 30.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (corner != null) Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) { corner() }
    }
}

/** Night or day: the moon and the sun, in a screen's corner. */
@Composable
fun ThemeToggle() {
    val ctx = LocalContext.current
    val dark = LocalDark.current
    IconButton(
        onClick = { ThemeChoice.set(ctx, !dark) },
        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)),
    ) {
        Icon(if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, if (dark) "תצוגה בהירה" else "תצוגה כהה", tint = MaterialTheme.colorScheme.gold)
    }
}

/** Keren's own photo (the podcast's cover) in a fine gold ring. */
@Composable
fun Portrait(url: String?, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.gold.copy(alpha = 0.8f)).padding(2.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) AsyncImage(url, "קרן ארבל", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** An empty list: the lotus, quietly, and what will appear here. */
@Composable
fun EmptyArt(text: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(140.dp).clip(CircleShape)) {
            Art(R.drawable.art_lotus, Modifier.fillMaxSize(), alpha = 0.85f)
        }
        Spacer(Modifier.height(18.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** A short gold stroke, the quiet ornament under section titles. */
@Composable
fun GoldStroke(width: Dp = 28.dp) {
    Box(Modifier.padding(top = 4.dp).width(width).height(2.dp).clip(RoundedCornerShape(1.dp)).background(MaterialTheme.colorScheme.gold.copy(alpha = 0.75f)))
}

/** Chips whose choice is gold by night, olive by day (the bell's settings, the episode order, speeds). */
@Composable
fun goldChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = if (LocalDark.current) Palette.Gold else MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
)

/** A titled group on a soft card (the bell's settings). */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
    ) { content() }
}

/** Back, floating over a picture that reaches the top of the screen. */
@Composable
fun FloatingBack() {
    val nav = LocalNav.current
    Box(Modifier.statusBarsPadding().padding(8.dp)) {
        IconButton(
            onClick = { nav.back() },
            modifier = Modifier.clip(CircleShape).background(Color(0x66121813)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה", tint = Palette.Text) }
    }
}
