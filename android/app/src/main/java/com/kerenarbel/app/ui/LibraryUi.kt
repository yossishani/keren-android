package com.kerenarbel.app.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kerenarbel.app.App
import com.kerenarbel.app.R
import com.kerenarbel.app.library.Downloads
import com.kerenarbel.app.library.Item

private val TABS = listOf("שמורים", "הרשימות שלי", "בהאזנה", "במכשיר", "היסטוריה")

/** הספרייה שלי: everything a person collected, all of it on the phone. */
@Composable
fun LibraryScreen() {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val nav = LocalNav.current
    val lib by app.library.state.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var newList by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        val count = lib.saved.size + lib.lists.size
        ArtHeader(
            R.drawable.art_watercolor, "הספרייה שלי",
            if (count == 0) "מה שתאספו לעצמכם, שמור במכשיר" else "${lib.saved.size} שמורים · ${lib.lists.size} רשימות",
            height = 170.dp, artWidthFraction = 0.75f,
        )
        PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp) {
            TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        val open: (Item) -> Unit = { nav.open(it, app) }
        when (tab) {
            0 -> ItemList(lib.saved.mapNotNull { lib.items[it.id] }, "עוד לא נשמר כלום. בכל שיחה, פרק או מאמר יש ⋮ ← \"שמירה בספרייה\".", open)
            1 -> LazyColumn(Modifier.fillMaxSize()) {
                item {
                    TextButton(onClick = { newList = true }, modifier = Modifier.padding(start = 12.dp, top = 8.dp)) {
                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("רשימה חדשה")
                    }
                }
                if (lib.lists.isEmpty()) item { Empty("רשימות משלכם - למשל \"לישיבת הבוקר\" או \"לפני ריטריט\". מוסיפים אליהן מכל שיחה דרך ⋮.") }
                items(lib.lists, key = { it.id }) { l ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.go(Screen.UserListPage(l.id)) }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(l.name, style = MaterialTheme.typography.titleMedium)
                            Text("${l.itemIds.size} פריטים", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            2 -> ItemList(app.library.continueListening(lib).map { it.first }, "מה שהתחלתם לשמוע ועוד לא סיימתם יופיע כאן, וימשיך מאותו מקום.", open)
            3 -> {
                val items = lib.downloads.filter { it.value.state == "done" }.keys.mapNotNull { lib.items[it] }
                val mb = remember(lib.downloads) { Downloads.totalBytes(ctx) / (1024 * 1024) }
                Column {
                    if (items.isNotEmpty()) Text("$mb MB במכשיר", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
                    ItemList(items, "שיחות שהורדתם ניתנות להאזנה גם בלי רשת - בריטריט, בטיסה, בטבע.", open)
                }
            }
            else -> ItemList(lib.history.mapNotNull { lib.items[it.id] }, "מה ששמעתם לאחרונה.", open)
        }
    }

    if (newList) NameDialog("רשימה חדשה", "") { name -> newList = false; if (name.isNotBlank()) app.library.createList(name) }
}

@Composable
private fun ItemList(items: List<Item>, empty: String, open: (Item) -> Unit) {
    if (items.isEmpty()) return Empty(empty)
    LazyColumn(Modifier.fillMaxSize()) {
        items(items, key = { it.id }) { ItemRow(it, onOpen = { open(it) }) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Empty(text: String) = EmptyArt(text)

@Composable
fun NameDialog(title: String, initial: String, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { onDone("") },
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("שם") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onDone(name) }) { Text("שמירה") } },
        dismissButton = { TextButton(onClick = { onDone("") }) { Text("ביטול") } },
    )
}

/** A personal list: play it in order, reorder, remove, rename, delete. */
@Composable
fun UserListScreen(id: String) {
    val app = App.of(LocalContext.current)
    val nav = LocalNav.current
    val lib by app.library.state.collectAsState()
    val list = lib.lists.firstOrNull { it.id == id }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        BackBar(list?.name ?: "רשימה")
        if (list == null) return@Column
        val items = list.itemIds.mapNotNull { lib.items[it] }
        val playable = items.filter { it.playable }
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = playable.isNotEmpty(), onClick = { app.player.play(playable, 0) }) {
                Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("האזנה לפי הסדר")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { rename = true }) { Icon(Icons.Default.Edit, "שינוי שם") }
            IconButton(onClick = { delete = true }) { Icon(Icons.Default.Delete, "מחיקת הרשימה") }
        }
        if (items.isEmpty()) Empty("הרשימה ריקה. מוסיפים אליה מכל שיחה, פרק או מאמר דרך ⋮ ← \"הוספה לרשימה שלי\".")
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(items, key = { _, it -> it.id }) { i, item ->
                ItemRow(item, onOpen = { if (item.playable) app.player.play(playable, playable.indexOf(item).coerceAtLeast(0)) else nav.open(item, app) }) { close ->
                    if (i > 0) DropdownMenuItem(text = { Text("למעלה") }, leadingIcon = { Icon(Icons.Default.ArrowUpward, null) }, onClick = { app.library.moveInList(id, i, i - 1); close() })
                    if (i < items.lastIndex) DropdownMenuItem(text = { Text("למטה") }, leadingIcon = { Icon(Icons.Default.ArrowDownward, null) }, onClick = { app.library.moveInList(id, i, i + 1); close() })
                    DropdownMenuItem(text = { Text("הסרה מהרשימה") }, leadingIcon = { Icon(Icons.Default.RemoveCircleOutline, null) }, onClick = { app.library.removeFromList(id, item.id); close() })
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (rename && list != null) NameDialog("שינוי שם", list.name) { n -> rename = false; if (n.isNotBlank()) app.library.renameList(id, n) }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false },
        title = { Text("למחוק את הרשימה?") },
        text = { Text("השיחות עצמן נשארות בספרייה.") },
        confirmButton = { TextButton(onClick = { delete = false; nav.back(); app.library.deleteList(id) }) { Text("מחיקה") } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("ביטול") } },
    )
}
