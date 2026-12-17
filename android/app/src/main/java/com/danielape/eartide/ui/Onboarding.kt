package com.danielape.eartide.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Categories
import com.danielape.eartide.EartideApp
import com.danielape.eartide.Podcast
import com.danielape.eartide.TopCharts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

private val soft = Color(0xFFC4C4CA)

/** Lets the user pick an OPML file from another podcast app and follows everything in it */
@Composable
fun rememberOpmlImport(onDone: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val data = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            val n = data?.let { EartideApp.library.importOpml(it) } ?: 0
            EartideApp.toast(when (n) { 0 -> "No new podcasts in that file"; 1 -> "You now follow 1 more podcast"; else -> "You now follow $n more podcasts" })
            if (n > 0) onDone()
        }
    }
    return { pick.launch(arrayOf("*/*")) }
}

/** Shown the first time the app is opened: welcome, topics, and shows to follow */
@Composable
fun OnboardingScreen() {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val topics = remember { mutableStateListOf<String>() }
    val picked = remember { mutableStateListOf<Podcast>() }
    LaunchedEffect(Unit) { TopCharts.refresh() }
    fun finish(follow: Boolean) {
        if (follow) picked.reversed().forEach { if (!EartideApp.library.isSubscribed(it.feedUrl)) EartideApp.library.toggleSubscription(it) }
        EartideApp.prefs.updateOnboarded(true)
    }
    BackHandler(enabled = step > 0) { step-- }
    Box(Modifier.fillMaxSize().background(Color.Black).blockTouches()) {
        AnimatedContent(
            step, label = "step",
            transitionSpec = {
                val d = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(320)) { it / 5 * d } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(320)) { -it / 5 * d } + fadeOut(tween(160)))
            },
        ) { s ->
            when (s) {
                0 -> Welcome(onStart = { step = 1 }, onImport = rememberOpmlImport { finish(false) })
                1 -> PickTopics(topics, onBack = { step = 0 }, onSkip = { finish(false) }) { step = 2 }
                else -> PickShows(topics, picked, onBack = { step = 1 }, onSkip = { finish(false) }) { finish(true) }
            }
        }
    }
}

@Composable
private fun PinkButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().height(56.dp).clip(CircleShape).background(Themes.black.accent).pressable(haptic = true, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Themes.black.onAccent)
    }
}

@Composable
private fun Welcome(onStart: () -> Unit, onImport: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        TideOfCovers()
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.38f to Color.Transparent, 0.58f to Color.Black)))
        Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).navigationBarsPadding().padding(start = 26.dp, end = 26.dp, bottom = 12.dp)) {
            Text("Welcome to Eartide", fontSize = 42.sp, lineHeight = 44.sp, letterSpacing = (-1.4).sp, fontWeight = FontWeight.Bold)
            Text("Follow shows you like and always pick up where you left off. No account needed.", fontSize = 17.sp, lineHeight = 25.sp, color = soft,
                modifier = Modifier.padding(top = 14.dp, bottom = 30.dp))
            PinkButton("Get started", onClick = onStart)
            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(52.dp).clip(CircleShape).pressable(onClick = onImport), contentAlignment = Alignment.Center) {
                Text("Import from another app", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Covers from the top charts, lying on three waves as in the logo. They roll in once. */
@Composable
private fun TideOfCovers() {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(1500, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) }
    val covers = TopCharts.suggestions(TopCharts.topics.map { it.first }.toSet()).mapNotNull { it.artworkUrl }
    val colors = listOf(0xFFB5352A, 0xFF5B3FD0, 0xFFFFD23F, 0xFF0F4A47, 0xFFF7B5C8, 0xFFF26A36, 0xFF1C7C4A, 0xFF2B2F3B, 0xFFBFE3C0, 0xFF3D7BC9, 0xFFDDE8C4, 0xFFA9CBE0)
    BoxWithConstraints(Modifier.fillMaxWidth().statusBarsPadding().semantics { contentDescription = "" }) {
        val width = maxWidth.value
        val size = if (width > 600) 150f else 122f
        val gap = size * 0.107f
        val amp = size * 0.13f
        val length = size * 3.03f
        for (row in 0 until 3) {
            val count = ((width + size) / (size + gap)).toInt() + 2
            for (i in 0 until count) {
                val x = -size * 0.62f + row * size * 0.3f + i * (size + gap)
                val phase = (x + size / 2) / length * 2 * PI + row * 0.9
                val y = amp + amp * sin(phase).toFloat() + row * size * 1.23f
                val turn = Math.toDegrees(atan(amp * 2 * PI / length * cos(phase))).toFloat() * 0.62f
                val n = row * 5 + i
                val from = if (row == 1) -150f else 150f
                Box(
                    Modifier.offset(x.dp, y.dp).graphicsLayer { rotationZ = turn; translationX = (1 - enter.value) * from.dp.toPx(); alpha = enter.value }
                        .size(size.dp).clip(RoundedCornerShape((size * 0.2f).dp)).background(Color(colors[n % colors.size])),
                ) { covers.getOrNull(if (covers.isEmpty()) 0 else n % covers.size)?.let { SmartImage(it, 300f, Modifier.fillMaxSize()) } }
            }
        }
    }
}

@Composable
private fun StepBar(step: Int, onBack: () -> Unit, onSkip: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallCircleIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", size = 44, background = Themes.black.card2, onClick = onBack)
        Spacer(Modifier.width(16.dp))
        WaveLine(step / 2f, Modifier.weight(1f).semantics { contentDescription = "Step $step of 2" }, color = Themes.black.accent, rest = Color(0xFF2C2C32),
            amplitude = 4.dp, wavelength = 24.dp, stroke = 4.5.dp)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.height(48.dp).pressable(onClick = onSkip).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text("Skip", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = soft)
        }
    }
}

@Composable
private fun Title(title: String, text: String) {
    Text(title, fontSize = 34.sp, lineHeight = 37.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
    Text(text, fontSize = 16.sp, lineHeight = 23.sp, color = soft, modifier = Modifier.padding(top = 10.dp, bottom = 18.dp))
}

@Composable
private fun Page(button: String, onButton: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.fillMaxSize().widthIn(max = 620.dp), contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 6.dp, bottom = 110.dp), content = content)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.36f to Color.Black))
            .padding(start = 22.dp, end = 22.dp, top = 36.dp, bottom = 16.dp), contentAlignment = Alignment.Center) { PinkButton(button, Modifier.widthIn(max = 576.dp), onButton) }
    }
}

@Composable
private fun PickTopics(on: MutableList<String>, onBack: () -> Unit, onSkip: () -> Unit, onNext: () -> Unit) {
    val used = HashSet<String>()
    val cards = TopCharts.topics.map { (name, _) ->
        name to TopCharts.inTopic(name).firstOrNull { it.artworkUrl != null && used.add(it.artworkUrl) }?.artworkUrl
    }
    Page("Continue", onNext) {
        item { StepBar(1, onBack, onSkip) }
        item { Title("What do you like to listen to?", "Pick as many as you want.") }
        items(cards.chunked(2)) { row ->
            Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (name, art) -> TopicCard(name, art, name in on, Modifier.weight(1f)) { if (!on.remove(name)) on.add(name) } }
            }
        }
    }
}

@Composable
private fun TopicCard(name: String, art: String?, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.height(108.dp).semantics { selected = on }.clip(shape).background(Themes.black.card2).pressable(haptic = true, onClick = onClick)) {
        if (art != null) SmartImage(art, 400f, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.8f)))))
        Text(name, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 12.dp))
        if (on) {
            Box(Modifier.fillMaxSize().border(3.dp, Themes.black.accent, shape))
            Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(30.dp).clip(CircleShape).background(Themes.black.accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, tint = Themes.black.onAccent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun PickShows(topics: List<String>, picked: MutableList<Podcast>, onBack: () -> Unit, onSkip: () -> Unit, onDone: () -> Unit) {
    val shows = TopCharts.suggestions(topics.toSet())
    val label = when (picked.size) { 0 -> "Start without following"; 1 -> "Start with 1 show"; else -> "Start with ${picked.size} shows" }
    Page(label, onDone) {
        item { StepBar(2, onBack, onSkip) }
        item {
            Title("Follow a few shows", when {
                shows.isEmpty() -> "The charts could not be loaded. You can find shows later under Podcasts."
                topics.isEmpty() -> "Popular right now."
                else -> "Popular right now in the topics you picked."
            })
        }
        items(shows, key = { it.feedUrl }) { p ->
            val on = picked.any { it.feedUrl == p.feedUrl }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(p.artworkUrl, 68.dp, 15.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.title, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(Categories.name(p.category)?.let { tr(it) } ?: p.author, fontSize = 14.sp, color = Themes.black.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.widthIn(min = 100.dp).height(44.dp).clip(CircleShape).background(if (on) Themes.black.card2 else Color.White)
                        .pressable(haptic = true) { if (!picked.removeAll { it.feedUrl == p.feedUrl }) picked.add(p) }.padding(horizontal = 14.dp)
                        .semantics { contentDescription = if (on) "Following ${p.title}" else "Follow ${p.title}" },
                    contentAlignment = Alignment.Center,
                ) { Text(if (on) "Following" else "Follow", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (on) Themes.black.accent else Color.Black) }
            }
        }
    }
}
