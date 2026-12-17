package com.danielape.eartide.ui

import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Episode
import com.danielape.eartide.R
import com.danielape.eartide.EartideApp
import com.danielape.eartide.dayGroup
import com.danielape.eartide.shortDuration

/** Stoppar tryck från att gå igenom till det som ligger under. */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
}

/** Stor rubrik överst på en sida, som på iPhone */
/** Kugghjulet uppe i hörnet på Hem, Podcast, Ljudböcker och Bibliotek: öppnar inställningarna */
@Composable
fun SettingsGear() {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(W.card2).pressable { Nav.push(Route.Settings) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(androidx.compose.material.icons.Icons.Rounded.Settings, "Inställningar", tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ScreenHeader(title: String, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 33.sp, letterSpacing = (-0.7).sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val lib = EartideApp.library
    // Audiobooks have their own row and are kept out of the podcast lists
    val bookFeeds = lib.subscriptions.filter { it.isAudiobook }.map { it.feedUrl }.toSet()
    val subs = lib.subscriptions.filter { !it.isAudiobook }
    val latest = lib.latestEpisodes.filter { it.podcastFeed !in bookFeeds }
    // One new episode per podcast
    val fresh = latest.filter { !lib.isPlayed(it) && lib.position(it) <= 15 }.distinctBy { it.podcastFeed }.take(10)

    val annPrefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("eartide", android.content.Context.MODE_PRIVATE)
    var dismissedAnnouncement by remember { mutableStateOf(annPrefs.getString("dismissedAnnouncement", null)) }

    PullToRefreshBox(
        isRefreshing = lib.isRefreshing,
        onRefresh = { lib.refreshAllAsync(); EartideApp.catalog.loadAsync() },
        modifier = Modifier.fillMaxSize().screenBackground().statusBarsPadding(),
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
            item { ScreenHeader("Eartide") { SettingsGear() } }

            // Message from the admin, until it is closed
            val ann = EartideApp.catalog.announcement
            val annKey = ann?.let { it.updatedAt ?: it.message }
            if (ann != null && ann.active && ann.message.isNotBlank() && annKey != dismissedAnnouncement) {
                item(key = "announcement") {
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).animateItem()) {
                        AnnouncementBanner(ann.message) {
                            dismissedAnnouncement = annKey
                            annPrefs.edit().putString("dismissedAnnouncement", annKey).apply()
                        }
                    }
                }
            }

            // What you were listening to comes first. The one that plays now is already at the bottom.
            val cont = lib.inProgress.filter { it.id != EartideApp.player.current?.id }.take(8)
            if (cont.isNotEmpty()) continueRow(cont)
            if (subs.isEmpty()) {
                welcome()
                return@LazyColumn
            }

            item {
                if (subs.size > 6) SectionHeader("Your podcasts", "Visa alla") { Nav.selectTab(3) } else SectionHeader("Your podcasts")
            }
            item { YourPodcasts(subs.take(6)) }
            item { PickCard() }

            if (fresh.isNotEmpty()) {
                item { SectionHeader("New for you") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(fresh, key = { "n" + it.id }) { EpisodeTile(it) }
                    }
                }
            }

            // Audiobooks: yours first, then the rest
            val books = EartideApp.catalog.audiobooks
            if (books.isNotEmpty()) {
                val mine = lib.subscriptions.filter { it.isAudiobook }
                val rest = books.filter { !lib.isSubscribed(it.feedUrl) }
                item { SectionHeader("Audiobooks", "Visa alla") { Nav.selectTab(2) } }
                item { BookRow((mine + rest).take(12), "hb") }
            }

            // Podcasts you don't follow yet
            val other = EartideApp.catalog.podcasts.filter { !lib.isSubscribed(it.feedUrl) }.take(10)
            if (other.isNotEmpty()) {
                item { SectionHeader("New on Eartide", "Visa alla") { Nav.selectTab(1) } }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(other, key = { "f" + it.feedUrl }) { p -> PodcastTile(p) { Nav.push(Route.Pod(p)) } }
                    }
                }
            }

            item { SectionHeader("Latest episodes") }
            if (latest.isEmpty()) {
                item {
                    Text(
                        if (lib.isRefreshing) "Hämtar avsnitt…" else "Inga avsnitt än. Dra nedåt för att uppdatera.",
                        color = W.secondary, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            val shown = latest.take(60)
            shown.forEachIndexed { i, e ->
                val group = dayGroup(e.pubDate)
                if (i == 0 || dayGroup(shown[i - 1].pubDate) != group) {
                    item(key = "g$i$group") {
                        Text(group, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = W.secondary,
                            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 2.dp))
                    }
                }
                item(key = "l" + e.id) { EpisodeRow(e) { playAndOpen(e) } }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.continueRow(list: List<Episode>) {
    item(key = "continue") {
        val state = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = state, flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(state),
            contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 20.dp),
        ) {
            items(list, key = { "c" + it.id }) { HeroCard(it, if (list.size == 1) Modifier.fillParentMaxWidth() else Modifier.fillParentMaxWidth(0.9f)) }
        }
    }
}

/** Startsidan innan man följer något: kort välkomsttext och poddar att börja med (som Apple Podcasts) */
private fun androidx.compose.foundation.lazy.LazyListScope.welcome() {
    val all = EartideApp.catalog.podcasts.toList()
    if (all.isEmpty()) {
        item {
            if (EartideApp.catalog.state == com.danielape.eartide.Catalog.State.LOADING) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = W.accent) }
            } else Column {
                TopChartsRow()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
                    Text("Add a source to get more podcasts here.", color = W.secondary, fontSize = 15.sp, modifier = Modifier.padding(bottom = 14.dp))
                    AccentButton("Add a source") { Nav.push(Route.Sources) }
                }
            }
        }
        val books = EartideApp.catalog.audiobooks
        if (books.isNotEmpty()) {
            item { SectionHeader("Audiobooks", "Visa alla") { Nav.selectTab(2) } }
            item { BookRow(books.take(12), "wb") }
        }
        return
    }
    item { SectionHeader("Populärt i Eartide", "Visa alla", kind = "podcast") { Nav.selectTab(1) } }
    item { ChartPager(all.filter { it.featured } + all.filter { !it.featured }, showFollow = true) }
    val books = EartideApp.catalog.audiobooks
    if (books.isNotEmpty()) {
        item { SectionHeader("Nya ljudböcker", "Visa alla", kind = "audiobook") { Nav.selectTab(2) } }
        item { BookRow(books.take(12), "wb") }
    }
    val groups = all.groupBy { com.danielape.eartide.Categories.name(it.category) ?: "" }
        .filter { it.key.isNotEmpty() && it.value.size >= 2 }
        .entries.sortedByDescending { it.value.size }.take(3)
    groups.forEach { (cat, pods) ->
        item { SectionHeader(cat, actionTitle = "Visa alla", kind = "podcast") { Nav.push(Route.Category(cat)) } }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(pods.take(15), key = { "w" + cat + it.feedUrl }) { p -> PodcastTile(p) { Nav.push(Route.Pod(p)) } }
            }
        }
    }
}
