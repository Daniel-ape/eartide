package com.danielape.eartide.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.EartideApp
import com.danielape.eartide.Source
import com.danielape.eartide.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings > Sources: add JSON files that bring podcasts into the app */
@Composable
fun SourcesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<Source?>(null) }
    var keying by remember { mutableStateOf<Source?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    fun add(work: suspend () -> Source) {
        error = null
        scope.launch {
            try {
                val s = work()
                link = ""
                val extra = if (s.parsed.skipped > 0) ", ${s.parsed.skipped} skipped" else ""
                EartideApp.toast("Added ${s.parsed.name}: ${s.parsed.contents.replaceFirstChar { it.lowercase() }}$extra")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong"
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) add {
            val data = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                ?: throw Exception("Can't open the file.")
            Sources.addFile(data)
        }
    }

    Column(Modifier.fillMaxSize().screenBackground().imePadding()) {
        BackBar("Sources") {
            if (Sources.list.any { !it.isFile }) SmallCircleIcon(Icons.Rounded.Refresh, "Refresh sources") {
                scope.launch {
                    val failed = Sources.refresh(force = true)
                    Sources.loadRows(force = true)
                    EartideApp.toast(if (failed == 0) "Sources are up to date" else "$failed could not be refreshed")
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalDockHeight.current)) {
            item {
                Text("Add a link or a JSON file to get more podcasts and audiobooks in the app.", fontSize = 16.sp, lineHeight = 23.sp,
                    color = W.secondary, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 16.dp))
            }
            item {
                Box(
                    Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(W.card2)
                        .border(1.dp, W.line, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (link.isEmpty()) Text("https://example.com/podcasts.json", color = W.secondary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(
                        value = link, onValueChange = { link = it; error = null }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontFamily = Inter), cursorBrush = SolidColor(W.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (link.isNotBlank() && !Sources.isBusy) add { Sources.addLink(link) } }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Link to a source" },
                    )
                }
                error?.let { Text(it, color = Color(0xFFFFB454), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 4.dp, top = 10.dp)) }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentButton("Add link", Modifier.weight(1f), enabled = link.isNotBlank(), loading = Sources.isBusy) { add { Sources.addLink(link) } }
                    Row(
                        Modifier.weight(1f).height(50.dp).clip(CircleShape).background(W.card2)
                            .pressable { pick.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.UploadFile, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Choose file", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(
                    Modifier.padding(top = 10.dp).fillMaxWidth().height(50.dp).clip(CircleShape).background(W.card2).pressable {
                        val text = clipboard.getText()?.text?.trim().orEmpty()
                        if (text.isEmpty()) error = "Copy the JSON text first, then tap Paste JSON." else add { Sources.addFile(text.toByteArray()) }
                    },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Paste JSON", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (Sources.list.isNotEmpty()) {
                item { Text("Your sources", fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 32.dp, bottom = 12.dp)) }
                items(Sources.list.toList(), key = { it.url }) { s -> SourceCard(s, onKey = { keying = s }) { removing = s } }
            }
            item {
                Text("Sources are made by other people. Only add ones you trust and that are allowed to share the audio. If a source can search, your search words are sent to its service.",
                    fontSize = 13.sp, lineHeight = 19.sp, color = W.secondary, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 18.dp))
            }
        }
    }

    keying?.let { s ->
        var key by remember(s.url) { mutableStateOf("") }
        val hosts = s.parsed.service?.hosts.orEmpty().joinToString(", ")
        AlertDialog(
            onDismissRequest = { keying = null },
            containerColor = W.card2,
            title = { Text("Key for ${s.parsed.name}") },
            text = {
                Column {
                    Text(if (s.parsed.service?.auth?.type == "basic") "Write it as name:password. It is stored only on this phone and sent only to $hosts."
                        else "You get it from the service. It is stored only on this phone and sent only to $hosts.")
                    Spacer(Modifier.height(14.dp))
                    BasicTextField(
                        value = key, onValueChange = { key = it.replace("\n", "") }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontFamily = Inter), cursorBrush = SolidColor(W.accent),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(W.card).padding(16.dp).semantics { contentDescription = "Key" },
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = key.isNotBlank(), onClick = {
                    runCatching { Sources.setKey(s, key) }.onFailure { EartideApp.toast("The key could not be saved") }
                    keying = null
                }) { Text("Save", color = if (key.isNotBlank()) W.accent else W.secondary) }
            },
            dismissButton = { TextButton(onClick = { keying = null }) { Text("Cancel", color = Color.White) } },
        )
    }

    removing?.let { s ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = W.card2,
            title = { Text("Remove ${s.parsed.name}?") },
            text = { Text(if (s.isMetadata) "Covers and descriptions from this file go back to the originals." else "Its shows disappear from Podcasts and Audiobooks. Shows you follow stay in your library.") },
            confirmButton = { TextButton(onClick = { Sources.remove(s); removing = null }) { Text("Remove", color = Color(0xFFFF8A8A)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel", color = Color.White) } },
        )
    }
}

@Composable
private fun SourceCard(s: Source, onKey: () -> Unit, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.padding(bottom = 10.dp).fillMaxWidth().clip(shape).background(W.card).border(1.dp, W.line, shape)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (s.isMetadata) Icons.Rounded.AutoAwesome else if (s.parsed.service?.search?.sound == true) Icons.Rounded.GraphicEq else if (s.parsed.service != null) Icons.Rounded.TravelExplore else Icons.Rounded.Podcasts, null, tint = if (s.enabled) W.accent else W.secondary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.parsed.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (s.isMetadata) "Metadata for ${s.parsed.contents}" else if (s.parsed.service != null) s.parsed.contents else "Provider, ${s.parsed.contents}", fontSize = 13.sp, color = W.secondary, modifier = Modifier.padding(top = 2.dp))
            if (s.parsed.service?.needsKey == true) {
                val lacks = Sources.lacksKey(s)
                Text(if (lacks) "Add your key" else "Change key", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (lacks) W.accent else W.secondary,
                    modifier = Modifier.pressable(onClick = onKey).padding(top = 8.dp, bottom = 8.dp, end = 12.dp))
            }
            s.error?.let { Text(it, fontSize = 13.sp, color = Color(0xFFFFB454), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
        }
        SmallCircleIcon(Icons.Rounded.Delete, "Remove ${s.parsed.name}", tint = W.secondary, size = 44, background = Color.Transparent, onClick = onRemove)
        Switch(
            checked = s.enabled, onCheckedChange = { Sources.setEnabled(s, it) },
            colors = SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White, uncheckedTrackColor = W.card2, uncheckedBorderColor = W.card2),
        )
    }
}
