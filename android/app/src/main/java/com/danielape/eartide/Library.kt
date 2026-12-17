package com.danielape.eartide

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Inställningar som UI:t kan lyssna på. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("eartide_prefs", Context.MODE_PRIVATE)

    var name by mutableStateOf(sp.getString("name", "") ?: "")
        private set
    var onboarded by mutableStateOf(sp.getBoolean("onboarded", false))
        private set
    var skipBack by mutableIntStateOf(sp.getInt("skipBack", 15))
        private set
    var skipForward by mutableIntStateOf(sp.getInt("skipForward", 30))
        private set
    var autoNext by mutableStateOf(sp.getBoolean("autoNext", true))
        private set
    var deleteAfterPlay by mutableStateOf(sp.getBoolean("deleteAfterPlay", false))
        private set
    var autoDownload by mutableStateOf(sp.getBoolean("autoDownload", false))
        private set
    var rate by mutableStateOf(sp.getFloat("rate", 1f))
        private set
    var notifyNew by mutableStateOf(sp.getBoolean("notifyNew", true))
        private set
    var skipSilence by mutableStateOf(sp.getBoolean("skipSilence", false))
        private set
    var voiceBoost by mutableStateOf(sp.getBoolean("voiceBoost", false))
        private set

    /** "black" or "dynamic" */
    var theme by mutableStateOf(sp.getString("theme", "black") ?: "black")
        private set
    /** Last choice in "How long do you have?", in minutes */
    var pickMinutes by mutableIntStateOf(sp.getInt("pickMinutes", 30))
        private set

    fun updateTheme(v: String) { theme = v; sp.edit().putString("theme", v).apply() }
    fun updatePickMinutes(v: Int) { pickMinutes = v; sp.edit().putInt("pickMinutes", v).apply() }
    fun updateName(v: String) { name = v; sp.edit().putString("name", v).apply() }
    fun updateOnboarded(v: Boolean) { onboarded = v; sp.edit().putBoolean("onboarded", v).apply() }
    fun updateSkipBack(v: Int) { skipBack = v; sp.edit().putInt("skipBack", v).apply() }
    fun updateSkipForward(v: Int) { skipForward = v; sp.edit().putInt("skipForward", v).apply() }
    fun updateAutoNext(v: Boolean) { autoNext = v; sp.edit().putBoolean("autoNext", v).apply() }
    fun updateDeleteAfterPlay(v: Boolean) { deleteAfterPlay = v; sp.edit().putBoolean("deleteAfterPlay", v).apply() }
    fun updateAutoDownload(v: Boolean) { autoDownload = v; sp.edit().putBoolean("autoDownload", v).apply() }
    fun updateRate(v: Float) { rate = v; sp.edit().putFloat("rate", v).apply() }
    fun updateNotifyNew(v: Boolean) { notifyNew = v; sp.edit().putBoolean("notifyNew", v).apply() }
    /** Hoppa över tystnad och röstförstärkning: gäller direkt i spelaren */
    fun updateSkipSilence(v: Boolean) { skipSilence = v; sp.edit().putBoolean("skipSilence", v).apply(); PlaybackService.applyAudio() }
    fun updateVoiceBoost(v: Boolean) { voiceBoost = v; sp.edit().putBoolean("voiceBoost", v).apply(); PlaybackService.applyAudio() }

    fun getString(key: String): String? = sp.getString(key, null)
    fun putString(key: String, v: String?) {
        if (v == null) sp.edit().remove(key).apply() else sp.edit().putString(key, v).apply()
    }
}

/** Allt användaren följer, har lyssnat på, laddat ner osv. Sparas som JSON i appens mapp. */
class Library(private val context: Context, private val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val storeFile = File(context.filesDir, "library.json")
    val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }

    val subscriptions = mutableStateListOf<Podcast>()
    val episodesByFeed = mutableStateMapOf<String, List<Episode>>()
    val progress = mutableStateMapOf<String, Double>()
    val played = mutableStateMapOf<String, Boolean>()
    val queue = mutableStateListOf<Episode>()
    val downloads = mutableStateListOf<Episode>()
    val downloading = mutableStateMapOf<String, Boolean>()
    val saved = mutableStateListOf<Episode>()
    val history = mutableStateListOf<Episode>()
    val introSkip = mutableStateMapOf<String, Int>()
    var isRefreshing by mutableStateOf(false)
        private set
    var finishedCount by mutableIntStateOf(0)
        private set
    var listenedSeconds by mutableDoubleStateOf(0.0)
        private set

    private var saveJob: Job? = null

    init {
        load()
    }

    // MARK: Lagring

    private fun load() {
        if (!storeFile.exists()) return
        try {
            val o = JSONObject(storeFile.readText())
            o.optJSONArray("subscriptions")?.objects()?.forEach { subscriptions += Podcast.fromJson(it) }
            o.optJSONObject("episodes")?.let { eps ->
                eps.keys().forEach { k ->
                    episodesByFeed[k] = eps.optJSONArray(k)?.objects()?.map { Episode.fromJson(it) } ?: emptyList()
                }
            }
            o.optJSONObject("progress")?.let { p -> p.keys().forEach { k -> progress[k] = p.optDouble(k, 0.0) } }
            o.optJSONArray("played")?.let { a -> for (i in 0 until a.length()) played[a.getString(i)] = true }
            o.optJSONArray("queue")?.objects()?.forEach { queue += Episode.fromJson(it) }
            o.optJSONArray("downloads")?.objects()?.forEach { downloads += Episode.fromJson(it) }
            o.optJSONArray("saved")?.objects()?.forEach { saved += Episode.fromJson(it) }
            o.optJSONArray("history")?.objects()?.forEach { history += Episode.fromJson(it) }
            o.optJSONObject("introSkip")?.let { p -> p.keys().forEach { k -> introSkip[k] = p.optInt(k, 0) } }
            finishedCount = o.optInt("finishedCount", 0)
            listenedSeconds = o.optDouble("listenedSeconds", 0.0)
            o.optJSONObject("listenByDay")?.let { p -> p.keys().forEach { k -> listenByDay[k] = p.optDouble(k, 0.0) } }
            o.optJSONObject("listenByFeed")?.let { p -> p.keys().forEach { k -> listenByFeed[k] = p.optDouble(k, 0.0) } }
        } catch (_: Exception) {
        }
        // Rensa nedladdningar vars fil har försvunnit
        downloads.removeAll { !fileFor(it).exists() }
    }

    fun save() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(400)
            val json = snapshot()
            withContext(Dispatchers.IO) {
                val tmp = File(storeFile.parentFile, "library.tmp")
                tmp.writeText(json)
                tmp.renameTo(storeFile)
            }
        }
    }

    private fun snapshot(): String {
        val o = JSONObject()
        o.put("subscriptions", JSONArray().also { a -> subscriptions.forEach { a.put(it.toJson()) } })
        o.put("episodes", JSONObject().also { e -> episodesByFeed.forEach { (k, v) -> e.put(k, v.take(200).toJsonArray()) } })
        o.put("progress", JSONObject().also { p -> progress.forEach { (k, v) -> p.put(k, v) } })
        o.put("played", JSONArray().also { a -> played.keys.forEach { a.put(it) } })
        o.put("queue", queue.toList().toJsonArray())
        o.put("downloads", downloads.toList().toJsonArray())
        o.put("saved", saved.toList().toJsonArray())
        o.put("history", history.toList().toJsonArray())
        o.put("introSkip", JSONObject().also { p -> introSkip.forEach { (k, v) -> p.put(k, v) } })
        o.put("finishedCount", finishedCount)
        o.put("listenedSeconds", listenedSeconds)
        o.put("listenByDay", JSONObject().also { p -> listenByDay.forEach { (k, v) -> p.put(k, v) } })
        o.put("listenByFeed", JSONObject().also { p -> listenByFeed.forEach { (k, v) -> p.put(k, v) } })
        return o.toString()
    }

    // MARK: Följa

    fun isSubscribed(feed: String) = subscriptions.any { it.feedUrl == feed }

    fun toggleSubscription(p: Podcast) {
        if (isSubscribed(p.feedUrl)) {
            subscriptions.removeAll { it.feedUrl == p.feedUrl }
        } else {
            subscriptions.add(0, p)
            Sources.keep(p.feedUrl)
            scope.launch { refresh(p) }
        }
        save()
    }

    /** fresh = use the title and category from the feed instead of the ones that are saved */
    /** Follows all podcasts in a list from another app. Returns how many that were new. */
    fun importOpml(data: ByteArray): Int {
        val new = Opml.parse(data).map { (title, feed) -> Podcast(feedUrl = FeedParser.normalize(feed), title = title) }
            .distinctBy { it.feedUrl }.filter { !isSubscribed(it.feedUrl) }
        if (new.isEmpty()) return 0
        subscriptions.addAll(0, new)
        save()
        scope.launch { new.chunked(6).forEach { group -> group.map { p -> async { refresh(p, fresh = true) } }.awaitAll() } }
        return new.size
    }

    suspend fun refresh(p: Podcast, fresh: Boolean = false): FeedParser.Result? {
        return try {
            val r = FeedParser.fetch(p.feedUrl)
            episodesByFeed[p.feedUrl] = r.episodes
            if (prefs.autoDownload && isSubscribed(p.feedUrl)) {
                val newest = r.episodes.firstOrNull()
                if (newest != null && isNew(newest) && !isDownloaded(newest)) download(newest)
            }
            val i = subscriptions.indexOfFirst { it.feedUrl == p.feedUrl }
            if (i >= 0) {
                val old = subscriptions[i]
                subscriptions[i] = Sources.dress(r.podcast.copy(
                    feedUrl = old.feedUrl,
                    title = if (fresh) r.podcast.title else old.title.ifEmpty { r.podcast.title },
                    artworkUrl = r.podcast.artworkUrl ?: old.artworkUrl,
                    category = if (fresh) r.podcast.category else old.category ?: r.podcast.category,
                    catalogId = old.catalogId,
                ))
            }
            save()
            r
        } catch (_: Exception) {
            null
        }
    }

    /** Puts details from the user's sources on the shows you follow */
    fun applySources() {
        var changed = false
        for (i in subscriptions.indices) {
            val new = Sources.dress(subscriptions[i])
            if (new != subscriptions[i]) { subscriptions[i] = new; changed = true }
        }
        if (changed) save()
    }

    suspend fun reloadDetails() {
        subscriptions.toList().filter { it.catalogId == null }.forEach { refresh(it, fresh = true) }
        EartideApp.catalog.load()
        syncWithCatalog(EartideApp.catalog.all.toList())
    }

    suspend fun refreshAll() {
        if (isRefreshing) return
        isRefreshing = true
        try {
            withContext(Dispatchers.Main) {
                subscriptions.toList().map { p -> async { refresh(p) } }.awaitAll()
            }
        } finally {
            isRefreshing = false
        }
    }

    fun refreshAllAsync() { scope.launch { refreshAll() } }

    /** Följda poddar hålls i takt med adminens katalog. */
    fun syncWithCatalog(catalog: List<Podcast>) {
        val byFeed = catalog.associateBy { it.feedUrl }
        val updated = subscriptions.mapNotNull { p ->
            val c = byFeed[p.feedUrl] ?: return@mapNotNull p
            p.copy(
                title = c.title,
                author = c.author.ifEmpty { p.author },
                category = c.category ?: p.category,
                artworkUrl = p.artworkUrl ?: c.artworkUrl,
                catalogId = c.catalogId,
                kind = c.kind,
            )
        }
        if (updated != subscriptions.toList()) {
            subscriptions.clear()
            subscriptions.addAll(updated)
            save()
        }
    }

    val latestEpisodes: List<Episode>
        get() = subscriptions
            .flatMap { (episodesByFeed[it.feedUrl] ?: emptyList()).take(15) }
            .sortedByDescending { it.pubDate ?: 0L }

    val inProgress: List<Episode>
        get() {
            val seen = HashSet<String>()
            return (episodesByFeed.values.flatten() + downloads + history).filter { e ->
                (progress[e.id] ?: 0.0) > 15 && played[e.id] != true && seen.add(e.id)
            }.sortedBy { e -> history.indexOfFirst { it.id == e.id }.let { if (it < 0) Int.MAX_VALUE else it } }
        }

    // MARK: Uppspelning

    fun position(e: Episode) = progress[e.id] ?: 0.0
    fun isPlayed(e: Episode) = played[e.id] == true

    fun setProgress(t: Double, e: Episode, persist: Boolean = false) {
        progress[e.id] = t
        if (persist) save()
    }

    fun setPlayed(e: Episode, value: Boolean) {
        if (value) {
            played[e.id] = true
            progress.remove(e.id)
        } else {
            played.remove(e.id)
        }
        save()
    }

    fun isNew(e: Episode): Boolean {
        val d = e.pubDate ?: return false
        return System.currentTimeMillis() - d < 7L * 86_400_000 && !isPlayed(e) && position(e) <= 15
    }

    fun newCount(feed: String) = (episodesByFeed[feed] ?: emptyList()).count { isNew(it) }

    fun markAll(feed: String, value: Boolean) {
        (episodesByFeed[feed] ?: emptyList()).forEach {
            if (value) { played[it.id] = true; progress.remove(it.id) } else played.remove(it.id)
        }
        save()
    }

    fun setIntroSkip(feed: String, seconds: Int) {
        if (seconds > 0) introSkip[feed] = seconds else introSkip.remove(feed)
        save()
    }

    /** Lyssnad tid per dag ("2026-12-15") och per podd, för sidan Din lyssning */
    val listenByDay = HashMap<String, Double>()
    val listenByFeed = HashMap<String, Double>()

    fun addListened(seconds: Double, feed: String? = null) {
        listenedSeconds += seconds
        val k = dayKey(java.util.Calendar.getInstance())
        listenByDay[k] = (listenByDay[k] ?: 0.0) + seconds
        if (feed != null) listenByFeed[feed] = (listenByFeed[feed] ?: 0.0) + seconds
    }

    fun dayKey(c: java.util.Calendar) = String.format(java.util.Locale.ROOT, "%04d-%02d-%02d",
        c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))

    /** Dagar i rad med minst en minuts lyssning (till och med i dag eller i går) */
    val listenStreak: Int
        get() {
            val c = java.util.Calendar.getInstance()
            if ((listenByDay[dayKey(c)] ?: 0.0) < 60) c.add(java.util.Calendar.DAY_OF_YEAR, -1)
            var n = 0
            while ((listenByDay[dayKey(c)] ?: 0.0) >= 60) { n++; c.add(java.util.Calendar.DAY_OF_YEAR, -1) }
            return n
        }

    /** Längsta serien någonsin */
    val bestStreak: Int
        get() {
            val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
            var best = 0; var cur = 0; var prev: Long? = null
            for (k in listenByDay.filter { it.value >= 60 }.keys.sorted()) {
                val t = runCatching { f.parse(k)?.time }.getOrNull() ?: continue
                cur = if (prev != null && Math.round((t - prev!!) / 86_400_000.0) == 1L) cur + 1 else 1
                best = maxOf(best, cur); prev = t
            }
            return best
        }

    fun markFinished(e: Episode) {
        if (!isPlayed(e)) finishedCount += 1
        setPlayed(e, true)
    }

    val listenedLabel: String
        get() {
            val m = (listenedSeconds / 60).toInt()
            return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
        }

    // MARK: Kö

    fun inQueue(e: Episode) = queue.any { it.id == e.id }

    fun enqueue(e: Episode) {
        queue.removeAll { it.id == e.id }
        queue.add(e)
        save()
    }

    fun playNext(e: Episode) {
        queue.removeAll { it.id == e.id }
        queue.add(0, e)
        save()
    }

    fun dequeue(e: Episode) {
        if (queue.removeAll { it.id == e.id }) save()
    }

    fun popNext(): Episode? {
        if (queue.isEmpty()) return null
        val e = queue.removeAt(0)
        save()
        return e
    }

    fun moveQueue(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices) return
        val e = queue.removeAt(from)
        queue.add(to, e)
        save()
    }

    // MARK: Sparade och historik

    fun isSaved(e: Episode) = saved.any { it.id == e.id }

    fun toggleSaved(e: Episode) {
        if (isSaved(e)) saved.removeAll { it.id == e.id } else saved.add(0, e)
        save()
    }

    fun addToHistory(e: Episode) {
        history.removeAll { it.id == e.id }
        history.add(0, e)
        while (history.size > 100) history.removeAt(history.size - 1)
        save()
    }

    fun clearHistoryList() { history.clear(); save() }

    fun clearProgress() { progress.clear(); played.clear(); save() }

    fun resetAll() {
        downloads.forEach { fileFor(it).delete() }
        subscriptions.clear(); episodesByFeed.clear(); progress.clear(); played.clear()
        queue.clear(); downloads.clear(); saved.clear(); history.clear(); introSkip.clear()
        finishedCount = 0
        listenedSeconds = 0.0
        save()
    }

    // MARK: Nedladdningar

    fun fileFor(e: Episode): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(e.id.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val ext = e.audioUrl.substringBefore('?').substringAfterLast('.', "mp3").take(4).lowercase()
            .takeIf { it.all { c -> c.isLetterOrDigit() } && it.isNotEmpty() } ?: "mp3"
        return File(downloadsDir, "$hash.$ext")
    }

    fun isDownloaded(e: Episode) = downloads.any { it.id == e.id } && fileFor(e).exists()

    fun localUri(e: Episode): String? = if (isDownloaded(e)) fileFor(e).toURI().toString() else null

    var onDownloadError: ((String) -> Unit)? = null

    /** Avsnitt som laddas ner just nu och hur långt de kommit (0–1) */
    val pendingDownloads = mutableStateListOf<Episode>()
    val downloadProgress = mutableStateMapOf<String, Float>()

    fun download(e: Episode) {
        if (isDownloaded(e) || downloading[e.id] == true) return
        downloading[e.id] = true
        pendingDownloads.add(e)
        downloadProgress[e.id] = 0f
        scope.launch {
            try {
                Net.download(e.audioUrl, fileFor(e)) { f ->
                    // Uppdateras högst var annan procent, så att listan inte ritas om hela tiden
                    scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                        if (f - (downloadProgress[e.id] ?: 0f) >= 0.02f || f >= 1f) downloadProgress[e.id] = f
                    }
                }
                downloads.removeAll { it.id == e.id }
                downloads.add(0, e)
                save()
            } catch (ex: Exception) {
                onDownloadError?.invoke("Kunde inte ladda ner avsnittet.")
            } finally {
                downloading.remove(e.id)
                pendingDownloads.removeAll { it.id == e.id }
                downloadProgress.remove(e.id)
            }
        }
    }

    fun deleteAllDownloads() {
        downloads.forEach { fileFor(it).delete() }
        downloads.clear()
        save()
    }

    /** Tar bort nedladdningar av avsnitt man redan lyssnat klart på */
    fun deletePlayedDownloads() {
        downloads.filter { isPlayed(it) }.forEach { fileFor(it).delete() }
        downloads.removeAll { isPlayed(it) }
        save()
    }

    fun downloadSize(e: Episode): Long = fileFor(e).length()

    fun deleteDownload(e: Episode) {
        fileFor(e).delete()
        downloads.removeAll { it.id == e.id }
        save()
    }

    val downloadedBytes: Long
        get() = downloads.sumOf { fileFor(it).length() }
}
