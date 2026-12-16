package com.danielape.eartide

import android.content.Context
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

/** Chromecast: appen använder Googles vanliga mottagare, som spelar ljudet direkt från poddens adress. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

object Cast {
    /** Null på telefoner utan Google Play-tjänster: då finns ingen Chromecast, men appen fungerar som vanligt */
    fun context(context: Context): CastContext? =
        runCatching {
            @Suppress("DEPRECATION")
            CastContext.getSharedInstance(context.applicationContext)
        }.getOrNull()

    /** Ljudtypen gissad från adressen (Chromecast vill veta den) */
    fun mimeType(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m4a") || path.endsWith(".mp4") || path.endsWith(".m4b") || path.endsWith(".aac") -> "audio/mp4"
            path.endsWith(".ogg") || path.endsWith(".oga") || path.endsWith(".opus") -> "audio/ogg"
            path.endsWith(".wav") -> "audio/wav"
            else -> "audio/mpeg"
        }
    }
}
