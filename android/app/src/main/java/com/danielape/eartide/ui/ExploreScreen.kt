package com.danielape.eartide.ui

import androidx.compose.material.icons.rounded.AutoStories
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Catalog
import com.danielape.eartide.Categories
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp

/** Sökfält som på iPhone: grå ruta med förstoringsglas */
@Composable
fun SearchField(value: String, placeholder: String, modifier: Modifier = Modifier, height: Int = 50, onChange: (String) -> Unit) {
    Row(
        modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(W.card2).border(1.dp, W.line, CircleShape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = W.secondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = W.secondary, fontSize = 16.sp)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(W.accent),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr(placeholder) },
            )
        }
        if (value.isNotEmpty()) {
            Icon(Icons.Rounded.Cancel, "Rensa", tint = W.secondary, modifier = Modifier.size(20.dp).clickable { onChange("") })
        }
    }
}

/** Följ-knapp som på poddsidan i iPhone-appen: kontur när man inte följer, vit när man följer */
@Composable
fun FollowButton(p: Podcast) {
    val lib = EartideApp.library
    val following = lib.isSubscribed(p.feedUrl)
    Row(
        Modifier.height(44.dp).clip(CircleShape)
            .then(
                if (following) Modifier.background(Color.White)
                else Modifier.border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape),
            )
            .pressable(haptic = true) {
                lib.toggleSubscription(p)
                if (!following) EartideApp.toast("Du följer ${p.title}")
            }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (following) Icons.Rounded.Check else Icons.Rounded.Add, null,
            tint = if (following) W.bg else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (following) "Följer" else "Följ", fontWeight = FontWeight.Bold, fontSize = 15.sp,
            color = if (following) W.bg else Color.White)
    }
}

/** What was searched for stays when you open a title and go back */
private class SearchState {
    var query by mutableStateOf("")
    var found by mutableStateOf<List<com.danielape.eartide.Sources.Row>>(emptyList())
    var asked = ""
    val scroll = androidx.compose.foundation.lazy.LazyListState()
}
private val searchStates = mapOf(false to SearchState(), true to SearchState())

/** Podcast-fliken. books = true ger fliken Ljudböcker med samma layout. */
@Composable
fun ExploreScreen(books: Boolean = false) {
    val catalog = EartideApp.catalog
    val lib = EartideApp.library
    val state = searchStates.getValue(books)
    val query = state.query

    // Hämta katalogen på nytt varje gång Podcast öppnas
    androidx.compose.runtime.LaunchedEffect(Unit) { catalog.load() }
    val all = if (books) catalog.audiobooks else catalog.podcasts.toList()
    val categories = all.mapNotNull { Categories.name(it.category) }.distinct()
    val q = query.trim().lowercase()

    // Lists and search from sources that ask another service
    androidx.compose.runtime.LaunchedEffect(com.danielape.eartide.Sources.list.map { it.url + it.enabled }) { com.danielape.eartide.Sources.loadRows() }
    val rows = com.danielape.eartide.Sources.rows(books)
    val found = state.found
    var searching by androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(q) {
        if (q.length < 2 || !com.danielape.eartide.Sources.hasSearch) { state.found = emptyList(); state.asked = ""; searching = false; return@LaunchedEffect }
        val asking = q + com.danielape.eartide.Sources.list.filter { it.enabled }.map { it.url }
        if (state.asked == asking) return@LaunchedEffect
        searching = true
        kotlinx.coroutines.delay(500)
        state.found = com.danielape.eartide.Sources.search(query.trim(), books)
        state.asked = asking
        searching = false
    }

    LazyColumn(Modifier.fillMaxSize().screenBackground().statusBarsPadding(), state = state.scroll, contentPadding = PaddingValues(bottom = 24.dp + LocalDockHeight.current)) {
        item {
            ScreenHeader(if (books) "Audiobooks" else "Podcasts") {
                SettingsGear()
            }
        }
        item { SearchField(query, if (books) "Search audiobooks" else "Search podcasts", Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { state.query = it } }

        when {
            q.isNotEmpty() -> {
                val hits = all.filter {
                    it.title.lowercase().contains(q) || it.author.lowercase().contains(q) ||
                        (Categories.name(it.category) ?: "").lowercase().contains(q)
                }
                item { Spacer(Modifier.height(8.dp)) }
                items(hits, key = { "s" + it.feedUrl }) { CatalogRow(it) }
                found.forEach { row ->
                    item(key = "h" + row.id) { SectionHeader(row.title) }
                    items(row.podcasts, key = { "f" + row.id + it.feedUrl }) { CatalogRow(it) }
                }
                if (searching) item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
                } else if (hits.isEmpty() && found.isEmpty()) item {
                    EmptyState(Icons.Rounded.Search, "Inga träffar", if (books) "Inga ljudböcker matchar sökningen." else "Inga poddar matchar sökningen.")
                }
            }
            all.isEmpty() && rows.isNotEmpty() -> {
                if (books) bookToContinue(lib.inProgress.firstOrNull { it.podcastFeed.startsWith("item:") }) else item(key = "top-row") { TopChartsRow() }
                sourceRows(rows)
            }
            all.isEmpty() && com.danielape.eartide.Sources.isLoadingRows && books -> item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
            }
            all.isEmpty() && catalog.state == Catalog.State.LOADING -> item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) }
            }
            all.isEmpty() && !books && q.isEmpty() && !com.danielape.eartide.TopCharts.lists.isEmpty() -> item {
                Column {
                    TopChartsRow()
                    AccentButton("Add a source", Modifier.padding(start = 16.dp, top = 24.dp)) { Nav.push(Route.Sources) }
                }
            }
            all.isEmpty() -> item {
                EmptyState(
                    if (books) Icons.Rounded.AutoStories else Icons.Rounded.Explore,
                    if (books) "No audiobooks yet" else "No podcasts yet",
                    "Add a source with a link or a JSON file, and its shows appear here.",
                ) { AccentButton("Add a source") { Nav.push(Route.Sources) } }
            }
            else -> {
                if (books) bookToContinue(lib.inProgress.firstOrNull { e -> all.any { it.feedUrl == e.podcastFeed } })
                // Utvalt av admin: stora omslag överst
                val featured = all.filter { it.featured }
                if (featured.isNotEmpty()) {
                    item { SectionHeader("Utvalt") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(featured, key = { "u" + it.feedUrl }) { p ->
                                Column(Modifier.width(200.dp).pressable { Nav.push(Route.Pod(p)) }) {
                                    Artwork(p.artworkUrl, 200.dp, 16.dp)
                                    Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 8.dp))
                                    Text(Categories.name(p.category) ?: p.author, color = W.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if (categories.isNotEmpty()) categoryTiles(all, books)
                // Topplistor från Apple Podcasts, som spellistor med egna omslag
                if (!books) item(key = "top-row") { TopChartsRow() }
                sourceRows(rows)
                // Som i Apple Podcasts: topplista i kolumner, nya poddar och en lista med kategorier
                item { SectionHeader(if (books) "Ljudböcker i Eartide" else "Poddar i Eartide") }
                item { ChartPager(all) }
                if (all.size > 6) {
                    item { SectionHeader(if (books) "Nya ljudböcker" else "Nytt i Eartide") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(all.take(10), key = { "n" + it.feedUrl }) { p -> PodcastTile(p) { Nav.push(Route.Pod(p)) } }
                        }
                    }
                }
            }
        }
    }
}

/** Every list from a search source as a row of covers */
private fun androidx.compose.foundation.lazy.LazyListScope.sourceRows(rows: List<com.danielape.eartide.Sources.Row>) {
    rows.forEach { row ->
        item(key = "rh" + row.id) { SectionHeader(row.title) }
        item(key = "rr" + row.id) { BookRow(row.podcasts, row.id) }
    }
}

@Composable
fun CatalogRow(p: Podcast) {
    val lib = EartideApp.library
    Row(
        Modifier.fillMaxWidth().appear().clickable { Nav.push(Route.Pod(p)) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(p.artworkUrl, 64.dp, 14.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(p.author.takeIf { it.isNotBlank() }, Categories.name(p.category)?.let { tr(it) }).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = W.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (lib.isSubscribed(p.feedUrl)) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(W.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, "Följer", tint = W.accent, modifier = Modifier.size(16.dp))
            }
        } else {
            Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.3f))
        }
    }
}

@Composable
fun SmallCircleIcon(icon: ImageVector, desc: String, tint: Color = Color.White, size: Int = 40, background: Color = W.card2, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(background).pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size((size * 0.52f).dp))
    }
}

@Composable
fun BackBar(title: String = "", actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallCircleIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Tillbaka", background = Color.Black.copy(alpha = 0.35f)) { Nav.pop() }
        Spacer(Modifier.width(12.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Topplista som i Apple Podcasts: tre poddar per kolumn, man sveper sidledes */
@Composable
fun ChartPager(pods: List<Podcast>, showFollow: Boolean = false, ranked: Boolean = false) {
    val cols = pods.chunked(3)
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val width = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - (if (cols.size > 1) 48.dp else 32.dp)
    LazyRow(
        state = state,
        flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cols.size) { ci ->
            val col = cols[ci]
            Column(Modifier.width(width)) {
                col.forEachIndexed { ri, p -> ChartRow(p, last = ri == col.size - 1, showFollow = showFollow, rank = if (ranked) ci * 3 + ri + 1 else null) }
            }
        }
    }
}

@Composable
private fun ChartRow(p: Podcast, last: Boolean, showFollow: Boolean = false, rank: Int? = null) {
    val followed = EartideApp.library.isSubscribed(p.feedUrl)
    Column(Modifier.fillMaxWidth().appear().pressable { Nav.push(Route.Pod(p)) }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (rank != null) {
                Text("$rank", fontSize = 17.sp, fontWeight = FontWeight.Black, color = if (rank <= 3) W.accent else W.secondary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.width(26.dp))
                Spacer(Modifier.width(8.dp))
            }
            Box { Artwork(p.artworkUrl, 60.dp, 13.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(p.author.takeIf { it.isNotBlank() }, Categories.name(p.category)?.let { tr(it) }).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = W.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (showFollow) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(if (followed) W.accent else W.accent.copy(alpha = 0.14f))
                        .pressable(haptic = true) { EartideApp.library.toggleSubscription(p) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (followed) Icons.Rounded.Check else Icons.Rounded.Add, if (followed) "Sluta följa" else "Följ ${p.title}",
                        tint = if (followed) W.onAccent else W.accent, modifier = Modifier.size(18.dp))
                }
            } else if (followed) Icon(Icons.Rounded.Check, "Följer", tint = W.accent, modifier = Modifier.size(16.dp))
        }
        if (!last) Box(Modifier.padding(start = if (rank == null) 72.dp else 106.dp).fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.08f)))
    }
}

/** En kategori: alla poddar i den, som en lista */
@Composable
fun CategoryScreen(name: String, books: Boolean = false, lang: String? = null, chart: String? = null) {
    val all = if (books) EartideApp.catalog.audiobooks else EartideApp.catalog.podcasts.toList()
    val pods = when {
        chart != null -> com.danielape.eartide.TopCharts.lists[chart] ?: emptyList()
        lang != null -> all.filter { it.languageCode == lang }
        else -> all.filter { Categories.name(it.category) == name }
    }
    LazyColumn(Modifier.fillMaxSize().screenBackground(), contentPadding = PaddingValues(bottom = 120.dp + LocalDockHeight.current)) {
        item { BackBar() }
        val c = com.danielape.eartide.TopCharts.countries.firstOrNull { it.code == chart }
        if (c != null) item {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), contentAlignment = Alignment.Center) { ChartCover(c, 220.dp) }
        }
        item {
            Text(name, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 16.dp))
            Text(if (books) (if (pods.size == 1) "1 ljudbok" else "${pods.size} ljudböcker") else (if (pods.size == 1) "1 podd" else "${pods.size} poddar"), color = W.secondary, fontSize = 15.sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
        }
        if (chart != null) {
            itemsIndexed(pods, key = { _, p -> p.feedUrl }) { i, p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", fontSize = 17.sp, fontWeight = FontWeight.Black, color = if (i < 3) W.accent else W.secondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(start = 8.dp).width(32.dp))
                    Box(Modifier.weight(1f)) { CatalogRow(p) }
                }
            }
        } else {
            items(pods, key = { it.feedUrl }) { CatalogRow(it) }
        }
    }
}

private fun categoryIcon(name: String): ImageVector = when (name) {
    "True crime" -> Icons.Rounded.Search
    "Humor" -> Icons.Rounded.SentimentSatisfied
    "Nyheter" -> Icons.Rounded.Newspaper
    "Sport" -> Icons.Rounded.SportsSoccer
    "Historia", "Politik" -> Icons.Rounded.AccountBalance
    "Samhälle" -> Icons.Rounded.Group
    "Hälsa" -> Icons.Rounded.FavoriteBorder
    "Teknik" -> Icons.Rounded.Memory
    "Ekonomi" -> Icons.Rounded.AttachMoney
    "Kultur" -> Icons.Rounded.TheaterComedy
    "Lärande" -> Icons.Rounded.School
    "Musik" -> Icons.Rounded.MusicNote
    "Vetenskap" -> Icons.Rounded.Science
    "Fritid" -> Icons.Rounded.WbSunny
    "Familj" -> Icons.Rounded.FamilyRestroom
    "TV och film" -> Icons.Rounded.Movie
    "Fiktion" -> Icons.Rounded.MenuBook
    else -> Icons.Rounded.GraphicEq
}

/** Omslag för en topplista, som en spellista: landets färger, stort "Topp 50" och landets namn */
@Composable
fun ChartCover(chart: com.danielape.eartide.TopCharts.Chart, size: androidx.compose.ui.unit.Dp) {
    val colors = when (chart.code) {
        "fi" -> listOf(Color(0xFF003087), Color(0xFF5C9EFA))
        "se" -> listOf(Color(0xFF00549E), Color(0xFFFFC700))
        "us" -> listOf(Color(0xFFB81233), Color(0xFF1A2E7A))
        "no" -> listOf(Color(0xFFBA0C2F), Color(0xFF00205B))
        "dk" -> listOf(Color(0xFFC8102E), Color(0xFF7A0A1C))
        "is" -> listOf(Color(0xFF02529C), Color(0xFFDC1E35))
        "gb" -> listOf(Color(0xFF012169), Color(0xFFC8102E))
        "ca" -> listOf(Color(0xFFD80621), Color(0xFF730814))
        "au" -> listOf(Color(0xFF00247D), Color(0xFF008C73))
        else -> listOf(W.navy, W.accent)
    }
    val s = size.value
    Box(
        Modifier.size(size).clip(RoundedCornerShape((s * 0.06f).dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(colors)),
    ) {
        // Stor genomskinlig 50 i bakgrunden
        androidx.compose.material3.Text("50", fontSize = (s * 0.62f).sp, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.13f),
            maxLines = 1, softWrap = false,
            modifier = Modifier.align(Alignment.BottomEnd).wrapContentSize(unbounded = true).offset(x = (s * 0.06f).dp, y = (s * 0.14f).dp))
        Column(Modifier.fillMaxSize().padding((s * 0.08f).dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GraphicEq, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size((s * 0.08f).dp))
                Spacer(Modifier.width((s * 0.025f).dp))
                androidx.compose.material3.Text("EARTIDE", fontSize = (s * 0.055f).sp, fontWeight = FontWeight.Black,
                    letterSpacing = (s * 0.006f).sp, color = Color.White.copy(alpha = 0.85f))
            }
            Spacer(Modifier.weight(1f))
            Text("Topp 50", fontSize = (s * 0.15f).sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, lineHeight = (s * 0.17f).sp)
            Text(chart.country, fontSize = (s * 0.085f).sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}

/** Raden "Topplistor": Topp 50 i Finland, Sverige och USA som spellistor (på Hem och Podcast) */
@Composable
fun TopChartsRow() {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.danielape.eartide.TopCharts.refresh() }
    val charts = com.danielape.eartide.TopCharts.countries.filter { !com.danielape.eartide.TopCharts.lists[it.code].isNullOrEmpty() }
    if (charts.isEmpty()) return
    Column {
        SectionHeader("Topplistor")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(charts, key = { "top-" + it.code }) { c ->
                Column(Modifier.width(160.dp).pressable { Nav.push(Route.Category(c.title, chart = c.code)) }) {
                    ChartCover(c, 160.dp)
                    Text(c.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp))
                    Text("Från Apple Podcasts", color = W.secondary, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Upptäck: alla kategorier som stora bildkort i två kolumner, som Bläddra i Apple Music */
@Composable
fun DiscoverScreen(books: Boolean = false) {
    val catalog = EartideApp.catalog
    val all = if (books) catalog.audiobooks else catalog.podcasts.toList()
    // Kategorierna med flest poddar först, helst ett utvalt omslag och aldrig samma omslag två gånger
    // Räknas fram i bakgrunden, så att sidan öppnas direkt
    val cards by androidx.compose.runtime.produceState(emptyList<Pair<String, com.danielape.eartide.Podcast>>(), all.size) {
      value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val groups = LinkedHashMap<String, MutableList<com.danielape.eartide.Podcast>>()
        all.forEach { p -> Categories.name(p.category)?.let { groups.getOrPut(it) { mutableListOf() }.add(p) } }
        val used = HashSet<String>()
        groups.entries.sortedByDescending { it.value.size }.map { (c, list) ->
            val pick = list.firstOrNull { it.featured && it.feedUrl !in used } ?: list.firstOrNull { it.feedUrl !in used } ?: list[0]
            used.add(pick.feedUrl)
            c to pick
        }
      }
    }
    Column(Modifier.fillMaxSize().screenBackground()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallCircleIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Tillbaka") { Nav.pop() }
            Spacer(Modifier.width(12.dp))
            Text("Upptäck", fontSize = 28.sp, fontWeight = FontWeight.Black)
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp + LocalDockHeight.current),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(cards.size, key = { cards[it].first }) { i ->
                val (name, cover) = cards[i]
                DiscoverCard(name, cover.artworkUrl) { Nav.push(Route.Category(name, books)) }
            }
        }
    }
}

@Composable
internal fun DiscoverCard(name: String, artwork: String?, onClick: () -> Unit) {
    val tint = discoverTint(name)
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(1.38f).clip(shape).background(tint).pressable(onClick = onClick)) {
        if (artwork != null) SmartImage(artwork, 400f, Modifier.fillMaxSize())
        // Kategorins färg över bilden, mörkare nertill så namnet syns
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Transparent, 0.4f to tint.copy(alpha = 0.25f),
            1f to androidx.compose.ui.graphics.lerp(tint, Color.Black, 0.45f).copy(alpha = 0.95f),
        )))
        Text(
            name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 10.dp, bottom = 12.dp),
        )
        Box(Modifier.fillMaxSize().border(0.5.dp, Color.White.copy(alpha = 0.1f), shape))
    }
}

private fun discoverTint(name: String): Color = when (name) {
    "True crime" -> Color(0xFF8F2136)
    "Humor" -> Color(0xFFB5541C)
    "Nyheter" -> Color(0xFF1F5EA8)
    "Sport" -> Color(0xFF1F7A4D)
    "Historia" -> Color(0xFF6B4A2B)
    "Samhälle" -> Color(0xFF5C40A8)
    "Hälsa" -> Color(0xFF0F7A7A)
    "Teknik" -> Color(0xFF2E3D9E)
    "Ekonomi" -> Color(0xFF7A6B12)
    "Kultur" -> Color(0xFF9E2E7A)
    else -> listOf(Color(0xFF6B339E), Color(0xFF1F6B9E), Color(0xFF9E4D24), Color(0xFF247A66), Color(0xFF94295C), Color(0xFF384DA8), Color(0xFF806B1F))
        .let { it[(name.fold(0) { h, c -> (h * 31 + c.code) and 0xffff }) % it.size] }
}
