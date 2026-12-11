package com.kerenarbel.app.ui

import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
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

    val r = run
    if (r != null) return Sitting(r)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ArtHeader(
            R.drawable.art_bowl, "פעמון מדיטציה",
            if (lib.bellSessions > 0) "${lib.bellSessions} ישיבות · ${lib.bellMinutes} דקות של שקט" else "לשבת בשקט, עם צליל הפעמון",
            height = 240.dp, artWidthFraction = 0.8f, align = BiasAbsoluteAlignment(-1f, 0.55f),
        )
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Setting(Icons.Outlined.AvTimer, "משך הישיבה") {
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
                onClick = { BellService.start(ctx, s.copy(intervalMinutes = if (s.intervalMinutes < s.minutes) s.intervalMinutes else 0)) },
                modifier = Modifier.fillMaxWidth().height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.gold, contentColor = Palette.Background),
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("להתחיל לשבת", fontSize = 18.sp)
            }
            Text(
                "אפשר לכבות את המסך - הפעמון יצלצל בזמן.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 32.dp).align(Alignment.CenterHorizontally),
            )
        }
    }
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
                            Text("סוף הישיבה", style = MaterialTheme.typography.titleLarge, color = Palette.Text, modifier = Modifier.padding(top = 8.dp))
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
            ) { Text(if (r.phase == BellRun.Phase.DONE) "סיום" else "עצירה", fontSize = 17.sp) }
        }
    }
}
