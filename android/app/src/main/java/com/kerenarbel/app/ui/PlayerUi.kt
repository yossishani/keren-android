package com.kerenarbel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.kerenarbel.app.App

/** Above the tabs while something is loaded: what plays, play/pause, how far. Tap for the full player. */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val app = App.of(LocalContext.current)
    val st by app.player.state.collectAsState()
    val item = st.item ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            LinearProgressIndicator(
                progress = { if (st.durationMs > 0) st.positionMs.toFloat() / st.durationMs else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.gold, trackColor = Color.Transparent, drawStopIndicator = {},
            )
            Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(item.imageUrl, item.type, 44.dp, 8.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                IconButton(onClick = { app.player.toggle() }) { Icon(if (st.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (st.playing) "השהיה" else "המשך") }
                IconButton(onClick = { app.player.stop() }) { Icon(Icons.Default.Close, "סגירה") }
            }
        }
    }
}

private val SPEEDS = listOf(0.8f, 1f, 1.2f, 1.5f)

@Composable
fun PlayerScreen() {
    val app = App.of(LocalContext.current)
    val nav = LocalNav.current
    val st by app.player.state.collectAsState()
    val item = st.item
    var dragging by remember { mutableStateOf<Float?>(null) }

    val bg = MaterialTheme.colorScheme.background
    // a watercolour wash behind it all, low, so the cover and the words stay in front
    Box(Modifier.fillMaxSize()) {
        Art(R.drawable.art_watercolor, Modifier.fillMaxSize(), alpha = if (LocalDark.current) 0.32f else 0.4f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to bg.copy(alpha = 0.55f), 0.5f to bg.copy(alpha = 0.2f), 1f to bg.copy(alpha = 0.85f))))
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.Default.KeyboardArrowDown, "סגירה") }
        }
        if (item == null) {
            Text("שום דבר לא מתנגן", modifier = Modifier.padding(top = 80.dp))
            return@Column
        }
        Spacer(Modifier.weight(1f))
        // a warm glow behind the cover, drawn outside it (it takes no room)
        val glow = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f)
        Box(
            Modifier.drawBehind { drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), radius = size.minDimension * 0.65f), radius = size.minDimension * 0.65f) },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.shadow(18.dp, RoundedCornerShape(24.dp))) { Cover(item.imageUrl, item.type, 260.dp, 24.dp) }
        }
        Spacer(Modifier.height(20.dp))
        Text(item.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2) }
        Spacer(Modifier.weight(1f))

        // Time runs left to right on a seek bar, also in Hebrew apps (as in every player): keep it LTR.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column {
                val dur = st.durationMs.coerceAtLeast(1)
                Slider(
                    value = dragging ?: (st.positionMs.toFloat() / dur),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = { dragging?.let { app.player.seekTo((it * dur).toLong()) }; dragging = null },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.gold, activeTrackColor = MaterialTheme.colorScheme.gold,
                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(clock(dragging?.let { (it * dur).toLong() } ?: st.positionMs), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.weight(1f))
                    Text(clock(st.durationMs), style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = st.hasPrevious, onClick = { app.player.previous() }) { Icon(Icons.Default.SkipPrevious, "הקודם") }
                    IconButton(onClick = { app.player.back() }) { Icon(Icons.Default.Replay, "15 שניות אחורה", modifier = Modifier.size(32.dp)) }
                    FilledIconButton(
                        onClick = { app.player.toggle() }, modifier = Modifier.size(76.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Palette.Gold, contentColor = Color(0xFF2B2310)),
                    ) {
                        Icon(if (st.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (st.playing) "השהיה" else "ניגון", modifier = Modifier.size(40.dp))
                    }
                    IconButton(onClick = { app.player.forward() }) { Icon(Icons.Default.Forward30, "30 שניות קדימה", modifier = Modifier.size(32.dp)) }
                    IconButton(enabled = st.hasNext, onClick = { app.player.next() }) { Icon(Icons.Default.SkipNext, "הבא") }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SPEEDS.forEach { sp -> FilterChip(selected = st.speed == sp, onClick = { app.player.setSpeed(sp) }, label = { Text("×$sp".replace(".0", "")) }, colors = goldChipColors()) }
        }
        Spacer(Modifier.height(24.dp))
    }
}
