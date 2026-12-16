package com.danielape.eartide.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material.icons.rounded.Headphones


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp

object LibraryState {
    var segment by androidx.compose.runtime.mutableIntStateOf(0)
}

/** Hur poddarna i biblioteket sorteras, och sökningen bland dem */
private var librarySort by androidx.compose.runtime.mutableStateOf(EartideApp.prefs.getString("librarySort") ?: "added")
private var libraryFilter by androidx.compose.runtime.mutableStateOf("")

@Composable
fun LibraryScreen() {
    val lib = EartideApp.library

    LazyColumn(Modifier.fillMaxSize().screenBackground().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
        item {
            ScreenHeader("Bibliotek") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SettingsGear()
                }
            }
        }
        // Som i Apple Podcasts: en lista med genvägar, sedan poddarna man följer
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).clip(RoundedCornerShape(24.dp)).background(W.card).border(1.dp, W.line, RoundedCornerShape(24.dp))) {
                MenuRow(Icons.Rounded.FormatListBulleted, "Kö", lib.queue.size) { Nav.push(Route.LibPage(1)) }
                MenuRow(Icons.Rounded.FavoriteBorder, "Sparade", lib.saved.size) { Nav.push(Route.LibPage(2)) }
                MenuRow(Icons.Rounded.DownloadForOffline, "Nedladdat", lib.downloads.size) { Nav.push(Route.Downloads) }
                MenuRow(Icons.Rounded.History, "Historik", null) { Nav.push(Route.LibPage(3)) }
                MenuRow(Icons.Rounded.BarChart, "Din lyssning", null, last = true) { Nav.push(Route.LibPage(4)) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Following", fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (lib.subscriptions.size > 1) {
                    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    Box {
                        Row(Modifier.clip(CircleShape).clickable { open = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SwapVert, null, tint = W.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sortera", color = W.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = W.card2) {
                            listOf("added" to "Senast följda", "updated" to "Senast uppdaterade", "new" to "Flest nya avsnitt", "az" to "A–Ö").forEach { (k, label) ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(label, color = if (librarySort == k) W.accent else Color.White) },
                                    onClick = { librarySort = k; EartideApp.prefs.putString("librarySort", k); open = false },
                                )
                            }
                        }
                    }
                }
            }
        }
        // Sök bland sina poddar när man följer många
        if (lib.subscriptions.size >= 8) item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).height(42.dp)
                    .clip(RoundedCornerShape(12.dp)).background(W.card).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = W.secondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (libraryFilter.isEmpty()) Text("Sök bland dina poddar", color = W.secondary, fontSize = 15.sp)
                    androidx.compose.foundation.text.BasicTextField(
                        libraryFilter, { libraryFilter = it }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(W.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (libraryFilter.isNotEmpty()) Icon(Icons.Rounded.Close, "Rensa", tint = W.secondary,
                    modifier = Modifier.size(20.dp).clickable { libraryFilter = "" })
            }
        }
        val q = libraryFilter.trim().lowercase()
        val subs = lib.subscriptions.toList()
            .filter { q.isEmpty() || it.title.lowercase().contains(q) || it.author.lowercase().contains(q) }
            .let { list ->
                when (librarySort) {
                    "az" -> list.sortedBy { it.title.lowercase() }
                    "updated" -> list.sortedByDescending { lib.episodesByFeed[it.feedUrl]?.firstOrNull()?.pubDate ?: 0L }
                    "new" -> list.sortedByDescending { lib.newCount(it.feedUrl) }
                    else -> list
                }
            }
        if (subs.isEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(W.card).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(W.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Headphones, null, tint = W.accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Du följer inga poddar än", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text("Tryck på Följ på en podd under Podcast så hamnar den här.", color = W.secondary, fontSize = 13.sp)
                    }
                }
            }
        } else {
            items(subs.chunked(3), key = { "p" + it.first().feedUrl }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { p -> LibraryTile(p, Modifier.weight(1f)) }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, count: Int?, last: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().appear().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = W.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (count != null && count > 0) Text("$count", color = W.secondary, fontSize = 15.sp)
            Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.3f))
        }
        if (!last) Box(Modifier.padding(start = 52.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(W.line))
    }
}

/** Podd i bibliotekets rutnät: omslag, namn och hur många nya avsnitt */
@Composable
private fun LibraryTile(p: Podcast, modifier: Modifier) {
    val n = EartideApp.library.newCount(p.feedUrl)
    Column(modifier.appear().pressable { Nav.push(Route.Pod(p)) }) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            Artwork(p.artworkUrl, maxWidth, 16.dp)
        }
        Text(p.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp))
        Text(if (n == 1) "1 new episode" else if (n > 1) "$n new episodes" else p.author, fontSize = 12.sp,
            color = if (n > 0) W.accent else W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Undersida i Biblioteket: 1 = kö, 2 = sparade, 3 = historik, 4 = din lyssning */
@Composable
fun LibraryPage(kind: Int) {
    val lib = EartideApp.library
    LazyColumn(Modifier.fillMaxSize().screenBackground(), contentPadding = PaddingValues(bottom = 120.dp + LocalDockHeight.current)) {
        item {
            BackBar {
                if (kind == 3 && lib.history.isNotEmpty()) {
                    Text("Rensa", color = W.accent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(CircleShape).clickable { lib.clearHistoryList() }.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }
        item {
            Text(when (kind) { 1 -> "Kö"; 2 -> "Sparade"; 4 -> "Din lyssning"; else -> "Historik" }, fontSize = 28.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        when (kind) {
            4 -> item { ListeningStats() }
            1 -> queue()
            2 -> {
                val saved = lib.saved.toList()
                if (saved.isEmpty()) {
                    item { EmptyState(Icons.Rounded.FavoriteBorder, "Inga sparade avsnitt", "Tryck på hjärtat i spelaren eller välj ”Spara avsnitt” i •••-menyn.") }
                } else {
                    items(saved, key = { "s" + it.id }) { e -> EpisodeRow(e) { playAndOpen(e) } }
                }
            }
            else -> {
                val hist = lib.history.toList()
                if (hist.isEmpty()) {
                    item { EmptyState(Icons.Rounded.History, "Ingen historik än", "Avsnitt du lyssnar på hamnar här.") }
                } else {
                    items(hist, key = { "h" + it.id }) { e -> EpisodeRow(e) { playAndOpen(e) } }
                }
            }
        }
    }
}

@Composable
private fun PodcastListRow(p: Podcast) {
    val lib = EartideApp.library
    val n = lib.newCount(p.feedUrl)
    val count = lib.episodesByFeed[p.feedUrl]?.size ?: 0
    Row(
        Modifier.fillMaxWidth().clickable { Nav.push(Route.Pod(p)) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(p.artworkUrl, 68.dp, 10.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(p.author.takeIf { it.isNotBlank() }, if (count > 0) "$count avsnitt" else null).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = W.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (n > 0) {
            Text(
                "$n ny${if (n > 1) "a" else ""}", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = W.accent,
                modifier = Modifier.clip(CircleShape).background(W.accent.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.3f))
    }
}

private fun LazyListScope.queue() {
    val lib = EartideApp.library
    val player = EartideApp.player
    player.current?.let { cur ->
        item { QueueLabel("Spelas nu") }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactEpisodeRow(cur, Modifier.weight(1f))
                if (player.isPlaying) Icon(Icons.Rounded.GraphicEq, "Spelas", tint = W.accent)
            }
        }
    }
    item { QueueLabel("Härnäst") }
    val q = lib.queue.toList()
    if (q.isEmpty()) {
        item { EmptyState(Icons.Rounded.FormatListBulleted, "Kön är tom", "Tryck på ••• vid ett avsnitt och välj ”Spela härnäst”.") }
        return
    }
    itemsIndexed(q, key = { _, e -> "q" + e.id }) { i, e ->
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CompactEpisodeRow(e, Modifier.weight(1f).clickable { player.play(e) })
            if (i > 0) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { lib.moveQueue(i, i - 1) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ArrowUpward, "Flytta upp", tint = W.secondary, modifier = Modifier.size(20.dp))
                }
            }
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { lib.dequeue(e) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Ta bort", tint = W.secondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun QueueLabel(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = W.secondary,
        modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 4.dp))
}

/** Nedladdat: hur mycket plats det tar, det som laddas ner just nu och alla nedladdade avsnitt */
@Composable
fun DownloadsScreen() {
    val lib = EartideApp.library
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var sort by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(EartideApp.prefs.getString("downloadSort") ?: "new") }
    var confirmAll by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var sortOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val list = lib.downloads.toList().let { l ->
        when (sort) {
            "podcast" -> l.sortedWith(compareBy<com.danielape.eartide.Episode> { it.podcastTitle.lowercase() }.thenByDescending { it.pubDate ?: 0L })
            "size" -> l.sortedByDescending { lib.downloadSize(it) }
            else -> l
        }
    }
    val played = list.count { lib.isPlayed(it) }
    val total = list.sumOf { lib.downloadSize(it) }
    val free = androidx.compose.runtime.remember(list.size) { runCatching { ctx.filesDir.usableSpace }.getOrNull() }
    fun size(b: Long) = android.text.format.Formatter.formatShortFileSize(ctx, b)

    LazyColumn(Modifier.fillMaxSize().screenBackground(), contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
        item { BackBar() }
        item { Text("Nedladdat", fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 16.dp)) }
        if (list.isEmpty() && lib.pendingDownloads.isEmpty()) {
            item { EmptyState(Icons.Rounded.DownloadForOffline, "Inga nedladdningar", "Ladda ner avsnitt för att lyssna utan internet.") }
        } else {
            // Hur mycket plats nedladdningarna tar
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp).clip(RoundedCornerShape(16.dp)).background(W.card).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(W.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Storage, null, tint = W.accent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        androidx.compose.material3.Text(size(total), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        androidx.compose.material3.Text(
                            tr("${list.size} avsnitt") + (free?.let { " · " + tr("# ledigt").replace("#", size(it)) } ?: ""),
                            fontSize = 13.sp, color = W.secondary,
                        )
                    }
                }
            }
            // Städa: ta bort spelade eller allt, och sortering
            if (list.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (played > 0) {
                        CleanButton(tr("Ta bort spelade ($played)"), Icons.Rounded.CheckCircle) { lib.deletePlayedDownloads() }
                        Spacer(Modifier.width(8.dp))
                    }
                    CleanButton(tr("Ta bort alla"), Icons.Rounded.Delete) { confirmAll = true }
                    Spacer(Modifier.weight(1f))
                    Box {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(W.card2).clickable { sortOpen = true }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.SwapVert, "Sortera", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }, containerColor = W.card2) {
                            listOf("new" to "Senast nedladdat", "podcast" to "Podd", "size" to "Störst först").forEach { (k, label) ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(label, color = if (sort == k) W.accent else Color.White) },
                                    onClick = { sort = k; EartideApp.prefs.putString("downloadSort", k); sortOpen = false },
                                )
                            }
                        }
                    }
                }
            }
            // Laddas ner just nu
            val pending = lib.pendingDownloads.toList()
            if (pending.isNotEmpty()) {
                item { SectionHeader("Laddas ner") }
                items(pending, key = { "p" + it.id }) { e ->
                    val f = lib.downloadProgress[e.id] ?: 0f
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(e.artworkUrl, 48.dp, 9.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            androidx.compose.material3.Text(e.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = Color.White)
                            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
                                Box(Modifier.fillMaxWidth(f).height(4.dp).background(W.accent))
                            }
                        }
                        androidx.compose.material3.Text("${(f * 100).toInt()} %", fontSize = 13.sp, color = W.secondary,
                            modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
            if (list.isNotEmpty()) {
                item { SectionHeader("Nedladdat") }
                items(list, key = { "d" + it.id }) { e -> DownloadRow(e, size(lib.downloadSize(e))) }
            }
        }
    }
    if (confirmAll) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmAll = false },
            containerColor = W.card2,
            title = { Text("Ta bort alla nedladdningar?") },
            text = { Text("Avsnitten finns kvar i appen och kan spelas med internet.") },
            confirmButton = {
                androidx.compose.material3.TextButton({ lib.deleteAllDownloads(); confirmAll = false }) { Text("Ta bort alla", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = { androidx.compose.material3.TextButton({ confirmAll = false }) { Text("Avbryt", color = Color.White) } },
        )
    }
}

@Composable
private fun CleanButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(W.card2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        androidx.compose.material3.Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/** Ett nedladdat avsnitt: tryck för att spela, papperskorgen tar bort filen */
@Composable
private fun DownloadRow(e: com.danielape.eartide.Episode, size: String) {
    val lib = EartideApp.library
    val played = lib.isPlayed(e)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).pressable { playAndOpen(e) }, verticalAlignment = Alignment.CenterVertically) {
            Artwork(e.artworkUrl, 56.dp, 10.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                androidx.compose.material3.Text(e.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, color = if (played) W.secondary else Color.White)
                androidx.compose.material3.Text(listOfNotNull(e.podcastTitle, size, if (played) tr("Spelat") else null).joinToString(" · "),
                    fontSize = 12.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.size(42.dp).clip(CircleShape).clickable { lib.deleteDownload(e) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Delete, tr("Ta bort nedladdning"), tint = W.secondary, modifier = Modifier.size(20.dp))
        }
    }
}

private fun hm(seconds: Double): String {
    val m = (seconds / 60).toInt()
    return if (m < 60) tr("# min").replace("#", "$m") else tr("# h # min").replace("# h", "${m / 60} h").replace("# min", "${m % 60} min")
}

/** Din lyssning: total tid, dagar i rad, veckans lyssning och mest lyssnade poddar */
@Composable
private fun ListeningStats() {
    val lib = EartideApp.library
    val catalog = EartideApp.catalog
    val week = androidx.compose.runtime.remember {
        val f = java.text.SimpleDateFormat("EEEEE", java.util.Locale(I18n.lang))
        (6 downTo 0).map { back ->
            val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -back) }
            Triple(f.format(c.time).uppercase(), lib.listenByDay[lib.dayKey(c)] ?: 0.0, back == 0)
        }
    }
    val maxDay = maxOf(week.maxOf { it.second }, 60.0)
    val top = androidx.compose.runtime.remember {
        val all = lib.subscriptions + catalog.podcasts + catalog.audiobooks
        lib.listenByFeed.entries.sortedByDescending { it.value }.take(5)
            .mapNotNull { (feed, sec) -> if (sec < 60) null else all.firstOrNull { it.feedUrl == feed }?.let { it to sec } }
    }
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(W.accent.copy(alpha = 0.22f), W.card))).padding(18.dp),
        ) {
            Text("Totalt lyssnat", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = W.secondary)
            androidx.compose.material3.Text(hm(lib.listenedSeconds), fontSize = 38.sp, fontWeight = FontWeight.Black, color = W.accent)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Icons.Rounded.LocalFireDepartment, Color(0xFFFF9500), "${lib.listenStreak}", "dagar i rad", Modifier.weight(1f))
            StatTile(Icons.Rounded.EmojiEvents, Color(0xFFFFCC00), "${lib.bestStreak}", "längsta serien", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Icons.Rounded.CheckCircle, Color(0xFF34C759), "${lib.finishedCount}", "avsnitt klara", Modifier.weight(1f))
            StatTile(Icons.Rounded.Podcasts, Color(0xFF30B0C7), "${lib.subscriptions.size}", "poddar du följer", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(W.card).padding(16.dp)) {
            Text("Senaste veckan", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().height(132.dp).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                week.forEach { (label, sec, today) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(maxOf(4.0, 100 * sec / maxDay).dp).clip(RoundedCornerShape(6.dp))
                            .background(if (today) W.accent else W.accent.copy(alpha = 0.45f)))
                        androidx.compose.material3.Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = if (today) Color.White else W.secondary, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            androidx.compose.material3.Text(tr("# den här veckan").replace("#", hm(week.sumOf { it.second })), fontSize = 13.sp,
                color = W.secondary, modifier = Modifier.padding(top = 8.dp))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(W.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Mest lyssnat", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (top.isEmpty()) Text("Lyssna en stund så dyker dina favoriter upp här.", fontSize = 14.sp, color = W.secondary)
            top.forEachIndexed { i, (p, sec) ->
                Row(Modifier.fillMaxWidth().pressable { Nav.push(Route.Pod(p)) }, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Text("${i + 1}", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = if (i == 0) W.accent else W.secondary, modifier = Modifier.width(24.dp))
                    Artwork(p.artworkUrl, 48.dp, 9.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(p.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        androidx.compose.material3.Text(hm(sec), fontSize = 12.sp, color = W.secondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, value: String, label: String, modifier: Modifier) {
    Column(modifier.height(118.dp).clip(RoundedCornerShape(18.dp)).background(W.card).padding(14.dp)) {
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        androidx.compose.material3.Text(value, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.padding(top = 4.dp))
        Text(label, fontSize = 12.sp, color = W.secondary, maxLines = 2)
    }
}
