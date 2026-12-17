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
data class SourceService(val search: ServiceCall?, val sections: List<ServiceSection>, val perMinute: Int, val retryMs: Long)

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
) {
    /** The address with the search words in place */
    fun address(query: String): String = ServiceFormat.ascii(ServiceFormat.fill(url, URLEncoder.encode(query, "UTF-8")))

    fun payload(query: String): String? = body?.let { ServiceFormat.fill(it, JSONObject.quote(query).drop(1).dropLast(1)) }
}

/** Reads the recipe, and the answers from the service. The format is described in docs/SOURCES.md. */
object ServiceFormat {
    private val queryHole = Regex("""\{\{?\s*(query|search|searchterm|term|q|keyword)\s*\}?\}""", RegexOption.IGNORE_CASE)
    private val hole = Regex("""\{\{?\s*([A-Za-z0-9_.\[\]$]+)\s*\}?\}""")
    private val tags = Regex("<[^>]+>")

    fun isService(o: JSONObject) = o.optJSONObject("search") != null || o.opt("discover") != null

    fun fill(template: String, query: String): String {
        var s = queryHole.replace(template) { query }
        for ((name, value) in listOf("page" to "1", "offset" to "0", "limit" to "25")) {
            s = Regex("""\{\{?\s*$name\s*\}?\}""", RegexOption.IGNORE_CASE).replace(s) { value }
        }
        return s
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

    private fun call(o: JSONObject?, fallback: Boolean?): ServiceCall? {
        val req = o?.optJSONObject("request") ?: return null
        val res = o.optJSONObject("response") ?: JSONObject()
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
            req.optInt("timeout", 15000).coerceIn(3000, 30000), res.optString("resultsPath", res.optString("results", "")),
            strings(res.optJSONObject("mapping")), kind(o.opt("kind")) ?: fallback,
        )
    }

    fun parse(o: JSONObject): SourceService {
        val can = o.optJSONObject("capabilities")
        val fallback = kind(o.opt("kind"))
        val search = if (can?.optBoolean("search", true) == false) null else call(o.optJSONObject("search"), fallback)
        val list = (o.opt("discover") as? JSONArray) ?: o.optJSONObject("discover")?.optJSONArray("sections") ?: JSONArray()
        val sections = if (can?.optBoolean("discover", true) == false) emptyList() else (0 until list.length()).mapNotNull { i ->
            val s = list.optJSONObject(i) ?: return@mapNotNull null
            val c = call(s, fallback) ?: return@mapNotNull null
            val title = s.optString("title", s.optString("name")).ifBlank { "List ${i + 1}" }
            ServiceSection(s.optString("id").ifBlank { "$i" }, title, c)
        }.distinctBy { it.id }.take(40)
        if (search == null && sections.isEmpty()) throw SourceException("The file has no search or lists that Eartide can use.")
        val rate = o.optJSONObject("rateLimit")
        return SourceService(search, sections, (rate?.optInt("requestsPerMinute", 30) ?: 30).coerceIn(1, 120), (rate?.optLong("retryAfterMs", 3000) ?: 3000).coerceIn(500, 30000))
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
            val audio = if (feed == null) web(pick(item, "audio", "audioUrl"), call.url) else null
            val sample = if (feed == null && audio == null) web(pick(item, "sample", "preview", "previewUrl") ?: plain(item.opt("previewUrl")), call.url) else null
            val page = web(pick(item, "link", "url", "webUrl") ?: plain(item.opt("collectionViewUrl")) ?: plain(item.opt("trackViewUrl")), call.url)
            val audiobook = kind(pick(item, "kind")) ?: call.audiobook ?: kind(item.opt("wrapperType")) ?: (feed == null)
            val id = pick(item, "id", "isbn", "asin") ?: SourceFormat.hash(title + "|" + (author ?: ""))
            val key = feed ?: ("item:" + SourceFormat.hash(sourceUrl) + ":" + id)
            val cover = bigCover(web(pick(item, "cover", "image", "artwork"), call.url))
            val extra = listOfNotNull(pick(item, "narrator", "narrators")?.let { "Read by $it" }, pick(item, "publisher"),
                pick(item, "publishedYear", "year", "releaseDate")?.let { Regex("""\d{4}""").find(it)?.value }).joinToString(", ")
            val text = pick(item, "description", "summary")?.let { stripHtml(it) ?: tags.replace(it, "") }
            val genre = pick(item, "genres", "genre", "category", "categories")?.substringBefore(",")?.trim()
            val sound = audio ?: sample
            val episodes = if (sound == null) emptyList() else listOf(
                Episode(id = "$key#" + SourceFormat.hash(sound), podcastFeed = key, podcastTitle = title, title = if (audio != null) title else "Sample",
                    audioUrl = sound, artworkUrl = cover, duration = if (audio != null) FeedParser.parseDuration(pick(item, "duration")) else null),
            )
            SourceShow(key, id, feed, title, author, cover, listOfNotNull(text, extra.ifEmpty { null }).joinToString("\n\n").ifEmpty { null },
                genre, pick(item, "language"), audiobook, episodes, page, sample != null)
        }.distinctBy { it.key }
    }
}
