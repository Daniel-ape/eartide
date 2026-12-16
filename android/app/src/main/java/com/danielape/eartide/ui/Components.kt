package com.danielape.eartide.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.AutoStories
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.danielape.eartide.Episode
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp
import com.danielape.eartide.episodeLabel
import com.danielape.eartide.shortDuration
import com.danielape.eartide.shortEpisodeTitle

/** Krymper lite vid tryck, som knapparna på iPhone */
@Composable
fun Modifier.pressable(enabled: Boolean = true, haptic: Boolean = false, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.7f, stiffness = 700f), label = "press")
    val h = LocalHapticFeedback.current
    return this
        .scale(s)
        .clickable(interactionSource = source, indication = null, enabled = enabled) {
            if (haptic) h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

@Composable
fun Artwork(url: String?, size: Dp, corner: Dp = 10.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(corner))
            .background(W.card2),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.GraphicEq, null, tint = W.secondary.copy(alpha = 0.6f), modifier = Modifier.size(size * 0.3f))
        if (url != null) {
            val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.toPx() }
            SmartImage(url, px, Modifier.fillMaxSize())
        }
    }
}

/**
 * Laddar ett omslag snabbt: först en förminskad kopia via bildtjänsten wsrv.nl (ca 30 kB i stället
 * för flera MB), och originalbilden om tjänsten inte svarar. Storlekarna avrundas till några få steg
 * så samma bild återanvänds mellan skärmarna.
 */
@Composable
fun SmartImage(url: String, px: Float, modifier: Modifier = Modifier) {
    var useOriginal by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    val want = px * 0.85f
    val bucket = if (want <= 160f) 160 else if (want <= 400f) 400 else 800
    val model = if (useOriginal) url else smallArtworkUrl(url, bucket)
    AsyncImage(
        model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
            .data(model).size(bucket).memoryCacheKey("$url#$bucket")
            // Visa en mindre storlek som redan finns i minnet medan rätt storlek laddas
            .placeholderMemoryCacheKey(if (bucket == 160) null else "$url#160").build(),
        contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.background(W.card),
        onError = { if (!useOriginal) useOriginal = true },
    )
}

fun smallArtworkUrl(url: String, bucket: Int): String {
    val u = url.trim().let { if (it.startsWith("//")) "https:$it" else it }
    return "https://wsrv.nl/?url=" + java.net.URLEncoder.encode(u, "UTF-8") + "&w=$bucket&h=$bucket&fit=cover&output=jpg&q=78"
}

/** Suddig och mörkad omslagsbild som bakgrund */
@Composable
fun BlurredArtwork(url: String?, modifier: Modifier = Modifier, dim: Float = 0.55f) {
    // clipToBounds: suddigheten får inte rinna ut utanför rutan
    Box(modifier.clipToBounds().background(W.card)) {
        if (url != null) {
            SmartImage(url, 200f, Modifier.fillMaxSize().scale(1.3f)
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(40.dp) else Modifier))
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (Build.VERSION.SDK_INT >= 31) dim else 0.75f)))
    }
}

@Composable
fun SectionHeader(title: String, actionTitle: String? = null, kind: String? = null, action: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, modifier = Modifier.weight(1f))
        if (actionTitle != null && action != null) {
            Text(actionTitle, color = W.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.pressable(onClick = action))
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Filterknapp: vit när den är vald, som på iPhone */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(CircleShape)
            .background(if (selected) Color.White else W.card2)
            .pressable(onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) W.bg else Color.White.copy(alpha = 0.85f))
    }
}

/** Segmentväljare som iPhones */
@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp)).background(W.card2).padding(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp))
                    .background(if (i == selected) Color(0xFF33333A) else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 13.sp, fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
fun AccentButton(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    enabled: Boolean = true, loading: Boolean = false, onClick: () -> Unit,
) {
    Row(
        modifier.height(50.dp).clip(CircleShape)
            .background(if (enabled) SolidColor(W.accent) else SolidColor(W.card2))
            .pressable(enabled = enabled && !loading, haptic = true, onClick = onClick)
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = W.onAccent, strokeWidth = 2.dp)
        } else {
            if (icon != null) {
                Icon(icon, null, tint = if (enabled) W.onAccent else W.secondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (enabled) W.onAccent else W.secondary)
        }
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Color.White, onClick: () -> Unit) {
    Row(
        modifier.height(36.dp).clip(CircleShape).background(W.card2).pressable(onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontWeight = FontWeight.SemiBold, color = color, fontSize = 15.sp)
    }
}

/** Tid kvar eller längd, som i iPhone-appen */
fun remainingLabel(e: Episode): String {
    val lib = EartideApp.library
    val p = EartideApp.player
    val isCurrent = p.current?.id == e.id
    if (lib.isPlayed(e) && !isCurrent) return tr("Spelad")
    val pos = if (isCurrent) p.position else lib.position(e)
    val total = if (isCurrent && p.duration > 0) p.duration else e.duration ?: 0.0
    if (total <= 0) return ""
    return if (pos > 10) "${shortDuration(maxOf(0.0, total - pos))} ${tr("kvar")}" else shortDuration(total)
}

/** Rund spelknapp med förloppsring */
@Composable
fun RoundPlayButton(e: Episode, size: Dp = 40.dp, white: Boolean = false) {
    val player = EartideApp.player
    val lib = EartideApp.library
    val isCurrent = player.current?.id == e.id
    val playing = isCurrent && player.isPlaying
    val played = lib.isPlayed(e)
    val total = if (isCurrent && player.duration > 0) player.duration else e.duration ?: 0.0
    val pos = if (isCurrent) player.position else lib.position(e)
    val fraction = if (total > 0 && pos > 15) (pos / total).toFloat().coerceIn(0f, 1f) else 0f
    val bounce = remember { androidx.compose.animation.core.Animatable(1f) }
    val wasPlaying = remember { booleanArrayOf(playing) }
    LaunchedEffect(playing) {
        // Bara när man trycker, inte när raden visas första gången
        if (wasPlaying[0] == playing) return@LaunchedEffect
        wasPlaying[0] = playing
        bounce.snapTo(0.7f)
        bounce.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 600f))
    }
    Box(
        Modifier.size(size).clip(CircleShape)
            .then(
                when {
                    white -> Modifier.background(Color.White)
                    playing -> Modifier.background(W.accent)
                    played -> Modifier.border(1.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    else -> Modifier.background(W.card2)
                },
            )
            .pressable(haptic = true) { if (isCurrent) player.toggle() else player.play(e) },
        contentAlignment = Alignment.Center,
    ) {
        if (!white && !playing && fraction > 0f) {
            Canvas(Modifier.fillMaxSize().padding(1.5.dp)) {
                drawArc(Color.White.copy(alpha = 0.14f), 0f, 360f, false, style = Stroke(3.dp.toPx()))
                drawArc(W.accent, -90f, 360f * fraction, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Icon(
            when { played && !isCurrent -> Icons.Rounded.Check; playing -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
            if (playing) "Pausa" else "Spela",
            tint = when { white -> W.bg; played -> W.secondary; playing -> W.onAccent; else -> Color.White },
            // Liten studs när man trycker spela/pausa
            modifier = Modifier.size(size * 0.5f).graphicsLayer { val k = bounce.value; scaleX = k; scaleY = k },
        )
    }
}

/** Tre små staplar som studsar vid avsnittet som spelas (står still när det är pausat) */
@Composable
fun PlayingBars(animating: Boolean, color: Color = W.accent) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "bars")
    val phases = listOf(0, 1, 2).map { i ->
        t.animateFloat(0.3f, 1f, androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(380 + i * 130, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse,
            androidx.compose.animation.core.StartOffset(i * 120)), label = "b$i")
    }
    val still = listOf(0.45f, 0.8f, 0.6f)
    Row(Modifier.size(13.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 0..2) {
            val h = if (animating) phases[i].value else still[i]
            Box(Modifier.width(3.dp).fillMaxHeight(h).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

/** Nedladdning vid ett avsnitt: en ring som fylls medan det laddas ner, sedan en bock som poppar fram */
@Composable
fun DownloadIndicator(e: Episode) {
    val lib = EartideApp.library
    val progress = lib.downloadProgress[e.id]
    val done = lib.isDownloaded(e)
    androidx.compose.animation.AnimatedContent(
        when { progress != null -> 1; done -> 2; else -> 0 },
        transitionSpec = {
            (androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(0.5f, 500f), initialScale = 0.4f) +
                androidx.compose.animation.fadeIn()) togetherWith androidx.compose.animation.fadeOut()
        },
        label = "dl",
    ) { state ->
        when (state) {
            1 -> {
                val f by androidx.compose.animation.core.animateFloatAsState(maxOf(0.04f, lib.downloadProgress[e.id] ?: 1f), label = "f")
                Box(Modifier.padding(horizontal = 4.dp).size(19.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, style = Stroke(2.5.dp.toPx()))
                        drawArc(W.accent, -90f, 360f * f, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                    }
                    Icon(Icons.Rounded.ArrowDownward, "Laddar ner", tint = W.accent, modifier = Modifier.size(10.dp))
                }
            }
            2 -> Icon(Icons.Rounded.CheckCircle, "Nedladdad", tint = W.accent, modifier = Modifier.padding(horizontal = 4.dp).size(18.dp))
            else -> Spacer(Modifier.size(0.dp))
        }
    }
}

/** Avsnittsrad som i iPhone-appen: datum · tid, titel, podd */
@Composable
fun EpisodeRow(e: Episode, showArtwork: Boolean = true, chapter: Int? = null, highlight: List<String> = emptyList(), onOpen: () -> Unit) {
    val lib = EartideApp.library
    val played = lib.isPlayed(e)
    if (chapter != null) { ChapterRow(e, chapter, highlight, onOpen); return }
    Row(
        Modifier.fillMaxWidth().appear().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showArtwork) {
            Artwork(e.artworkUrl, 54.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
        }
        val meta = listOf(episodeLabel(e.pubDate), remainingLabel(e)).filter { it.isNotEmpty() }.joinToString(" · ")
        if (!showArtwork) {
            // I en podds lista: bara titeln, och datum och längd under (ingen beskrivning)
            Column(Modifier.weight(1f)) {
                Text(highlightedTitle(shortEpisodeTitle(e.title, e.podcastTitle), highlight), fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (played) W.secondary else Color.White, lineHeight = 20.sp)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                    if (EartideApp.player.current?.id == e.id) { PlayingBars(EartideApp.player.isPlaying); Spacer(Modifier.width(6.dp)) }
                    if (lib.isNew(e)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(W.accent))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(meta, fontSize = 12.sp, color = W.secondary, maxLines = 1)
                }
            }
        } else
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (EartideApp.player.current?.id == e.id) { PlayingBars(EartideApp.player.isPlaying); Spacer(Modifier.width(6.dp)) }
                Text(meta, fontSize = 12.sp, color = W.secondary, maxLines = 1)
                if (lib.isNew(e)) {
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(W.accent))
                }
            }
            Text(
                highlightedTitle(shortEpisodeTitle(e.title, e.podcastTitle), highlight), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (played) W.secondary else Color.White, lineHeight = 19.sp,
            )
            if (showArtwork) {
                Text(e.podcastTitle, fontSize = 12.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (!e.summary.isNullOrBlank()) {
                Text(e.summary, fontSize = 13.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp))
            }
        }
        DownloadIndicator(e)
        EpisodeMenu(e)
        RoundPlayButton(e)
    }
}

/** Titeln med sökorden markerade i guld */
fun highlightedTitle(title: String, toks: List<String>): androidx.compose.ui.text.AnnotatedString {
    val folded = com.danielape.eartide.EpisodeSearch.fold(title)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(title)
        if (folded.length != title.length) return@buildAnnotatedString
        for (t in toks) {
            var from = 0
            while (true) {
                val i = folded.indexOf(t, from)
                if (i < 0 || t.isEmpty()) break
                addStyle(androidx.compose.ui.text.SpanStyle(color = W.accent), i, i + t.length)
                from = i + t.length
            }
        }
    }
}

/** Kompakt rad för ett kapitel i en ljudbok: nummer, titel och längd */
@Composable
private fun ChapterRow(e: Episode, n: Int, highlight: List<String>, onOpen: () -> Unit) {
    val lib = EartideApp.library
    val isCurrent = EartideApp.player.current?.id == e.id
    val played = lib.isPlayed(e) && !isCurrent
    Row(
        Modifier.fillMaxWidth().appear().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) {
            if (isCurrent) PlayingBars(EartideApp.player.isPlaying)
            else Text("$n", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = W.secondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(highlightedTitle(shortEpisodeTitle(e.title, e.podcastTitle), highlight), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = if (played) W.secondary else if (isCurrent) W.accent else Color.White)
            val left = remainingLabel(e)
            if (left.isNotEmpty()) Text(left, fontSize = 12.sp, color = W.secondary, maxLines = 1)
        }
        DownloadIndicator(e)
        EpisodeMenu(e)
        RoundPlayButton(e, size = 36.dp)
    }
}

@Composable
fun CompactEpisodeRow(e: Episode, modifier: Modifier = Modifier) {
    Row(modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(e.artworkUrl, 48.dp, 9.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(e.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(e.podcastTitle, fontSize = 12.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Poddruta med omslag, titel och upphovsman */
@Composable
fun PodcastTile(p: Podcast, size: Dp = 152.dp, badge: String? = null, onClick: () -> Unit) {
    Column(Modifier.width(size).appear().pressable(onClick = onClick)) {
        Box {
            Artwork(p.artworkUrl, size, 18.dp)
            if (p.hidden) {
                // Privat: syns bara för admin
                Icon(Icons.Rounded.Lock, null, tint = Color.White,
                    modifier = Modifier.padding(7.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f)).padding(5.dp).size(14.dp))
            } else if (badge != null) {
                Text(
                    badge, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = W.onAccent,
                    modifier = Modifier.padding(8.dp).clip(CircleShape).background(W.accent).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Text(p.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp))
        if (p.author.isNotBlank()) {
            Text(p.author, fontSize = 12.sp, color = W.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun EpisodeMenu(e: Episode, color: Color = W.secondary, extra: List<Pair<String, () -> Unit>> = emptyList()) {
    var open by remember { mutableStateOf(false) }
    val lib = EartideApp.library
    val context = LocalContext.current
    Box {
        Box(Modifier.size(40.dp).clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreHoriz, "Fler val", tint = color)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = W.card2) {
            val items = buildList<Pair<String, () -> Unit>> {
                add("Om avsnittet" to { Nav.push(Route.Ep(e)) })
                add("Spela härnäst" to { lib.playNext(e); EartideApp.toast("Spelas härnäst") })
                add("Lägg sist i kön" to { lib.enqueue(e); EartideApp.toast("Tillagd i kön") })
                add((if (lib.isSaved(e)) "Ta bort från sparade" else "Spara avsnitt") to { lib.toggleSaved(e) })
                when {
                    lib.isDownloaded(e) -> add("Ta bort nedladdning" to { lib.deleteDownload(e) })
                    lib.downloading[e.id] == true -> Unit
                    else -> add("Ladda ner" to { lib.download(e); EartideApp.toast("Laddar ner…") })
                }
                add((if (lib.isPlayed(e)) "Markera som ospelad" else "Markera som spelad") to { lib.setPlayed(e, !lib.isPlayed(e)) })
                add("Dela" to { share(context, e) })
                addAll(extra)
            }
            items.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
        }
    }
}

fun share(context: android.content.Context, e: Episode) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, "${e.title} – ${e.podcastTitle}\n${e.audioUrl}")
    }
    context.startActivity(android.content.Intent.createChooser(send, "Dela avsnitt"))
}

@Composable
fun DownloadIcon(e: Episode, tint: Color = W.secondary) {
    val lib = EartideApp.library
    when {
        lib.downloading[e.id] == true -> CircularProgressIndicator(Modifier.size(20.dp), color = W.accent, strokeWidth = 2.dp)
        lib.isDownloaded(e) -> Icon(Icons.Rounded.DownloadDone, "Nedladdat", tint = W.accent)
        else -> Icon(Icons.Rounded.Download, "Ladda ner", tint = tint)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = W.accent, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(6.dp))
        Text(text, color = W.secondary, fontSize = 15.sp, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            action()
        }
    }
}

/** Rund profilbild med första bokstaven i guld */
@Composable
fun ProfileAvatar(size: Dp = 40.dp, onClick: (() -> Unit)? = null) {
    val name = EartideApp.prefs.name
    val letter = name.trim().firstOrNull()?.uppercase() ?: ""
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(W.accent2, W.deep)))
            .then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (letter.isNotEmpty()) {
            Text(letter, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.42f).sp, color = W.onAccent)
        } else {
            Icon(Icons.Rounded.Person, null, tint = W.onAccent, modifier = Modifier.size(size * 0.5f))
        }
    }
}


/**
 * Tonar in och glider upp när något visas första gången (som på iPhone). Varje rad animeras bara
 * en gång, även om man scrollar bort och tillbaka.
 */
/** Raderna visas direkt (ingen intoning), så inget ser tomt ut medan man scrollar */
fun Modifier.appear(): Modifier = this

/** Trycker man på ett avsnitt spelas det (om det inte redan är igång) och spelaren glider upp nerifrån */
fun playAndOpen(e: Episode) {
    val player = EartideApp.player
    if (player.current?.id != e.id) player.play(e)
    Nav.nowPlaying = true
}

/** Märkning bredvid rubrikerna på Hem: "podcast" eller "audiobook" */
@Composable
fun KindTag(kind: String) {
    val book = kind == "audiobook"
    val c = if (book) Color(0xFF8CC7F2) else W.accent
    Row(
        Modifier.clip(CircleShape).background(c.copy(alpha = 0.15f)).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (book) Icons.Rounded.AutoStories else Icons.Rounded.Mic, null, tint = c, modifier = Modifier.size(11.dp))
        Spacer(Modifier.width(4.dp))
        Text(if (book) "Ljudbok" else "Podcast", color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** Liten märkning med språket (SV, EN, FI) på omslagen */
@Composable
fun LangBadge(code: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(
        code.uppercase(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
        modifier = modifier.clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 5.dp, vertical = 2.dp),
    )
}


/**
 * Rader med poddar (eller ljudböcker) sorterade efter språk: "Poddar på finska" osv.
 * Appens eget språk visas först.
 */
fun androidx.compose.foundation.lazy.LazyListScope.languageRows(
    list: List<com.danielape.eartide.Podcast>, books: Boolean = false, keyPrefix: String, limit: Int = 15,
) {
    val names = mapOf("sv" to "svenska", "fi" to "finska", "en" to "engelska")
    val order = listOf(I18n.lang) + listOf("fi", "sv", "en").filter { it != I18n.lang }
    val grouped = list.groupBy { it.languageCode }
    for (code in order) {
        val pods = grouped[code] ?: continue
        if (pods.size < 2) continue
        val name = names[code] ?: continue
        item(key = keyPrefix + "lh" + code) {
            val title = if (books) "Audiobooks in $name" else "Podcasts in $name"
            SectionHeader(title, actionTitle = "Visa alla", kind = if (books) "audiobook" else "podcast") { Nav.push(Route.Category(title, books, code)) }
        }
        item(key = keyPrefix + "lr" + code) {
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(pods.take(limit), key = { keyPrefix + code + it.feedUrl }) { p -> PodcastTile(p) { Nav.push(Route.Pod(p)) } }
            }
        }
    }
}
