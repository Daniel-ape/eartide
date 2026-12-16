package com.danielape.eartide

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Appens globala delar. */
class EartideApp : Application(), coil.ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        Sources.open(this)
        library = Library(this, prefs)
        catalog = Catalog(this, prefs, library)
        player = PlayerController(this, prefs, library)
        library.onDownloadError = { toast(it) }
        // Notiser om nya avsnitt: kom ihåg vad som redan finns, starta bakgrundskollen
        if (prefs.getString("notifiedLatest") == null) NewEpisodes.rememberLatest()
        NewEpisodes.schedule(this)
    }

    /** Bildladdare för omslagen: stor diskcache, mjuk övertoning, sparar även om servern säger "cacha inte" */
    override fun newImageLoader(): coil.ImageLoader =
        coil.ImageLoader.Builder(this)
            .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.25).build() }
            .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("artwork")).maxSizeBytes(250L * 1024 * 1024).build() }
            .respectCacheHeaders(false)
            // Fler omslag åt gången från bildtjänsten (standard är 5)
            .okHttpClient {
                okhttp3.OkHttpClient.Builder()
                    .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 12 })
                    .build()
            }
            .crossfade(180)
            .build()

    companion object {
        lateinit var prefs: Prefs
        lateinit var library: Library
        lateinit var catalog: Catalog
        lateinit var player: PlayerController

        var message by mutableStateOf<String?>(null)
        fun toast(text: String) { message = text }
    }
}

/**
 * Bakgrundstjänsten som spelar ljudet och visar kontroller på låsskärmen.
 * Den är också ett mediabibliotek, så Android Auto kan visa Fortsätt lyssna, Senaste avsnitt,
 * poddarna man följer och ljudböckerna – och spela dem direkt från bilens skärm.
 */
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        this.exo = exo
        // Egen ljudsession, så att röstförstärkningen kan kopplas på ljudet
        val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        exo.audioSessionId = am.generateAudioSessionId()
        instance = this
        applyAudio()
        val player = SkipPlayer(exo)

        // Chromecast: när en Cast-enhet ansluts flyttas avsnittet dit, och tillbaka när den kopplas från
        Cast.context(this)?.let { ctx ->
            val cp = CastPlayer(ctx)
            cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() = switchTo(cp, toCast = true)
                override fun onCastSessionUnavailable() = switchTo(exo, toCast = false)
            })
            castPlayer = cp
        }

        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: Intent()
        val pi = PendingIntent.getActivity(
            this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, CarLibrary()).setSessionActivity(pi).build()
        castPlayer?.let { if (it.isCastSessionAvailable) switchTo(it, toCast = true) }
    }

    private var exo: ExoPlayer? = null
    private var castPlayer: CastPlayer? = null
    private var enhancer: android.media.audiofx.LoudnessEnhancer? = null

    /** Hoppa över tystnad (ExoPlayer klipper bort pauser) och röstförstärkning (höjer tysta partier) */
    private fun applyAudioNow() {
        val e = exo ?: return
        val prefs = EartideApp.prefs
        e.skipSilenceEnabled = prefs.skipSilence
        runCatching {
            if (prefs.voiceBoost) {
                val le = enhancer ?: android.media.audiofx.LoudnessEnhancer(e.audioSessionId).also { enhancer = it }
                le.setTargetGain(700)
                le.enabled = true
            } else {
                enhancer?.enabled = false
            }
        }
    }


    /** Byter spelare (telefon ↔ Chromecast) och tar med avsnittet och var man var */
    private fun switchTo(target: Player, toCast: Boolean) {
        val s = session ?: return
        val from = (s.player as? SkipPlayer)?.wrappedPlayer ?: return
        if (from === target) return
        val e = EartideApp.player.current
        val pos = from.currentPosition.takeIf { from.mediaItemCount > 0 && it > 0 } ?: (EartideApp.player.position * 1000).toLong()
        val wasPlaying = from.playWhenReady || toCast
        val device = if (toCast) Cast.context(this)?.sessionManager?.currentCastSession?.castDevice?.friendlyName else null
        EartideApp.player.setCasting(toCast, device)
        from.stop()
        if (e != null) {
            val item = if (toCast) EartideApp.player.castItemFor(e) else EartideApp.player.mediaItemFor(e)
            target.setMediaItem(item, pos.coerceAtLeast(0L))
            target.setPlaybackSpeed(EartideApp.prefs.rate)
            target.prepare()
            target.playWhenReady = toCast && wasPlaying
        }
        s.player = SkipPlayer(target)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Det som visas i bilen (Android Auto) */
    private inner class CarLibrary : MediaLibrarySession.Callback {
        private val lib get() = EartideApp.library

        private fun folder(id: String, title: String, art: String? = null): MediaItem =
            MediaItem.Builder().setMediaId(id).setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS)
                    .setArtworkUri(art?.let { Uri.parse(it) }).build(),
            ).build()

        private fun playable(e: Episode): MediaItem =
            MediaItem.Builder().setMediaId("ep:" + e.id).setMediaMetadata(
                MediaMetadata.Builder().setTitle(e.title).setArtist(e.podcastTitle).setAlbumTitle(e.podcastTitle)
                    .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .setArtworkUri(e.artworkUrl?.let { Uri.parse(it) }).build(),
            ).build()

        private fun findEpisode(id: String): Episode? {
            val raw = id.removePrefix("ep:")
            return (lib.episodesByFeed.values.flatten() + lib.history + lib.queue + lib.downloads + lib.saved +
                listOfNotNull(EartideApp.player.current)).firstOrNull { it.id == raw }
        }

        private fun children(parent: String): List<MediaItem> = when {
            parent == ROOT -> listOf(
                folder(CONTINUE, com.danielape.eartide.ui.tr("Fortsätt lyssna")),
                folder(LATEST, com.danielape.eartide.ui.tr("Senaste avsnitt")),
                folder(PODS, com.danielape.eartide.ui.tr("Dina poddar")),
                folder(BOOKS, com.danielape.eartide.ui.tr("Ljudböcker")),
            )
            parent == CONTINUE -> lib.inProgress.take(30).map(::playable)
            parent == LATEST -> lib.latestEpisodes.take(40).map(::playable)
            parent == PODS -> lib.subscriptions.filter { !it.isAudiobook }.map { folder("pod:" + it.feedUrl, it.title, it.artworkUrl) }
            parent == BOOKS -> lib.subscriptions.filter { it.isAudiobook }.map { folder("pod:" + it.feedUrl, it.title, it.artworkUrl) }
            parent.startsWith("pod:") -> {
                val feed = parent.removePrefix("pod:")
                val eps = lib.episodesByFeed[feed] ?: emptyList()
                val book = lib.subscriptions.firstOrNull { it.feedUrl == feed }?.isAudiobook == true
                (if (book) eps.sortedBy { it.pubDate ?: 0L } else eps).take(60).map(::playable)
            }
            else -> emptyList()
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Eartide"), params))

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val all = children(parentId)
            val from = (page * pageSize).coerceAtMost(all.size)
            val to = (from + pageSize).coerceAtMost(all.size)
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val e = findEpisode(mediaId) ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(playable(e), null))
        }

        /** Bilen vill spela något: gör om till ett riktigt avsnitt och låt appen veta vad som spelas */
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
            startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val first = mediaItems.firstOrNull()
            val e = first?.let { findEpisode(it.mediaId) }
            if (e == null) {
                // Appen själv skickar redan färdiga avsnitt med ljudadress
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            val start = EartideApp.player.adoptFromCar(e)
            val item = EartideApp.player.mediaItemFor(e)
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(listOf(item), 0, (start * 1000).toLong()))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { m ->
                if (m.localConfiguration != null) m else findEpisode(m.mediaId)?.let { EartideApp.player.mediaItemFor(it) } ?: m
            }.toMutableList())
    }

    companion object {
        private var instance: PlaybackService? = null
        /** Anropas när inställningarna för ljudet ändras */
        fun applyAudio() { instance?.applyAudioNow() }
        private const val ROOT = "root"
        private const val CONTINUE = "continue"
        private const val LATEST = "latest"
        private const val PODS = "pods"
        private const val BOOKS = "books"
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
        castPlayer = null
        enhancer?.release()
        enhancer = null
        instance = null
        exo?.release()
        exo = null
        session?.release()
        session = null
        super.onDestroy()
    }
}

/** Knapparna "föregående/nästa" på låsskärmen hoppar bakåt/framåt i avsnittet */
class SkipPlayer(p: Player) : ForwardingPlayer(p) {
    private val extra = Player.Commands.Builder()
        .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_PREVIOUS)
        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        .build()

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon().addAll(extra).build()

    override fun isCommandAvailable(command: Int): Boolean =
        extra.contains(command) || super.isCommandAvailable(command)

    private fun jump(seconds: Int) {
        val target = (currentPosition + seconds * 1000L).coerceAtLeast(0L)
        val d = duration
        seekTo(if (d != C.TIME_UNSET && d > 0) target.coerceAtMost(d) else target)
    }

    override fun seekToNext() = jump(EartideApp.prefs.skipForward)
    override fun seekToPrevious() = jump(-EartideApp.prefs.skipBack)
    override fun seekToNextMediaItem() = jump(EartideApp.prefs.skipForward)
    override fun seekToPreviousMediaItem() = jump(-EartideApp.prefs.skipBack)
    override fun seekForward() = jump(EartideApp.prefs.skipForward)
    override fun seekBack() = jump(-EartideApp.prefs.skipBack)
}

/** Det appen pratar med för att spela. Håller koll på läget så UI:t kan visa det. */
class PlayerController(private val context: Context, private val prefs: Prefs, private val library: Library) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var connecting = false

    var current by mutableStateOf<Episode?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var position by mutableDoubleStateOf(0.0)
        private set
    var duration by mutableDoubleStateOf(0.0)
        private set
    var sleepEnd by mutableStateOf<Long?>(null)
        private set
    var sleepAtEpisodeEnd by mutableStateOf(false)
        private set
    var isScrubbing = false
    /** Spelar via Chromecast just nu, och enhetens namn */
    var isCasting by mutableStateOf(false)
        private set
    var castDevice by mutableStateOf<String?>(null)
        private set

    fun setCasting(on: Boolean, device: String?) {
        isCasting = on
        castDevice = if (on) device else null
    }

    /** Samma avsnitt för Chromecast: alltid adressen på nätet (tv:n når inte filer i telefonen) */
    fun castItemFor(e: Episode): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(e.title)
            .setArtist(e.podcastTitle)
            .setAlbumTitle(e.podcastTitle)
            .setArtworkUri(e.artworkUrl?.let { Uri.parse(it) })
            .build()
        return MediaItem.Builder().setMediaId(e.id).setUri(e.audioUrl).setMimeType(Cast.mimeType(e.audioUrl))
            .setMediaMetadata(meta).build()
    }

    private var lastSaved = 0L
    private var lastTick = 0L

    init {
        prefs.getString("current")?.let { raw ->
            runCatching { Episode.fromJson(JSONObject(raw)) }.getOrNull()?.let {
                current = it
                position = if (library.isPlayed(it)) 0.0 else library.position(it)
                duration = it.duration ?: 0.0
            }
        }
        connect()
        scope.launch {
            while (isActive) {
                tick()
                delay(500)
            }
        }
    }

    private fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            c.setPlaybackSpeed(prefs.rate)
            isPlaying = c.isPlaying
            pending.toList().forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null && c.isConnected) {
            block(c)
        } else {
            controller = null
            pending += block
            connect()
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (!playing) saveProgress()
        }

        override fun onPlaybackStateChanged(state: Int) {
            isBuffering = state == Player.STATE_BUFFERING
            if (state == Player.STATE_ENDED) finished()
            if (state == Player.STATE_READY) {
                val d = controller?.duration ?: C.TIME_UNSET
                if (d != C.TIME_UNSET && d > 0) duration = d / 1000.0
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            isPlaying = false
            isBuffering = false
            android.util.Log.w("Playback", "${error.errorCodeName} ${current?.audioUrl}", error)
            EartideApp.toast("Avsnittet kunde inte spelas. Kontrollera anslutningen.")
        }
    }

    // MARK: Styrning

    fun play(e: Episode) {
        if (current?.id == e.id && (controller?.mediaItemCount ?: 0) > 0) {
            play()
            return
        }
        load(e, autoplay = true)
    }

    fun play() {
        val e = current ?: return
        withController { c ->
            if (c.mediaItemCount == 0 || c.currentMediaItem?.mediaId != e.id) {
                load(e, autoplay = true)
            } else {
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
                c.play()
            }
        }
    }

    fun pause() {
        withController { it.pause() }
        saveProgress()
    }

    fun toggle() = if (isPlaying) pause() else play()

    fun togglePlay(e: Episode) {
        if (current?.id == e.id && isPlaying) pause() else play(e)
    }

    fun skip(seconds: Int) {
        val target = (position + seconds).coerceIn(0.0, if (duration > 0) duration else Double.MAX_VALUE)
        seek(target)
    }

    fun seek(seconds: Double) {
        position = seconds
        current?.let { library.setProgress(seconds, it) }
        withController { c ->
            if (c.mediaItemCount == 0) {
                current?.let { load(it, autoplay = false, startAt = seconds) }
            } else {
                c.seekTo((seconds * 1000).toLong())
            }
        }
    }

    fun setRate(r: Float) {
        prefs.updateRate(r)
        withController { it.setPlaybackSpeed(r) }
    }

    fun setSleep(minutes: Int?) {
        sleepAtEpisodeEnd = false
        sleepEnd = minutes?.let { System.currentTimeMillis() + it * 60_000L }
    }

    fun setSleepAtEpisodeEnd() {
        sleepEnd = null
        sleepAtEpisodeEnd = true
    }

    fun stopAndClear() {
        saveProgress()
        withController { it.stop(); it.clearMediaItems() }
        current = null
        isPlaying = false
        position = 0.0
        duration = 0.0
        prefs.putString("current", null)
    }

    // MARK: Internt

    /** Ljudet för ett avsnitt, med titel och omslag för låsskärmen och bilen */
    fun mediaItemFor(e: Episode): MediaItem {
        val uri = library.localUri(e) ?: e.audioUrl
        val meta = MediaMetadata.Builder()
            .setTitle(e.title)
            .setArtist(e.podcastTitle)
            .setAlbumTitle(e.podcastTitle)
            .setArtworkUri(e.artworkUrl?.let { Uri.parse(it) })
            .build()
        return MediaItem.Builder().setMediaId(e.id).setUri(uri).setMediaMetadata(meta).build()
    }

    /** Bilen (Android Auto) startade ett avsnitt: uppdatera appen så den visar och sparar rätt. Ger startläget. */
    fun adoptFromCar(e: Episode): Double {
        saveProgress()
        current = e
        library.dequeue(e)
        var start = if (library.isPlayed(e)) 0.0 else library.position(e)
        if (start < 1) {
            val intro = library.introSkip[e.podcastFeed] ?: 0
            if (intro > 0) start = intro.toDouble()
        }
        position = start
        duration = e.duration ?: 0.0
        library.addToHistory(e)
        prefs.putString("current", e.toJson().toString())
        return start
    }

    private fun load(e: Episode, autoplay: Boolean, startAt: Double? = null) {
        saveProgress()
        current = e
        library.dequeue(e)
        var start = startAt ?: if (library.isPlayed(e)) 0.0 else library.position(e)
        if (start < 1) {
            val intro = library.introSkip[e.podcastFeed] ?: 0
            if (intro > 0) start = intro.toDouble()
        }
        position = start
        duration = e.duration ?: 0.0
        library.addToHistory(e)
        prefs.putString("current", e.toJson().toString())

        val item = if (isCasting) castItemFor(e) else mediaItemFor(e)

        withController { c ->
            c.setMediaItem(item, (start * 1000).toLong())
            c.setPlaybackSpeed(prefs.rate)
            c.prepare()
            if (autoplay) c.play()
        }
    }

    private fun tick() {
        val c = controller ?: return
        val e = current ?: return
        if (!c.isConnected || c.currentMediaItem?.mediaId != e.id) return
        val now = System.currentTimeMillis()
        if (c.isPlaying) {
            if (lastTick > 0) {
                val dt = (now - lastTick) / 1000.0
                if (dt in 0.0..3.0) library.addListened(dt, e.podcastFeed)
            }
            lastTick = now
        } else {
            lastTick = 0
        }
        if (!isScrubbing) position = c.currentPosition / 1000.0
        val d = c.duration
        if (d != C.TIME_UNSET && d > 0) duration = d / 1000.0
        if (c.isPlaying && now - lastSaved > 5000) {
            lastSaved = now
            library.setProgress(position, e, persist = true)
        }
        val end = sleepEnd
        if (end != null && now >= end) {
            sleepEnd = null
            pause()
        }
    }

    private fun saveProgress() {
        val e = current ?: return
        if (position > 0) library.setProgress(position, e, persist = true)
    }

    private fun finished() {
        val e = current ?: return
        library.markFinished(e)
        if (prefs.deleteAfterPlay && library.isDownloaded(e)) library.deleteDownload(e)
        if (sleepAtEpisodeEnd) {
            sleepAtEpisodeEnd = false
            isPlaying = false
            return
        }
        val next = if (prefs.autoNext) library.popNext() else null
        if (next != null) {
            load(next, autoplay = true)
        } else {
            isPlaying = false
            position = 0.0
        }
    }
}
