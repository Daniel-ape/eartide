package com.danielape.eartide

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** Poddkatalogen som admin sköter, plus admin-inloggningen. */
class Catalog(context: Context, private val prefs: Prefs, private val library: Library) {
    enum class State { LOADING, OK, ERROR }

    private val ctx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val cacheFile = File(context.filesDir, "catalog.json")
    private val base = Config.SUPABASE_URL.trim().trimEnd('/')

    /** Allt i katalogen: både poddar och ljudböcker */
    val all = mutableStateListOf<Podcast>()
    /** Bara poddar (ljudböcker har en egen flik) */
    /** Dolda (privata) poddar syns bara för den som är inloggad som admin */
    val podcasts: List<Podcast> get() = everything.filter { !it.isAudiobook }
    val audiobooks: List<Podcast> get() = everything.filter { it.isAudiobook }
    /** What the user sees: the catalog plus shows from the user's own sources, with metadata files applied */
    val everything: List<Podcast> by derivedStateOf {
        val shown = all.filter { (isAdmin || !it.hidden) && !it.isTrashed }.map { Sources.withMetadata(it) }
        val known = shown.map { it.feedUrl }.toSet()
        shown + Sources.podcasts.filter { it.feedUrl !in known }
    }
    /** För adminpanelen: med de dolda (men inte de i papperskorgen) */
    val adminPodcasts: List<Podcast> get() = all.filter { !it.isAudiobook && !it.isTrashed }
    val adminAudiobooks: List<Podcast> get() = all.filter { it.isAudiobook && !it.isTrashed }
    /** Papperskorgen: borttagna poddar och ljudböcker som går att återställa */
    val trash: List<Podcast> get() = all.filter { it.isTrashed }
    val featuredBooks: List<Podcast> get() = audiobooks.filter { it.featured }
    var state by mutableStateOf(State.LOADING)
        private set
    var isAdmin by mutableStateOf(false)
        private set
    var adminEmail by mutableStateOf("")
        private set

    private data class Session(val access: String, val refresh: String, val expiresAt: Double, val email: String)

    private var session: Session? = null

    init {
        runCatching {
            if (cacheFile.exists()) {
                JSONArray(cacheFile.readText()).objects().forEach { all += Podcast.fromJson(it) }
            }
        }
        state = if (all.isEmpty()) State.LOADING else State.OK
        session = loadSession()
        adminEmail = session?.email ?: ""
    }

    fun contains(feed: String) = all.any { it.feedUrl == feed }

    // MARK: Nätverk

    private suspend fun request(
        path: String, method: String = "GET", body: String? = null,
        token: String? = null, prefer: String? = null,
    ): String {
        val headers = mutableMapOf("apikey" to Config.SUPABASE_KEY, "Content-Type" to "application/json")
        // Nya nycklar (sb_publishable_) skickas bara som apikey; Authorization bara för inloggad admin
        val bearer = token ?: Config.SUPABASE_KEY.takeIf { it.startsWith("eyJ") }
        if (bearer != null) headers["Authorization"] = "Bearer $bearer"
        if (prefer != null) headers["Prefer"] = prefer
        return String(Net.request(base + path, method, headers, body, 15000))
    }

    private fun toPodcast(o: JSONObject): Podcast {
        val (title, author) = Podcast.cleanTitle(o.optString("title", "Podcast"), o.optStr("author") ?: "")
        return toPodcastRaw(o).copy(title = title, author = author)
    }

    private fun toPodcastRaw(o: JSONObject) = Podcast(
        feedUrl = o.getString("feed_url"),
        title = o.optString("title", "Podcast"),
        author = o.optStr("author") ?: "",
        artworkUrl = o.optStr("artwork_url"),
        summary = o.optStr("summary"),
        category = o.optStr("category"),
        catalogId = o.optStr("id"),
        featured = o.optBoolean("featured", false),
        kind = o.optStr("kind") ?: "podcast",
        hidden = o.optBoolean("hidden", false),
        createdAt = o.optStr("created_at"),
        language = o.optStr("language"),
        deletedAt = o.optStr("deleted_at"),
    )

    val featured: List<Podcast> get() = podcasts.filter { it.featured }

    /** Läser flödet för varje podd i katalogen och returnerar dem som ser ut som ljudböcker */
    suspend fun scanForAudiobooks(progress: (Int, Int) -> Unit): List<Podcast> = kotlinx.coroutines.coroutineScope {
        val list = podcasts
        val found = mutableListOf<Podcast>()
        var done = 0
        progress(0, list.size)
        list.chunked(6).forEach { chunk ->
            val hits = chunk.map { p ->
                async(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { FeedParser.fetch(p.feedUrl) }.getOrNull()?.takeIf { it.isAudiobook }?.let { p }
                }
            }.awaitAll().filterNotNull()
            found += hits
            done += chunk.size
            progress(done, list.size)
        }
        found
    }

    /** Sparar ordningen: första i listan hamnar överst i appen */
    suspend fun setOrder(list: List<Podcast>) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val ids = JSONArray(list.mapNotNull { it.catalogId })
        try {
            request("/rest/v1/rpc/admin_set_order", "POST", JSONObject().put("p_ids", ids).toString(), token)
        } catch (e: Exception) { throw explain(e) }
        val moved = list.map { it.feedUrl }.toSet()
        val reordered = list.mapNotNull { p -> all.firstOrNull { it.feedUrl == p.feedUrl } } + all.filter { it.feedUrl !in moved }
        all.clear(); all.addAll(reordered)
        saveCache()
    }

    /** Ändrar flera på en gång (kategori, utvald, typ, dold) */
    suspend fun updateMany(list: List<Podcast>, change: (Podcast) -> Podcast) {
        list.forEach { update(change(it)) }
    }

    /** Kollar alla flöden och returnerar de som inte går att läsa (eller saknar avsnitt) */
    suspend fun findBrokenFeeds(list: List<Podcast>, progress: (Int, Int) -> Unit): List<Podcast> = kotlinx.coroutines.coroutineScope {
        val broken = mutableListOf<Podcast>()
        var done = 0
        progress(0, list.size)
        list.chunked(6).forEach { chunk ->
            broken += chunk.map { p ->
                async(kotlinx.coroutines.Dispatchers.IO) {
                    // Två försök till: vissa flöden (t.ex. Sveriges Radio) svarar ibland långsamt
                    var ok = false
                    for (attempt in 0 until 3) {
                        ok = runCatching { FeedParser.fetch(p.feedUrl).episodes.isNotEmpty() }.getOrDefault(false)
                        if (ok) break
                        kotlinx.coroutines.delay(2000)
                    }
                    if (ok) null else p
                }
            }.awaitAll().filterNotNull()
            done += chunk.size
            progress(done, list.size)
        }
        broken
    }

    /** Hämtar omslaget på nytt från flödet */
    suspend fun artworkFromFeed(p: Podcast): String? = runCatching { FeedParser.fetch(p.feedUrl).podcast.artworkUrl }.getOrNull()

    /** Flyttar poddar till Ljudböcker (eller tillbaka) */
    suspend fun setKind(list: List<Podcast>, audiobook: Boolean) {
        list.forEach { update(it.copy(kind = if (audiobook) "audiobook" else "podcast")) }
    }

    /** Meddelande som admin visar för alla överst på Hem */
    data class Announcement(val message: String, val active: Boolean, val updatedAt: String?)
    data class AdminUser(val id: String, val email: String?)

    var announcement by mutableStateOf<Announcement?>(null)
        private set

    /** Felmeddelande som säger vad som saknas om databasen inte är uppdaterad än */
    private fun explain(e: Exception): Exception {
        val m = e.message ?: ""
        if (m.contains("language")) return Exception("The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        if (m.contains("deleted_at")) return Exception("The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        if (m.contains("hidden") || m.contains("admin_set_order")) return Exception("The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        if (m.contains("kind")) return Exception("The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        val keys = listOf("featured", "announcement", "admin_list", "admin_add", "admin_remove", "schema cache", "Could not find")
        return if (keys.any { m.contains(it) }) Exception("The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).") else e
    }

    suspend fun loadAnnouncement() {
        runCatching {
            val a = JSONArray(request("/rest/v1/announcement?select=message,active,updated_at&id=eq.1")).objects().firstOrNull()
            announcement = a?.let { Announcement(it.optString("message", ""), it.optBoolean("active", false), it.optStr("updated_at")) }
        }
    }

    suspend fun saveAnnouncement(message: String, active: Boolean) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val body = JSONObject().put("message", message).put("active", active)
            .put("updated_at", java.time.Instant.now().toString()).toString()
        try {
            val rows = JSONArray(request("/rest/v1/announcement?id=eq.1", "PATCH", body, token, "return=representation")).objects()
            val a = rows.firstOrNull() ?: throw Exception("The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
            announcement = Announcement(a.optString("message", ""), a.optBoolean("active", false), a.optStr("updated_at"))
        } catch (e: Exception) { throw explain(e) }
    }

    /** Sparar ändringar på en podd (namn, upphovsman, kategori, omslag, utvald) */
    suspend fun update(p: Podcast) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val id = p.catalogId ?: throw Exception("Podden finns inte i katalogen.")
        val body = JSONObject().put("title", p.title).put("author", p.author)
            .put("category", p.category ?: JSONObject.NULL).put("artwork_url", p.artworkUrl ?: JSONObject.NULL)
            .put("featured", p.featured)
            // Skicka bara med typen när det gäller en ljudbok, så det fungerar även innan ljudbocker.sql körts
            .apply { if (p.isAudiobook || all.firstOrNull { it.feedUrl == p.feedUrl }?.isAudiobook == true) put("kind", p.kind) }
            .apply { if (p.hidden || all.firstOrNull { it.feedUrl == p.feedUrl }?.hidden == true) put("hidden", p.hidden) }
            // Språk: skickas när admin har valt ett, eller tagit bort ett tidigare val
            .apply { if (p.language != all.firstOrNull { it.feedUrl == p.feedUrl }?.language) put("language", p.language ?: JSONObject.NULL) }
            .toString()
        try {
            request("/rest/v1/podcasts?id=eq." + URLEncoder.encode(id, "UTF-8"), "PATCH", body, token)
        } catch (e: Exception) { throw explain(e) }
        val i = all.indexOfFirst { it.feedUrl == p.feedUrl }
        if (i >= 0) all[i] = p
        saveCache()
    }

    suspend fun setFeatured(p: Podcast, on: Boolean) = update(p.copy(featured = on))

    suspend fun listAdmins(): List<AdminUser> {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        return try {
            JSONArray(request("/rest/v1/rpc/admin_list", "POST", "{}", token)).objects()
                .map { AdminUser(it.getString("user_id"), it.optStr("email")) }
        } catch (e: Exception) { throw explain(e) }
    }

    /** Gör ett konto till admin. Med lösenord skapas kontot först om det inte finns. */
    suspend fun addAdmin(email: String, password: String) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val mail = email.trim()
        if (password.isNotEmpty()) {
            try {
                request("/auth/v1/signup", "POST", JSONObject().put("email", mail).put("password", password).toString())
            } catch (e: Exception) {
                val m = (e.message ?: "").lowercase()
                if (!(m.contains("already") || m.contains("registered") || m.contains("exists"))) throw e
            }
        }
        try {
            request("/rest/v1/rpc/admin_add", "POST", JSONObject().put("p_email", mail).toString(), token)
        } catch (e: Exception) { throw explain(e) }
    }

    suspend fun removeAdmin(id: String) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        try {
            request("/rest/v1/rpc/admin_remove", "POST", JSONObject().put("p_user", id).toString(), token)
        } catch (e: Exception) { throw explain(e) }
    }

    // MARK: Katalog

    fun loadAsync() { scope.launch { load() } }

    suspend fun load() {
        // No database connected yet
        if (base.isEmpty()) { state = if (all.isEmpty()) State.ERROR else State.OK; return }
        scope.launch { loadAnnouncement() }
        try {
            // Supabase skickar högst 1000 rader per anrop, så katalogen hämtas i omgångar
            val list = mutableListOf<Podcast>()
            val page = 1000
            while (true) {
                val json = request("/rest/v1/podcasts?select=*&order=sort_order.asc,created_at.desc,id.asc&limit=$page&offset=${list.size}")
                // Tolka svaret i bakgrunden, inte på huvudtråden (annars hackar appen, särskilt på tv)
                val chunk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { JSONArray(json).objects().map(::toPodcast) }
                list += chunk
                if (chunk.size < page || list.size >= 20000) break
            }
            // Inget att göra om katalogen är oförändrad sedan förra hämtningen (den hämtas varannan minut)
            val changed = list.size != all.size || list.zip(all).any { (a, b) -> a != b }
            if (!changed && state == State.OK) return
            all.clear()
            all.addAll(list)
            // Hämta de små omslagen i förväg så listorna visas direkt, en gång per start och bara de första
            val loader = coil.Coil.imageLoader(ctx)
            val prefetch = if (prefetched) emptyList() else list.mapNotNull { it.artworkUrl }.take(300)
            prefetched = true
            // De första (det som syns på Hem och Podcast) direkt i minnet, resten bara till disken
            prefetch.forEachIndexed { i, u ->
                for (b in intArrayOf(400, 160)) {
                    val r = coil.request.ImageRequest.Builder(ctx)
                        .data(com.danielape.eartide.ui.smallArtworkUrl(u, b)).size(b).memoryCacheKey("$u#$b")
                    if (i >= 40) r.memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    loader.enqueue(r.build())
                }
            }
            state = State.OK
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { saveCache(list) }
            library.syncWithCatalog(list)
        } catch (_: Exception) {
            state = if (all.isEmpty()) State.ERROR else State.OK
        }
    }

    private var prefetched = false

    private fun saveCache(list: List<Podcast> = all.toList()) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        runCatching { cacheFile.writeText(a.toString()) }
    }

    // MARK: Admin

    private fun loadSession(): Session? {
        val raw = prefs.getString("adminSession") ?: return null
        return runCatching {
            val o = JSONObject(raw)
            Session(o.getString("access"), o.getString("refresh"), o.getDouble("expiresAt"), o.optString("email"))
        }.getOrNull()
    }

    private fun storeSession(s: Session?) {
        session = s
        prefs.putString(
            "adminSession",
            s?.let {
                JSONObject().put("access", it.access).put("refresh", it.refresh)
                    .put("expiresAt", it.expiresAt).put("email", it.email).toString()
            },
        )
    }

    private fun parseSession(json: String, email: String): Session {
        val o = JSONObject(json)
        val expiresIn = o.optDouble("expires_in", 3600.0)
        val now = System.currentTimeMillis() / 1000.0
        val expiresAt = if (o.has("expires_at")) o.optDouble("expires_at", now + expiresIn) else now + expiresIn
        val mail = o.optJSONObject("user")?.optStr("email") ?: email
        return Session(o.getString("access_token"), o.getString("refresh_token"), expiresAt, mail)
    }

    private suspend fun validToken(): String? {
        var s = session ?: return null
        if (System.currentTimeMillis() / 1000.0 > s.expiresAt - 60) {
            try {
                val body = JSONObject().put("refresh_token", s.refresh).toString()
                s = parseSession(request("/auth/v1/token?grant_type=refresh_token", "POST", body), s.email)
                storeSession(s)
            } catch (e: HttpException) {
                logout()
                return null
            } catch (e: Exception) {
                return null
            }
        }
        return s.access
    }

    fun checkAdminAsync() { scope.launch { checkAdmin() } }

    suspend fun checkAdmin(): Boolean {
        val token = validToken()
        if (token == null) { isAdmin = false; return false }
        isAdmin = try {
            JSONArray(request("/rest/v1/admins?select=user_id", token = token)).length() > 0
        } catch (e: HttpException) {
            false
        } catch (e: Exception) {
            isAdmin // nätverksfel: behåll läget
        }
        return isAdmin
    }

    /** Returnerar ett felmeddelande, eller null om inloggningen lyckades. */
    suspend fun login(email: String, password: String): String? {
        val body = JSONObject().put("email", email.trim()).put("password", password).toString()
        try {
            val s = parseSession(request("/auth/v1/token?grant_type=password", "POST", body), email.trim())
            storeSession(s)
            adminEmail = s.email
        } catch (e: HttpException) {
            return if (e.status == 400 || e.status == 401) "Fel e-post eller lösenord." else "Kunde inte logga in (${e.message})."
        } catch (e: Exception) {
            return "Kunde inte logga in. Kontrollera internetanslutningen."
        }
        if (!checkAdmin()) {
            logout()
            return "Kontot har inte admin-behörighet."
        }
        return null
    }

    fun logout() {
        val token = session?.access
        if (token != null) scope.launch { runCatching { request("/auth/v1/logout", "POST", token = token) } }
        storeSession(null)
        isAdmin = false
        adminEmail = ""
    }

    suspend fun add(p: Podcast) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val row = JSONObject()
            .put("feed_url", p.feedUrl).put("title", p.title).put("author", p.author)
            .put("artwork_url", p.artworkUrl ?: JSONObject.NULL)
            .put("category", p.category ?: JSONObject.NULL)
            .put("summary", (p.summary ?: "").take(2000))
        if (p.isAudiobook) row.put("kind", "audiobook")
        if (p.hidden) row.put("hidden", true)
        val json = try {
            request("/rest/v1/podcasts", "POST", row.toString(), token, "return=representation")
        } catch (e: Exception) { throw explain(e) }
        JSONArray(json).objects().firstOrNull()?.let {
            val np = toPodcast(it)
            all.removeAll { x -> x.feedUrl == np.feedUrl }
            all.add(0, np)
            saveCache()
        }
    }

    data class OpmlResult(val total: Int, val added: Int, val existed: Int, val failed: List<String>)

    /** Admin: lägger till alla poddar i en OPML-fil i katalogen. Hämtar fyra flöden åt gången. */
    suspend fun importOpml(data: ByteArray, asBook: Boolean = false, privateOnly: Boolean = false, progress: (Int, Int) -> Unit): OpmlResult {
        validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val seen = HashSet<String>()
        val found = Opml.parse(data)
            .map { it.first to FeedParser.normalize(it.second) }
            .filter { seen.add(it.second.lowercase()) }
        val todo = found.filter { !contains(it.second) }
        var existed = found.size - todo.size
        var added = 0
        val failed = mutableListOf<String>()
        var done = 0
        progress(0, todo.size)
        for (chunk in todo.chunked(4)) {
            val fetched = kotlinx.coroutines.coroutineScope {
                chunk.map { (title, feed) ->
                    async { title to runCatching { FeedParser.fetch(feed).podcast }.getOrNull()?.copy(kind = if (asBook) "audiobook" else "podcast", hidden = privateOnly) }
                }.map { it.await() }
            }
            for ((title, pod) in fetched) {
                if (pod == null) {
                    failed += title
                } else {
                    try {
                        if (!contains(pod.feedUrl)) add(pod)
                        added++
                    } catch (e: Exception) {
                        if ((e.message ?: "").contains("duplicate")) existed++ else failed += title
                    }
                }
                done++
                progress(done, todo.size)
            }
        }
        return OpmlResult(found.size, added, existed, failed)
    }

    /** "Ta bort" lägger podden i papperskorgen: den försvinner ur appen men kan återställas */
    suspend fun remove(p: Podcast) = removeMany(listOf(p))

    private fun idsOf(ps: List<Podcast>) = ps.mapNotNull { p -> p.catalogId ?: all.firstOrNull { it.feedUrl == p.feedUrl }?.catalogId }

    private suspend fun patchMany(ids: List<String>, fields: JSONObject) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        for (chunk in ids.chunked(50)) {
            val list = chunk.joinToString(",") { "\"$it\"" }
            try {
                request("/rest/v1/podcasts?id=in." + URLEncoder.encode("($list)", "UTF-8"), "PATCH", fields.toString(), token = token)
            } catch (e: Exception) { throw explain(e) }
        }
    }

    private fun setDeleted(ids: Set<String>, value: String?) {
        for (i in all.indices) if (all[i].catalogId in ids) all[i] = all[i].copy(deletedAt = value)
        saveCache()
    }

    /** Admin: lägger många i papperskorgen på en gång */
    suspend fun removeMany(ps: List<Podcast>) {
        val ids = idsOf(ps)
        val now = java.time.Instant.now().toString()
        patchMany(ids, JSONObject().put("deleted_at", now))
        setDeleted(ids.toSet(), now)
    }

    /** Tar tillbaka från papperskorgen */
    suspend fun restore(ps: List<Podcast>) {
        val ids = idsOf(ps)
        patchMany(ids, JSONObject().put("deleted_at", JSONObject.NULL))
        setDeleted(ids.toSet(), null)
    }

    /** Tar bort för alltid. Går bara för sådant som redan ligger i papperskorgen. */
    suspend fun deleteForever(ps: List<Podcast>) {
        val token = validToken() ?: throw Exception("Du är inte inloggad som admin.")
        val ids = idsOf(ps.filter { it.isTrashed })
        for (chunk in ids.chunked(50)) {
            val list = chunk.joinToString(",") { "\"$it\"" }
            try {
                request("/rest/v1/podcasts?id=in." + URLEncoder.encode("($list)", "UTF-8") + "&deleted_at=not.is.null", "DELETE", token = token)
            } catch (e: Exception) { throw explain(e) }
            val gone = chunk.toSet()
            all.removeAll { it.catalogId in gone }
        }
        saveCache()
        library.syncWithCatalog(all.toList())
    }
}
