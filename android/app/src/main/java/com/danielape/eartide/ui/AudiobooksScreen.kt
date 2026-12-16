package com.danielape.eartide.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Catalog
import com.danielape.eartide.Categories
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp
import androidx.compose.material.icons.rounded.AutoStories

/** Ljudböcker: egen flik med utvalda böcker, nya böcker, kategorier och alla böcker */
@Composable
fun AudiobooksScreen() {
    val catalog = EartideApp.catalog
    val lib = EartideApp.library
    var query by rememberSaveable { mutableStateOf("") }
    val books = catalog.audiobooks
    val q = query.trim().lowercase()

    LazyColumn(Modifier.fillMaxSize().screenBackground().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
        item { ScreenHeader("Ljudböcker") }
        item { SearchField(query, "Sök bland ljudböckerna", Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { query = it } }

        when {
            books.isEmpty() && catalog.state == Catalog.State.LOADING -> item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
            }
            books.isEmpty() -> item {
                EmptyState(Icons.Rounded.AutoStories, "Ljudböcker kommer snart",
                    "Här samlas ljudböcker att lyssna på. De första läggs till inom kort.")
            }
            q.isNotEmpty() -> {
                val hits = books.filter { it.title.lowercase().contains(q) || it.author.lowercase().contains(q) }
                if (hits.isEmpty()) item { EmptyState(Icons.Rounded.Search, "Inga träffar", "Inga ljudböcker matchar sökningen.") }
                item { Spacer(Modifier.height(14.dp)) }
                bookGrid(hits, "s")
            }
            else -> {
                // Utvalda (eller de nyaste) med stora omslag överst
                val top = catalog.featuredBooks.ifEmpty { books.take(6) }
                item { SectionHeader(if (catalog.featuredBooks.isEmpty()) "Nya ljudböcker" else "Utvalt") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(top, key = { "u" + it.feedUrl }) { p ->
                            Column(Modifier.width(200.dp).pressable { Nav.push(Route.Pod(p)) }) {
                                Artwork(p.artworkUrl, 200.dp, 16.dp)
                                Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 8.dp))
                                Text(p.author.ifEmpty { Categories.name(p.category) ?: "" }, color = W.secondary, fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                val mine = lib.subscriptions.filter { it.isAudiobook }
                if (mine.isNotEmpty()) {
                    item { SectionHeader("Dina ljudböcker") }
                    item { BookRow(mine, "m") }
                }
                if (catalog.featuredBooks.isNotEmpty()) {
                    item { SectionHeader("Nytt") }
                    item { BookRow(books.take(10), "n") }
                }
                languageRows(books, books = true, keyPrefix = "al")
                val groups = books.groupBy { Categories.name(it.category) ?: "" }
                    .filter { it.key.isNotEmpty() && it.value.size >= 2 }
                    .entries.sortedByDescending { it.value.size }.take(4)
                groups.forEach { (cat, list) ->
                    item { SectionHeader(cat, actionTitle = "Visa alla") { Nav.push(Route.Category(cat, books = true)) } }
                    item { BookRow(list.take(15), "g$cat") }
                }
                item { SectionHeader("Alla ljudböcker (${books.size})") }
                bookGrid(books, "a")
            }
        }
    }
}

/** En vågrät rad med ljudböcker */
@Composable
fun BookRow(books: List<Podcast>, keyPrefix: String) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(books, key = { keyPrefix + it.feedUrl }) { p -> PodcastTile(p) { Nav.push(Route.Pod(p)) } }
    }
}

/** Alla ljudböcker i två kolumner */
private fun androidx.compose.foundation.lazy.LazyListScope.bookGrid(books: List<Podcast>, keyPrefix: String) {
    val rows = books.chunked(2)
    items(rows.size, key = { keyPrefix + "r" + rows[it].first().feedUrl }) { i ->
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            rows[i].forEach { p ->
                BoxWithConstraints(Modifier.weight(1f)) {
                    val w = this.maxWidth
                    Column(Modifier.fillMaxWidth().pressable { Nav.push(Route.Pod(p)) }) {
                        Artwork(p.artworkUrl, w, 14.dp)
                        Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp))
                        Text(p.author, color = W.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (rows[i].size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
