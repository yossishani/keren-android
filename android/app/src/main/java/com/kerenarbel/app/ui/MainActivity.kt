package com.kerenarbel.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.kerenarbel.app.bell.BellService
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.kerenarbel.app.App
import com.kerenarbel.app.library.Item

sealed interface Screen {
    enum class Tab(val label: String, val icon: ImageVector) : Screen {
        Home("בית", Icons.Default.Home),
        Listen("האזנה", Icons.Default.Headphones),
        Read("קריאה", Icons.Default.MenuBook),
        Bell("פעמון", Icons.Default.NotificationsNone),
        Library("הספרייה שלי", Icons.Default.LibraryBooks),
    }

    data class ShowPage(val id: String) : Screen
    data class PlaylistPage(val id: String) : Screen
    data class ArticlePage(val slug: String) : Screen
    data class UserListPage(val id: String) : Screen
    data object Events : Screen
    data object Messages : Screen
    data object Player : Screen
    data object Sitting : Screen
}

/** A small back stack: each tab starts its own; Back pops, and from a tab's root goes Home, then leaves. */
class Nav {
    val stack = mutableStateListOf<Screen>(Screen.Tab.Home)
    val current get() = stack.last()
    val tab get() = stack.first() as Screen.Tab

    fun go(s: Screen) {
        if (stack.last() != s) stack.add(s)
    }

    fun tab(t: Screen.Tab) {
        stack.clear()
        stack.add(t)
    }

    fun back(): Boolean = when {
        stack.size > 1 -> { stack.removeAt(stack.lastIndex); true }
        stack.first() != Screen.Tab.Home -> { tab(Screen.Tab.Home); true }
        else -> false
    }

    /** What tapping an item does: play audio, open an article or a playlist. */
    fun open(item: Item, app: App) {
        when (item.type) {
            "article" -> go(Screen.ArticlePage(item.id.removePrefix("article:")))
            "playlist" -> go(Screen.PlaylistPage(item.id))
            else -> if (item.playable) app.player.play(item)
        }
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no Nav") }

class MainActivity : ComponentActivity() {
    private val nav = Nav()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeChoice.load(this)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        handle(intent)
        // Playback, the bell and Keren's messages (MessageCheck) show notifications.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        setContent {
            val dark by ThemeChoice.dark.collectAsState()
            // The bars' icons follow the app's theme (night by default), not the phone's.
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                if (dark) enableEdgeToEdge(SystemBarStyle.dark(t), SystemBarStyle.dark(t))
                else enableEdgeToEdge(SystemBarStyle.light(t, t), SystemBarStyle.light(t, t))
            }
            KerenTheme(dark) {
                CompositionLocalProvider(LocalNav provides nav) {
                    BackHandler(enabled = nav.stack.size > 1 || nav.tab != Screen.Tab.Home) { nav.back() }
                    Root(nav)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.getStringExtra("tab") == "bell") {
            nav.tab(Screen.Tab.Bell)
            if (BellService.run.value != null) nav.go(Screen.Sitting)    // the bell's notification: back into the meditation
        }
        if (intent?.getStringExtra("open") == "messages") { nav.tab(Screen.Tab.Home); nav.go(Screen.Messages) }
    }

    override fun onStart() {
        super.onStart()
        App.of(this).player.attach()
    }
}

@Composable
private fun Root(nav: Nav) {
    // The player and a running sitting have the whole screen.
    val full = nav.current == Screen.Player || nav.current == Screen.Sitting
    // Screens draw up behind the status bar (their artwork reaches the top); each one pads what it must.
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!full) Column {
                MiniPlayer(onOpen = { nav.go(Screen.Player) })
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Screen.Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = nav.tab == t,
                            onClick = { nav.tab(t) },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = if (LocalDark.current) Palette.Gold else MaterialTheme.colorScheme.primary,
                                selectedTextColor = if (LocalDark.current) Palette.Gold else MaterialTheme.colorScheme.primary,
                                indicatorColor = if (LocalDark.current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (val s = nav.current) {
                Screen.Tab.Home -> HomeScreen()
                Screen.Tab.Listen -> ListenScreen()
                Screen.Tab.Read -> ReadScreen()
                Screen.Tab.Bell -> BellScreen()
                Screen.Tab.Library -> LibraryScreen()
                is Screen.ShowPage -> ShowScreen(s.id)
                is Screen.PlaylistPage -> PlaylistScreen(s.id)
                is Screen.ArticlePage -> ArticleScreen(s.slug)
                is Screen.UserListPage -> UserListScreen(s.id)
                Screen.Events -> EventsScreen()
                Screen.Messages -> MessagesScreen()
                Screen.Player -> PlayerScreen()
                Screen.Sitting -> SittingScreen()
            }
            // A soft band behind the status bar, so scrolled text never runs under the clock and icons.
            if (!full) {
                val bg = MaterialTheme.colorScheme.background
                Box(
                    Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0.9f)))),
                )
            }
        }
    }
}
