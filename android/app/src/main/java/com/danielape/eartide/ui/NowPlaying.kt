package com.danielape.eartide.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import com.danielape.eartide.Episode
import com.danielape.eartide.shortEpisodeTitle
import com.danielape.eartide.shortDuration
import com.danielape.eartide.episodeLabel
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.EartideApp
import com.danielape.eartide.clock
import coil.imageLoader
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

fun rateText(r: Float) = (if (r % 1f == 0f) r.toInt().toString() else r.toString()) + "×"

/** Spelaren i helskärm, likadan som på iPhone. Dra nedåt för att stänga. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen() {
    val player = EartideApp.player
    val lib = EartideApp.library
    val prefs = EartideApp.prefs
    val e = player.current ?: return
    val context = LocalContext.current
    val density = LocalDensity.current

    var scrub by remember { mutableFloatStateOf(-1f) }
    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }

    // Kapitel för ljudböcker: hämta flödet om det inte redan finns
    val pod = lib.subscriptions.firstOrNull { it.feedUrl == e.podcastFeed } ?: EartideApp.catalog.everything.firstOrNull { it.feedUrl == e.podcastFeed }
    LaunchedEffect(e.podcastFeed) {
        if (lib.episodesByFeed[e.podcastFeed] == null && pod != null) lib.refresh(pod)
    }
    val chapters = if (pod?.isAudiobook == true) lib.episodesByFeed[e.podcastFeed]?.reversed() ?: emptyList() else emptyList()
    val chapterIndex = chapters.indexOfFirst { it.id == e.id }
    val next: Pair<Episode, String>? = lib.queue.firstOrNull()?.let { it to "Härnäst i kön" }
        ?: chapters.getOrNull(chapterIndex + 1)?.takeIf { chapterIndex >= 0 }?.let { it to "Nästa kapitel" }

    // Omslagets färg tonar bakgrunden
    var tint by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(e.artworkUrl) { tint = coverPalette(context, e.artworkUrl)?.top }
    val bgTint by animateColorAsState(tint ?: Color(0xFF232328), label = "tint")
    var dragY by remember { mutableFloatStateOf(0f) }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(player.sleepEnd) {
        while (player.sleepEnd != null) { now = System.currentTimeMillis(); delay(1000) }
    }

    val artScale by animateFloatAsState(if (player.isPlaying) 1f else 0.92f, spring(dampingRatio = 0.72f, stiffness = 300f), label = "art")
    val dur = player.duration
    val shown = if (scrub >= 0) scrub.toDouble() else player.position
    val total = maxOf(dur, shown, 1.0)

    Box(
        Modifier.fillMaxSize()
            .offset { IntOffset(0, dragY.roundToInt()) }
            .background(Color.Black)
            .blockTouches()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        if (dragY > with(density) { 140.dp.toPx() }) { Nav.nowPlaying = false }
                        dragY = 0f
                    },
                    onDragCancel = { dragY = 0f },
                ) { change, amount ->
                    if (amount.y > 0 || dragY > 0) { dragY = (dragY + amount.y).coerceAtLeast(0f); change.consume() }
                }
            },
    ) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to bgTint, 0.7f to androidx.compose.ui.graphics.lerp(bgTint, Color.Black, 0.82f), 1f to Color.Black)))

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Översta raden: stäng och var det spelas från
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { Nav.nowPlaying = false }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Stäng spelaren", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (player.isCasting) {
                        Text(player.castDevice ?: "Chromecast", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = W.accent, maxLines = 1)
                    } else {
                        Text("Now playing", fontSize = 12.sp, color = Color.White.copy(alpha = 0.65f))
                    }
                    Text(e.podcastTitle, fontSize = 14.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable {
                            if (pod != null) { Nav.nowPlaying = false; Nav.push(Route.Pod(pod)) }
                        })
                }
                Spacer(Modifier.width(44.dp))
            }

            // Stort omslag
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth - 40.dp, maxHeight - 16.dp, 400.dp)
                Box(Modifier.graphicsLayer { scaleX = artScale; scaleY = artScale }) { Artwork(e.artworkUrl, side, 34.dp) }
            }

            Column(Modifier.padding(horizontal = 28.dp)) {
                // Titel och podd till vänster, spara och meny till höger
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(e.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500, velocity = 28.dp))
                        androidx.compose.material3.Text(e.podcastTitle, fontSize = 19.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { if (pod != null) { Nav.nowPlaying = false; Nav.push(Route.Pod(pod)) } })
                    }
                    val saved = lib.isSaved(e)
                    val heart by animateFloatAsState(if (saved) 1.15f else 1f, label = "heart")
                    IconButton(onClick = { lib.toggleSaved(e) }) {
                        Icon(if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (saved) "Sparad" else "Spara",
                            tint = if (saved) W.accent else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(26.dp).scale(heart))
                    }
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { EpisodeMenu(e, color = Color.White.copy(alpha = 0.85f)) }
                }
                // Kapitel för ljudböcker
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    if (chapterIndex >= 0) {
                        Chip(Icons.AutoMirrored.Rounded.List, tr("Kapitel ${chapterIndex + 1} av ${chapters.size}")) { showChapters = true }
                        Spacer(Modifier.width(8.dp))
                    }
                }
                // Rak tidslinje
                Spacer(Modifier.height(10.dp))
                Scrubber(
                    value = minOf(shown, total), total = total,
                    onChanged = { v -> player.isScrubbing = true; scrub = v.toFloat() },
                    onEnded = { v -> scrub = -1f; player.seek(v); player.isScrubbing = false },
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(clock(shown), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.weight(1f))
                    Text("-" + clock(maxOf(0.0, dur - shown)), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                }
                // Bakåt, spela, framåt – utan ringar
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    SkipButton(prefs.skipBack, back = true) { player.skip(-prefs.skipBack) }
                    Box(Modifier.size(78.dp).clip(CircleShape).background(Color.White).pressable(haptic = true) { player.toggle() }, contentAlignment = Alignment.Center) {
                        if (player.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.size(34.dp), color = Color.Black, strokeWidth = 3.dp)
                        else Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (player.isPlaying) "Pausa" else "Spela",
                            tint = Color.Black, modifier = Modifier.size(44.dp))
                    }
                    SkipButton(prefs.skipForward, back = false) { player.skip(prefs.skipForward) }
                }
            }

            // Nästa avsnitt i kön eller nästa kapitel
            if (next != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 6.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
                        .pressable { if (lib.queue.firstOrNull()?.id == next.first.id) showQueue = true else player.play(next.first) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(next.first.artworkUrl, 30.dp, 6.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(next.second, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = W.accent)
                        androidx.compose.material3.Text(next.first.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.5f))
                }
            }

            // Nedersta raden: bara ikoner
            Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 12.dp, bottom = 12.dp).clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                val fast = kotlin.math.abs(prefs.rate - 1f) > 0.01f
                BarIcon("Hastighet", onClick = { showSpeed = true }) {
                    Text(rateText(prefs.rate), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = if (fast) W.accent else Color.White.copy(alpha = 0.85f))
                }
                val sleepActive = player.sleepEnd != null || player.sleepAtEpisodeEnd
                BarIcon("Sovtimer", onClick = { showSleep = true }) {
                    val end = player.sleepEnd
                    if (end != null) Text(clock(maxOf(0L, end - now) / 1000.0), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = W.accent, maxLines = 1)
                    else Icon(Icons.Rounded.Bedtime, null, tint = if (sleepActive) W.accent else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(26.dp))
                }
                if (castAvailable(context)) {
                    BarIcon("Chromecast", onClick = { showCast = true }) {
                        Icon(if (player.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast, null,
                            tint = if (player.isCasting) W.accent else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(26.dp))
                    }
                }
                BarIcon("Kö", onClick = { showQueue = true }) {
                    Box {
                        Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
                        if (lib.queue.isNotEmpty()) {
                            androidx.compose.material3.Text("${lib.queue.size}", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = W.onAccent,
                                modifier = Modifier.offset(x = 16.dp, y = (-6).dp).clip(CircleShape).background(W.accent).padding(horizontal = 5.dp))
                        }
                    }
                }
            }
        }
    }

    if (showSpeed) {
        ModalBottomSheet(onDismissRequest = { showSpeed = false }, containerColor = W.card) { SpeedSheet() }
    }
    if (showSleep) {
        ModalBottomSheet(onDismissRequest = { showSleep = false }, containerColor = W.card) { SleepSheet(now) { showSleep = false } }
    }
    if (showChapters) {
        ModalBottomSheet(onDismissRequest = { showChapters = false }, containerColor = W.card) {
            ChapterSheet(chapters, e.id) { showChapters = false }
        }
    }
    if (showCast) {
        ModalBottomSheet(onDismissRequest = { showCast = false }, containerColor = W.card) { CastSheet { showCast = false } }
    }
    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }, containerColor = W.card) {
            Text("Härnäst", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            val q = lib.queue.toList()
            if (q.isEmpty()) {
                Text("Kön är tom. Lägg till avsnitt via •••-menyn.", color = W.secondary, modifier = Modifier.padding(20.dp).padding(bottom = 32.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                    items(q, key = { it.id }) { qe ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            CompactEpisodeRow(qe, Modifier.weight(1f).clickable { player.play(qe); showQueue = false })
                            IconButton(onClick = { lib.dequeue(qe) }) { Icon(Icons.Rounded.Close, "Ta bort", tint = W.secondary) }
                        }
                    }
                }
            }
        }
    }
}

/** Tidslinje: dra eller tryck för att hoppa */
@Composable
private fun Scrubber(value: Double, total: Double, onChanged: (Double) -> Unit, onEnded: (Double) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var last by remember { mutableFloatStateOf(0f) }
    val h by animateDpAsState(if (dragging) 7.dp else 4.dp, label = "bar")
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(30.dp)
            .pointerInput(total) {
                detectTapGestures { o -> onEnded((o.x / size.width).coerceIn(0f, 1f) * total) }
            }
            .pointerInput(total) {
                detectDragGestures(
                    onDragStart = { o -> dragging = true; last = (o.x / size.width).coerceIn(0f, 1f); onChanged(last * total) },
                    onDragEnd = { dragging = false; onEnded(last * total) },
                    onDragCancel = { dragging = false; onEnded(last * total) },
                ) { change, _ ->
                    change.consume()
                    last = (change.position.x / size.width).coerceIn(0f, 1f)
                    onChanged(last * total)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val f = if (total > 0) (value / total).toFloat().coerceIn(0f, 1f) else 0f
        val knob = if (dragging) 18.dp else 12.dp
        Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
        Box(Modifier.width(maxOf(h, maxWidth * f)).height(h).clip(CircleShape).background(Color.White))
        Box(Modifier.offset(x = (maxWidth * f - knob / 2).coerceIn(0.dp, maxWidth - knob)).size(knob).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun SkipButton(seconds: Int, back: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(70.dp).clip(CircleShape).pressable(haptic = true, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Replay, if (back) "Bakåt $seconds sekunder" else "Framåt $seconds sekunder", tint = Color.White,
            modifier = Modifier.size(50.dp).graphicsLayer { if (!back) scaleX = -1f })
        Text("$seconds", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Ikon i nedersta raden, utan ring och text */
@Composable
private fun BarIcon(desc: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(56.dp, 44.dp).clip(RoundedCornerShape(12.dp)).pressable(haptic = true, onClick = onClick)
            .semantics { contentDescription = tr(desc) },
        contentAlignment = Alignment.Center,
    ) { content() }
}


@Composable
fun OptionDialog(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = W.card2,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { i, label ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(i) }.padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, modifier = Modifier.weight(1f), fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (i == selected) W.accent else Color.White)
                        if (i == selected) Box(Modifier.size(8.dp).clip(CircleShape).background(W.accent))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Stäng", color = W.accent) } },
    )
}

/** Omslagets medelfärg, lite mättad, så bakgrunden får poddens egen ton */
internal suspend fun artTint(context: android.content.Context, url: String?): Color? {
    if (url.isNullOrBlank()) return null
    val req = coil.request.ImageRequest.Builder(context).data(smallArtworkUrl(url, 160)).size(64).allowHardware(false).build()
    val result = context.imageLoader.execute(req) as? coil.request.SuccessResult ?: return null
    val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
    val px = android.graphics.Bitmap.createScaledBitmap(bmp, 1, 1, true).getPixel(0, 0)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(px, hsv)
    val s = if (hsv[1] < 0.08f) hsv[1] else maxOf(hsv[1] * 1.35f, 0.4f).coerceAtMost(0.85f)
    val v = hsv[2].coerceIn(0.38f, 0.62f)
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], s, v)))
}

/** Finns Chromecast på telefonen (Google Play-tjänster)? */
@Composable
private fun castAvailable(context: android.content.Context): Boolean =
    remember { com.danielape.eartide.Cast.context(context) != null }

/** Liten rundad knapp under titeln (kapitel, om avsnittet) */
@Composable
private fun Chip(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).pressable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        androidx.compose.material3.Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** Hastighet: reglage och snabbval */
@Composable
private fun SpeedSheet() {
    val player = EartideApp.player
    val rate = EartideApp.prefs.rate
    fun set(r: Float) = player.setRate(((r * 20f).roundToInt() / 20f).coerceIn(0.5f, 3f))
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetTitle("Hastighet och ljud")
        Text(rateText(rate), fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = W.accent, modifier = Modifier.padding(vertical = 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallCircleIcon(Icons.Rounded.Remove, "Långsammare", size = 40, background = Color.White.copy(alpha = 0.1f)) { set(rate - 0.05f) }
            Slider(
                value = rate, onValueChange = { set(it) }, valueRange = 0.5f..3f,
                colors = SliderDefaults.colors(thumbColor = W.accent, activeTrackColor = W.accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            SmallCircleIcon(Icons.Rounded.Add, "Snabbare", size = 40, background = Color.White.copy(alpha = 0.1f)) { set(rate + 0.05f) }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.8f, 1f, 1.2f, 1.5f, 1.75f, 2f).forEach { r ->
                val on = kotlin.math.abs(rate - r) < 0.01f
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (on) W.accent else Color.White.copy(alpha = 0.1f))
                        .pressable(haptic = true) { player.setRate(r) }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(rateText(r), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) W.bg else Color.White, maxLines = 1)
                }
            }
        }
        // Ljudet: hoppa över tystnad och röstförstärkning
        val prefs = EartideApp.prefs
        Column(Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))) {
            AudioToggle("Hoppa över tystnad", "Pauser i avsnittet hoppas över", prefs.skipSilence) { prefs.updateSkipSilence(it) }
            Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.08f)))
            AudioToggle("Röstförstärkning", "Tydligare röster och jämnare ljud", prefs.voiceBoost) { prefs.updateVoiceBoost(it) }
        }
    }
}

@Composable
private fun AudioToggle(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 13.sp, color = W.secondary)
        }
        androidx.compose.material3.Switch(
            checked = checked, onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White,
                uncheckedTrackColor = W.card2, uncheckedBorderColor = W.card2),
        )
    }
}

/** Sovtimer: tydliga val och nedräkning medan den är på */
@Composable
private fun SleepSheet(now: Long, onClose: () -> Unit) {
    val player = EartideApp.player
    val end = player.sleepEnd
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SheetTitle("Sovtimer")
        Column(Modifier.height(84.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            when {
                end != null -> {
                    Text(clock(maxOf(0L, end - now) / 1000.0), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = W.accent)
                    Text("Ljudet stängs av när tiden är slut", fontSize = 13.sp, color = W.secondary)
                }
                player.sleepAtEpisodeEnd -> {
                    Icon(Icons.Rounded.Bedtime, null, tint = W.accent, modifier = Modifier.size(34.dp))
                    Text("Stannar när avsnittet tar slut", fontSize = 13.sp, color = W.secondary)
                }
                else -> {
                    Icon(Icons.Rounded.Bedtime, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(34.dp))
                    Text("Välj när ljudet ska stängas av", fontSize = 13.sp, color = W.secondary)
                }
            }
        }
        val options: List<Pair<String, () -> Unit>> = listOf(5, 10, 15, 30, 45, 60, 90).map { m ->
            "$m min" to { player.setSleep(m); onClose() }
        } + ("Avsnittets slut" to { player.setSleepAtEpisodeEnd(); onClose() })
        options.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { i, (label, action) ->
                    val on = label == "Avsnittets slut" && player.sleepAtEpisodeEnd
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) W.accent else Color.White.copy(alpha = 0.1f))
                            .pressable(haptic = true, onClick = action).padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) W.bg else Color.White,
                            textAlign = TextAlign.Center, maxLines = 2, lineHeight = 15.sp)
                    }
                }
            }
        }
        if (end != null || player.sleepAtEpisodeEnd) {
            Box(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(CircleShape).background(Color(0x33FF453A))
                    .pressable { player.setSleep(null) }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Stäng av sovtimern", fontWeight = FontWeight.Bold, color = Color(0xFFFF453A)) }
        }
    }
}

/** Ljudbokens kapitel: tryck för att hoppa till ett kapitel */
@Composable
private fun ChapterSheet(chapters: List<Episode>, current: String, onClose: () -> Unit) {
    val player = EartideApp.player
    val lib = EartideApp.library
    val start = maxOf(0, chapters.indexOfFirst { it.id == current } - 3)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    SheetTitle("Kapitel")
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp), state = state) {
        itemsIndexed(chapters, key = { _, ch -> ch.id }) { i, ch ->
            val on = ch.id == current
            Row(
                Modifier.fillMaxWidth().clickable { player.play(ch); onClose() }.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Text("${i + 1}", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = if (on) W.accent else W.secondary, textAlign = TextAlign.End, modifier = Modifier.width(30.dp))
                Spacer(Modifier.width(12.dp))
                androidx.compose.material3.Text(shortEpisodeTitle(ch.title, ch.podcastTitle), fontSize = 15.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    color = if (on) W.accent else if (lib.isPlayed(ch)) W.secondary else Color.White, modifier = Modifier.weight(1f))
                when {
                    on -> Icon(Icons.Rounded.GraphicEq, null, tint = W.accent, modifier = Modifier.size(20.dp))
                    lib.isPlayed(ch) -> Icon(Icons.Rounded.Check, null, tint = W.secondary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}


/** Chromecast: visar enheterna på samma wifi. Tryck på en för att spela där. */
@Composable
private fun CastSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val cast = remember { com.danielape.eartide.Cast.context(context) }
    val router = remember { androidx.mediarouter.media.MediaRouter.getInstance(context) }
    val selector = remember { cast?.mergedSelector ?: androidx.mediarouter.media.MediaRouteSelector.EMPTY }
    var routes by remember { mutableStateOf(listOf<androidx.mediarouter.media.MediaRouter.RouteInfo>()) }
    var selectedId by remember { mutableStateOf(router.selectedRoute.id) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        fun update() {
            routes = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
            selectedId = router.selectedRoute.id
        }
        val cb = object : androidx.mediarouter.media.MediaRouter.Callback() {
            override fun onRouteAdded(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo) = update()
            override fun onRouteRemoved(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo) = update()
            override fun onRouteChanged(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo) = update()
            override fun onRouteSelected(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo, reason: Int) = update()
            override fun onRouteUnselected(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo, reason: Int) = update()
        }
        router.addCallback(selector, cb, androidx.mediarouter.media.MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        update()
        onDispose { router.removeCallback(cb) }
    }
    val player = EartideApp.player
    Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        SheetTitle("Spela på")
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clickable {
                if (player.isCasting) cast?.sessionManager?.endCurrentSession(true)
                onClose()
            }.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.GraphicEq, null, tint = if (!player.isCasting) W.accent else Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text("Den här telefonen", fontSize = 16.sp, fontWeight = if (!player.isCasting) FontWeight.Bold else FontWeight.Normal,
                color = if (!player.isCasting) W.accent else Color.White, modifier = Modifier.weight(1f))
            if (!player.isCasting) Icon(Icons.Rounded.Check, null, tint = W.accent)
        }
        routes.forEach { route ->
            val on = route.id == selectedId && player.isCasting
            Row(
                Modifier.fillMaxWidth().clickable {
                    if (!on) route.select()
                    onClose()
                }.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (on) Icons.Rounded.CastConnected else Icons.Rounded.Cast, null, tint = if (on) W.accent else Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                androidx.compose.material3.Text(route.name, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    color = if (on) W.accent else Color.White, modifier = Modifier.weight(1f))
                if (on) Icon(Icons.Rounded.Check, null, tint = W.accent)
            }
        }
        if (routes.isEmpty()) {
            Text("Letar efter Chromecast-enheter på ditt wifi …", fontSize = 13.sp, color = W.secondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
        }
    }
}
