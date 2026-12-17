package com.danielape.eartide.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Categories
import com.danielape.eartide.EartideApp
import com.danielape.eartide.Episode
import com.danielape.eartide.Podcast
import com.danielape.eartide.shortDuration

/** The logo: an E made of sound waves, drawn in a 100 x 100 box */
@Composable
fun EartideMark(color: Color, size: Dp, modifier: Modifier = Modifier, drawn: () -> Float = { 1f }) {
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 100f
        val whole = Path().apply {
            moveTo(24f, 22f); lineTo(24f, 78f)
            moveTo(24f, 22f); relativeCubicTo(9f, -9f, 17f, -9f, 26f, 0f); relativeCubicTo(9f, 9f, 17f, 9f, 26f, 0f)
            moveTo(24f, 50f); relativeCubicTo(7f, -8f, 14f, -8f, 21f, 0f); relativeCubicTo(7f, 8f, 14f, 8f, 19f, 1f)
            moveTo(24f, 78f); relativeCubicTo(9f, -9f, 17f, -9f, 26f, 0f); relativeCubicTo(9f, 9f, 17f, 9f, 26f, 0f)
        }
        // The stem is drawn first and then the three waves, one after the other
        val done = drawn()
        val p = if (done >= 1f) whole else Path().also { out ->
            val measure = android.graphics.PathMeasure(whole.asAndroidPath(), false)
            var i = 0
            do {
                val part = ((done - i * 0.12f) / 0.64f).coerceIn(0f, 1f)
                if (part > 0f) measure.getSegment(0f, measure.length * part, out.asAndroidPath(), true)
                i++
            } while (measure.nextContour())
        }
        if (done > 0f) scale(k, k, pivot = Offset.Zero) {
            drawPath(p, color, style = Stroke(width = 11.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The app icon as a picture */
@Composable
fun EartideIcon(size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.225f)).background(Themes.black.accent), contentAlignment = Alignment.Center) {
        EartideMark(Themes.black.onAccent, size * 0.66f)
    }
}

/** The tide line: what you have heard is a wave, what is left is still water */
@Composable
fun WaveLine(
    fraction: Float, modifier: Modifier = Modifier, color: Color = W.accent, rest: Color = Color.White.copy(alpha = 0.2f),
    amplitude: Dp = 2.8.dp, wavelength: Dp = 18.dp, stroke: Dp = 3.6.dp, knob: Dp = 0.dp,
) {
    Canvas(modifier.fillMaxWidth().height(maxOf(amplitude * 2 + stroke, knob) + 2.dp)) {
        val a = amplitude.toPx()
        val w = stroke.toPx()
        val y = size.height / 2
        val start = w / 2
        val end = (size.width * fraction.coerceIn(0f, 1f)).coerceIn(start, size.width - w / 2)
        if (end < size.width - w / 2) drawLine(rest, Offset(end, y), Offset(size.width - w / 2, y), w, StrokeCap.Round)
        val path = Path().apply { moveTo(start, y) }
        val len = wavelength.toPx()
        var x = start
        while (x < end) {
            // The wave gets calm just before the place where you are
            val calm = minOf(1f, (end - x) / (len * 0.6f))
            path.lineTo(x, y + a * calm * kotlin.math.sin((x - start) / len * 2 * Math.PI).toFloat())
            x += 2f
        }
        path.lineTo(end, y)
        if (fraction > 0f) drawPath(path, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (knob > 0.dp) drawCircle(color, knob.toPx() / 2, Offset(end.coerceIn(knob.toPx() / 2, size.width - knob.toPx() / 2), y))
    }
}

@Composable
fun PlayedBar(fraction: Float, modifier: Modifier = Modifier) = WaveLine(fraction, modifier)

fun playedFraction(e: Episode): Float {
    val player = EartideApp.player
    val current = player.current?.id == e.id
    val total = if (current && player.duration > 0) player.duration else e.duration ?: 0.0
    val pos = if (current) player.position else EartideApp.library.position(e)
    return if (total > 0) (pos / total).toFloat().coerceIn(0f, 1f) else 0f
}

/** Your podcasts: small cards in two columns */
@Composable
fun YourPodcasts(pods: List<Podcast>) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        pods.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { p -> PodcastPill(p, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PodcastPill(p: Podcast, modifier: Modifier) {
    val n = EartideApp.library.newCount(p.feedUrl)
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.height(60.dp).clip(shape).background(W.card).border(1.dp, W.line, shape)
            .pressable { Nav.push(Route.Pod(p)) }.padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(p.artworkUrl, 44.dp, 11.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(p.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (n) { 0 -> "Nothing new"; 1 -> "1 new episode"; else -> "$n new episodes" },
                fontSize = 12.sp, color = if (n > 0) W.accent else W.secondary, maxLines = 1,
            )
        }
    }
}

/** Finds an unplayed episode from the podcasts you follow that fits in the time you have */
fun pickEpisode(minutes: Int): Episode? {
    val lib = EartideApp.library
    val target = minutes * 60.0
    val fits = lib.subscriptions.toList().filter { !it.isAudiobook }
        .flatMap { (lib.episodesByFeed[it.feedUrl] ?: emptyList()).take(40) }
        .filter { !lib.isPlayed(it) && it.id != EartideApp.player.current?.id }
        .mapNotNull { e -> e.duration?.let { d -> e to d - lib.position(e) } }
        .filter { it.second > 60.0 && it.second <= target * 1.03 }
    val close = fits.filter { it.second >= target * 0.6 }
    val pool = if (close.isNotEmpty()) close.sortedByDescending { it.first.pubDate ?: 0L }.take(12)
    else fits.sortedByDescending { it.second }.take(4)
    return pool.randomOrNull()?.first
}

/** How long do you have? Pick a time and an episode that fits starts playing */
@Composable
fun PickCard() {
    val prefs = EartideApp.prefs
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp).fillMaxWidth().clip(shape).background(W.mini).border(1.dp, W.line, shape).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WaveSign(W.accent)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("How long do you have?", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Get an episode you can finish", fontSize = 14.sp, color = W.secondary, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour").forEach { (m, label) ->
                val on = prefs.pickMinutes == m
                Box(
                    Modifier.weight(1f).height(44.dp).clip(CircleShape).background(if (on) W.accent else W.card2)
                        .pressable(haptic = true) {
                            prefs.updatePickMinutes(m)
                            val e = pickEpisode(m)
                            if (e == null) EartideApp.toast("No unplayed episode fits in $label") else playAndOpen(e)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (on) W.onAccent else Color.White)
                }
            }
        }
    }
}

@Composable
private fun WaveSign(color: Color) {
    Canvas(Modifier.size(44.dp)) {
        val u = size.width / 44f
        drawCircle(color, 4f * u, Offset(11f * u, 22f * u))
        listOf(12f, 20f, 28f).forEach { r ->
            drawArc(
                color, -42f, 84f, false, topLeft = Offset((11f - r) * u, (22f - r) * u),
                size = androidx.compose.ui.geometry.Size(2 * r * u, 2 * r * u), style = Stroke(2.5f * u, cap = StrokeCap.Round),
            )
        }
    }
}

/** What you were listening to, in the colors of its cover. One tap continues. */
@Composable
fun HeroCard(e: Episode, modifier: Modifier = Modifier) {
    val cover = rememberCoverPalette(e.artworkUrl)
    val top = cover?.top ?: W.card2
    Column(
        modifier.clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(listOf(lerp(top, Color.White, 0.10f), lerp(top, Color.Black, 0.42f))))
            .pressable { playAndOpen(e) }.padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(e.artworkUrl, 92.dp, 19.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(e.title, fontSize = 19.sp, lineHeight = 23.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(e.podcastTitle, fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                WaveLine(playedFraction(e), color = cover?.accent ?: Color.White, rest = Color.White.copy(alpha = 0.26f), amplitude = 4.dp, wavelength = 24.dp, stroke = 4.5.dp)
                Text(remainingLabel(e), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.88f), modifier = Modifier.padding(top = 5.dp))
            }
            Spacer(Modifier.width(14.dp))
            Box(
                Modifier.size(54.dp).clip(CircleShape).background(Color.White).pressable(haptic = true) { playAndOpen(e) }
                    .semantics { contentDescription = "Continue ${e.title}" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(32.dp)) }
        }
    }
}

/** An episode as a big cover with its title below */
@Composable
fun EpisodeTile(e: Episode) {
    Column(Modifier.width(152.dp).pressable { playAndOpen(e) }) {
        Artwork(e.artworkUrl, 152.dp, 18.dp)
        Text(e.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        Text(listOfNotNull(e.podcastTitle, e.duration?.let { shortDuration(it) }).joinToString(", "), fontSize = 13.sp, color = W.secondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Browse: the biggest categories as picture tiles in two columns */
fun LazyListScope.categoryTiles(all: List<Podcast>, books: Boolean) {
    val groups = LinkedHashMap<String, MutableList<Podcast>>()
    all.forEach { p -> Categories.name(p.category)?.let { groups.getOrPut(it) { mutableListOf() }.add(p) } }
    val used = HashSet<String>()
    val cards = groups.entries.sortedByDescending { it.value.size }.map { (name, list) ->
        val pick = list.firstOrNull { it.featured && it.feedUrl !in used } ?: list.firstOrNull { it.feedUrl !in used } ?: list[0]
        used.add(pick.feedUrl)
        name to pick.artworkUrl
    }
    if (cards.isEmpty()) return
    item(key = "browse") {
        if (cards.size > 8) SectionHeader("Browse", "Visa alla") { Nav.push(Route.Discover(books)) } else SectionHeader("Browse")
    }
    cards.take(8).chunked(2).forEachIndexed { i, row ->
        item(key = "tiles$i") {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (name, art) ->
                    Box(Modifier.weight(1f)) { DiscoverCard(name, art) { Nav.push(Route.Category(name, books)) } }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The audiobook you are listening to, at the top of Audiobooks */
fun LazyListScope.bookToContinue(e: Episode?) {
    if (e == null) return
    item(key = "continue-book") {
        val shape = RoundedCornerShape(28.dp)
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp).fillMaxWidth().clip(shape).background(W.mini).border(1.dp, W.line, shape).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(e.artworkUrl, 116.dp, 18.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(e.podcastTitle, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(e.title, fontSize = 14.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                PlayedBar(playedFraction(e), Modifier.padding(vertical = 9.dp))
                Row(
                    Modifier.height(44.dp).clip(CircleShape).background(Color.White).pressable(haptic = true) { playAndOpen(e) }.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resume", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        }
    }
}
