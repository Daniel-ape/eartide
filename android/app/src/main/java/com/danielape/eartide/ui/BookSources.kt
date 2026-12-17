package com.danielape.eartide.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Podcast
import com.danielape.eartide.Source
import com.danielape.eartide.Sources

/** Which of your sources have the whole book. Shown for titles that were found by a source without the sound. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BookSources(p: Podcast) {
    val sources = Sources.copySources(p.feedUrl)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (sources.isEmpty()) Text("None of your sources can look for the whole book. Add one that has the audio, for example LibriVox.", color = W.secondary, fontSize = 15.sp, lineHeight = 21.sp)
        sources.forEach { s -> key(s.url) { SourceAnswer(s, p) } }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Add a source", icon = Icons.Rounded.Add) { Nav.push(Route.Sources) }
            Sources.page(p.feedUrl)?.let { page ->
                val host = runCatching { java.net.URL(page).host.removePrefix("www.") }.getOrDefault("the web")
                val uri = LocalUriHandler.current
                GhostButton("Open on $host") { runCatching { uri.openUri(page) } }
            }
        }
    }
}

@Composable
private fun SourceAnswer(s: Source, p: Podcast) {
    var found by remember { mutableStateOf<List<Sources.Copy>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(p.feedUrl, s.updatedAt, attempt) {
        found = null
        failed = null
        try { found = Sources.copies(s, p) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            failed = if (e is com.danielape.eartide.HttpException) "The service answered with an error (${e.status})." else if (e is com.danielape.eartide.SourceException) e.message else "The service did not answer."
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(s.parsed.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val copies = found
            when {
                failed != null -> Text("No answer", color = W.secondary, fontSize = 14.sp)
                copies == null -> CircularProgressIndicator(Modifier.size(16.dp), color = W.accent, strokeWidth = 2.dp)
                copies.isEmpty() -> Text("Not available", color = W.secondary, fontSize = 14.sp)
                else -> Text("${copies.size} found", color = W.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        failed?.let {
            Text(it, color = W.secondary, fontSize = 14.sp)
            GhostButton("Try again") { attempt++ }
        }
        found.orEmpty().forEach { c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(W.card).border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), RoundedCornerShape(18.dp))
                    .pressable { Nav.push(Route.Pod(c.podcast)) }.padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Artwork(c.podcast.artworkUrl ?: p.artworkUrl, 48.dp, 10.dp)
                Column(Modifier.weight(1f)) {
                    Text(c.podcast.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(c.podcast.author, "${c.score}% match").filter { it.isNotBlank() }.joinToString(", "), color = W.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = W.secondary)
            }
        }
    }
}
