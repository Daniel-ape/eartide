package com.danielape.eartide.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.EpisodeSearch
import com.danielape.eartide.Categories
import com.danielape.eartide.Episode
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp
import com.danielape.eartide.episodeLabel
import com.danielape.eartide.shortDuration
import kotlinx.coroutines.launch

/** Rubrikdel med suddigt omslag bakom, som på iPhone */
@Composable
private fun BlurHeader(artwork: String?, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        val tint = rememberCoverPalette(artwork)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(tint?.top ?: W.card2, W.bg))))
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 52.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }
}

@Composable
private fun TopButtons(menu: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallCircleIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Tillbaka", background = Color.Black.copy(alpha = 0.35f)) { Nav.pop() }
        Spacer(Modifier.weight(1f))
        menu()
    }
}

@Composable
fun PodcastScreen(initial: Podcast) {
    val lib = EartideApp.library
    val catalog = EartideApp.catalog
    val player = EartideApp.player
    val scope = rememberCoroutineScope()
    val p = lib.subscriptions.firstOrNull { it.feedUrl == initial.feedUrl }
        ?: catalog.everything.firstOrNull { it.feedUrl == initial.feedUrl } ?: initial
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Ljudböcker visas från början (kapitel 1 först), poddar nyast först
    val isBook = p.isAudiobook || initial.isAudiobook
    var oldestFirst by rememberSaveable { mutableStateOf(isBook) }
    var onlyUnplayed by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by remember { mutableIntStateOf(40) }
    var expanded by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var introDialog by remember { mutableStateOf(false) }

    val episodes = lib.episodesByFeed[p.feedUrl] ?: emptyList()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Avsnittet som Spela-knappen startar: det man har börjat på, annars nästa ospelade
    val ordered = if (isBook) episodes.reversed() else episodes
    val nextUp = ordered.firstOrNull { lib.position(it) > 10 && !lib.isPlayed(it) }
        ?: ordered.firstOrNull { !lib.isPlayed(it) } ?: ordered.firstOrNull()
    val playLabel = when {
        nextUp == null -> "Spela"
        com.danielape.eartide.Sources.isSample(p.feedUrl) -> "Play sample"
        lib.position(nextUp) > 10 -> "Fortsätt"
        isBook -> if (episodes.none { lib.isPlayed(it) }) "Börja lyssna" else "Spela nästa kapitel"
        nextUp.id == episodes.firstOrNull()?.id -> "Spela senaste"
        else -> "Spela nästa"
    }
    val frequency = podcastFrequency(episodes)
    val bookProgress = if (isBook && episodes.isNotEmpty()) episodes.count { lib.isPlayed(it) }.toFloat() / episodes.size else 0f

    LaunchedEffect(p.feedUrl) {
        loading = episodes.isEmpty()
        val r = lib.refresh(p)
        loading = false
        failed = r == null && (lib.episodesByFeed[p.feedUrl]?.isEmpty() ?: true)
    }

    val q = query.trim().lowercase()
    val toks = EpisodeSearch.tokens(query)
    val listed = (if (oldestFirst) episodes.reversed() else episodes)
        .filter { !onlyUnplayed || !lib.isPlayed(it) }
        .let { l ->
            if (toks.isEmpty()) l else {
                // Träffar i titeln först, sedan träffar i beskrivningen
                val scored = l.map { it to EpisodeSearch.score(it, toks) }.filter { it.second > 0 }
                scored.filter { it.second == 2 }.map { it.first } + scored.filter { it.second == 1 }.map { it.first }
            }
        }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // När man har bläddrat förbi omslaget får knapparna en bakgrund och poddens namn
    val scrolled by remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    Box(Modifier.fillMaxSize().background(W.bg)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
            item {
                BlurHeader(p.artworkUrl) {
                    Box {
                        Artwork(p.artworkUrl, 190.dp, 28.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(p.title, fontSize = 29.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 3)
                    if (p.author.isNotBlank() && !p.author.equals(p.title, ignoreCase = true)) {
                        Text(p.author, color = W.secondary, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    }
                    val meta = listOfNotNull(
                        Categories.name(p.category)?.let { tr(it) },
                        if (episodes.isEmpty() || p.feedUrl.startsWith("item:")) null else tr("${episodes.size} ${if (isBook) "kapitel" else "avsnitt"}"),
                        if (isBook) null else frequency?.let { tr(it) },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, color = W.secondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    if (isBook && bookProgress > 0f) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { bookProgress }, modifier = Modifier.width(220.dp).height(4.dp).clip(CircleShape),
                            color = W.accent, trackColor = Color.White.copy(alpha = 0.15f),
                        )
                        Text("${(bookProgress * 100).toInt()} % lyssnat", color = W.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Följ
                        val following = lib.isSubscribed(p.feedUrl)
                        // Knappen "poppar" när man börjar följa
                        val pop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
                        val was = androidx.compose.runtime.remember { booleanArrayOf(following) }
                        androidx.compose.runtime.LaunchedEffect(following) {
                            if (was[0] == following) return@LaunchedEffect
                            was[0] = following
                            pop.snapTo(if (following) 0.75f else 0.9f)
                            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 500f))
                        }
                        Box(
                            Modifier.size(50.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                                .clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                                .pressable(haptic = true) { lib.toggleSubscription(p) },
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.animation.Crossfade(following, label = "follow") { on ->
                                Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Add, if (on) "Följer" else "Följ", tint = if (on) W.accent else Color.White)
                            }
                        }
                        // Spela
                        Row(
                            Modifier.weight(1f).height(50.dp).clip(CircleShape).background(Color.White.copy(alpha = if (episodes.isEmpty()) 0.5f else 1f))
                                .pressable(haptic = true) { nextUp?.let { player.play(it) } },
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(playLabel, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        // Dela
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        Box(
                            Modifier.size(50.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).pressable {
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, "${p.title}\n${p.feedUrl}")
                                }
                                ctx.startActivity(android.content.Intent.createChooser(send, tr("Dela")))
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Share, "Dela", tint = Color.White) }
                    }
                }
            }
            p.summary?.takeIf { it.isNotBlank() }?.let { s ->
                item {
                    Text(
                        s, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 21.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(W.card).padding(14.dp).animateContentSize().clickable { expanded = !expanded },
                    )
                }
            }
            // Avsnitt eller Om
            item {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.card2).padding(3.dp)) {
                    listOf(0 to (if (isBook) "Kapitel" else "Avsnitt"), 1 to "Om").forEach { (i, label) ->
                        Box(
                            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(9.dp))
                                .background(if (tab == i) Color.White else Color.Transparent).clickable { tab = i },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, fontWeight = FontWeight.SemiBold, color = if (tab == i) W.bg else Color.White) }
                    }
                }
            }
            if (tab == 1) {
                item { AboutPodcast(p, episodes, isBook, frequency) }
            } else when {
                episodes.isEmpty() && loading -> item {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
                }
                episodes.isEmpty() && failed -> item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Kunde inte ladda avsnitten.", color = W.secondary)
                        Spacer(Modifier.height(12.dp))
                        AccentButton("Försök igen") {
                            scope.launch { loading = true; failed = lib.refresh(p) == null; loading = false }
                        }
                    }
                }
                p.feedUrl.startsWith("item:") -> item {
                    // A title that a search source knows about, without the whole sound
                    val page = com.danielape.eartide.Sources.page(p.feedUrl)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (episodes.isEmpty() || com.danielape.eartide.Sources.isSample(p.feedUrl)) Text(
                            if (episodes.isEmpty()) "This source has information about the title, but no audio." else "This source only has a short sample.",
                            color = W.secondary, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 14.dp),
                        ) else EpisodeRow(episodes.first(), showArtwork = false) { playAndOpen(episodes.first()) }
                        if (page != null) {
                            val host = runCatching { java.net.URL(page).host.removePrefix("www.") }.getOrDefault("the web")
                            val uri = androidx.compose.ui.platform.LocalUriHandler.current
                            GhostButton("Open on $host") { runCatching { uri.openUri(page) } }
                        }
                    }
                }
                episodes.isNotEmpty() -> {
                    item { Spacer(Modifier.height(10.dp)) }
                    item { SearchField(query, if (isBook) "Sök bland kapitlen" else "Sök titel, ämne eller nummer", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), height = 44) { query = it } }
                    lib.introSkip[p.feedUrl]?.let { intro ->
                        item { Text("Hoppar över de första $intro sekunderna", color = W.accent, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp)) }
                    }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                            item { Pill(if (isBook) "Senaste först" else "Nyast först", !oldestFirst) { oldestFirst = false } }
                            item { Pill(if (isBook) "Från början" else "Äldst först", oldestFirst) { oldestFirst = true } }
                            item { Pill("Ospelade", onlyUnplayed) { onlyUnplayed = !onlyUnplayed } }
                        }
                    }
                    if (listed.isEmpty()) {
                        item { Text(if (q.isEmpty()) "Inga ospelade avsnitt." else "Inga avsnitt matchar sökningen.", color = W.secondary, modifier = Modifier.padding(24.dp)) }
                    }
                    val numbers = if (isBook) episodes.reversed().withIndex().associate { (i, e) -> e.id to i + 1 } else emptyMap()
                    if (toks.isNotEmpty() && listed.isNotEmpty()) {
                        item {
                            Text(if (isBook) "${listed.size} kapitel hittades" else "${listed.size} avsnitt hittades",
                                color = W.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp))
                        }
                    }
                    items(listed.take(shown), key = { it.id }) { e -> EpisodeRow(e, showArtwork = false, chapter = numbers[e.id], highlight = toks) { playAndOpen(e) } }
                    if (listed.size > shown) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                                GhostButton("Visa fler") { shown += 40 }
                            }
                        }
                    }
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = scrolled,
            enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
        ) {
            Box(Modifier.fillMaxWidth().background(W.bg.copy(alpha = 0.97f)).statusBarsPadding().height(56.dp).padding(horizontal = 72.dp),
                contentAlignment = Alignment.Center) {
                Text(p.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TopButtons {
            Box {
                SmallCircleIcon(Icons.Rounded.MoreHoriz, "Mer", background = Color.Black.copy(alpha = 0.35f)) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = W.card2) {
                    DropdownMenuItem(text = { Text("Markera alla som spelade") }, onClick = { menu = false; lib.markAll(p.feedUrl, true) })
                    DropdownMenuItem(text = { Text("Markera alla som ospelade") }, onClick = { menu = false; lib.markAll(p.feedUrl, false) })
                    DropdownMenuItem(text = { Text("Hoppa över intro…") }, onClick = { menu = false; introDialog = true })
                    if (catalog.isAdmin && catalog.contains(p.feedUrl)) {
                        DropdownMenuItem(text = { Text("Ta bort från Eartide", color = Color(0xFFFF6B6B)) }, onClick = { menu = false; confirmRemove = true })
                    }
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            containerColor = W.card2,
            title = { Text("Ta bort podden?") },
            text = { Text("Den flyttas till papperskorgen i adminpanelen och kan återställas därifrån.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    scope.launch {
                        try { catalog.remove(p); EartideApp.toast("Podden togs bort"); Nav.pop() } catch (e: Exception) { EartideApp.toast(e.message ?: "Kunde inte ta bort podden") }
                    }
                }) { Text("Ta bort", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Avbryt", color = Color.White) } },
        )
    }

    if (introDialog) {
        val opts = listOf(0, 15, 30, 45, 60, 90, 120)
        OptionDialog(
            title = "Hoppa över intro",
            options = opts.map { if (it == 0) "Av" else "$it sekunder" },
            selected = opts.indexOf(lib.introSkip[p.feedUrl] ?: 0),
            onPick = { lib.setIntroSkip(p.feedUrl, opts[it]); introDialog = false },
            onDismiss = { introDialog = false },
        )
    }
}

@Composable
fun EpisodeScreen(e: Episode) {
    val lib = EartideApp.library
    val player = EartideApp.player
    val playing = player.current?.id == e.id && player.isPlaying
    Box(Modifier.fillMaxSize().background(W.bg)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
            item {
                BlurHeader(e.artworkUrl) {
                    Artwork(e.artworkUrl, 170.dp, 12.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        e.podcastTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.clickable {
                            val pod = lib.subscriptions.firstOrNull { it.feedUrl == e.podcastFeed }
                                ?: EartideApp.catalog.everything.firstOrNull { it.feedUrl == e.podcastFeed }
                            if (pod != null) Nav.push(Route.Pod(pod))
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(e.title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 27.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(listOf(episodeLabel(e.pubDate), e.duration?.let { shortDuration(it) } ?: "").filter { it.isNotEmpty() }.joinToString(" · "),
                        fontSize = 13.sp, color = W.secondary)
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            Modifier.height(50.dp).width(190.dp).clip(CircleShape).background(W.accent)
                                .pressable(haptic = true) { if (player.current?.id == e.id) player.toggle() else player.play(e) },
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = W.onAccent)
                            Spacer(Modifier.width(6.dp))
                            Text(if (playing) "Pausa" else if (lib.position(e) > 10) "Fortsätt" else "Spela",
                                color = W.onAccent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        }
                        Box(Modifier.clip(CircleShape).background(W.card2)) { EpisodeMenu(e, color = Color.White) }
                    }
                }
            }
            item {
                Text(
                    e.summary ?: "Ingen beskrivning.", color = Color(0xFFCCCCCC), fontSize = 16.sp, lineHeight = 23.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        TopButtons {}
    }
}


/** Hur ofta podden kommer med nya avsnitt, räknat från de senaste avsnitten */
fun podcastFrequency(episodes: List<Episode>): String? {
    val dates = episodes.take(10).mapNotNull { it.pubDate }
    if (dates.size < 3) return null
    val days = (dates.first() - dates.last()) / 86_400_000.0 / (dates.size - 1)
    return when {
        days < 2 -> "Varje dag"
        days < 10 -> "Varje vecka"
        days < 20 -> "Varannan vecka"
        days < 45 -> "Varje månad"
        else -> "Ibland"
    }
}

/** Fliken Om: fakta om podden eller ljudboken */
@Composable
private fun AboutPodcast(p: Podcast, episodes: List<Episode>, isBook: Boolean, frequency: String?) {
    val lib = EartideApp.library
    val dates = episodes.mapNotNull { it.pubDate }
    val total = episodes.mapNotNull { it.duration }.sum()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val rows = buildList {
        add("Typ" to tr(if (isBook) "Ljudbok" else "Podcast"))
        if (p.author.isNotBlank()) add("Upphovsman" to p.author)
        Categories.name(p.category)?.let { add("Kategori" to tr(it)) }
        add("Språk" to when (p.languageCode) { "sv" -> "Svenska"; "fi" -> "Suomi"; else -> "English" })
        if (episodes.isNotEmpty()) add((if (isBook) "Kapitel" else "Avsnitt") to "${episodes.size}")
        if (total > 0) add("Total längd" to shortDuration(total))
        if (!isBook) frequency?.let { add("Nya avsnitt" to tr(it)) }
        dates.maxOrNull()?.let { add("Senaste" to episodeLabel(it)) }
        dates.minOrNull()?.let { add("Första" to episodeLabel(it)) }
        lib.introSkip[p.feedUrl]?.takeIf { it > 0 }?.let { add("Hoppa över intro" to "$it s") }
    }
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 10.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(W.card)) {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(label, color = W.secondary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(W.card).padding(14.dp)) {
            Text("Flöde (RSS)", color = W.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            androidx.compose.material3.Text(p.feedUrl, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text("Kopiera adressen", color = W.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp).clickable {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(p.feedUrl)); EartideApp.toast("Kopierad")
                })
        }
    }
}
