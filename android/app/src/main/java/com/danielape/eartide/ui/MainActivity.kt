package com.danielape.eartide.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.AutoStories
import android.Manifest
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Episode
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp
import kotlinx.coroutines.delay

sealed interface Route {
    data class Pod(val podcast: Podcast) : Route
    data class Ep(val episode: Episode) : Route
    data object Settings : Route
    data object AppSettings : Route
    data object Appearance : Route
    data object Sources : Route
    data object About : Route
    data class Info(val kind: String) : Route
    data object Login : Route
    data object Admin : Route
    data object AdminAdd : Route
    data class AdminEdit(val podcast: Podcast) : Route
    data object AdminMessage : Route
    data object AdminUsers : Route
    data class AdminOrder(val books: Boolean) : Route
    data object AdminStats : Route
    data object AdminTrash : Route
    data object Downloads : Route
    /** "Visa alla" för en rad: en kategori, eller ett språk (lang = "sv"/"fi"/"en", name = rubriken) */
    data class Category(val name: String, val books: Boolean = false, val lang: String? = null, val chart: String? = null) : Route
    data class LibPage(val kind: Int) : Route
    /** Upptäck: kategorierna som stora bildkort */
    data class Discover(val books: Boolean = false) : Route
}

object Nav {
    val stack = mutableStateListOf<Route>()
    var tab by mutableIntStateOf(0)
    var nowPlaying by mutableStateOf(false)
    var splashDone by mutableStateOf(false)

    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) }
    fun selectTab(i: Int) {
        if (tab == i) stack.clear()
        tab = i
        stack.clear()
    }
}

class MainActivity : ComponentActivity() {
    private var lastRefresh = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent { EartideTheme { Root() } }
        runFeedTest(intent?.getStringExtra("feedtest"))
        // Poddkatalogen hämtas när appen öppnas och sedan varannan minut medan den syns,
        // så nya poddar från admin dyker upp för alla
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                while (true) {
                    EartideApp.catalog.load()
                    com.danielape.eartide.Sources.refresh()
                    kotlinx.coroutines.delay(120_000)
                }
            }
        }
    }

    /** Används av testet på GitHub: hämtar flera flöden och skriver resultatet i loggen */
    private fun runFeedTest(list: String?) {
        if (list.isNullOrBlank()) return
        lifecycleScope.launch {
            for (url in list.split("|")) {
                val t0 = System.currentTimeMillis()
                try {
                    val r = com.danielape.eartide.FeedParser.fetch(url)
                    android.util.Log.i("FeedTest", "OK ${System.currentTimeMillis() - t0}ms | ${r.podcast.title} | ${r.episodes.size} avsnitt | bild=${r.podcast.artworkUrl != null} | $url")
                } catch (e: Exception) {
                    android.util.Log.i("FeedTest", "FEL ${System.currentTimeMillis() - t0}ms | ${e.message} | $url")
                }
            }
            android.util.Log.i("FeedTest", "KLART")
        }
    }

    override fun onStart() {
        super.onStart()
        val now = System.currentTimeMillis()
        EartideApp.catalog.checkAdminAsync()
        if (now - lastRefresh > 5 * 60_000) {
            lastRefresh = now
            EartideApp.library.refreshAllAsync()
        }
    }
}

/** Hur hög flikraden + miniaspelaren är, så att listor kan scrolla in bakom dem men sluta ovanför */
val LocalDockHeight = androidx.compose.runtime.staticCompositionLocalOf { 0.dp }

@Composable
fun Root() {
    val prefs = EartideApp.prefs
    val player = EartideApp.player
    FollowCoverColors()

    BackHandler(enabled = Nav.nowPlaying || Nav.stack.isNotEmpty() || Nav.tab != 0) {
        when {
            Nav.nowPlaying -> Nav.nowPlaying = false
            Nav.stack.isNotEmpty() -> Nav.pop()
            else -> Nav.tab = 0
        }
    }

    // Flikraden och miniaspelaren ligger ovanpå innehållet, med en mjuk övertoning upptill
    var dockHeight by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val density = LocalDensity.current
    val fade = 0.dp

    Box(Modifier.fillMaxSize().background(W.bg)) {
        Box(Modifier.fillMaxSize()) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDockHeight provides with(density) { (dockHeight.toDp() - fade).coerceAtLeast(0.dp) }) {
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = Nav.stack.toList(),
                    transitionSpec = {
                        // Som på iPhone: nya sidan glider in från höger, den gamla glider lite åt vänster och mörknar
                        val ease = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)
                        if (targetState.size >= initialState.size) {
                            (slideInHorizontally(tween(380, easing = ease)) { it } + fadeIn(tween(150)))
                                .togetherWith(slideOutHorizontally(tween(380, easing = ease)) { -it / 4 } + fadeOut(tween(380), targetAlpha = 0.6f))
                                .apply { targetContentZIndex = 1f }
                        } else {
                            (slideInHorizontally(tween(340, easing = ease)) { -it / 4 } + fadeIn(tween(340), initialAlpha = 0.6f))
                                .togetherWith(slideOutHorizontally(tween(340, easing = ease)) { it })
                                .apply { targetContentZIndex = -1f }
                        }
                    },
                    label = "nav",
                ) { stack ->
                    // Ogenomskinlig bakgrund så att sidorna inte syns igenom varandra under övergången
                    Box(Modifier.fillMaxSize().background(W.bg)) {
                    when (val r = stack.lastOrNull()) {
                        null -> AnimatedContent(
                            targetState = Nav.tab,
                            transitionSpec = {
                                // Flikbyte: nya fliken glider in en bit från det håll man trycker åt och tonar in
                                val dir = if (targetState > initialState) 1 else -1
                                val ease = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)
                                (slideInHorizontally(tween(320, easing = ease)) { dir * it / 10 } + fadeIn(tween(240, delayMillis = 40)))
                                    .togetherWith(slideOutHorizontally(tween(260, easing = ease)) { -dir * it / 14 } + fadeOut(tween(140)))
                            },
                            label = "tab",
                        ) { t ->
                            when (t) {
                                0 -> HomeScreen()
                                1 -> ExploreScreen()
                                2 -> ExploreScreen(books = true)
                                else -> LibraryScreen()
                            }
                        }
                        is Route.Pod -> PodcastScreen(r.podcast)
                        is Route.Ep -> EpisodeScreen(r.episode)
                        Route.Settings -> SettingsScreen()
                        Route.Login -> LoginScreen()
                        Route.Admin -> AdminScreen()
                        Route.AdminAdd -> AdminAddScreen()
                        is Route.AdminEdit -> AdminEditScreen(r.podcast)
                        Route.AdminMessage -> AnnouncementScreen()
                        Route.AdminUsers -> AdminUsersScreen()
                        Route.Downloads -> DownloadsScreen()
                        is Route.Category -> CategoryScreen(r.name, r.books, r.lang, r.chart)
                        is Route.Discover -> DiscoverScreen(r.books)
                        is Route.AppSettings -> AppSettingsScreen()
                        is Route.AdminOrder -> AdminOrderScreen(r.books)
                        is Route.AdminStats -> AdminStatsScreen()
                        is Route.AdminTrash -> AdminTrashScreen()
                        is Route.Appearance -> AppearanceScreen()
                        is Route.Sources -> SourcesScreen()
                        is Route.About -> AboutScreen()
                        is Route.Info -> InfoScreen(r.kind)
                        is Route.LibPage -> LibraryPage(r.kind)
                    }
                    }
                }
            }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { dockHeight = it.height },
            ) {
                AnimatedVisibility(
                    visible = player.current != null,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    MiniPlayer()
                }
                // Som Spotify: ingen övertoning, flikraden har en jämn mörk bakgrund
                Box(Modifier.fillMaxWidth().background(W.bar)) { BottomBar() }
            }
        }

        AnimatedVisibility(
            visible = Nav.nowPlaying && player.current != null,
            enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 380f)) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(280, easing = CubicBezierEasing(0.4f, 0f, 1f, 1f))) { it },
        ) {
            NowPlayingScreen()
        }

        Toast()

        AnimatedVisibility(visible = !prefs.onboarded, enter = fadeIn(), exit = fadeOut(tween(300))) {
            OnboardingScreen()
        }

        // Uppstartsanimationen visas en gång per kallstart, ovanpå allt
        if (!Nav.splashDone) {
            SplashScreen { Nav.splashDone = true }
        }
    }
}

/**
 * Flikrad längst ner som i Spotify: halvgenomskinlig med övertoning upptill (bakgrunden ritas av
 * behållaren), ikoner utan ringar. Fliken man är på visas i guld. Följer systemets navigeringsfält,
 * så den passar både gester och de tre knapparna.
 */
@Composable
private fun BottomBar() {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().height(60.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabItem(Icons.Rounded.Home, Icons.Outlined.Home, "Home", 0)
        TabItem(Icons.Rounded.Podcasts, Icons.Outlined.Podcasts, "Podcasts", 1)
        TabItem(Icons.Rounded.AutoStories, Icons.Outlined.AutoStories, "Audiobooks", 2)
        TabItem(Icons.Rounded.LibraryBooks, Icons.Outlined.LibraryBooks, "Library", 3)
    }
}

@Composable
private fun RowScope.TabItem(icon: ImageVector, iconOff: ImageVector, label: String, index: Int) {
    val selected = Nav.tab == index
    val color by androidx.compose.animation.animateColorAsState(if (selected) W.accent else Color(0xFFB4B4BA), tween(220), label = "tab")
    Column(
        Modifier.weight(1f).fillMaxHeight()
            .pressable(haptic = true) { Nav.selectTab(index) }
            .semantics { this.selected = selected; role = androidx.compose.ui.semantics.Role.Tab },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(if (selected) icon else iconOff, null, tint = color, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(3.dp))
        // Fast textstorlek så att stor systemtext inte spräcker raden
        Text(label, fontSize = with(LocalDensity.current) { 11.dp.toSp() }, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** Miniaspelaren ovanför flikraden, som i Spotify: bred ruta med omslag, titel och en tunn tidslinje i botten */
@Composable
private fun MiniPlayer() {
    val player = EartideApp.player
    val e = player.current ?: return
    val fraction = if (player.duration > 0) (player.position / player.duration).toFloat().coerceIn(0f, 1f) else 0f
    Box(
        Modifier.fillMaxWidth().background(W.mini)
            .clickable { Nav.nowPlaying = true },
    ) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 9.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(e.artworkUrl, 42.dp, 9.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(e.podcastTitle, fontSize = 13.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(44.dp).pressable(haptic = true) { player.skip(EartideApp.prefs.skipForward) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Forward30, "Framåt", tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Box(Modifier.size(44.dp).pressable(haptic = true) { player.toggle() }, contentAlignment = Alignment.Center) {
                if (player.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                else Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (player.isPlaying) "Pausa" else "Spela",
                    tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
        // Tidslinje längst ner i rutan
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)
            .background(Color.White.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(W.accent))
        }
    }
}

@Composable
private fun Toast() {
    val msg = EartideApp.message
    LaunchedEffect(msg) {
        if (msg != null) {
            delay(2200)
            EartideApp.message = null
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = msg != null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            Text(
                msg ?: "",
                fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF232328))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}
