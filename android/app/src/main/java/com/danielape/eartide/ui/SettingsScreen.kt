package com.danielape.eartide.ui

import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.EartideApp
import kotlinx.coroutines.launch

@Composable
fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = W.card2, unfocusedContainerColor = W.card2,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    cursorColor = W.accent,
)

@Composable
private fun Group(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (title != null) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = W.secondary, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(W.card).border(1.dp, W.line, RoundedCornerShape(24.dp)), content = content)
    }
}

/** A row with an icon, a title and a short description that opens more settings */
@Composable
private fun GroupLink(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, sub: String? = null, last: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = W.accent, modifier = Modifier.size(23.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (sub != null) Text(sub, color = W.secondary, fontSize = 13.sp)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = W.secondary, modifier = Modifier.size(22.dp))
        }
        if (!last) Box(Modifier.padding(start = 53.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(W.line))
    }
}

@Composable
private fun SettingRow(label: String, value: String? = null, sub: String? = null, color: Color = Color.White, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (color == Color.White) W.accent else color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = if (icon != null && color == Color.White) W.accent else color, fontSize = 16.sp)
            if (sub != null) Text(sub, color = W.secondary, fontSize = 13.sp)
        }
        if (value != null) Text(value, color = W.secondary, fontSize = 15.sp)
        trailing?.invoke()
    }
}

@Composable
private fun ToggleRow(label: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingRow(label, sub = sub, onClick = { onChange(!checked) }) {
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = W.accent, checkedThumbColor = Color.White, uncheckedTrackColor = W.card2, uncheckedBorderColor = W.card2),
        )
    }
}

/** Värde med rullgardinsmeny, som menyval på iPhone */
@Composable
private fun MenuValue(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { open = true }.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("$selected s", color = W.accent, fontSize = 16.sp)
            Icon(Icons.Rounded.UnfoldMore, null, tint = W.accent, modifier = Modifier.size(18.dp))
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = W.card2) {
            options.forEach { v ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("$v sekunder") },
                    trailingIcon = { if (v == selected) Icon(Icons.Rounded.Check, null, tint = W.accent) },
                    onClick = { onSelect(v); open = false },
                )
            }
        }
    }
}

/** Litet segment för hopp-sekunder, som på iPhone */
@Composable
private fun SmallSegmented(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(9.dp)).background(W.card2).padding(2.dp)) {
        options.forEach { v ->
            Box(
                Modifier.width(44.dp).height(30.dp).clip(RoundedCornerShape(7.dp))
                    .background(if (v == selected) Color(0xFF33333A) else Color.Transparent)
                    .clickable { onSelect(v) },
                contentAlignment = Alignment.Center,
            ) { Text("$v s", fontSize = 12.sp, fontWeight = if (v == selected) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
}

/** Profil och inställningar – samma upplägg som på iPhone */
/** Inställningarna öppnas från kugghjulet på Hem, i helskärm */
@Composable
fun SettingsScreen() = AppSettingsScreen(fullPage = true)

/** Inställningar: uppspelning, nedladdningar, bibliotek, admin, data och Om Eartide */
@Composable
fun AppSettingsScreen(fullPage: Boolean = false) {
    val prefs = EartideApp.prefs
    var name by remember { mutableStateOf(prefs.name) }
    val lib = EartideApp.library
    val catalog = EartideApp.catalog
    var confirm by remember { mutableStateOf<String?>(null) }
    var pickRate by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Grupperat: först en lista med grupper, tryck för att se gruppens inställningar
    var open by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled = open != null) { open = null }

    Column(Modifier.fillMaxSize().screenBackground().then(if (fullPage) Modifier.statusBarsPadding() else Modifier)) {
        if (fullPage) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Box(
                    Modifier.align(Alignment.CenterStart).size(40.dp).clip(CircleShape).background(W.card2)
                        .clickable { prefs.updateName(name.trim()); if (open != null) open = null else Nav.pop() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Tillbaka", tint = Color.White, modifier = Modifier.size(22.dp)) }
                Text(mapOf("Bibliotek" to "Your podcasts", "Om appen" to "About", "Data" to "Data")[open] ?: open ?: "Inställningar", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
            }
        } else if (open != null) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallCircleIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Tillbaka", background = Color.Black.copy(alpha = 0.35f)) { open = null }
                Spacer(Modifier.width(12.dp))
                Text(mapOf("Bibliotek" to "Your podcasts", "Om appen" to "About")[open] ?: open ?: "", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        } else {
            BackBar("Inställningar")
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
            if (open == null) item {
                Group("Listening") {
                    GroupLink("Playback", Icons.Rounded.PlayArrow, "Speed, skips and silence") { open = "Uppspelning" }
                    GroupLink("Downloads", Icons.Rounded.Download, "Automatic downloads and storage") { open = "Nedladdningar" }
                    GroupLink("Notifications", Icons.Rounded.Notifications, "New episodes from shows you follow", last = true) { open = "Notiser" }
                }
            }
            if (open == null) item {
                Group("Personalize") {
                    GroupLink("Appearance", Icons.Rounded.Palette, "Black or Dynamic theme") { Nav.push(Route.Appearance) }
                    GroupLink("Sources", Icons.Rounded.Extension, "Add podcasts with a link or a file") { Nav.push(Route.Sources) }
                    GroupLink("Your podcasts", Icons.Rounded.LibraryMusic, "Refresh and export", last = true) { open = "Bibliotek" }
                }
            }
            if (open == null) item {
                Group("About") {
                    GroupLink("About Eartide", Icons.Rounded.Info, "Version, privacy and terms") { open = "Om appen" }
                    GroupLink("Data", Icons.Rounded.Storage, "Clear history or reset the app") { open = "Data" }
                    GroupLink(if (catalog.isAdmin) "Admin" else "Admin sign-in", Icons.Rounded.VerifiedUser, last = true) { Nav.push(if (catalog.isAdmin) Route.Admin else Route.Login) }
                }
            }
            if (open == "Uppspelning") item {
                Group {
                    SettingRow("Hoppa bakåt") { MenuValue(listOf(10, 15, 30), prefs.skipBack) { prefs.updateSkipBack(it) } }
                    SettingRow("Hoppa framåt") { MenuValue(listOf(15, 30, 45, 60), prefs.skipForward) { prefs.updateSkipForward(it) } }
                    SettingRow("Hastighet", value = rateText(prefs.rate), onClick = { pickRate = true })
                    ToggleRow("Spela nästa i kön automatiskt", "När ett avsnitt tar slut", prefs.autoNext) { prefs.updateAutoNext(it) }
                    ToggleRow("Hoppa över tystnad", "Pauser i avsnittet hoppas över", prefs.skipSilence) { prefs.updateSkipSilence(it) }
                    ToggleRow("Röstförstärkning", "Tydligare röster och jämnare ljud", prefs.voiceBoost) { prefs.updateVoiceBoost(it) }
                }
            }
            if (open == "Nedladdningar") item {
                Group {
                    ToggleRow("Ladda ner nya avsnitt automatiskt", "Senaste avsnittet i poddarna du följer", prefs.autoDownload) { prefs.updateAutoDownload(it) }
                    ToggleRow("Ta bort när avsnittet är spelat", "Sparar utrymme på telefonen", prefs.deleteAfterPlay) { prefs.updateDeleteAfterPlay(it) }
                }
            }
            if (open == "Notiser") item {
                // Notiser om nya avsnitt (Android 13+ frågar om lov första gången)
                val askNotify = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    prefs.updateNotifyNew(granted)
                    com.danielape.eartide.NewEpisodes.schedule(ctx)
                    if (!granted) EartideApp.toast("Tillåt notiser för Eartide i telefonens inställningar")
                }
                Group {
                    ToggleRow("Nya avsnitt", "Säger till när poddar och ljudböcker du följer får nya avsnitt", prefs.notifyNew) { on ->
                        if (on && !com.danielape.eartide.NewEpisodes.canNotify(ctx) && android.os.Build.VERSION.SDK_INT >= 33) {
                            askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            prefs.updateNotifyNew(on)
                            com.danielape.eartide.NewEpisodes.schedule(ctx)
                        }
                    }
                }
            }
            if (open == "Bibliotek") item {
                Group {
                    SettingRow("Uppdatera alla poddar", icon = Icons.Rounded.Refresh, onClick = { lib.refreshAllAsync(); EartideApp.toast("Uppdaterar…") })
                    val importer = rememberOpmlImport { }
                    SettingRow("Import from another app", value = "OPML", icon = Icons.Rounded.FileOpen, onClick = importer)
                    if (lib.subscriptions.isNotEmpty()) {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        SettingRow("Exportera mina poddar", value = "OPML", icon = Icons.Rounded.IosShare, onClick = { exportOpml(ctx) })
                    }
                }
            }
            if (open == "Data") item {
                Group {
                    SettingRow("Rensa lyssningshistorik", icon = Icons.Rounded.History, onClick = { confirm = "history" })
                    SettingRow("Återställ appen", color = Color(0xFFFF6B6B), icon = Icons.Rounded.Delete, onClick = { confirm = "reset" })
                }
            }
            if (open == "Om appen") item {
                Group {
                    SettingRow("Om Eartide", icon = Icons.Rounded.Info, onClick = { Nav.push(Route.About) })
                    SettingRow("Integritetspolicy", icon = Icons.Rounded.PrivacyTip, onClick = { Nav.push(Route.Info("privacy")) })
                    SettingRow("Användarvillkor", icon = Icons.Rounded.Description, onClick = { Nav.push(Route.Info("terms")) })
                    SettingRow("Kontakt och support", icon = Icons.Rounded.Email, onClick = { Nav.push(Route.Info("contact")) })
                    SettingRow("Version", value = appVersion(ctx))
                }
            }
        }
    }

    if (pickRate) {
        val rates = listOf(0.8f, 1f, 1.2f, 1.5f, 2f)
        OptionDialog("Hastighet", rates.map { rateText(it) },
            rates.indexOf(prefs.rate), onPick = { EartideApp.player.setRate(rates[it]); pickRate = false }, onDismiss = { pickRate = false })
    }

    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = W.card2,
            title = { Text(if (what == "reset") "Återställa appen?" else "Rensa lyssningshistoriken?") },
            text = {
                Text(
                    if (what == "reset") "Alla poddar, nedladdningar och inställningar tas bort. Det går inte att ångra."
                    else "Var du slutade och vad du har spelat tas bort. Det går inte att ångra.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (what == "reset") {
                        EartideApp.player.stopAndClear()
                        lib.resetAll()
                        catalog.logout()
                        prefs.updateOnboarded(false)
                        Nav.stack.clear()
                    } else {
                        lib.clearProgress()
                        lib.clearHistoryList()
                        EartideApp.toast("Historiken rensad")
                    }
                    confirm = null
                }) { Text(if (what == "reset") "Återställ" else "Rensa", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Avbryt", color = Color.White) } },
        )
    }
}


fun openUrl(context: android.content.Context, url: String) {
    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
}

fun appVersion(context: android.content.Context): String = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    "${info.versionName} (${if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()})"
}.getOrDefault("1.0")

/** Om Eartide: version, hemsida, integritet, kontakt och upphovsrätt */
@Composable
fun AboutScreen() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().screenBackground()) {
        BackBar("Om Eartide")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    EartideIcon(76.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Eartide", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Version ${appVersion(ctx)}", color = W.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            AppInfo.about.forEach { (h, b) ->
                item {
                    Group(h) { Text(b, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(16.dp)) }
                }
            }
            item {
                Group("Mer") {
                    SettingRow("Integritetspolicy", icon = Icons.Rounded.PrivacyTip, onClick = { Nav.push(Route.Info("privacy")) })
                    SettingRow("Användarvillkor", icon = Icons.Rounded.Description, onClick = { Nav.push(Route.Info("terms")) })
                    SettingRow("Kontakt och support", icon = Icons.Rounded.Email, onClick = { Nav.push(Route.Info("contact")) })
                }
            }
            item {
                Text("© 2026 Eartide", color = W.secondary, fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, color = W.accent2)
        Text(label, color = W.secondary, fontSize = 12.sp, maxLines = 1)
    }
}

// MARK: Admin

@Composable
fun LoginScreen() {
    val catalog = EartideApp.catalog
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy || email.isBlank() || password.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            val err = catalog.login(email, password)
            busy = false
            if (err == null) {
                Nav.pop()
                Nav.push(Route.Admin)
                EartideApp.toast("Inloggad som admin")
            } else {
                error = err
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar()
        Column(Modifier.padding(horizontal = 24.dp)) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(W.card2), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Lock, null, tint = W.accent, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Admin", fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(
                "Logga in med ditt admin-konto för att lägga till och ta bort poddar.",
                color = W.secondary, fontSize = 15.sp,
            )
            Spacer(Modifier.height(24.dp))
            TextField(
                value = email, onValueChange = { email = it }, singleLine = true, colors = fieldColors(),
                placeholder = { Text("E-post") }, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = password, onValueChange = { password = it }, singleLine = true, colors = fieldColors(),
                placeholder = { Text("Lösenord") }, shape = RoundedCornerShape(14.dp),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = W.accent, fontSize = 14.sp)
            }
            Spacer(Modifier.height(20.dp))
            AccentButton("Logga in", Modifier.fillMaxWidth(), enabled = email.isNotBlank() && password.isNotEmpty(), loading = busy) { submit() }
        }
    }
}

/** Sparar poddarna man följer som en OPML-fil och öppnar Dela-menyn */
private fun exportOpml(context: android.content.Context) {
    try {
        val dir = java.io.File(context.cacheDir, "export").apply { mkdirs() }
        val file = java.io.File(dir, "Eartide-podcasts.opml")
        file.writeText(com.danielape.eartide.Opml.build(EartideApp.library.subscriptions.toList()))
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/x-opml"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Mina poddar i Eartide")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, "Exportera poddar"))
    } catch (e: Exception) {
        EartideApp.toast("Kunde inte exportera: ${e.message}")
    }
}

/** En sida med rubriker och text, t.ex. integritetspolicyn, inne i appen */
@Composable
fun InfoScreen(kind: String) {
    val (title, sections) = AppInfo.page(kind)
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().screenBackground()) {
        BackBar(title)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp + LocalDockHeight.current)) {
            sections.forEach { (h, b) ->
                item {
                    Group(h) { Text(b, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(16.dp)) }
                }
            }
            if (kind == "contact") item {
                Group {
                    SettingRow(if (copied) "Kopierad" else "Kopiera adressen", icon = Icons.Rounded.ContentCopy, onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(AppInfo.contactAddress)); copied = true
                    })
                }
            }
        }
    }
}
