package com.danielape.eartide

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.URL
import java.security.MessageDigest

/** One show in a source file. Everything except an identifier can be missing. */
data class SourceShow(
    val key: String,
    val id: String?,
    val feed: String?,
    val title: String?,
    val author: String?,
    val image: String?,
    val description: String?,
    val category: String?,
    val language: String?,
    val audiobook: Boolean?,
    val episodes: List<Episode>,
    /** A web page about the show, from a search source */
    val link: String? = null,
    /** The only sound is a short sample */
    val isSample: Boolean = false,
) {
    fun toPodcast() = Podcast(
        feedUrl = key, title = title ?: feed?.let { f -> runCatching { URL(f).host.removePrefix("www.") }.getOrNull() } ?: "Podcast", author = author ?: "", artworkUrl = image,
        summary = description, category = category, language = language, kind = if (audiobook == true) "audiobook" else "podcast",
    )

    /** Puts this show's details on top of a podcast. Only fields that exist here are changed. */
    fun dress(p: Podcast) = p.copy(
        title = title ?: p.title, author = author ?: p.author, artworkUrl = image ?: p.artworkUrl,
        summary = description ?: p.summary, category = category ?: p.category, language = language ?: p.language,
        kind = when (audiobook) { true -> "audiobook"; false -> "podcast"; null -> p.kind },
    )
}

data class ParsedSource(
    val type: String, val name: String, val author: String?, val shows: List<SourceShow>, val skipped: Int,
    /** Set when the source asks another service instead of listing shows */
    val service: SourceService? = null,
) {
    /** "3 shows" or "Search and 8 lists" */
    val contents: String get() = if (service?.search?.sound == true) "Audio search" else if (service == null) (if (shows.size == 1) "1 show" else "${shows.size} shows") else {
        val lists = service.sections.size.let { if (it == 1) "1 list" else "$it lists" }
        when { service.search == null -> lists.replaceFirstChar { it.uppercase() }; service.sections.isEmpty() -> "Search"; else -> "Search and $lists" }
    }
}

data class Source(
    /** The link, or "file:..." for a file picked on the phone */
    val url: String,
    val enabled: Boolean,
    val updatedAt: Long,
    val raw: String,
    val parsed: ParsedSource,
    val error: String? = null,
) {
    val isFile: Boolean get() = url.startsWith("file:")
    val isMetadata: Boolean get() = parsed.type == "metadata"
}

class SourceException(message: String) : Exception(message)

/** Reads provider and metadata files. The format is described in docs/SOURCES.md. */
object SourceFormat {
    private const val MAX_SHOWS = 5000

    fun hash(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)

    private fun text(o: JSONObject, vararg names: String): String? =
        names.firstNotNullOfOrNull { n -> if (o.isNull(n)) null else o.opt(n)?.let { if (it is String || it is Number) it.toString().trim() else null }?.takeIf { it.isNotEmpty() } }

    /** Web links only. Links can be relative to the source file. */
    private fun link(value: String?, base: String): String? {
        if (value == null) return null
        val full = if (value.contains("://")) value
        else if (base.startsWith("http")) runCatching { URL(URL(base), value).toString() }.getOrNull() ?: return null
        else return null
        val l = full.lowercase()
        return full.takeIf { l.startsWith("https://") || l.startsWith("http://") }
    }

    private fun date(s: String?): Long? {
        if (s == null) return null
        runCatching { return java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        runCatching { return java.time.LocalDate.parse(s.take(10)).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        return FeedParser.parseDate(s)
    }

    fun parse(raw: String, sourceUrl: String): ParsedSource {
        val root: Any = try {
            JSONTokener(ServiceFormat.clean(raw.removePrefix("﻿"))).nextValue()
        } catch (e: JSONException) {
            throw SourceException("The file is not valid JSON.")
        }
        val head = root as? JSONObject
        if (head?.optString("type")?.lowercase() in setOf("torrent", "magnet", "usenet", "nzb")) throw SourceException(ServiceFormat.NO_TORRENTS)
        if (head != null && head.optJSONArray("shows") == null && ServiceFormat.isService(head)) {
            val host = if (sourceUrl.startsWith("http")) runCatching { URL(sourceUrl).host }.getOrNull() else null
            return ParsedSource("service", text(head, "name", "title") ?: host ?: "My source", text(head, "author"), emptyList(), 0, ServiceFormat.parse(head))
        }
        // Also accepts a bare list of shows
        val list = (root as? JSONArray) ?: head?.optJSONArray("shows") ?: head?.optJSONArray("podcasts")
            ?: throw SourceException("The file has no \"shows\", \"search\", \"discover\" or \"request\".")
        val type = when (head?.optString("type")?.lowercase()) {
            null, "", "provider" -> "provider"
            "metadata" -> "metadata"
            else -> throw SourceException("\"type\" must be \"provider\" or \"metadata\".")
        }
        if (list.length() > MAX_SHOWS) throw SourceException("The file has more than $MAX_SHOWS shows.")
        val fallback = if (sourceUrl.startsWith("http")) runCatching { URL(sourceUrl).host }.getOrNull() else null
        val shows = mutableListOf<SourceShow>()
        var skipped = 0
        for (i in 0 until list.length()) {
            val found: SourceShow? = when (val item = list.opt(i)) {
                // A plain link to a feed is enough in a provider
                is String -> link(item.trim(), sourceUrl)?.let {
                    SourceShow(it, null, it, null, null, null, null, null, null, null, emptyList())
                }
                is JSONObject -> readShow(item, type, sourceUrl)
                else -> null
            }
            if (found == null) skipped++ else shows += found
        }
        if (shows.isEmpty()) throw SourceException("No usable shows were found in the file.")
        return ParsedSource(type, head?.let { text(it, "name", "title") } ?: fallback ?: "My source", head?.let { text(it, "author") }, shows.distinctBy { it.key }, skipped)
    }

    private fun readShow(o: JSONObject, type: String, sourceUrl: String): SourceShow? {
        val feed = link(text(o, "feed", "rss", "feedUrl"), sourceUrl)
        val id = text(o, "id")
        val title = text(o, "title", "name")
        val image = link(text(o, "image", "artwork", "cover"), sourceUrl)
        val audiobook = when (text(o, "kind")?.lowercase()) { "audiobook" -> true; "podcast" -> false; else -> null }
        val author = text(o, "author")
        if (type == "metadata") {
            if (feed == null && id == null) return null
            return SourceShow(feed ?: "id:$id", id, feed, title, author, image, text(o, "description"), text(o, "category"), text(o, "language"), audiobook, emptyList())
        }
        val key = feed ?: ("source:" + hash(sourceUrl) + ":" + (id ?: title?.let { hash(it) } ?: return null))
        val parsed = if (feed != null) emptyList() else readEpisodes(o.optJSONArray("episodes"), key, title ?: "Podcast", image, sourceUrl)
        if (feed == null && parsed.isEmpty()) return null
        // The app wants the newest episode first. Audiobooks are written from chapter one in the file.
        val ordered = when {
            audiobook == true -> parsed.reversed()
            parsed.all { it.pubDate != null } -> parsed.sortedByDescending { it.pubDate }
            else -> parsed
        }
        return SourceShow(key, id, feed, title, author, image, text(o, "description"), text(o, "category"), text(o, "language"), audiobook, ordered)
    }

    private fun readEpisodes(list: JSONArray?, key: String, show: String, image: String?, sourceUrl: String): List<Episode> {
        if (list == null) return emptyList()
        return list.objects().mapIndexedNotNull { i, e ->
            val audio = link(text(e, "audio", "url", "audioUrl"), sourceUrl) ?: return@mapIndexedNotNull null
            Episode(
                id = key + "#" + (text(e, "id") ?: hash(audio)),
                podcastFeed = key, podcastTitle = show,
                title = text(e, "title", "name") ?: "Episode ${i + 1}",
                summary = stripHtml(text(e, "description")),
                audioUrl = audio,
                pubDate = date(text(e, "date", "published")),
                duration = FeedParser.parseDuration(text(e, "duration")),
                artworkUrl = link(text(e, "image"), sourceUrl) ?: image,
            )
        }.distinctBy { it.id }
    }
}

/**
 * Sources that the user has added: JSON files that bring podcasts into the app.
 * A provider lists shows, with a feed or with direct audio links. A metadata file improves covers, titles and descriptions.
 * A search source asks another service, so what you search for is sent there.
 * Sources are stored on the phone only.
 */
object Sources {
    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val MAX_AGE = 6 * 3600_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var dir: File

    val list = mutableStateListOf<Source>()
    var isBusy by mutableStateOf(false)
        private set

    private val metadata by derivedStateOf {
        val map = HashMap<String, SourceShow>()
        list.filter { it.enabled && it.isMetadata }.forEach { s ->
            s.parsed.shows.forEach { show ->
                show.feed?.let { map.putIfAbsent(it.lowercase(), show) }
                show.id?.let { map.putIfAbsent("id:$it", show) }
            }
        }
        map
    }

    private val provided by derivedStateOf {
        val map = LinkedHashMap<String, SourceShow>()
        list.filter { it.enabled && !it.isMetadata }.forEach { s -> s.parsed.shows.forEach { map.putIfAbsent(it.key, it) } }
        map
    }

    /** All shows from the providers, with metadata applied */
    val podcasts: List<Podcast> by derivedStateOf {
        provided.values.map { show ->
            val found = details[show.key]
            withMetadata(if (found != null) show.dress(found) else show.toPodcast())
        }
    }

    /** Titles and covers read from the feed, for shows that are only a link in the source file */
    private val details = mutableStateMapOf<String, Podcast>()
    private val detailsFile get() = File(dir, "details.cache")
    private var isFilling = false

    private suspend fun fillDetails() {
        if (isFilling) return
        isFilling = true
        try {
            val missing = provided.values.filter { it.title == null && it.feed != null && it.key !in details }.map { it.key }
            for (group in missing.chunked(6)) {
                coroutineScope {
                    group.map { key -> async { key to runCatching { FeedParser.fetch(key).podcast }.getOrNull() } }.awaitAll()
                }.forEach { (key, p) -> if (p != null) details[key] = p.copy(feedUrl = key) }
                val json = JSONArray().also { a -> details.values.forEach { a.put(it.toJson()) } }.toString()
                withContext(Dispatchers.IO) { runCatching { detailsFile.writeText(json) } }
            }
        } finally {
            isFilling = false
        }
    }

    fun withMetadata(p: Podcast): Podcast {
        if (metadata.isEmpty()) return p
        val show = metadata[p.feedUrl.lowercase()] ?: provided[p.feedUrl]?.id?.let { metadata["id:$it"] } ?: return p
        return show.dress(p)
    }

    /** Used when a feed has been read: the provider's details first, then the metadata files */
    fun dress(p: Podcast): Podcast {
        val own = provided[p.feedUrl]
        return withMetadata(if (own != null && p.catalogId == null) own.dress(p) else p)
    }

    // MARK: Search sources

    data class Row(val id: String, val title: String, val source: String, val podcasts: List<Podcast>)
    private data class Loaded(val at: Long, val keys: List<String>)

    /** What the services have answered: every list, and the details of every title in them */
    private val rows = mutableStateMapOf<String, Loaded>()
    private val items = mutableStateMapOf<String, SourceShow>()
    private val itemsFile get() = File(dir, "items.cache")
    private val calls = HashMap<String, ArrayDeque<Long>>()
    private val callLock = kotlinx.coroutines.sync.Mutex()
    var isLoadingRows by mutableStateOf(false)
        private set

    val hasSearch: Boolean get() = list.any { it.enabled && it.parsed.service?.search != null }

    /** The lists from search sources, with podcasts or audiobooks */
    fun rows(books: Boolean): List<Row> = list.filter { it.enabled }.flatMap { s ->
        s.parsed.service?.sections.orEmpty().mapNotNull { sec ->
            val id = s.url + "#" + sec.id
            val pods = rows[id]?.keys.orEmpty().mapNotNull { items[it]?.toPodcast() }.filter { it.isAudiobook == books }.map { withMetadata(it) }
            if (pods.isEmpty()) null else Row(id, sec.title, s.parsed.name, pods)
        }
    }

    /** The web page for a title that this app can't play in full */
    fun page(key: String): String? = items[key]?.link
    fun isSample(key: String): Boolean = items[key]?.isSample == true

    /** A title where the source has the whole sound */
    data class Copy(val podcast: Podcast, val score: Int)

    fun hasWholeSound(key: String): Boolean = !key.startsWith("item:") || items[key]?.let { it.episodes.isNotEmpty() && !it.isSample } == true

    /** The sources that can be asked for the whole sound of a title, except the one it came from */
    fun copySources(key: String): List<Source> = list.filter { s ->
        s.enabled && !s.isMetadata && (s.parsed.service == null || s.parsed.service.search != null) && !key.startsWith("item:" + SourceFormat.hash(s.url) + ":")
    }

    /** The same title in another source, best match first */
    suspend fun copies(s: Source, p: Podcast): List<Copy> {
        val call = s.parsed.service?.search
        val code = p.feedUrl.substringAfterLast(':')
        val ask = Ask(BookMatch.query(p.title), p.author, isbn = code.takeIf { isbn.matches(it) } ?: "", asin = code.takeIf { asin.matches(it) } ?: "")
        val shows = if (call == null) s.parsed.shows else ask(s, call, ask).also { remember(it) }
        return shows.filter { it.feed != null || (it.episodes.isNotEmpty() && !it.isSample) }
            .map { withMetadata(it.toPodcast()) }.filter { it.isAudiobook == p.isAudiobook }
            .map { Copy(it, BookMatch.best(p.title, p.author, it.title, it.author)) }
            .filter { it.score > 0 }.sortedByDescending { it.score }.take(6)
    }

    private val isbn = Regex("""(97[89])?\d{9}[\dXx]""")
    private val asin = Regex("""B0[A-Z0-9]{8}""")

    /** True until the user has added the key that the service wants */
    fun lacksKey(s: Source): Boolean = s.parsed.service?.let { v -> v.needsKey && v.hosts.any { SourceKeys.get(s.url, it) == null } } == true

    fun setKey(s: Source, key: String) {
        val service = s.parsed.service ?: return
        SourceKeys.removeAll(s.url)
        service.hosts.forEach { SourceKeys.set(s.url, it, key.trim()) }
        replace(s.copy(error = null))
        scope.launch { loadRows(force = true) }
    }

    /** Keeps to the number of questions per minute that the source asks for */
    private suspend fun ask(s: Source, call: ServiceCall, ask: Ask): List<SourceShow> {
        val service = s.parsed.service ?: return emptyList()
        if (!call.canAsk(ask)) return emptyList()
        val key = if (service.needsKey) SourceKeys.get(s.url, call.host) ?: throw SourceException("Needs your own key. Add it in Settings > Sources.") else ""
        callLock.lock()
        try {
            val log = calls.getOrPut(s.url) { ArrayDeque() }
            while (log.isNotEmpty() && System.currentTimeMillis() - log.first() > 60_000) log.removeFirst()
            if (log.size >= service.perMinute) kotlinx.coroutines.delay((60_000 - (System.currentTimeMillis() - log.first())).coerceIn(0, 60_000))
            log.addLast(System.currentTimeMillis())
        } finally {
            callLock.unlock()
        }
        suspend fun get() = Net.request(call.address(ask, key), call.method, call.headers(service.auth, key, ask), call.payload(ask, key), call.timeoutMs)
        val data = try { get() } catch (e: HttpException) {
            // Some services answer "not found" when a search has no results
            if (e.status == 404 && ask.query.isNotEmpty()) return emptyList()
            if (e.status != 429) throw e
            kotlinx.coroutines.delay(service.retryMs)
            get()
        }
        if (data.size > MAX_BYTES) throw SourceException("The answer is too big.")
        return withContext(Dispatchers.Default) { ServiceFormat.shows(String(data, Charsets.UTF_8), call, s.url) }
    }

    private fun remember(shows: List<SourceShow>) = shows.forEach { if (it.feed == null || items[it.key] == null) items[it.key] = it }

    /** Loads the lists that are missing or older than twelve hours */
    suspend fun loadRows(force: Boolean = false) {
        if (isLoadingRows) return
        isLoadingRows = true
        try {
            for (s in list.filter { it.enabled && it.parsed.service != null && !lacksKey(it) }) {
                val due = s.parsed.service!!.sections.filter { force || System.currentTimeMillis() - (rows[s.url + "#" + it.id]?.at ?: 0L) > 12 * 3600_000L }
                var failure: String? = null
                for (group in due.chunked(3)) coroutineScope {
                    group.map { sec ->
                        async {
                            try {
                                val shows = ask(s, sec.call, Ask(""))
                                remember(shows)
                                rows[s.url + "#" + sec.id] = Loaded(System.currentTimeMillis(), shows.map { it.key })
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                android.util.Log.w("Sources", sec.title, e)
                                failure = "Some lists could not be loaded (${if (e is HttpException) "error ${e.status}" else "no answer"})."
                            }
                        }
                    }.awaitAll()
                }
                val all = s.parsed.service.sections
                val empty = all.count { rows[s.url + "#" + it.id]?.keys?.isEmpty() == true }
                if (failure == null && empty > 0) failure = "The service has no titles for $empty of ${all.size} lists."
                if (due.isNotEmpty()) list.firstOrNull { it.url == s.url }?.let { if (it.error != failure) replace(it.copy(error = failure)) }
                if (due.isNotEmpty()) saveItems()
            }
        } finally {
            isLoadingRows = false
        }
    }

    /** Asks every search source at the same time. A source that does not answer is left out. */
    suspend fun search(query: String, books: Boolean): List<Row> = coroutineScope {
        list.filter { it.enabled }.mapNotNull { s -> s.parsed.service?.search?.let { s to it } }.map { (s, call) ->
            async {
                val shows = try { ask(s, call, Ask(query)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                    android.util.Log.w("Sources", "search", e); emptyList()
                }
                remember(shows)
                Row(s.url, s.parsed.name, s.parsed.name, shows.map { withMetadata(it.toPodcast()) }.filter { it.isAudiobook == books })
            }
        }.awaitAll().filter { it.podcasts.isNotEmpty() }
    }

    /** Keeps titles that are in a list or in the library, so they open without internet */
    private suspend fun saveItems() {
        val keep = rows.values.flatMap { it.keys }.toHashSet() + EartideApp.library.subscriptions.map { it.feedUrl } + EartideApp.library.history.map { it.podcastFeed }
        val o = JSONObject()
        o.put("rows", JSONObject().also { r -> rows.forEach { (k, v) -> r.put(k, JSONObject().put("at", v.at).put("keys", JSONArray(v.keys))) } })
        o.put("items", JSONArray().also { a -> items.values.filter { it.key in keep }.forEach { a.put(itemJson(it)) } })
        withContext(Dispatchers.IO) { runCatching { itemsFile.writeText(o.toString()) } }
    }

    /** Followed or opened from a search: saved at once */
    fun keep(key: String) { if (items.containsKey(key)) scope.launch { saveItems() } }

    private fun itemJson(s: SourceShow) = JSONObject().put("key", s.key).putOpt("id", s.id).putOpt("feed", s.feed).putOpt("title", s.title).putOpt("author", s.author)
        .putOpt("image", s.image).putOpt("description", s.description).putOpt("category", s.category).putOpt("language", s.language)
        .put("book", s.audiobook == true).putOpt("link", s.link).put("sample", s.isSample)
        .also { o -> s.episodes.firstOrNull()?.let { e -> o.put("audio", e.audioUrl).put("audioTitle", e.title).putOpt("duration", e.duration) } }

    private fun itemFrom(o: JSONObject): SourceShow {
        val key = o.getString("key")
        val title = o.optStr("title") ?: "Podcast"
        val audio = o.optStr("audio")
        return SourceShow(key, o.optStr("id"), o.optStr("feed"), title, o.optStr("author"), o.optStr("image"), o.optStr("description"), o.optStr("category"), o.optStr("language"),
            o.optBoolean("book"), if (audio == null) emptyList() else listOf(Episode(id = "$key#" + SourceFormat.hash(audio), podcastFeed = key, podcastTitle = title,
                title = o.optStr("audioTitle") ?: title, audioUrl = audio, artworkUrl = o.optStr("image"), duration = o.optDouble("duration").takeIf { !it.isNaN() })),
            o.optStr("link"), o.optBoolean("sample"))
    }

    /** Shows that have their episodes in the source file have no feed to fetch */
    fun result(key: String): FeedParser.Result? {
        if (key.startsWith("item:")) {
            val show = items[key] ?: throw FeedParser.FeedException("The source for this show is turned off or removed.")
            val p = withMetadata(show.toPodcast())
            return FeedParser.Result(p, show.episodes.map { it.copy(podcastTitle = p.title) })
        }
        if (!key.startsWith("source:")) return null
        val show = provided[key] ?: throw FeedParser.FeedException("The source for this show is turned off or removed.")
        val p = withMetadata(show.toPodcast())
        return FeedParser.Result(p, show.episodes.map { it.copy(podcastTitle = p.title) })
    }

    fun open(context: Context) {
        dir = File(context.filesDir, "sources").apply { mkdirs() }
        SourceKeys.open(context)
        runCatching {
            if (detailsFile.exists()) JSONArray(detailsFile.readText()).objects().forEach { o -> Podcast.fromJson(o).let { details[it.feedUrl] = it } }
        }
        runCatching {
            if (itemsFile.exists()) {
                val o = JSONObject(itemsFile.readText())
                (o.optJSONArray("items") ?: JSONArray()).objects().forEach { i -> itemFrom(i).let { items[it.key] = it } }
                o.optJSONObject("rows")?.let { r ->
                    r.keys().forEach { k ->
                        val v = r.getJSONObject(k)
                        val keys = v.optJSONArray("keys") ?: JSONArray()
                        rows[k] = Loaded(v.optLong("at"), (0 until keys.length()).map { keys.getString(it) })
                    }
                }
            }
        }
        dir.listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.lastModified() }?.forEach { f ->
            runCatching {
                val o = JSONObject(f.readText())
                val url = o.getString("url")
                val raw = o.getString("raw")
                list += Source(url, o.optBoolean("enabled", true), o.optLong("updatedAt"), raw, SourceFormat.parse(raw, url))
            }
        }
    }

    private fun file(url: String) = File(dir, SourceFormat.hash(url) + ".json")

    private suspend fun store(s: Source) = withContext(Dispatchers.IO) {
        val o = JSONObject().put("url", s.url).put("enabled", s.enabled).put("updatedAt", s.updatedAt).put("raw", s.raw)
        val tmp = File(dir, "source.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file(s.url))
    }

    /** Fixes common links: adds https and turns a GitHub page into the raw file */
    fun normalize(input: String): String {
        var s = input.trim()
        if (!s.lowercase().startsWith("http")) s = "https://$s"
        Regex("""^https?://github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""").find(s)?.let { m ->
            s = "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}/${m.groupValues[3].substringBefore('?')}"
        }
        return s
    }

    private suspend fun download(url: String): String {
        val data = try {
            Net.request(url, headers = mapOf("Accept" to "application/json, text/plain, */*"))
        } catch (e: HttpException) {
            throw SourceException(if (e.status == 404) "The file was not found (404). Check the link." else "The server answered with an error (${e.status}).")
        } catch (e: java.net.UnknownHostException) {
            throw SourceException("Can't find that address. Check the link and your connection.")
        } catch (e: java.io.IOException) {
            throw SourceException("Can't reach the link. Check your connection.")
        }
        if (data.size > MAX_BYTES) throw SourceException("The file is too big (more than 8 MB).")
        return String(data, Charsets.UTF_8)
    }

    suspend fun addLink(input: String): Source {
        // Someone pasted the file itself
        if (input.trim().firstOrNull().let { it == '{' || it == '[' }) return addFile(input.toByteArray())
        val url = normalize(input)
        if (list.any { it.url.equals(url, ignoreCase = true) }) throw SourceException("You have already added this source.")
        isBusy = true
        try {
            return put(url, download(url))
        } finally {
            isBusy = false
        }
    }

    suspend fun addFile(data: ByteArray): Source {
        if (data.size > MAX_BYTES) throw SourceException("The file is too big (more than 8 MB).")
        val raw = String(data, Charsets.UTF_8)
        val url = "file:" + SourceFormat.hash(raw)
        if (list.any { it.url == url }) throw SourceException("You have already added this source.")
        return put(url, raw)
    }

    private suspend fun put(url: String, raw: String): Source {
        val parsed = withContext(Dispatchers.Default) { SourceFormat.parse(raw, url) }
        val s = Source(url, true, System.currentTimeMillis(), raw, parsed)
        store(s)
        list += s
        EartideApp.library.applySources()
        scope.launch { fillDetails() }
        if (parsed.service != null) scope.launch { loadRows() }
        return s
    }

    private fun replace(s: Source) {
        val i = list.indexOfFirst { it.url == s.url }
        if (i >= 0) list[i] = s
    }

    fun setEnabled(s: Source, on: Boolean) {
        val new = s.copy(enabled = on)
        replace(new)
        scope.launch {
            store(new)
            changed(new)
            if (on && new.parsed.service != null) loadRows()
        }
    }

    fun remove(s: Source) {
        list.removeAll { it.url == s.url }
        rows.keys.filter { it.startsWith(s.url + "#") }.forEach { rows.remove(it) }
        file(s.url).delete()
        SourceKeys.removeAll(s.url)
        scope.launch { changed(s) }
    }

    /** Podcasts you follow get their own titles and covers back when a metadata file goes away */
    private suspend fun changed(s: Source) {
        if (s.isMetadata) EartideApp.library.reloadDetails()
        EartideApp.library.applySources()
    }

    /** Fetches the links again. Returns how many that failed. */
    suspend fun refresh(force: Boolean = false): Int {
        if (isBusy) return 0
        val now = System.currentTimeMillis()
        val due = list.filter { !it.isFile && it.enabled && (force || now - it.updatedAt > MAX_AGE) }
        if (due.isEmpty()) {
            scope.launch { fillDetails() }
            return 0
        }
        isBusy = true
        var failed = 0
        try {
            for (s in due) {
                try {
                    val raw = download(s.url)
                    val parsed = withContext(Dispatchers.Default) { SourceFormat.parse(raw, s.url) }
                    // The user may have turned it off or removed it while it was loading
                    val now2 = list.firstOrNull { it.url == s.url } ?: continue
                    val new = now2.copy(raw = raw, parsed = parsed, updatedAt = System.currentTimeMillis(), error = null)
                    replace(new)
                    store(new)
                } catch (e: SourceException) {
                    failed++
                    list.firstOrNull { it.url == s.url }?.let { replace(it.copy(error = e.message)) }
                }
            }
        } finally {
            isBusy = false
        }
        EartideApp.library.applySources()
        scope.launch { fillDetails() }
        return failed
    }
}
