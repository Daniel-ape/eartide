package com.danielape.eartide

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder

/**
 * A source that asks another service for its shows: a recipe with web addresses, and which fields to read in the answers.
 * `search` is used when someone searches, and every `discover` section becomes a row of covers.
 */
data class SourceService(val search: ServiceCall?, val sections: List<ServiceSection>, val perMinute: Int, val retryMs: Long, val auth: ServiceAuth? = null) {
    private val all get() = listOfNotNull(search) + sections.map { it.call }
    /** The user has to add a key of their own */
    val needsKey: Boolean get() = auth?.userProvided == true || all.any { it.hasKeyHole }
    /** A key belongs to these addresses, and is never sent to another one */
    val hosts: Set<String> get() = all.map { it.host }.toSet()
}

/** How the service wants the key */
data class ServiceAuth(val type: String, val header: String, val userProvided: Boolean)

/** What a source is asked for. A normal search only has the words. */
data class Ask(val query: String, val author: String = "", val isbn: String = "", val asin: String = "")

data class ServiceSection(val id: String, val title: String, val call: ServiceCall)

data class ServiceCall(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val body: String?,
    val timeoutMs: Int,
    val resultsPath: String,
    val mapping: Map<String, String>,
    /** true = audiobooks, false = podcasts, null = decided for every result */
    val audiobook: Boolean?,
    /** true = `url` in the mapping is the sound itself, not a web page */
    val sound: Boolean = false,
    val firstPage: Int = 1,
) {
    val host: String get() = runCatching { java.net.URI(address("")).host }.getOrNull()?.lowercase() ?: ""
    private val templates get() = listOfNotNull(url, body) + headers.values
    val hasKeyHole: Boolean get() = templates.any { ServiceFormat.asksFor(it, "user_api_key") }

    /** False when the recipe only asks for an ISBN or ASIN and the title has none */
    fun canAsk(ask: Ask): Boolean {
        val t = listOfNotNull(url, body)
        val words = t.any { s -> ServiceFormat.words.any { ServiceFormat.asksFor(s, it) } }
        val codes = t.any { ServiceFormat.asksFor(it, "isbn") && ask.isbn.isNotEmpty() || ServiceFormat.asksFor(it, "asin") && ask.asin.isNotEmpty() }
        return words || codes || t.none { ServiceFormat.asksFor(it, "isbn") || ServiceFormat.asksFor(it, "asin") }
    }

    /** The address with the search words in place */
    fun address(query: String): String = address(Ask(query))
    fun address(ask: Ask, key: String = ""): String = ServiceFormat.ascii(ServiceFormat.fill(url, ask, key, firstPage) { URLEncoder.encode(it, "UTF-8") })

    fun payload(ask: Ask, key: String = ""): String? = body?.let { b -> ServiceFormat.fill(b, ask, key, firstPage) { JSONObject.quote(it).drop(1).dropLast(1) } }

    /** The headers, with the key where the service wants it */
    fun headers(auth: ServiceAuth?, key: String, ask: Ask = Ask("")): Map<String, String> {
        val out = headers.mapValues { (_, v) -> ServiceFormat.fill(v, ask, key, firstPage) { it } }.toMutableMap()
        if (auth != null && key.isNotEmpty() && !hasKeyHole) out[auth.header] = when (auth.type) {
            "bearer" -> "Bearer $key"
            "basic" -> "Basic " + java.util.Base64.getEncoder().encodeToString(key.toByteArray())
            else -> key
        }
        return out
    }
}

/** Reads the recipe, and the answers from the service. The format is described in docs/SOURCES.md. */
object ServiceFormat {
    private val nameHole = Regex("""\{\{?\s*([A-Za-z_]+)\s*\}?\}""")
    val words = setOf("query", "search", "searchterm", "term", "q", "keyword", "title")
    /** Files that can't be played */
    private val notSound = Regex("""(^|\.)(zip|rar|7z|tar|gz|epub|pdf|mobi|azw3?|torrent|nzb)([?#].*)?$""", RegexOption.IGNORE_CASE)
    private val hole = Regex("""\{\{?\s*([A-Za-z0-9_.\[\]$]+)\s*\}?\}""")
    private val tags = Regex("<[^>]+>")

    fun isService(o: JSONObject) = o.optJSONObject("search") != null || o.opt("discover") != null || isSound(o)

    /** A Pageturner download source: one `request`, and the answers have links to the sound */
    private fun isSound(o: JSONObject) = o.optJSONObject("request") != null

    fun asksFor(template: String, name: String) = nameHole.findAll(template).any { it.groupValues[1].equals(name, true) }

    /** Everything is filled in at once, so that a title with {words} in it can't change the address */
    fun fill(template: String, ask: Ask, key: String, page: Int, write: (String) -> String): String = nameHole.replace(template) { m ->
        when (val name = m.groupValues[1].lowercase()) {
            in words -> write(ask.query)
            "author" -> write(ask.author)
            "isbn" -> write(ask.isbn)
            "asin" -> write(ask.asin)
            "user_api_key" -> write(key)
            "narrator", "year", "series", "series_position" -> ""
            "page" -> "$page"
            "offset" -> "0"
            "limit" -> "25"
            else -> m.value
        }
    }

    /** Takes away comments and commas at the end of lists, which people often leave in files they write by hand */
    fun clean(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        var quoted = false
        while (i < raw.length) {
            val c = raw[i]
            val next = raw.getOrNull(i + 1)
            if (quoted) {
                out.append(c)
                if (c == '\\' && next != null) { out.append(next); i++ } else if (c == '"') quoted = false
            } else if (c == '"') {
                quoted = true
                out.append(c)
            } else if (c == '/' && next == '/') {
                while (i < raw.length && raw[i] != '\n') i++
                continue
            } else if (c == '/' && next == '*') {
                i = raw.indexOf("*/", i + 2).let { if (it < 0) raw.length else it + 2 }
                continue
            } else {
                if (c == ']' || c == '}') {
                    val end = out.indexOfLast { !it.isWhitespace() }
                    if (end >= 0 && out[end] == ',') out.deleteCharAt(end)
                }
                out.append(c)
            }
            i++
        }
        return out.toString()
    }

    /** Letters such as å in an address have to be written as %C3%A5 */
    fun ascii(url: String): String = buildString {
        var i = 0
        while (i < url.length) {
            val n = Character.charCount(url.codePointAt(i))
            val part = url.substring(i, i + n)
            if (part[0].code in 33..126 && part[0] !in "\"<>\\^`{|}") append(part)
            else part.toByteArray().forEach { append("%%%02X".format(it)) }
            i += n
        }
    }

    private fun kind(value: Any?): Boolean? = when (value?.toString()?.lowercase()) {
        "audiobook", "audiobooks", "book" -> true
        "podcast", "podcasts" -> false
        else -> null
    }

    private fun strings(o: JSONObject?): Map<String, String> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        o.keys().forEach { k -> o.opt(k)?.let { v -> if (v is String || v is Number || v is Boolean) out[k] = v.toString() } }
        return out
    }

    /** `search` is the answer that a list without one of its own reads in the same way */
    private fun call(o: JSONObject?, fallback: Boolean?, search: JSONObject? = null, sound: Boolean = false): ServiceCall? {
        val req = o?.optJSONObject("request") ?: return null
        val res = o.optJSONObject("response") ?: search ?: JSONObject()
        val mapping = res.optJSONObject("mapping") ?: search?.optJSONObject("mapping")
        val type = res.optString("type", "json").lowercase()
        if (type.isNotEmpty() && type != "json") throw SourceException("This source reads \"$type\" answers. Eartide can only read \"json\".")
        var url = req.optString("url").trim()
        if (!url.lowercase().let { it.startsWith("https://") || it.startsWith("http://") }) return null
        strings(req.optJSONObject("params") ?: req.optJSONObject("query")).forEach { (k, v) ->
            url += (if ('?' in url) "&" else "?") + k + "=" + if (hole.containsMatchIn(v)) v else URLEncoder.encode(v, "UTF-8")
        }
        val body = req.opt("body")?.takeIf { it != JSONObject.NULL }?.toString()?.takeIf { it.isNotBlank() }
        val headers = strings(req.optJSONObject("headers")).toMutableMap()
        if (headers.keys.none { it.equals("accept", true) }) headers["Accept"] = "application/json"
        if (body != null && headers.keys.none { it.equals("content-type", true) }) headers["Content-Type"] = "application/json"
        return ServiceCall(
            url, if (req.optString("method", "GET").equals("POST", true)) "POST" else "GET", headers, body,
            req.optInt("timeout", if (sound) 30000 else 15000).coerceIn(3000, 120000), res.optString("resultsPath", res.optString("results", "")),
            strings(mapping), kind(o.opt("kind")) ?: fallback, sound, o.optJSONObject("pagination")?.optInt("startAt", 1) ?: 1,
        )
    }

    private fun auth(o: JSONObject?): ServiceAuth? {
        val type = when (o?.optString("type")?.lowercase()) {
            "bearer" -> "bearer"
            "basic" -> "basic"
            "apikey", "api_key", "api-key", "header" -> "apikey"
            else -> return null
        }
        val header = o!!.optString("headerName").trim().takeIf { h -> h.isNotEmpty() && h.all { it.isLetterOrDigit() || it in "-_" } }
        return ServiceAuth(type, header ?: if (type == "apikey") "X-API-Key" else "Authorization", o.optBoolean("userProvided", true))
    }

    private fun rate(o: JSONObject) = o.optJSONObject("rateLimit").let { r ->
        (r?.optInt("requestsPerMinute", 30) ?: 30).coerceIn(1, 120) to (r?.optLong("retryAfterMs", 3000) ?: 3000).coerceIn(500, 30000)
    }

    private fun parseSound(o: JSONObject): SourceService {
        val c = call(o, kind(o.opt("kind")) ?: true, sound = true) ?: throw SourceException("The file has no web address to ask.")
        if (listOf("url", "audio", "audioUrl", "streamUrl", "downloadUrl", "feed", "rss", "feedUrl").none { !c.mapping[it].isNullOrBlank() }) {
            throw SourceException(if (c.mapping.keys.any { it.lowercase() in setOf("magneturl", "magnet", "infohash") }) NO_TORRENTS else "The mapping has no \"url\" to the sound.")
        }
        val (perMinute, retry) = rate(o)
        return SourceService(c, emptyList(), perMinute, retry, auth(o.optJSONObject("auth")))
    }

    const val NO_TORRENTS = "Eartide can't use torrent sources. Sources with direct links work."

    fun parse(o: JSONObject): SourceService {
        if (o.optJSONObject("search") == null && o.opt("discover") == null) return parseSound(o)
        val answer = o.optJSONObject("search")?.optJSONObject("response")
        val can = o.optJSONObject("capabilities")
        val fallback = kind(o.opt("kind"))
        val search = if (can?.optBoolean("search", true) == false) null else call(o.optJSONObject("search"), fallback)
        val list = (o.opt("discover") as? JSONArray) ?: o.optJSONObject("discover")?.optJSONArray("sections") ?: JSONArray()
        val sections = if (can?.optBoolean("discover", true) == false) emptyList() else (0 until list.length()).mapNotNull { i ->
            val s = list.optJSONObject(i) ?: return@mapNotNull null
            val c = call(s, fallback, answer) ?: return@mapNotNull null
            val title = s.optString("title", s.optString("name")).ifBlank { "List ${i + 1}" }
            ServiceSection(s.optString("id").ifBlank { "$i" }, title, c)
        }.distinctBy { it.id }.take(40)
        if (search == null && sections.isEmpty()) throw SourceException("The file has no search or lists that Eartide can use.")
        val (perMinute, retry) = rate(o)
        return SourceService(search, sections, perMinute, retry, auth(o.optJSONObject("auth")))
    }

    /** Follows a path such as "data.items[0].name" */
    fun find(root: Any?, path: String): Any? {
        var at: Any? = root
        val steps = path.trim().removePrefix("$").replace("[", ".").replace("]", "").split(".").filter { it.isNotEmpty() && it != "*" }
        for (step in steps) {
            at = when (val here = at) {
                is JSONObject -> here.opt(step)
                is JSONArray -> step.toIntOrNull()?.let { here.opt(it) } ?: here.optJSONObject(0)?.opt(step)
                else -> null
            }
        }
        return at.takeIf { it != JSONObject.NULL }
    }

    private fun plain(v: Any?): String? = when (v) {
        null, JSONObject.NULL, is Boolean -> null
        is JSONArray -> (0 until v.length()).mapNotNull { plain(v.opt(it)) }.take(4).joinToString(", ")
        is JSONObject -> listOf("name", "title", "label", "url", "value").firstNotNullOfOrNull { k -> plain(v.opt(k)) }
        else -> v.toString()
    }?.trim()?.takeIf { it.isNotEmpty() }

    private fun read(item: JSONObject, path: String?): String? {
        if (path.isNullOrBlank()) return null
        if ('{' in path) { // "https://example.com/{id}.jpg"
            var complete = true
            val s = hole.replace(path) { m -> plain(find(item, m.groupValues[1])) ?: "".also { complete = false } }
            return s.takeIf { complete && it.isNotBlank() }
        }
        return plain(find(item, path))
    }

    private fun web(s: String?, base: String): String? {
        if (s == null) return null
        val full = if (s.startsWith("//")) "https:$s" else if ("://" in s) s else runCatching { java.net.URL(java.net.URL(base), s).toString() }.getOrNull() ?: return null
        return full.takeIf { it.lowercase().startsWith("http://") || it.lowercase().startsWith("https://") }
    }

    /** Apple sends small covers, but has the same picture in other sizes */
    private val appleSize = Regex("""/\d+x\d+(bb|cc)?([-.])""")
    private fun bigCover(url: String?) = if (url != null && "mzstatic.com" in url) appleSize.replace(url, "/600x600bb$2") else url

    /** The shows in an answer. Results with a feed are normal podcasts, the others get a page with what is known about them. */
    fun shows(raw: String, call: ServiceCall, sourceUrl: String): List<SourceShow> {
        val root = try { JSONTokener(raw.removePrefix("\uFEFF")).nextValue() } catch (e: JSONException) { throw SourceException("The answer was not JSON.") }
        val found = if (call.resultsPath.isBlank()) root else find(root, call.resultsPath)
        val list = found as? JSONArray
            ?: (found as? JSONObject)?.let { o -> o.keys().asSequence().mapNotNull { o.optJSONArray(it) }.firstOrNull() } ?: return emptyList()
        val m = call.mapping
        fun pick(item: JSONObject, vararg names: String): String? = names.firstNotNullOfOrNull { read(item, m[it]) }
        return (0 until minOf(list.length(), 200)).mapNotNull { i ->
            val item = list.optJSONObject(i) ?: return@mapNotNull null
            val title = pick(item, "title", "name") ?: return@mapNotNull null
            val author = pick(item, "author", "authors", "artist")
            // Fields that Apple's services always have, also when the file does not mention them
            val feed = web(pick(item, "feed", "rss", "feedUrl") ?: plain(item.opt("feedUrl")), call.url)
            val direct = pick(item, "audio", "audioUrl") ?: if (call.sound) pick(item, "streamUrl", "downloadUrl", "url") else null
            val audio = if (feed == null) web(direct, call.url) else null
            // Only what can be played: no archives, books to read or torrents
            if (call.sound && feed == null && (audio == null || notSound.containsMatchIn(audio) || notSound.containsMatchIn(pick(item, "format") ?: ""))) return@mapNotNull null
            val sample = if (feed == null && audio == null) web(pick(item, "sample", "preview", "previewUrl") ?: plain(item.opt("previewUrl")), call.url) else null
            val page = web(pick(item, "link", "webUrl") ?: (if (call.sound) null else pick(item, "url")) ?: plain(item.opt("collectionViewUrl")) ?: plain(item.opt("trackViewUrl")), call.url)
            val audiobook = kind(pick(item, "kind")) ?: call.audiobook ?: kind(item.opt("wrapperType")) ?: (feed == null)
            val id = pick(item, "id", "isbn", "asin") ?: SourceFormat.hash(title + "|" + (author ?: "") + (if (call.sound) "|$audio" else ""))
            val key = feed ?: ("item:" + SourceFormat.hash(sourceUrl) + ":" + id)
            val cover = bigCover(web(pick(item, "cover", "image", "artwork"), call.url))
            val extra = listOfNotNull(pick(item, "narrator", "narrators")?.let { "Read by $it" },
                pick(item, "seriesName")?.let { n -> n + (pick(item, "seriesPosition")?.let { " $it" } ?: "") }, pick(item, "publisher"),
                pick(item, "publishedYear", "year", "releaseDate")?.let { Regex("""\d{4}""").find(it)?.value },
                pick(item, "rating")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "rated %.1f of 5".format(java.util.Locale.ENGLISH, it) }).joinToString(", ")
            val text = pick(item, "description", "summary")?.let { stripHtml(it) ?: tags.replace(it, "") }
            val genre = pick(item, "genres", "genre", "category", "categories")?.substringBefore(",")?.trim()
            val sound = audio ?: sample
            val episodes = if (sound == null) emptyList() else listOf(
                Episode(id = "$key#" + SourceFormat.hash(sound), podcastFeed = key, podcastTitle = title, title = if (audio != null) title else "Sample",
                    audioUrl = sound, artworkUrl = cover, duration = if (audio != null) FeedParser.parseDuration(pick(item, "duration"))?.let { if (m["durationUnit"]?.startsWith("min", true) == true) it * 60 else it } else null),
            )
            SourceShow(key, id, feed, title, author, cover, listOfNotNull(pick(item, "subtitle"), text, extra.ifEmpty { null }).joinToString("\n\n").ifEmpty { null },
                genre, pick(item, "language"), audiobook, episodes, page, sample != null)
        }.distinctBy { it.key }
    }
}
