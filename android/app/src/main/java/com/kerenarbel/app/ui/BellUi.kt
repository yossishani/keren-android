package com.kerenarbel.app.ui

import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AvTimer
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kerenarbel.app.App
import com.kerenarbel.app.R
import com.kerenarbel.app.bell.BellRun
import com.kerenarbel.app.bell.BellService
import com.kerenarbel.app.bell.BellSettings
import com.kerenarbel.app.bell.BellSound

private val MINUTES = listOf(5, 10, 15, 20, 30, 45, 60, 90)
private val INTERVALS = listOf(0, 5, 10, 15, 20, 30)
private val PREP = listOf(0, 10, 30, 60)

/**
 * פעמון: choose the length, interval bells and the sound; the service keeps time with the screen off.
 * While a sitting runs, the whole screen is the sitting (MainActivity hides the tabs and the mini player).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BellScreen() {
    val ctx = LocalContext.current
    val run by BellService.run.collectAsState()
    val lib by App.of(ctx).library.state.collectAsState()
    var s by remember { mutableStateOf(BellSettings.load(ctx)) }

    val nav = LocalNav.current
    val r = run

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ArtHeader(
            R.drawable.art_bowl, "פעמון מדיטציה",
            if (lib.bellSessions > 0) "${lib.bellSessions} מדיטציות · ${lib.bellMinutes} דקות של שקט" else "מדיטציה עם צליל הפעמון",
            height = 240.dp, artWidthFraction = 0.8f, align = BiasAbsoluteAlignment(-1f, 0.55f),
        )
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // a meditation is running (Back left its screen): the way back into it
            if (r != null) ActiveCard(r) { nav.go(Screen.Sitting) }
            Setting(Icons.Outlined.AvTimer, "משך המדיטציה") {
                MINUTES.forEach { m -> FilterChip(selected = s.minutes == m, onClick = { s = s.copy(minutes = m) }, label = { Text("$m דק׳") }, colors = goldChipColors()) }
            }
            Setting(Icons.Outlined.NotificationsActive, "פעמון ביניים") {
                INTERVALS.filter { it == 0 || it < s.minutes }.forEach { m ->
                    FilterChip(selected = s.intervalMinutes == m, onClick = { s = s.copy(intervalMinutes = m) }, label = { Text(if (m == 0) "בלי" else "כל $m דק׳") }, colors = goldChipColors())
                }
            }
            Setting(Icons.Outlined.HourglassEmpty, "זמן התכוננות") {
                PREP.forEach { p -> FilterChip(selected = s.prepSeconds == p, onClick = { s = s.copy(prepSeconds = p) }, label = { Text(if (p == 0) "בלי" else "$p שנ׳") }, colors = goldChipColors()) }
            }
            Setting(Icons.Outlined.MusicNote, "צליל (נגיעה משמיעה אותו)") {
                BellSound.entries.forEach { b ->
                    FilterChip(selected = s.sound == b, onClick = {
                        s = s.copy(sound = b)
                        MediaPlayer.create(ctx, b.res)?.apply { setOnCompletionListener { it.release() }; start() }
                    }, label = { Text(b.label) }, colors = goldChipColors())
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (r == null) BellService.start(ctx, s.copy(intervalMinutes = if (s.intervalMinutes < s.minutes) s.intervalMinutes else 0))
                    nav.go(Screen.Sitting)
                },
                modifier = Modifier.fillMaxWidth().height(58.dp),
                colors = accentButtonColors(),
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (r == null) "התחלה" else "חזרה למדיטציה", fontSize = 18.sp)
            }
            Text(
                "אפשר לכבות את המסך - הפעמון יצלצל בזמן.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 32.dp).align(Alignment.CenterHorizontally),
            )
        }
    }
}

/** The meditation that runs while its screen is closed: the time left, tap to return. */
@Composable
private fun ActiveCard(r: BellRun, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Palette.Surface)
            .border(1.dp, Palette.Gold.copy(alpha = 0.5f), MaterialTheme.shapes.medium).clickable(onClick = onOpen).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (r.phase == BellRun.Phase.DONE) "המדיטציה הסתיימה" else "מדיטציה פעילה", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
            Text(
                when (r.phase) {
                    BellRun.Phase.PREPARING -> "מתיישבים · ${r.remainingSec} שנ׳"
                    BellRun.Phase.SITTING -> "נותרו ${clock(r.remainingSec * 1000L)}"
                    BellRun.Phase.DONE -> "${r.settings.minutes} דקות של שקט"
                },
                style = MaterialTheme.typography.bodyMedium, color = Palette.Text,
            )
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, "חזרה למדיטציה", tint = Palette.Gold)
    }
}

/**
 * The meditation's own screen (Screen.Sitting, over the bell tab): Back returns to the tab and the meditation goes
 * on; הפסקה or סיום ends it and closes the screen.
 */
@Composable
fun SittingScreen() {
    val nav = LocalNav.current
    val run by BellService.run.collectAsState()
    val r = run
    // Close only once it has run and ended: right after התחלה the service may not have reported yet.
    var seen by remember { mutableStateOf(r != null) }
    LaunchedEffect(r == null) {
        if (r != null) seen = true
        else if (seen && nav.current == Screen.Sitting) nav.back()
    }
    if (r != null) Sitting(r)
    else Box(Modifier.fillMaxSize().background(Palette.Background))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Setting(icon: ImageVector, title: String, chips: @Composable () -> Unit) {
    Panel {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.gold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
        }
    }
}

/**
 * The sitting: night, whatever the app's theme. The ensō at the centre with the time inside it, a fine gold arc
 * around it that closes as the sitting goes on, and the hills at dawn rising from the bottom. No pulse, no motion.
 */
@Composable
private fun Sitting(r: BellRun) {
    val ctx = LocalContext.current
    val night = Palette.Background
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0E1410), night, Color(0xFF1B241D)))),
    ) {
        // the hills at the bottom, fading up into the night
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.42f).align(Alignment.BottomCenter)) {
            Image(painterResource(R.drawable.art_mountain), null, Modifier.fillMaxSize(), alignment = BiasAbsoluteAlignment(0f, 0.7f), contentScale = ContentScale.Crop, alpha = 0.55f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to night, 0.55f to night.copy(alpha = 0.35f), 1f to Color(0xFF0E1410).copy(alpha = 0.6f))))
        }

        Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.8f))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(320.dp)) {
                // the ensō, its square edges melted into the night
                Box(Modifier.size(300.dp).clip(CircleShape)) {
                    Image(painterResource(R.drawable.art_enso), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.radialGradient(0.62f to Color.Transparent, 1f to night)))
                }
                val frac = when (r.phase) {
                    BellRun.Phase.SITTING -> 1f - r.remainingSec.toFloat() / r.totalSec.coerceAtLeast(1)
                    BellRun.Phase.DONE -> 1f
                    else -> 0f
                }
                Canvas(Modifier.size(316.dp)) {
                    val w = 1.5.dp.toPx()
                    val arc = Size(size.width - w, size.height - w)
                    drawArc(Palette.Gold.copy(alpha = 0.12f), 0f, 360f, false, Offset(w / 2, w / 2), arc, style = Stroke(w))
                    drawArc(Palette.Gold.copy(alpha = 0.75f), -90f, 360f * frac, false, Offset(w / 2, w / 2), arc, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when (r.phase) {
                        BellRun.Phase.PREPARING -> {
                            Text("מתיישבים", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
                            Text("${r.remainingSec}", fontSize = 56.sp, fontWeight = FontWeight.ExtraLight, color = Palette.Text)
                        }
                        BellRun.Phase.SITTING -> {
                            Text("מדיטציה", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
                            Text(clock(r.remainingSec * 1000L), fontSize = 60.sp, fontWeight = FontWeight.ExtraLight, color = Palette.Text)
                            Text("מתוך ${r.settings.minutes} דק׳", style = MaterialTheme.typography.bodyMedium, color = Palette.TextSoft)
                        }
                        BellRun.Phase.DONE -> {
                            Text("🙏", fontSize = 44.sp)
                            Text("סוף המדיטציה", style = MaterialTheme.typography.titleLarge, color = Palette.Text, modifier = Modifier.padding(top = 8.dp))
                            Text("${r.settings.minutes} דקות של שקט", style = MaterialTheme.typography.bodyMedium, color = Palette.TextSoft)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = { BellService.stop(ctx) },
                border = BorderStroke(1.dp, Palette.Gold.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Text),
                modifier = Modifier.padding(bottom = 40.dp).height(52.dp).width(180.dp),
            ) { Text(if (r.phase == BellRun.Phase.DONE) "סיום" else "הפסקה", fontSize = 17.sp) }
        }
    }
}
