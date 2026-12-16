package com.danielape.eartide.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.FeedParser
import com.danielape.eartide.Podcast
import com.danielape.eartide.PodcastApi
import com.danielape.eartide.EartideApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AdminAddScreen() {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) }
    var asBook by remember { mutableStateOf(AdminMode.books) }
    var privateOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val hits = remember { mutableStateListOf<PodcastApi.Hit>() }
    var searching by remember { mutableStateOf(false) }
    var rss by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<FeedParser.Result?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val adding = remember { mutableStateListOf<String>() }

    suspend fun addPodcast(p: Podcast, genre: String? = null, alreadyFetched: Boolean = false) {
        if (catalog.contains(p.feedUrl)) return
        adding += p.feedUrl
        try {
            // Hämtar flödet för att få beskrivning och bild, och för att kolla att det funkar
            val full = if (alreadyFetched) p else runCatching { FeedParser.fetch(p.feedUrl).podcast }.getOrNull()
            val merged = (full ?: p).copy(
                title = full?.title ?: p.title,
                author = full?.author?.ifBlank { p.author } ?: p.author,
                artworkUrl = p.artworkUrl ?: full?.artworkUrl,
                category = genre ?: full?.category ?: p.category,
                kind = if (asBook) "audiobook" else "podcast", // det admin valde gäller alltid
                hidden = privateOnly, // "Bara för mig": syns bara för admin
            )
            catalog.add(merged)
            EartideApp.toast("${merged.title} är tillagd")
        } catch (e: Exception) {
            EartideApp.toast(e.message ?: "Kunde inte lägga till podden")
        } finally {
            adding.remove(p.feedUrl)
        }
    }

    suspend fun fetchPreview() {
        if (busy || rss.isBlank()) return
        busy = true
        error = null
        preview = null
        try {
            preview = FeedParser.fetch(rss)
        } catch (e: FeedParser.FeedException) {
            error = e.message
        } catch (e: Exception) {
            error = "Kunde inte läsa flödet. Kontrollera länken."
        } finally {
            busy = false
        }
    }

    LaunchedEffect(query) {
        if (mode != 0) return@LaunchedEffect
        val q = query.trim()
        if (q.length < 2) { hits.clear(); return@LaunchedEffect }
        delay(400)
        searching = true
        try {
            val r = PodcastApi.search(q)
            hits.clear()
            hits.addAll(r)
            error = null
        } catch (e: Exception) {
            error = "Sökningen misslyckades. Kontrollera anslutningen."
        }
        searching = false
    }

    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
        item { BackBar(if (asBook) "Lägg till ljudbok" else "Lägg till podd") }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Pill("Sök podd", mode == 0) { mode = 0; error = null } }
                item { Pill("RSS-länk", mode == 1) { mode = 1; error = null } }
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Pill("Podd", !asBook) { asBook = false } }
                item { Pill("Ljudbok", asBook) { asBook = true } }
                item { Pill(if (privateOnly) "🔒 Bara för mig" else "Bara för mig", privateOnly) { privateOnly = !privateOnly } }
            }
        }
        if (mode == 0) {
            item {
                SearchField(query, "Sök efter en podd", Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { query = it }
            }
            if (searching) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
                }
            }
            error?.let { item { Text(it, color = W.accent, modifier = Modifier.padding(20.dp)) } }
            if (!searching && hits.isEmpty() && query.trim().length >= 2 && error == null) {
                item { Text("Inga träffar.", color = W.secondary, modifier = Modifier.padding(20.dp)) }
            }
            if (query.isBlank()) {
                item { Text("Sök efter en podd och tryck på Lägg till.", color = W.secondary, modifier = Modifier.padding(20.dp)) }
            }
            items(hits.toList(), key = { it.feedUrl }) { h ->
                val p = Podcast(feedUrl = h.feedUrl, title = h.title, author = h.author, artworkUrl = h.artworkUrl, category = h.genre)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(h.artworkUrl, 56.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(h.author, color = W.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    AddChip(catalog.contains(h.feedUrl), adding.contains(h.feedUrl)) {
                        scope.launch { addPodcast(p, h.genre) }
                    }
                }
            }
        } else {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    TextField(
                        value = rss, onValueChange = { rss = it; preview = null; error = null }, singleLine = true,
                        colors = fieldColors(), shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("https://exempel.se/feed.xml") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            scope.launch { fetchPreview() }
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    AccentButton("Hämta podden", Modifier.fillMaxWidth(), enabled = rss.isNotBlank(), loading = busy) {
                        scope.launch { fetchPreview() }
                    }
                    error?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = W.accent)
                    }
                }
            }
            preview?.let { pr ->
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(pr.podcast.artworkUrl, 72.dp, 14.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pr.podcast.title, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${pr.podcast.author} · ${pr.episodes.size} avsnitt", color = W.secondary, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                    if (catalog.contains(pr.podcast.feedUrl)) {
                        Text("Podden finns redan i Eartide.", color = W.secondary, modifier = Modifier.padding(horizontal = 20.dp))
                    } else {
                        AccentButton(
                            "Lägg till i Eartide", Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            icon = Icons.Rounded.Add, loading = adding.contains(pr.podcast.feedUrl),
                        ) {
                            scope.launch { addPodcast(pr.podcast, alreadyFetched = true) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddChip(added: Boolean, loading: Boolean, onClick: () -> Unit) {
    if (added) {
        GhostButton("Tillagd", icon = Icons.Rounded.Check, color = W.secondary) {}
    } else if (loading) {
        Box(Modifier.width(90.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
    } else {
        AccentButton("Lägg till", icon = Icons.Rounded.Add, onClick = onClick)
    }
}
