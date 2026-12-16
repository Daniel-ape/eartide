package com.danielape.eartide

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Fill in from Supabase: Project Settings > API > Project URL and publishable key. */
object Config {
    const val SUPABASE_URL = ""
    const val SUPABASE_KEY = ""
}

data class Podcast(
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val artworkUrl: String? = null,
    val summary: String? = null,
    val category: String? = null,
    val catalogId: String? = null,
    /** Admin har valt att visa podden överst */
    val featured: Boolean = false,
    /** "audiobook" för ljudböcker, annars en vanlig podd */
    val kind: String = "podcast",
    /** Admin har gömt den: finns kvar men visas inte i appen */
    val hidden: Boolean = false,
    /** När den lades till i Eartide (från databasen) */
    val createdAt: String? = null,
    /** Språk som admin har valt ("sv", "fi", "en"); null = appen gissar */
    val language: String? = null,
    /** Ligger i papperskorgen (admin har tagit bort den, men den går att återställa) */
    val deletedAt: String? = null,
) {
    val isAudiobook: Boolean get() = kind == "audiobook"
    val isTrashed: Boolean get() = deletedAt != null
    /** Språket gissat från titel och beskrivning: "sv", "fi" eller "en" */
    val languageCode: String by lazy { language ?: LanguageGuess.guess(title + " " + (summary ?: "") + " " + author) }

    fun toJson(): JSONObject = JSONObject().apply {
        put("feedUrl", feedUrl); put("title", title); put("author", author)
        putOpt("artworkUrl", artworkUrl); putOpt("summary", summary)
        putOpt("category", category); putOpt("catalogId", catalogId)
        put("featured", featured); put("kind", kind); put("hidden", hidden); putOpt("createdAt", createdAt); putOpt("language", language); putOpt("deletedAt", deletedAt)
    }

    companion object {
        private val byRe = Regex("""^(.+?)\s+by\s+(.+?)\s*\(\s*\d{3,4}\s*[-–]\s*\d{0,4}\s*\)\s*$""")
        /** "Merirosvo by Frederick Marryat (1792 - 1848)" → titel "Merirosvo", författare "Frederick Marryat" */
        fun cleanTitle(title: String, author: String): Pair<String, String> {
            val m = byRe.find(title) ?: return title to author
            val generic = author.isBlank() || author.lowercase().contains("librivox")
            return m.groupValues[1] to (if (generic) m.groupValues[2] else author)
        }

        fun fromJson(o: JSONObject) = Podcast(
            feedUrl = o.getString("feedUrl"),
            title = o.optString("title", "Podcast"),
            author = o.optString("author", ""),
            artworkUrl = o.optStr("artworkUrl"),
            summary = o.optStr("summary"),
            category = o.optStr("category"),
            catalogId = o.optStr("catalogId"),
            featured = o.optBoolean("featured", false),
            kind = o.optString("kind", "podcast").ifEmpty { "podcast" },
            hidden = o.optBoolean("hidden", false),
            createdAt = o.optStr("createdAt"),
            language = o.optStr("language"),
            deletedAt = o.optStr("deletedAt"),
        )
    }
}

data class Episode(
    val id: String,
    val podcastFeed: String,
    val podcastTitle: String,
    val title: String,
    val summary: String? = null,
    val audioUrl: String,
    val pubDate: Long? = null,
    val duration: Double? = null,
    val artworkUrl: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("podcastFeed", podcastFeed); put("podcastTitle", podcastTitle)
        put("title", title); putOpt("summary", summary); put("audioUrl", audioUrl)
        putOpt("pubDate", pubDate); putOpt("duration", duration); putOpt("artworkUrl", artworkUrl)
    }

    companion object {
        fun fromJson(o: JSONObject) = Episode(
            id = o.getString("id"),
            podcastFeed = o.optString("podcastFeed", ""),
            podcastTitle = o.optString("podcastTitle", ""),
            title = o.optString("title", "Avsnitt"),
            summary = o.optStr("summary"),
            audioUrl = o.getString("audioUrl"),
            pubDate = if (o.has("pubDate") && !o.isNull("pubDate")) o.getLong("pubDate") else null,
            duration = if (o.has("duration") && !o.isNull("duration")) o.getDouble("duration") else null,
            artworkUrl = o.optStr("artworkUrl"),
        )
    }
}

fun JSONObject.optStr(key: String): String? =
    if (has(key) && !isNull(key)) getString(key).takeIf { it.isNotEmpty() } else null

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

fun List<Episode>.toJsonArray() = JSONArray().also { a -> forEach { a.put(it.toJson()) } }

object Categories {
    private val names = mapOf(
        "True Crime" to "True crime", "Comedy" to "Humor", "Sports" to "Sport", "News" to "Nyheter",
        "Society & Culture" to "Samhälle", "History" to "Historia", "Technology" to "Teknik",
        "Business" to "Ekonomi", "Health & Fitness" to "Hälsa", "Education" to "Lärande", "Arts" to "Kultur",
        "Music" to "Musik", "Science" to "Vetenskap", "Leisure" to "Fritid", "Kids & Family" to "Familj",
        "TV & Film" to "TV och film", "Religion & Spirituality" to "Livsåskådning", "Fiction" to "Fiktion",
        "Government" to "Politik",
    )

    fun name(raw: String?): String? = if (raw.isNullOrBlank()) null else names[raw] ?: raw
}

fun clock(seconds: Double): String {
    if (seconds.isNaN() || seconds.isInfinite() || seconds < 0) return "0:00"
    val t = seconds.toLong()
    val h = t / 3600
    val m = (t % 3600) / 60
    val s = t % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}

fun shortDuration(seconds: Double): String {
    val minutes = (seconds / 60).toInt()
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "${maxOf(minutes, 1)} min"
}

/** Datum på appens språk */
fun appLocale(): Locale = when (com.danielape.eartide.ui.I18n.lang) { "fi" -> Locale("fi", "FI"); "en" -> Locale("en", "GB"); else -> Locale("sv", "SE") }

fun dayLabel(millis: Long?): String {
    if (millis == null) return ""
    val now = Calendar.getInstance()
    val d = Calendar.getInstance().apply { timeInMillis = millis }
    val sameYear = now.get(Calendar.YEAR) == d.get(Calendar.YEAR)
    val dayDiff = if (sameYear) now.get(Calendar.DAY_OF_YEAR) - d.get(Calendar.DAY_OF_YEAR) else 99
    return when {
        dayDiff == 0 -> com.danielape.eartide.ui.tr("Idag")
        dayDiff == 1 -> com.danielape.eartide.ui.tr("Igår")
        dayDiff in 2..6 -> SimpleDateFormat("EEEE", appLocale()).format(Date(millis))
            .replaceFirstChar { it.uppercase() }
        sameYear -> SimpleDateFormat("d MMM", appLocale()).format(Date(millis)).replace(".", "")
        else -> SimpleDateFormat("d MMM yyyy", appLocale()).format(Date(millis)).replace(".", "")
    }
}

fun stripHtml(s: String?): String? {
    if (s == null) return null
    val text = s
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: "" }
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
    return text.ifEmpty { null }
}

/** Samma datumtext som i iPhone-appen: Idag, Igår, "1 dec", "1 dec 2025" */
fun episodeLabel(millis: Long?): String {
    if (millis == null) return ""
    val now = Calendar.getInstance()
    val d = Calendar.getInstance().apply { timeInMillis = millis }
    val sameYear = now.get(Calendar.YEAR) == d.get(Calendar.YEAR)
    val diff = if (sameYear) now.get(Calendar.DAY_OF_YEAR) - d.get(Calendar.DAY_OF_YEAR) else 99
    return when {
        diff == 0 -> com.danielape.eartide.ui.tr("Idag")
        diff == 1 -> com.danielape.eartide.ui.tr("Igår")
        sameYear -> SimpleDateFormat("d MMM", appLocale()).format(Date(millis))
        else -> SimpleDateFormat("d MMM yyyy", appLocale()).format(Date(millis))
    }
}

/** Grupper i listan med senaste avsnitt, som i iPhone-appen */
fun dayGroup(millis: Long?): String {
    if (millis == null) return "Äldre"
    val days = ((startOfDay(System.currentTimeMillis()) - startOfDay(millis)) / 86_400_000L).toInt()
    return when {
        days <= 0 -> com.danielape.eartide.ui.tr("Idag")
        days == 1 -> com.danielape.eartide.ui.tr("Igår")
        days < 7 -> "Den här veckan"
        days < 31 -> "Tidigare den här månaden"
        else -> "Äldre"
    }
}

private fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
    timeInMillis = millis
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** Gissar språket i en text genom att räkna vanliga småord på svenska, finska och engelska */
object LanguageGuess {
    private val sv = setOf("hon", "han", "sig", "nu", "så", "bara", "varje", "vecka", "samtal", "berättar", "poddar", "sagor", "barn", "om", "vår", "våra", "oss", "dem", "där", "också", "någon", "något", "mycket", "tillsammans", "svensk", "sverige", "och", "är", "det", "som", "för", "med", "att", "ett", "på", "av", "om", "vi", "du", "jag", "inte", "har", "till", "från", "här", "alla", "eller", "när", "den", "hur", "vad", "kan", "ska", "man", "också", "mer", "svenska", "podd", "avsnitt")
    private val fi = setOf("minä", "sinä", "meidän", "jossa", "jotka", "uusi", "uudet", "viikko", "viikoittain", "jaksossa", "jaksot", "tarinoita", "lapsille", "satuja", "satu", "puhetta", "keskustelu", "kanssamme", "podcastissa", "suomeksi", "sinun", "meille", "joita", "joista", "nyt", "vielä", "sitten", "koska", "myöskin", "eli", "jo", "ole", "oli", "siitä", "tästä", "mukana", "kautta", "ja", "on", "että", "se", "ei", "olla", "kun", "mutta", "tai", "sekä", "jakso", "suomi", "kanssa", "myös", "joka", "mitä", "tämä", "ovat", "olen", "hän", "me", "te", "he", "kuin", "niin", "vain", "kaikki")
    private val en = setOf("the", "and", "is", "of", "to", "in", "you", "with", "for", "this", "that", "on", "are", "about", "your", "we", "our", "show", "episode", "it", "be", "from", "by", "at", "an", "they", "what", "how")
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun guess(text: String): String = cache.getOrPut(text) {
        val lower = text.lowercase()
        val words = lower.split(Regex("[^\\p{L}]+"))
        var s = words.count { it in sv }
        var f = words.count { it in fi }
        val e = words.count { it in en }
        if ('å' in lower) s += 2
        // Finska ord känns igen på dubbla vokaler och typiska ändelser (t.ex. "Satuhetki", "Tarinoita", "lapsille")
        // Svenska poddnamn: "Mytologipodden", "Creepypodden"
        s += 2 * words.count { "podd" in it }
        for (w in words) {
            if (w.length < 4) continue
            if (listOf("aa", "ii", "uu", "yy", "ää", "öö", "kk").any { it in w }) f += 1
            if (listOf("ssa", "ssä", "sta", "stä", "lla", "llä", "lle", "nen", "ksi", "ita", "itä", "tti", "ksen", "uja", "ia").any { w.endsWith(it) }) f += 1
        }
        when {
            f > s && f > e -> "fi"
            e > s && e >= f -> "en"
            s > 0 && s >= f -> "sv"
            'å' in lower -> "sv"
            'ä' in lower || 'ö' in lower -> "fi"
            else -> "en"
        }
    }
}


/** Kortare rubrik i listor: tar bort poddens namn i början eller slutet ("Heretics | X" → "X") */
fun shortEpisodeTitle(title: String, podcast: String): String {
    var t = title.trim()
    val p = Podcast.cleanTitle(podcast, "").first.trim()
    if (p.length < 3) return t
    for (s in listOf(" | ", " - ", " – ", " — ", ": ", " · ")) {
        if (t.lowercase().startsWith((p + s).lowercase())) { t = t.drop(p.length + s.length); break }
        if (t.lowercase().endsWith((s + p).lowercase())) { t = t.dropLast(p.length + s.length); break }
    }
    return t.trim().ifEmpty { title }
}


/**
 * Sökning bland en podds avsnitt: alla ord ska finnas (i valfri ordning), ä/a och stora/små bokstäver spelar ingen roll,
 * och ett nummer hittar avsnittet med just det numret ("12" hittar "#12" och "Avsnitt 12", men inte "120").
 */
object EpisodeSearch {
    private val stop = setOf("avsnitt", "ep", "ep.", "episode", "jakso", "del", "part", "kapitel")
    fun fold(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    fun tokens(q: String): List<String> =
        fold(q).split(' ', '#', ',').filter { it.isNotEmpty() && (it !in stop || it.all { c -> c.isDigit() }) }
    private fun has(text: String, t: String): Boolean =
        if (t.all { it.isDigit() }) Regex("(^|[^0-9])0*" + t + "([^0-9]|$)").containsMatchIn(text) else text.contains(t)
    /** 0 = träffar inte, 2 = alla ord i titeln, 1 = med beskrivningen */
    fun score(e: Episode, toks: List<String>): Int {
        if (toks.isEmpty()) return 1
        val title = fold(e.title)
        if (toks.all { has(title, it) }) return 2
        val all = title + " " + fold(e.summary ?: "")
        return if (toks.all { has(all, it) }) 1 else 0
    }
}
