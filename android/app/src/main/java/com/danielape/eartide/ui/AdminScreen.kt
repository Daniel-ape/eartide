package com.danielape.eartide.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.Categories
import com.danielape.eartide.Podcast
import com.danielape.eartide.EartideApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DangerRed = Color(0xFFD9443B)

/** Adminpanelen: översikt, snabbval, utvalda poddar, meddelande, admins och alla poddar (som på iPhone) */
@Composable
fun AdminScreen() {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var confirmBulk by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var foundBooks by remember { mutableStateOf<List<Podcast>>(emptyList()) }
    var checking by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var broken by remember { mutableStateOf<List<Podcast>>(emptyList()) }
    var bulkOpen by remember { mutableStateOf(false) }
    var catOpen by remember { mutableStateOf(false) }
    var langOpen by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    fun bulk(text: String, change: (Podcast) -> Podcast) {
        val list = catalog.all.filter { it.feedUrl in selected }
        working = true
        scope.launch {
            try {
                catalog.updateMany(list, change)
                EartideApp.toast("$text: ${list.size} st.")
                selected.clear(); selecting = false
            } catch (e: Exception) { message = e.message } finally { working = false }
        }
    }

    LaunchedEffect(Unit) { catalog.loadAnnouncement() }

    // Importen läggs in som dolda: syns bara för admin
    var importPrivate by remember { mutableStateOf(false) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val data = try {
                withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            } catch (_: Exception) { null }
            if (data == null) { message = "Kunde inte öppna filen."; return@launch }
            importing = 0 to 0
            try {
                val r = catalog.importOpml(data, asBook = AdminMode.books, privateOnly = importPrivate) { d, t -> importing = d to t }
                message = if (r.total == 0) "Hittade inga poddar i filen. Kontrollera att det är en OPML-fil." else buildString {
                    append(tr("${r.added} nya poddar lades till."))
                    if (r.existed > 0) append("\n" + tr("${r.existed} fanns redan i Eartide."))
                    if (r.failed.isNotEmpty()) {
                        append("\n" + tr("${r.failed.size} gick inte att läsa:") + " " + r.failed.take(5).joinToString(", "))
                        if (r.failed.size > 5) append(" " + tr("m.fl."))
                    }
                }
            } catch (e: Exception) {
                message = "Importen misslyckades: ${e.message}"
            } finally {
                importing = null
            }
        }
    }

    if (!catalog.isAdmin) {
        Column(Modifier.fillMaxSize()) {
            BackBar("Admin")
            EmptyState(Icons.Rounded.Lock, "Inte inloggad", "Logga in som admin för att hantera poddarna.") {
                AccentButton("Logga in") { Nav.pop(); Nav.push(Route.Login) }
            }
        }
        return
    }

    val books = AdminMode.books
    val noun = if (books) "ljudböcker" else "poddar"
    val all = if (books) catalog.adminAudiobooks else catalog.adminPodcasts
    val featured = all.filter { it.featured }
    val q = query.trim().lowercase()
    val filtered = if (q.isEmpty()) all else all.filter { it.title.lowercase().contains(q) || it.author.lowercase().contains(q) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp + LocalDockHeight.current)) {
            item { BackBar("Adminpanel") }

            // Podcast eller ljudböcker
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(W.card2).padding(3.dp),
                ) {
                    listOf(false to "Podcast", true to "Ljudböcker").forEach { (b, label) ->
                        Box(
                            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(9.dp))
                                .background(if (books == b) W.accent else Color.Transparent)
                                .clickable { AdminMode.books = b; selecting = false; selected.clear(); query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                                color = if (books == b) W.bg else Color.White)
                        }
                    }
                }
            }

            // Översikt
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)).background(W.card).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(W.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = W.accent, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${all.size} $noun", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("${featured.size} utvalda · ${catalog.adminEmail}", color = W.secondary, fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Snabbval
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminTile(Icons.Rounded.Add, "Lägg till RSS", Modifier.weight(1f), gold = true) { Nav.push(Route.AdminAdd) }
                        AdminTile(Icons.Rounded.UploadFile, if (importing == null) "Importera OPML" else "Importerar…", Modifier.weight(1f)) {
                            if (importing == null) { importPrivate = false; picker.launch(arrayOf("*/*")) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminTile(Icons.Rounded.Lock, "Importera privata", Modifier.weight(1f)) {
                            if (importing == null) { importPrivate = true; picker.launch(arrayOf("*/*")) }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminTile(Icons.Rounded.Campaign, if (catalog.announcement?.active == true) "Meddelande (på)" else "Meddelande", Modifier.weight(1f)) {
                            Nav.push(Route.AdminMessage)
                        }
                        AdminTile(Icons.Rounded.Group, "Admins", Modifier.weight(1f)) { Nav.push(Route.AdminUsers) }
                    }
                    if (!books) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminTile(Icons.Rounded.AutoStories, if (scanning == null) "Hitta ljudböcker" else "Letar…", Modifier.weight(1f)) {
                            if (scanning == null) {
                                scanning = 0 to catalog.podcasts.size
                                scope.launch {
                                    val found = catalog.scanForAudiobooks { d, t -> scanning = d to t }
                                    scanning = null
                                    if (found.isEmpty()) message = "Hittade inga ljudböcker bland poddarna." else foundBooks = found
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminTile(Icons.Rounded.Warning, if (checking == null) "Trasiga flöden" else "Kollar…", Modifier.weight(1f)) {
                            if (checking == null) {
                                val list = all
                                checking = 0 to list.size
                                scope.launch {
                                    val found = catalog.findBrokenFeeds(list) { d, t -> checking = d to t }
                                    checking = null
                                    if (found.isEmpty()) message = "Alla ${list.size} flöden fungerar." else broken = found
                                }
                            }
                        }
                        AdminTile(Icons.Rounded.SwapVert, "Ändra ordning", Modifier.weight(1f)) { Nav.push(Route.AdminOrder(books)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminTile(Icons.Rounded.BarChart, "Statistik", Modifier.weight(1f)) { Nav.push(Route.AdminStats) }
                        val trashCount = catalog.trash.size
                        AdminTile(Icons.Rounded.Delete, if (trashCount == 0) "Papperskorg" else "Papperskorg ($trashCount)", Modifier.weight(1f)) { Nav.push(Route.AdminTrash) }
                    }
                    checking?.let { prog ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card).padding(14.dp)) {
                            Text("Kollar flöden: ${prog.first} av ${prog.second}…", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { if (prog.second == 0) 0f else prog.first.toFloat() / prog.second },
                                modifier = Modifier.fillMaxWidth(), color = W.accent, trackColor = Color.White.copy(alpha = 0.12f),
                            )
                        }
                    }
                    scanning?.let { prog ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card).padding(14.dp)) {
                            Text("Letar efter ljudböcker: ${prog.first} av ${prog.second} poddar…", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { if (prog.second == 0) 0f else prog.first.toFloat() / prog.second },
                                modifier = Modifier.fillMaxWidth(), color = W.accent, trackColor = Color.White.copy(alpha = 0.12f),
                            )
                        }
                    }
                    importing?.let { prog ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card).padding(14.dp)) {
                            Text(if (prog.second == 0) "Läser filen…" else "Importerar ${prog.first} av ${prog.second}…",
                                fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { if (prog.second == 0) 0f else prog.first.toFloat() / prog.second },
                                modifier = Modifier.fillMaxWidth(), color = W.accent, trackColor = Color.White.copy(alpha = 0.12f),
                            )
                        }
                    }
                }
            }

            // Utvalda
            item {
                Row(Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Star, null, tint = W.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Utvalda", color = W.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
            item {
                if (featured.isEmpty()) {
                    Text("Tryck på stjärnan vid en podd så visas den överst under Podcast för alla.", color = W.secondary, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card).padding(14.dp))
                } else {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(featured, key = { "f" + it.feedUrl }) { p ->
                            Column(Modifier.width(84.dp).pressable { Nav.push(Route.AdminEdit(p)) }) {
                                Artwork(p.artworkUrl, 84.dp, 10.dp)
                                Text(p.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }

            // Alla poddar
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Alla $noun (${all.size})", color = W.secondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    if (all.isNotEmpty()) {
                        Text(if (selecting) "Avbryt" else "Välj flera", color = W.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            modifier = Modifier.clip(CircleShape).clickable { selecting = !selecting; selected.clear() }
                                .padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(46.dp)
                        .clip(RoundedCornerShape(12.dp)).background(W.card).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = W.secondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Sök i katalogen", color = W.secondary, fontSize = 16.sp)
                        androidx.compose.foundation.text.BasicTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(W.accent), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) Icon(Icons.Rounded.Cancel, "Rensa", tint = W.secondary, modifier = Modifier.size(20.dp).clickable { query = "" })
                }
            }
            if (selecting && filtered.isNotEmpty()) {
                item {
                    val ids = filtered.map { it.feedUrl }
                    val allOn = selected.containsAll(ids)
                    Text(if (allOn) "Avmarkera alla" else "Välj alla ${filtered.size}", color = W.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (allOn) selected.removeAll(ids.toSet()) else selected.addAll(ids.filter { it !in selected })
                        }.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
            if (all.isEmpty()) {
                item {
                    if (books) EmptyState(Icons.Rounded.AutoStories, "Inga ljudböcker än", "Tryck på ”Lägg till ljudbok” eller importera en OPML-fil.")
                    else EmptyState(Icons.Rounded.Podcasts, "Inga poddar än", "Tryck på ”Lägg till podd”.")
                }
            }
            items(filtered, key = { it.feedUrl }) { p ->
                val isOn = p.feedUrl in selected
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (selecting) { if (isOn) selected.remove(p.feedUrl) else selected.add(p.feedUrl) } else Nav.push(Route.AdminEdit(p))
                    }.padding(start = 16.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selecting) {
                        Icon(if (isOn) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (isOn) "Vald" else "Inte vald",
                            tint = if (isOn) W.accent else Color.White.copy(alpha = 0.35f), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                    }
                    Artwork(p.artworkUrl, 48.dp, 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (p.hidden) W.secondary else Color.White)
                        val sub = listOfNotNull(if (p.hidden) "Hidden" else null, p.author.takeIf { it.isNotBlank() }, Categories.name(p.category)?.let { tr(it) }).joinToString(" · ")
                        Text(sub, color = W.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!selecting) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).clickable {
                                scope.launch {
                                    try { catalog.setFeatured(p, !p.featured) } catch (e: Exception) { message = e.message }
                                }
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(if (p.featured) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                if (p.featured) "Ta bort från utvalda" else "Gör utvald",
                                tint = if (p.featured) W.accent else Color.White.copy(alpha = 0.35f))
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.3f))
                    }
                }
            }
            item {
                Text("Tryck på en podd för att ändra namn, kategori eller omslag. Alla användare ser poddarna här.",
                    color = W.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
            item {
                Row(
                    Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card)
                        .clickable { catalog.logout(); Nav.pop(); EartideApp.toast("Utloggad") }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Logout, null, tint = Color(0xFFFF6B60))
                    Spacer(Modifier.width(12.dp))
                    Text("Logga ut som admin", color = Color(0xFFFF6B60), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        AnimatedVisibility(
            visible = selecting && selected.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            Row(Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(W.accent)
                            .clickable(enabled = !working) { bulkOpen = true },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (working) CircularProgressIndicator(color = W.bg, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        else Icon(Icons.Rounded.Tune, null, tint = W.bg, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Ändra ${selected.size}", color = W.bg, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    DropdownMenu(expanded = bulkOpen, onDismissRequest = { bulkOpen = false }, containerColor = W.card2) {
                        DropdownMenuItem(text = { Text("Gör utvalda") }, onClick = { bulkOpen = false; bulk("Utvalda") { it.copy(featured = true) } })
                        DropdownMenuItem(text = { Text("Ta bort från utvalda") }, onClick = { bulkOpen = false; bulk("Inte utvalda") { it.copy(featured = false) } })
                        DropdownMenuItem(text = { Text("Byt kategori…") }, onClick = { bulkOpen = false; catOpen = true })
                        if (books) DropdownMenuItem(text = { Text("Flytta till Podcast") }, onClick = { bulkOpen = false; bulk("Flyttade till Podcast") { it.copy(kind = "podcast") } })
                        else DropdownMenuItem(text = { Text("Flytta till Ljudböcker") }, onClick = { bulkOpen = false; bulk("Flyttade till Ljudböcker") { it.copy(kind = "audiobook") } })
                        DropdownMenuItem(text = { Text("Byt språk…") }, onClick = { bulkOpen = false; langOpen = true })
                        DropdownMenuItem(text = { Text("Dölj") }, onClick = { bulkOpen = false; bulk("Dolda") { it.copy(hidden = true) } })
                        DropdownMenuItem(text = { Text("Visa igen") }, onClick = { bulkOpen = false; bulk("Visas igen") { it.copy(hidden = false) } })
                    }
                    DropdownMenu(expanded = langOpen, onDismissRequest = { langOpen = false }, containerColor = W.card2) {
                        listOf("sv" to "Svenska", "fi" to "Suomi", "en" to "English", null to "Gissa själv").forEach { (code, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { langOpen = false; bulk("Språk") { it.copy(language = code) } })
                        }
                    }
                    DropdownMenu(expanded = catOpen, onDismissRequest = { catOpen = false }, containerColor = W.card2) {
                        CategoryChoices.forEach { c ->
                            DropdownMenuItem(text = { Text(c) }, onClick = { catOpen = false; bulk("Kategori $c") { it.copy(category = c) } })
                        }
                    }
                }
                Row(
                    Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp)).background(DangerRed)
                        .clickable(enabled = !removing) { confirmBulk = true },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (removing) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Icon(Icons.Rounded.Delete, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (removing) "Tar bort…" else "Ta bort ${selected.size}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }

    if (confirmBulk) {
        AlertDialog(
            onDismissRequest = { confirmBulk = false },
            containerColor = W.card2,
            title = { Text(if (selected.size == 1) "Remove 1 show from Eartide?" else "Remove ${selected.size} shows from Eartide?") },
            text = { Text("De flyttas till papperskorgen och syns inte i appen. Du kan återställa dem därifrån.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmBulk = false
                    val pods = catalog.all.filter { it.feedUrl in selected }
                    removing = true
                    scope.launch {
                        try {
                            catalog.removeMany(pods)
                            EartideApp.toast("${pods.size} poddar togs bort")
                            selected.clear(); selecting = false
                        } catch (e: Exception) {
                            message = e.message ?: "Kunde inte ta bort alla"
                        } finally {
                            removing = false
                        }
                    }
                }) { Text("Ta bort", color = Color(0xFFFF6B60)) }
            },
            dismissButton = { TextButton(onClick = { confirmBulk = false }) { Text("Avbryt", color = Color.White) } },
        )
    }

    if (broken.isNotEmpty()) {
        val list = broken
        AlertDialog(
            onDismissRequest = { broken = emptyList() },
            containerColor = W.card2,
            title = { Text("${list.size} trasiga flöden") },
            text = {
                Text("Svarar inte eller saknar avsnitt just nu:\n\n" + list.take(12).joinToString("\n") { it.title } +
                    (if (list.size > 12) "\n…" else "") + "\n\nÄr det tillfälligt är det bättre att dölja än att ta bort.")
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        broken = emptyList()
                        scope.launch {
                            try { catalog.removeMany(list); message = "${list.size} togs bort." } catch (e: Exception) { message = e.message }
                        }
                    }) { Text("Ta bort", color = Color(0xFFFF6B60)) }
                    TextButton(onClick = {
                        broken = emptyList()
                        scope.launch {
                            try { catalog.updateMany(list) { it.copy(hidden = true) }; message = "${list.size} doldes." } catch (e: Exception) { message = e.message }
                        }
                    }) { Text("Dölj", color = W.accent) }
                }
            },
            dismissButton = { TextButton(onClick = { broken = emptyList() }) { Text("Avbryt", color = Color.White) } },
        )
    }

    if (foundBooks.isNotEmpty()) {
        val list = foundBooks
        AlertDialog(
            onDismissRequest = { foundBooks = emptyList() },
            containerColor = W.card2,
            title = { Text("Hittade ${list.size} ${if (list.size == 1) "ljudbok" else "ljudböcker"}") },
            text = { Text(list.take(12).joinToString("\n") { it.title } + if (list.size > 12) "\n…" else "") },
            confirmButton = {
                TextButton(onClick = {
                    foundBooks = emptyList()
                    scope.launch {
                        try {
                            catalog.setKind(list, audiobook = true)
                            message = "${list.size} flyttade till Ljudböcker."
                        } catch (e: Exception) { message = e.message ?: "Kunde inte flytta" }
                    }
                }) { Text("Flytta till Ljudböcker", color = W.accent) }
            },
            dismissButton = { TextButton(onClick = { foundBooks = emptyList() }) { Text("Avbryt", color = Color.White) } },
        )
    }

    message?.let { m ->
        AlertDialog(
            onDismissRequest = { message = null },
            containerColor = W.card2,
            text = { Text(m) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK", color = W.accent) } },
        )
    }
}

@Composable
private fun AdminTile(icon: ImageVector, title: String, modifier: Modifier, gold: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(if (gold) W.accent else W.card)
            .pressable(onClick = onClick).padding(14.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                .background(if (gold) Color.White.copy(alpha = 0.25f) else W.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (gold) W.onAccent else W.accent, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.height(10.dp))
        Text(title, color = if (gold) W.onAccent else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = W.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp))
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String, singleLine: Boolean = true,
                  keyboard: KeyboardType = KeyboardType.Text, password: Boolean = false) {
    TextField(
        value = value, onValueChange = onChange, placeholder = { Text(placeholder, color = W.secondary) },
        singleLine = singleLine, colors = fieldColors(), shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(),
    )
}

private val CategoryChoices = listOf(
    "True crime", "Humor", "Nyheter", "Sport", "Historia", "Samhälle", "Hälsa", "Teknik", "Ekonomi", "Kultur",
    "Lärande", "Musik", "Vetenskap", "Fritid", "Familj", "TV och film", "Livsåskådning", "Fiktion", "Politik",
)

/** Ändra en podd: namn, upphovsman, kategori, omslag, utvald – eller ta bort den */
@Composable
fun AdminEditScreen(original: Podcast) {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(original.title) }
    var author by remember { mutableStateOf(original.author) }
    var category by remember { mutableStateOf(Categories.name(original.category) ?: "") }
    var artwork by remember { mutableStateOf(original.artworkUrl ?: "") }
    var featured by remember { mutableStateOf(original.featured) }
    var book by remember { mutableStateOf(original.isAudiobook) }
    var hidden by remember { mutableStateOf(original.hidden) }
    var language by remember { mutableStateOf(original.language) }
    var fetchingArt by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var catOpen by remember { mutableStateOf(false) }

    val changed = title != original.title || author != original.author || artwork != (original.artworkUrl ?: "") ||
        featured != original.featured || book != original.isAudiobook || hidden != original.hidden || language != original.language || category != (Categories.name(original.category) ?: "")

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp + LocalDockHeight.current)) {
        item {
            BackBar("Ändra podd") {
                if (saving) CircularProgressIndicator(color = W.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                else Text("Spara", color = if (changed && title.isNotBlank()) W.accent else W.secondary, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).clickable(enabled = changed && title.isNotBlank()) {
                        saving = true
                        scope.launch {
                            try {
                                catalog.update(original.copy(title = title.trim(), author = author.trim(),
                                    category = category.ifBlank { null }, artworkUrl = artwork.trim().ifBlank { null }, featured = featured,
                                    kind = if (book) "audiobook" else "podcast", hidden = hidden, language = language))
                                EartideApp.toast("Sparat")
                                Nav.pop()
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                saving = false
                            }
                        }
                    }.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Artwork(artwork.ifBlank { null }, 140.dp, 16.dp)
            }
        }
        item { FieldLabel("Namn") }
        item { Field(title, { title = it }, "Namn") }
        item { FieldLabel("Upphovsman") }
        item { Field(author, { author = it }, "Upphovsman") }
        item { FieldLabel("Kategori") }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(W.card2)
                        .clickable { catOpen = true }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(category.ifBlank { "Ingen" }, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.UnfoldMore, null, tint = W.accent)
                }
                DropdownMenu(expanded = catOpen, onDismissRequest = { catOpen = false }, containerColor = W.card2) {
                    (listOf("") + CategoryChoices + listOfNotNull(category.takeIf { it.isNotBlank() && it !in CategoryChoices })).forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c.ifBlank { "Ingen" }) },
                            trailingIcon = { if (c == category) Icon(Icons.Rounded.Check, null, tint = W.accent) },
                            onClick = { category = c; catOpen = false },
                        )
                    }
                }
            }
        }
        item { FieldLabel("Omslag (länk till bild)") }
        item { Field(artwork, { artwork = it }, "https://…", singleLine = false, keyboard = KeyboardType.Uri) }
        item {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.card)
                    .clickable(enabled = !fetchingArt) {
                        fetchingArt = true
                        scope.launch {
                            val a = catalog.artworkFromFeed(original)
                            if (a != null) artwork = a else error = "Hittade inget omslag i flödet."
                            fetchingArt = false
                        }
                    }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Download, null, tint = W.accent)
                Spacer(Modifier.width(12.dp))
                Text("Hämta omslaget från flödet", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (fetchingArt) CircularProgressIndicator(color = W.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            }
        }
        item {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card)
                    .clickable { featured = !featured }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Star, null, tint = W.accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Utvald", fontWeight = FontWeight.SemiBold)
                    Text("Visas överst under Podcast och på startsidan", color = W.secondary, fontSize = 12.sp)
                }
                Switch(checked = featured, onCheckedChange = { featured = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White))
            }
        }
        item {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card)
                    .clickable { book = !book }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoStories, null, tint = W.accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Ljudbok", fontWeight = FontWeight.SemiBold)
                    Text("Visas under Ljudböcker i stället för bland poddarna", color = W.secondary, fontSize = 12.sp)
                }
                Switch(checked = book, onCheckedChange = { book = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White))
            }
        }
        item {
            // Språk: visas som SV, FI eller EN på omslagen
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card).padding(12.dp)) {
                Text("Språk", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(W.card2).padding(3.dp)) {
                    val guess = com.danielape.eartide.LanguageGuess.guess(original.title + " " + (original.summary ?: "") + " " + original.author)
                    listOf(null to "Gissa (${guess.uppercase()})", "sv" to "SV", "fi" to "FI", "en" to "EN").forEach { (code, label) ->
                        val on = language == code
                        Box(
                            Modifier.weight(if (code == null) 1.6f else 1f).height(34.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (on) W.accent else Color.Transparent).clickable { language = code },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) W.bg else Color.White) }
                    }
                }
            }
        }
        item {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card)
                    .clickable { hidden = !hidden }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.VisibilityOff, null, tint = W.accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Dold", fontWeight = FontWeight.SemiBold)
                    Text("Syns inte i appen men finns kvar här. Bra om flödet är trasigt en tid.", color = W.secondary, fontSize = 12.sp)
                }
                Switch(checked = hidden, onCheckedChange = { hidden = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White))
            }
        }
        item {
            Row(
                Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card)
                    .clickable { confirmDelete = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Delete, null, tint = Color(0xFFFF6B60))
                Spacer(Modifier.width(12.dp))
                Text("Ta bort podden", color = Color(0xFFFF6B60), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = W.card2,
            title = { Text("Ta bort ${original.title}?") },
            text = { Text("Den flyttas till papperskorgen och syns inte i appen. Du kan återställa den därifrån.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try { catalog.remove(original); EartideApp.toast("Podden togs bort"); Nav.pop() }
                        catch (e: Exception) { error = e.message }
                    }
                }) { Text("Ta bort", color = Color(0xFFFF6B60)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Avbryt", color = Color.White) } },
        )
    }
    error?.let { m ->
        AlertDialog(onDismissRequest = { error = null }, containerColor = W.card2, text = { Text(m) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK", color = W.accent) } })
    }
}

/** Meddelande som visas överst på Hem för alla användare */
@Composable
fun AnnouncementScreen() {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(catalog.announcement?.message ?: "") }
    var active by remember { mutableStateOf(catalog.announcement?.active ?: true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp + LocalDockHeight.current)) {
        item {
            BackBar("Meddelande till alla") {
                if (saving) CircularProgressIndicator(color = W.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                else Text("Spara", color = W.accent, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).clickable {
                        saving = true
                        scope.launch {
                            try {
                                catalog.saveAnnouncement(text.trim(), active && text.isNotBlank())
                                EartideApp.toast("Sparat")
                                Nav.pop()
                            } catch (e: Exception) { error = e.message } finally { saving = false }
                        }
                    }.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
        item { FieldLabel("Meddelande") }
        item { Field(text, { text = it }, "T.ex. Nya poddar varje vecka!", singleLine = false) }
        item {
            Text("Visas överst på startsidan. Användaren kan stänga det, men ett nytt meddelande visas igen.",
                color = W.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        item {
            Row(
                Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card)
                    .clickable { active = !active }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Visa för alla", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(checked = active, onCheckedChange = { active = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White))
            }
        }
        if (text.isNotBlank()) {
            item { FieldLabel("Förhandsvisning") }
            item { Box(Modifier.padding(horizontal = 16.dp)) { AnnouncementBanner(text.trim(), null) } }
        }
    }
    error?.let { m ->
        AlertDialog(onDismissRequest = { error = null }, containerColor = W.card2, text = { Text(m) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK", color = W.accent) } })
    }
}

/** Banner överst på Hem med adminens meddelande */
@Composable
fun AnnouncementBanner(text: String, onClose: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(W.card)
            .border(1.dp, W.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(W.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Campaign, null, tint = W.onAccent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(top = 5.dp))
        if (onClose != null) {
            Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Stäng meddelandet", tint = W.secondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Lista över admins: lägg till eller ta bort */
@Composable
fun AdminUsersScreen() {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    var admins by remember { mutableStateOf<List<com.danielape.eartide.Catalog.AdminUser>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var toRemove by remember { mutableStateOf<com.danielape.eartide.Catalog.AdminUser?>(null) }

    suspend fun reload() {
        loading = true
        try { admins = catalog.listAdmins() } catch (e: Exception) { info = e.message }
        loading = false
    }
    LaunchedEffect(Unit) { reload() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp + LocalDockHeight.current)) {
        item { BackBar("Admins") }
        item { FieldLabel("Admins") }
        if (loading) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = W.accent) } }
        items(admins, key = { it.id }) { a ->
            val me = a.email?.equals(catalog.adminEmail, ignoreCase = true) == true
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.card)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(W.accent), contentAlignment = Alignment.Center) {
                    Text((a.email ?: "?").take(1).uppercase(), color = W.onAccent, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Text(a.email ?: a.id, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (me) Text("Du", color = W.secondary, fontSize = 13.sp)
                else Box(Modifier.size(36.dp).clip(CircleShape).clickable { toRemove = a }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PersonRemove, "Ta bort admin", tint = Color(0xFFFF6B60), modifier = Modifier.size(20.dp))
                }
            }
        }
        item { FieldLabel("Ny admin") }
        item { Field(email, { email = it }, "E-post", keyboard = KeyboardType.Email) }
        item { Field(password, { password = it }, "Lösenord (bara för nytt konto)", password = true) }
        item {
            AccentButton(if (busy) "Lägger till…" else "Lägg till admin", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                icon = Icons.Rounded.PersonAdd) {
                if (busy || !email.contains("@")) return@AccentButton
                busy = true
                scope.launch {
                    try {
                        catalog.addAdmin(email, password)
                        info = "${email.trim()} är nu admin."
                        email = ""; password = ""
                        reload()
                    } catch (e: Exception) { info = e.message } finally { busy = false }
                }
            }
        }
        item {
            Text("Har personen inget konto än, skriv ett lösenord så skapas kontot. Personen loggar sedan in under Profil → Logga in som admin.",
                color = W.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }

    toRemove?.let { a ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            containerColor = W.card2,
            title = { Text("Remove ${a.email ?: "admin"}?") },
            text = { Text("Personen kan inte längre ändra poddarna i Eartide.") },
            confirmButton = {
                TextButton(onClick = {
                    toRemove = null
                    scope.launch { try { catalog.removeAdmin(a.id); reload() } catch (e: Exception) { info = e.message } }
                }) { Text("Ta bort", color = Color(0xFFFF6B60)) }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Avbryt", color = Color.White) } },
        )
    }
    info?.let { m ->
        AlertDialog(onDismissRequest = { info = null }, containerColor = W.card2, text = { Text(m) },
            confirmButton = { TextButton(onClick = { info = null }) { Text("OK", color = W.accent) } })
    }
}

/** Om adminpanelen visar poddar eller ljudböcker just nu (delas med Lägg till-sidan) */
object AdminMode {
    var books by androidx.compose.runtime.mutableStateOf(false)
}

/** Ändra ordning: flytta upp och ner. Överst = först i topplistan i appen. */
@Composable
fun AdminOrderScreen(books: Boolean) {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    val list = remember { mutableStateListOf<Podcast>().apply { addAll(if (books) catalog.adminAudiobooks else catalog.adminPodcasts) } }
    var onlyFeatured by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val shown = if (onlyFeatured) list.filter { it.featured } else list.toList()

    fun move(p: Podcast, dir: Int) {
        val i = shown.indexOf(p); val j = i + dir
        if (j !in shown.indices) return
        val a = list.indexOf(shown[i]); val b = list.indexOf(shown[j])
        val tmp = list[a]; list[a] = list[b]; list[b] = tmp
    }

    LazyColumn(Modifier.fillMaxSize().screenBackground(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
        item {
            BackBar(if (books) "Ordning: ljudböcker" else "Ordning: poddar") {
                if (saving) CircularProgressIndicator(color = W.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                else Text("Spara", color = W.accent, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).clickable {
                        saving = true
                        scope.launch {
                            try { catalog.setOrder(list.toList()); EartideApp.toast("Ordningen sparad"); Nav.pop() }
                            catch (e: Exception) { error = e.message } finally { saving = false }
                        }
                    }.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.card2).padding(3.dp)) {
                listOf(false to "Alla", true to "Utvalda").forEach { (f, label) ->
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(9.dp))
                            .background(if (onlyFeatured == f) W.accent else Color.Transparent).clickable { onlyFeatured = f },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, fontWeight = FontWeight.SemiBold, color = if (onlyFeatured == f) W.bg else Color.White) }
                }
            }
        }
        item {
            Text("Flytta med pilarna. Det som ligger överst visas först i appen.", color = W.secondary, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        items(shown, key = { "o" + it.feedUrl }) { p ->
            val i = shown.indexOf(p)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(W.card)
                .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = W.secondary, fontSize = 13.sp, modifier = Modifier.width(28.dp))
                Artwork(p.artworkUrl, 40.dp, 7.dp)
                Spacer(Modifier.width(10.dp))
                Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Box(Modifier.size(36.dp).clip(CircleShape).clickable(enabled = i > 0) { move(p, -1) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.KeyboardArrowUp, "Flytta upp", tint = if (i > 0) Color.White else Color.White.copy(alpha = 0.2f))
                }
                Box(Modifier.size(36.dp).clip(CircleShape).clickable(enabled = i < shown.size - 1) { move(p, 1) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Flytta ner", tint = if (i < shown.size - 1) Color.White else Color.White.copy(alpha = 0.2f))
                }
            }
        }
    }
    error?.let { m ->
        AlertDialog(onDismissRequest = { error = null }, containerColor = W.card2, text = { Text(m) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK", color = W.accent) } })
    }
}

/** Siffror om katalogen */
@Composable
fun AdminStatsScreen() {
    val catalog = EartideApp.catalog
    val pods = catalog.adminPodcasts
    val books = catalog.adminAudiobooks
    val all = pods + books
    val weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    val newCount = all.count { p -> p.createdAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }?.let { it > weekAgo } == true }
    val cats = all.groupBy { Categories.name(it.category) ?: "Ingen kategori" }.map { it.key to it.value.size }.sortedByDescending { it.second }
    val boxes = listOf("${pods.size}" to "poddar", "${books.size}" to "ljudböcker", "$newCount" to "nya senaste veckan",
        "${all.count { it.featured }}" to "utvalda", "${all.count { it.hidden }}" to "dolda", "${cats.size}" to "kategorier")
    LazyColumn(Modifier.fillMaxSize().screenBackground(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
        item { BackBar("Statistik") }
        boxes.chunked(2).forEach { row ->
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (v, l) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(W.card).padding(14.dp)) {
                            Text(v, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = W.accent)
                            Text(l, color = W.secondary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        item { Text("Per kategori", color = W.secondary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp)) }
        items(cats, key = { "k" + it.first }) { (c, n) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(c, modifier = Modifier.weight(1f))
                Text("$n", color = W.secondary)
            }
        }
    }
}


/** Papperskorgen: det admin har tagit bort. Går att återställa, eller ta bort för alltid. */
@Composable
fun AdminTrashScreen() {
    val catalog = EartideApp.catalog
    val trash = catalog.trash
    val selected = remember { mutableStateListOf<String>() }
    var working by remember { mutableStateOf(false) }
    var confirmForever by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val chosen = if (selected.isEmpty()) trash else trash.filter { it.feedUrl in selected }
    fun run(done: String, action: suspend () -> Unit) {
        working = true
        scope.launch {
            try { action(); EartideApp.toast(done); selected.clear() }
            catch (e: Exception) { EartideApp.toast(e.message ?: "Something went wrong") }
            finally { working = false }
        }
    }
    LazyColumn(Modifier.fillMaxSize().screenBackground(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
        item { BackBar("Papperskorg") }
        if (trash.isEmpty()) {
            item { Text("Papperskorgen är tom.", color = W.secondary, modifier = Modifier.padding(20.dp)) }
        } else {
            item {
                Text("Det som ligger här syns inte i appen. Markera några, eller välj ingen för att gälla alla.",
                    color = W.secondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            items(trash, key = { "t" + it.feedUrl }) { p ->
                val isOn = p.feedUrl in selected
                Row(
                    Modifier.fillMaxWidth().clickable { if (isOn) selected.remove(p.feedUrl) else selected.add(p.feedUrl) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (isOn) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                        tint = if (isOn) W.accent else W.secondary)
                    Spacer(Modifier.width(12.dp))
                    Artwork(p.artworkUrl, 44.dp, 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (p.isAudiobook) "Ljudbok" else "Podcast", color = W.secondary, fontSize = 12.sp)
                    }
                }
            }
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { run("Återställd") { catalog.restore(chosen) } }, enabled = !working,
                        modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = W.accent, contentColor = W.onAccent),
                    ) { Text(if (selected.isEmpty()) "Återställ alla" else "Återställ ${selected.size}") }
                    TextButton(onClick = { confirmForever = true }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                        Text(if (selected.isEmpty()) "Töm papperskorgen" else "Ta bort ${selected.size} för alltid", color = Color(0xFFFF6B60))
                    }
                }
            }
        }
    }
    if (confirmForever) {
        AlertDialog(
            onDismissRequest = { confirmForever = false },
            containerColor = W.card2,
            title = { Text("Ta bort för alltid?") },
            text = { Text("Det här går inte att ångra.") },
            confirmButton = {
                TextButton(onClick = { confirmForever = false; run("Borttagen") { catalog.deleteForever(chosen) } }) {
                    Text("Ta bort för alltid", color = Color(0xFFFF6B60))
                }
            },
            dismissButton = { TextButton(onClick = { confirmForever = false }) { Text("Avbryt") } },
        )
    }
}
