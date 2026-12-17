package com.danielape.eartide

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

class HttpException(val status: Int, message: String) : Exception(message)

object Net {
    suspend fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Int = 20000,
    ): ByteArray = withContext(Dispatchers.IO) {
        var target = url
        var redirects = 0
        while (true) {
            val conn = URL(target).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = timeoutMs
                conn.readTimeout = timeoutMs
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "Eartide/1.0 (Android; podcast app)")
                headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (body != null) {
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                val status = conn.responseCode
                // HttpURLConnection följer inte http -> https av sig själv
                if (status in 301..308 && redirects < 5) {
                    val loc = conn.getHeaderField("Location")
                    if (loc != null) {
                        target = URL(URL(target), loc).toString()
                        redirects++
                        continue
                    }
                }
                if (status !in 200..299) {
                    val err = conn.errorStream?.use { it.readBytes() }?.toString(Charsets.UTF_8) ?: ""
                    var msg = "HTTP $status"
                    runCatching {
                        val o = JSONObject(err)
                        msg = listOf("error_description", "msg", "message", "error")
                            .firstNotNullOfOrNull { o.optStr(it) } ?: msg
                    }
                    throw HttpException(status, msg)
                }
                return@withContext conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ByteArray(0)
    }

    suspend fun download(url: String, dest: File, onProgress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        var target = url
        var redirects = 0
        while (true) {
            val conn = URL(target).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 30000
                conn.readTimeout = 60000
                conn.setRequestProperty("User-Agent", "Eartide/1.0 (Android; podcast app)")
                val status = conn.responseCode
                if (status in 301..308 && redirects < 8) {
                    val loc = conn.getHeaderField("Location")
                    if (loc != null) {
                        target = URL(URL(target), loc).toString()
                        redirects++
                        continue
                    }
                }
                if (status !in 200..299) throw HttpException(status, "HTTP $status")
                val tmp = File(dest.parentFile, dest.name + ".part")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                onProgress(1f)
                if (!tmp.renameTo(dest)) throw Exception("Kunde inte spara filen")
                return@withContext
            } finally {
                conn.disconnect()
            }
        }
    }
}

object FeedParser {
    data class Result(val podcast: Podcast, val episodes: List<Episode>) {
        /** Flödet ser ut som en ljudbok (se looksLikeAudiobook) */
        val isAudiobook: Boolean get() = podcast.isAudiobook
    }

    /** Ord som bara brukar finnas hos ljudböcker och kända ljudbokssajter */
    private val bookWords = listOf("ljudbok", "ljudböcker", "uppläsning", "audiobook", "audio book", "äänikirja",
        "hörbuch", "lydbok", "lydbog", "livre audio", "audiolibro", "librivox", "loyalbooks", "lit2go", "storynory")
    /** Avsnitt som heter "Kapitel 3", "Chapter 12", "Luku 4" … */
    private val chapterRegex = Regex("""(?i)(^|[\s\-–:|(])(kapitel|kap\.|chapter|ch\.|luku|kapittel)\s*\d+""")
    /** "Del 2", "Part 3", "Osa 1" – bara när flödet säger att det är en serie */
    private val partRegex = Regex("""(?i)(^|[\s\-–:|(])(del|part|osa)\s*\d+""")

    /** Gissar om ett flöde är en ljudbok, samma regler som i iPhone-appen */
    fun looksLikeAudiobook(meta: List<String>, type: String, episodeTitles: List<String>): Boolean {
        val text = meta.joinToString(" ").lowercase()
        if (bookWords.any { text.contains(it) }) return true
        val n = episodeTitles.size
        if (n < 3) return false
        val chapters = episodeTitles.count { chapterRegex.containsMatchIn(it) }
        if (chapters >= n * 0.6) return true
        if (type == "serial" && n <= 60) {
            val parts = episodeTitles.count { partRegex.containsMatchIn(it) }
            if (chapters + parts >= n * 0.9) return true
        }
        return false
    }

    class FeedException(message: String) : Exception(message)

    fun normalize(input: String): String {
        var s = input.trim().trim('"', '\'', '<', '>')
        val lower = s.lowercase()
        if (lower.startsWith("feed://")) s = "https://" + s.drop(7)
        else if (lower.startsWith("itpc://") || lower.startsWith("pcast://") || lower.startsWith("podcast://")) s = "https://" + s.substringAfter("://")
        if (!s.lowercase().startsWith("http")) s = "https://$s"
        return s
    }

    /**
     * Hämtar ett flöde. Klarar vanliga RSS- och Atom-flöden, Apple Podcasts-länkar
     * och webbsidor som länkar till sitt flöde. Ger alltid ett svar inom 40 sekunder.
     */
    suspend fun fetch(input: String): Result {
        Sources.result(input)?.let { return it }
        return try {
            withTimeout(40_000) { fetchInner(normalize(input), 0) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw FeedException("Det tog för lång tid att hämta flödet. Försök igen.")
        }
    }

    private suspend fun fetchInner(url: String, depth: Int): Result {
        if (depth > 2) throw FeedException("Hittade inget podcastflöde på länken.")

        // Apple Podcasts-länk → slå upp det riktiga RSS-flödet
        if (url.contains("podcasts.apple.com") || url.contains("itunes.apple.com/") && !url.contains("/lookup")) {
            val id = Regex("id(\\d{5,})").find(url)?.groupValues?.get(1)
            if (id != null) {
                val json = JSONObject(String(Net.request("https://itunes.apple.com/lookup?id=$id&entity=podcast")))
                val feed = json.optJSONArray("results")?.objects()?.firstNotNullOfOrNull { it.optStr("feedUrl") }
                    ?: throw FeedException("Podden har inget öppet RSS-flöde hos Apple.")
                return fetchInner(feed, depth + 1)
            }
        }
        if (url.contains("open.spotify.com")) {
            throw FeedException("Spotify-länkar har inget RSS-flöde. Använd Sök podd eller poddens RSS-länk.")
        }

        val data = try {
            Net.request(url, headers = mapOf("Accept" to "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.9, */*;q=0.5"), timeoutMs = 25000)
        } catch (e: HttpException) {
            throw FeedException(if (e.status == 404) "Flödet finns inte (404). Kontrollera länken." else "Servern svarade med fel (${e.status}).")
        } catch (e: java.net.UnknownHostException) {
            throw FeedException("Hittar inte adressen. Kontrollera länken och internetanslutningen.")
        } catch (e: java.io.IOException) {
            throw FeedException("Kunde inte nå länken. Kontrollera internetanslutningen.")
        }

        // En webbsida i stället för ett flöde → leta efter länken till flödet
        val head = String(data, 0, minOf(data.size, 4000), Charsets.UTF_8).trimStart('﻿', ' ', '\n', '\r', '\t').lowercase()
        if (head.startsWith("<!doctype html") || head.startsWith("<html") || (head.contains("<html") && !head.contains("<rss") && !head.contains("<feed"))) {
            val html = String(data, Charsets.UTF_8)
            val link = Regex("""<link[^>]+type=["']application/(?:rss|atom)\+xml["'][^>]*>""", RegexOption.IGNORE_CASE).find(html)?.value
            val href = link?.let { Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
                ?: throw FeedException("Länken går till en webbsida, inte ett RSS-flöde.")
            val abs = java.net.URL(java.net.URL(url), href.replace("&amp;", "&")).toString()
            return fetchInner(abs, depth + 1)
        }

        val result = withContext(Dispatchers.Default) { parse(url, data) }
        if (result.episodes.isEmpty() && result.podcast.title == "Podcast") {
            throw FeedException("Hittade inget podcastflöde på länken.")
        }
        return result
    }

    fun parse(feedUrl: String, data: ByteArray): Result {
        // Först strikt läsning; om flödet har fel i sig, försök igen i tolerant läge
        return try {
            parseWith(feedUrl, data, relaxed = false)
        } catch (e: Exception) {
            try {
                parseWith(feedUrl, data, relaxed = true)
            } catch (e2: Exception) {
                throw FeedException("Flödet gick inte att läsa. Är det en RSS-länk?")
            }
        }
    }

    private fun parseWith(feedUrl: String, data: ByteArray, relaxed: Boolean): Result {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val p = factory.newPullParser()
        if (relaxed) runCatching { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        p.setInput(ByteArrayInputStream(data), null)

        var channelTitle = ""
        var channelAuthor = ""
        var channelImage: String? = null
        var channelSummary = ""
        var channelCategory: String? = null
        val channelCategories = mutableListOf<String>()
        var channelType = ""
        var channelLink = ""
        var channelGenerator = ""
        val episodes = mutableListOf<Episode>()

        var inItem = false
        var depthInImage = false
        var item = mutableMapOf<String, String>()
        var itemImage: String? = null
        var itemAudio: String? = null
        var itemAudioIsAudio = false
        val text = StringBuilder()
        var guard = 0

        fun offerAudio(u: String?, type: String?) {
            if (u.isNullOrBlank()) return
            val isAudio = (type ?: "").startsWith("audio") ||
                Regex("""\.(mp3|m4a|aac|ogg|opus|wav)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(u)
            if (itemAudio == null || (isAudio && !itemAudioIsAudio)) {
                itemAudio = u.trim(); itemAudioIsAudio = isAudio
            }
        }

        try {
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (++guard > 3_000_000) break // skydd mot trasiga flöden som aldrig tar slut
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        text.setLength(0)
                        when (val name = p.name.lowercase()) {
                            "item", "entry" -> {
                                inItem = true; item = mutableMapOf(); itemImage = null; itemAudio = null; itemAudioIsAudio = false
                            }
                            "enclosure" -> if (inItem) offerAudio(p.getAttributeValue(null, "url"), p.getAttributeValue(null, "type"))
                            "media:content" -> if (inItem) offerAudio(p.getAttributeValue(null, "url"), p.getAttributeValue(null, "type") ?: p.getAttributeValue(null, "medium"))
                            "link" -> if (inItem && p.getAttributeValue(null, "rel") == "enclosure") {
                                offerAudio(p.getAttributeValue(null, "href"), p.getAttributeValue(null, "type"))
                            }
                            "itunes:image", "media:thumbnail" -> (p.getAttributeValue(null, "href") ?: p.getAttributeValue(null, "url"))?.let {
                                if (inItem) itemImage = itemImage ?: it else channelImage = channelImage ?: it
                            }
                            "image" -> if (!inItem) depthInImage = true
                            "itunes:category" -> if (!inItem) p.getAttributeValue(null, "text")?.let {
                                if (channelCategory == null) channelCategory = it
                                channelCategories += it
                            }
                            else -> if (name == "logo" && !inItem) depthInImage = true
                        }
                    }
                    XmlPullParser.TEXT -> text.append(p.text)
                    XmlPullParser.END_TAG -> {
                        val name = p.name.lowercase()
                        val value = text.toString().trim()
                        if (inItem) {
                            if (name == "item" || name == "entry") {
                                inItem = false
                                val audio = itemAudio
                                if (audio != null) {
                                    val guid = (item["guid"] ?: item["id"])?.takeIf { it.isNotEmpty() } ?: audio
                                    val summary = item["description"] ?: item["itunes:summary"] ?: item["summary"] ?: item["content:encoded"] ?: item["content"]
                                    episodes += Episode(
                                        id = "$feedUrl#$guid",
                                        podcastFeed = feedUrl,
                                        podcastTitle = channelTitle,
                                        title = stripHtml(item["title"]) ?: "Avsnitt",
                                        summary = stripHtml(summary),
                                        audioUrl = audio,
                                        pubDate = parseDate(item["pubdate"] ?: item["published"] ?: item["updated"] ?: item["dc:date"]),
                                        duration = parseDuration(item["itunes:duration"]),
                                        artworkUrl = itemImage,
                                    )
                                }
                            } else if (value.isNotEmpty() && !item.containsKey(name)) {
                                item[name] = value
                            }
                        } else {
                            when (name) {
                                "title" -> if (channelTitle.isEmpty() && !depthInImage) channelTitle = stripHtml(value) ?: ""
                                "itunes:author", "author", "name" -> if (channelAuthor.isEmpty() && value.isNotEmpty()) channelAuthor = value
                                "description", "itunes:summary", "subtitle" -> if (channelSummary.isEmpty() && !depthInImage) channelSummary = value
                                "url" -> if (depthInImage && channelImage == null && value.isNotEmpty()) channelImage = value
                                "itunes:type" -> channelType = value.lowercase()
                                "link" -> if (channelLink.isEmpty() && !depthInImage) channelLink = value
                                "generator" -> channelGenerator = value
                                "logo", "icon" -> if (channelImage == null && value.startsWith("http")) channelImage = value
                                "image" -> depthInImage = false
                            }
                            if (name == "logo") depthInImage = false
                        }
                        text.setLength(0)
                    }
                }
                ev = p.next()
            }
        } catch (e: Exception) {
            if (episodes.isEmpty()) throw e
        }
        if (channelTitle.isEmpty() && episodes.isEmpty()) throw FeedException("Inget podcastflöde hittades")

        val (title, cleanAuthor) = Podcast.cleanTitle(channelTitle.ifEmpty { "Podcast" }, channelAuthor)
        val podcast = Podcast(
            feedUrl = feedUrl, title = title, author = cleanAuthor, artworkUrl = channelImage,
            summary = stripHtml(channelSummary), category = channelCategory,
            kind = if (looksLikeAudiobook(
                    listOf(channelTitle, channelSummary, channelAuthor, channelLink, channelGenerator, feedUrl) + channelCategories,
                    channelType, episodes.map { it.title })) "audiobook" else "podcast",
        )
        var mapped = episodes
            .map { it.copy(podcastTitle = title, artworkUrl = it.artworkUrl ?: channelImage) }
            .distinctBy { it.id }
        // Ljudböcker (t.ex. LibriVox) har ofta samma eller inget datum på alla kapitel.
        // Då gäller flödets ordning: första kapitlet blir "äldst", så "Från början" börjar på kapitel 1.
        if (mapped.size > 1 && mapped.map { it.pubDate ?: 0L }.toSet().size <= 1) {
            val base = mapped.first().pubDate ?: 1_000_000_000_000L
            mapped = mapped.mapIndexed { i, e -> e.copy(pubDate = base + i * 1000L) }
        }
        val eps = mapped.sortedByDescending { it.pubDate ?: 0L }
        return Result(podcast, eps)
    }

    private val formats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm Z", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy",
        "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd",
    )

    fun parseDate(s: String?): Long? {
        val v = s?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        for (f in formats) {
            try {
                val fmt = SimpleDateFormat(f, Locale.US)
                fmt.isLenient = true
                if (f.endsWith("'Z'")) fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
                return fmt.parse(v)?.time ?: continue
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun parseDuration(s: String?): Double? {
        val v = s?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = v.split(":").mapNotNull { it.trim().toDoubleOrNull() }
        if (parts.isEmpty()) return null
        val total = parts.fold(0.0) { acc, x -> acc * 60 + x }
        return if (total > 0) total else null
    }
}

/** Sökning i Apples poddkatalog (bara för admin när poddar läggs till). */
object PodcastApi {
    data class Hit(val title: String, val author: String, val feedUrl: String, val artworkUrl: String?, val genre: String?)

    suspend fun search(term: String): List<Hit> {
        val q = URLEncoder.encode(term, "UTF-8")
        val data = Net.request("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=25&country=se&term=$q")
        val results = JSONObject(String(data)).optJSONArray("results") ?: JSONArray()
        return results.objects().mapNotNull { o ->
            val feed = o.optStr("feedUrl") ?: return@mapNotNull null
            Hit(
                title = o.optStr("collectionName") ?: o.optStr("trackName") ?: "Podcast",
                author = o.optStr("artistName") ?: "",
                feedUrl = feed,
                artworkUrl = o.optStr("artworkUrl600") ?: o.optStr("artworkUrl100"),
                genre = o.optStr("primaryGenreName"),
            )
        }.distinctBy { it.feedUrl }
    }
}


/** OPML: poddlistor som de flesta poddappar kan exportera och importera */
object Opml {
    /** Titel och flödesadress för varje podd i filen */
    fun parse(data: ByteArray): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        try {
            val xpp = XmlPullParserFactory.newInstance().newPullParser()
            xpp.setInput(ByteArrayInputStream(data), null)
            var ev = xpp.eventType
            var guard = 0
            while (ev != XmlPullParser.END_DOCUMENT && guard++ < 2_000_000) {
                if (ev == XmlPullParser.START_TAG && xpp.name.equals("outline", ignoreCase = true)) {
                    var feed: String? = null
                    var title: String? = null
                    var text: String? = null
                    for (i in 0 until xpp.attributeCount) {
                        when (xpp.getAttributeName(i).lowercase()) {
                            "xmlurl" -> feed = xpp.getAttributeValue(i)
                            "title" -> title = xpp.getAttributeValue(i)
                            "text" -> text = xpp.getAttributeValue(i)
                        }
                    }
                    if (!feed.isNullOrBlank()) out += (title ?: text ?: "Podcast") to feed.trim()
                }
                ev = xpp.next()
            }
        } catch (_: Exception) {
            // trasig fil – returnerar det som hann läsas
        }
        return out
    }

    fun build(pods: List<Podcast>): String {
        fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val body = pods.joinToString("\n") {
            "    <outline type=\"rss\" text=\"${x(it.title)}\" title=\"${x(it.title)}\" xmlUrl=\"${x(it.feedUrl)}\"/>"
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n  <head><title>Eartide podcasts</title></head>\n  <body>\n$body\n  </body>\n</opml>\n"
    }
}

/** Topplistor från Apple Podcasts (Finland, Sverige, USA). Sparas så att de syns direkt nästa gång. */
object TopCharts {
    data class Chart(val code: String, val title: String, val country: String)

    val countries = listOf(
        Chart("us", "Topp 50 i USA", "USA"),
        Chart("gb", "Topp 50 i Storbritannien", "Storbritannien"),
        Chart("ca", "Topp 50 i Kanada", "Kanada"),
        Chart("au", "Topp 50 i Australien", "Australien"),
        Chart("se", "Topp 50 i Sverige", "Sverige"),
        Chart("fi", "Topp 50 i Finland", "Finland"),
        Chart("no", "Topp 50 i Norge", "Norge"),
        Chart("dk", "Topp 50 i Danmark", "Danmark"),
        Chart("is", "Topp 50 i Island", "Island"),
    )

    val lists = androidx.compose.runtime.mutableStateMapOf<String, List<Podcast>>()
    private val loadedAt = mutableMapOf<String, Long>()
    private var restored = false

    /** Topics on the welcome pages, and Apple's categories that belong to them */
    val topics: List<Pair<String, Set<String>>> = listOf(
        "True crime" to setOf("True Crime"),
        "Comedy" to setOf("Comedy", "Comedy Interviews", "Improv", "Stand-Up"),
        "News" to setOf("News", "Daily News", "Politics", "News Commentary", "Entertainment News", "Business News", "Government"),
        "Society" to setOf("Society & Culture", "Documentary", "Personal Journals", "Relationships", "Philosophy"),
        "Sports" to setOf("Sports", "Sport", "Football", "Soccer", "Hockey", "Cricket", "Rugby", "Golf", "Running", "Basketball", "Baseball", "Fantasy Sports"),
        "History" to setOf("History"),
        "Business" to setOf("Business", "Investing", "Entrepreneurship", "Careers", "Marketing", "Management"),
        "Health" to setOf("Health & Fitness", "Mental Health", "Self-Improvement", "Medicine", "Nutrition", "Fitness", "Sexuality"),
    )

    /** The chart for the phone's country, filled up with the others in English */
    private fun nearby(): List<Podcast> {
        val here = java.util.Locale.getDefault().country.lowercase()
        return (listOf(here) + listOf("us", "gb", "ca", "au")).distinct().flatMap { lists[it] ?: emptyList() }.distinctBy { it.feedUrl }
    }

    fun inTopic(topic: String): List<Podcast> {
        val names = topics.firstOrNull { it.first == topic }?.second ?: return emptyList()
        return nearby().filter { it.category in names }
    }

    /** One from every topic at a time, so that all picked topics are seen at once */
    fun suggestions(picked: Set<String>): List<Podcast> {
        if (picked.isEmpty()) return nearby().take(24)
        val lists = topics.map { it.first }.filter { it in picked }.map { inTopic(it) }
        return (0 until 12).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }.distinctBy { it.feedUrl }.take(24)
    }

    fun title(code: String) = countries.firstOrNull { it.code == code }?.title ?: "Topplista"

    private fun restore() {
        if (restored) return
        restored = true
        for (c in countries) {
            val raw = EartideApp.prefs.getString("topchart.${c.code}") ?: continue
            runCatching {
                val o = JSONObject(raw)
                loadedAt[c.code] = o.optLong("at")
                lists[c.code] = (o.optJSONArray("items") ?: JSONArray()).objects().map {
                    Podcast(feedUrl = it.getString("f"), title = it.optStr("t") ?: "Podcast", author = it.optStr("a") ?: "",
                        artworkUrl = it.optStr("i"), category = it.optStr("c"))
                }
            }
        }
    }

    /** Hämtar listorna som är äldre än sex timmar */
    private fun store(code: String, items: List<Podcast>) {
        lists[code] = items
        loadedAt[code] = System.currentTimeMillis()
        val arr = JSONArray()
        items.forEach { p ->
            arr.put(JSONObject().put("f", p.feedUrl).put("t", p.title).put("a", p.author).put("i", p.artworkUrl).put("c", p.category))
        }
        EartideApp.prefs.putString("topchart.$code", JSONObject().put("at", loadedAt[code]).put("items", arr).toString())
    }

    /** Hämtar listorna som är äldre än sex timmar */
    suspend fun refresh() {
        restore()
        val stale = countries.filter { System.currentTimeMillis() - (loadedAt[it.code] ?: 0L) > 6 * 3600_000L }
        if (stale.isEmpty()) return
        val site = withContext(Dispatchers.IO) { loadCollected() }
        site?.forEach { (code, items) -> store(code, items) }
        // Whatever was missing there is fetched from Apple
        val missing = stale.filter { site?.containsKey(it.code) != true }
        if (missing.isEmpty()) return
        coroutineScope {
            missing.map { c ->
                async(Dispatchers.IO) {
                    c.code to runCatching { fetch(c.code) }.onFailure { android.util.Log.w("TopCharts", c.code, it) }.getOrNull()
                }
            }.awaitAll()
        }.forEach { (code, items) ->
            if (!items.isNullOrEmpty()) store(code, items)
        }
    }

    /** All charts in one small file that the repo updates every six hours */
    private suspend fun loadCollected(): Map<String, List<Podcast>>? = runCatching {
        val o = JSONObject(String(Net.request("https://raw.githubusercontent.com/Daniel-ape/eartide/charts/charts.json"))).getJSONObject("charts")
        countries.associate { c ->
            c.code to (o.optJSONArray(c.code) ?: JSONArray()).objects().map {
                Podcast(feedUrl = it.getString("f"), title = it.optStr("t") ?: "Podcast", author = it.optStr("a") ?: "",
                    artworkUrl = it.optStr("i"), category = it.optStr("c"))
            }
        }.filterValues { it.isNotEmpty() }.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private suspend fun fetch(cc: String): List<Podcast> {
        // Apple har två adresser för topplistorna; prova den nya först
        var ids = emptyList<String>()
        for (host in listOf("rss.marketingtools.apple.com", "rss.applemarketingtools.com")) {
            ids = runCatching {
                val top = JSONObject(String(Net.request("https://$host/api/v2/$cc/podcasts/top/50/podcasts.json")))
                (top.optJSONObject("feed")?.optJSONArray("results") ?: JSONArray()).objects().mapNotNull { it.optStr("id") }
            }.onFailure { android.util.Log.w("TopCharts", "$cc $host", it) }.getOrDefault(emptyList())
            if (ids.isNotEmpty()) break
        }
        if (ids.isEmpty()) return emptyList()
        val look = JSONObject(String(Net.request("https://itunes.apple.com/lookup?entity=podcast&country=$cc&id=${ids.joinToString(",")}")))
        val rank = ids.withIndex().associate { it.value to it.index }
        return (look.optJSONArray("results") ?: JSONArray()).objects()
            .sortedBy { rank[it.optLong("collectionId").toString()] ?: 999 }
            .mapNotNull { o ->
                val feed = o.optStr("feedUrl") ?: return@mapNotNull null
                Podcast(
                    feedUrl = feed,
                    title = o.optStr("collectionName") ?: "Podcast",
                    author = o.optStr("artistName") ?: "",
                    artworkUrl = o.optStr("artworkUrl600") ?: o.optStr("artworkUrl100"),
                    category = o.optStr("primaryGenreName"),
                )
            }.distinctBy { it.feedUrl }
    }
}
