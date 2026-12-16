package com.danielape.eartide.ui

import android.content.Context
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import coil.imageLoader
import com.danielape.eartide.EartideApp
import com.danielape.eartide.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The colors the app is drawn with right now */
data class Palette(
    val top: Color,
    val bottom: Color,
    val accent: Color,
    val onAccent: Color,
    val card: Color,
    val card2: Color,
    val line: Color,
    val secondary: Color,
    val bar: Color,
    val mini: Color,
) {
    fun mix(to: Palette, f: Float) = Palette(
        lerp(top, to.top, f), lerp(bottom, to.bottom, f), lerp(accent, to.accent, f), lerp(onAccent, to.onAccent, f),
        lerp(card, to.card, f), lerp(card2, to.card2, f), lerp(line, to.line, f), lerp(secondary, to.secondary, f),
        lerp(bar, to.bar, f), lerp(mini, to.mini, f),
    )
}

object Themes {
    /** Black: always pure black with pink details */
    val black = Palette(
        top = Color.Black, bottom = Color.Black,
        accent = Color(0xFFFF86B4), onAccent = Color(0xFF1B0410),
        card = Color(0xFF0D0D0F), card2 = Color(0xFF1C1C20), line = Color(0xFF242428),
        secondary = Color(0xFFA0A0A6), bar = Color(0xFF0B0B0D), mini = Color(0xFF19191D),
    )

    /** Dynamic: built from the hue of the cover that is playing */
    fun fromCover(hue: Float, saturation: Float): Palette {
        fun hsv(s: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, s.coerceIn(0f, 1f), v)))
        val gray = saturation < 0.12f
        val s = if (gray) saturation else saturation.coerceIn(0.55f, 0.8f)
        val top = hsv(s, 0.44f)
        val bottom = hsv(s, 0.13f)
        val mid = lerp(top, bottom, 0.5f)
        return Palette(
            top = top, bottom = bottom,
            accent = if (gray) Color(0xFFE9E9EE) else hsv(0.28f, 1f), onAccent = hsv(s, 0.12f),
            card = Color.White.copy(alpha = 0.08f).compositeOver(mid),
            card2 = Color.White.copy(alpha = 0.15f).compositeOver(mid),
            line = Color.White.copy(alpha = 0.14f),
            secondary = Color(0xFFD3D0DA),
            bar = hsv(s, 0.10f), mini = Color.White.copy(alpha = 0.10f).compositeOver(bottom),
        )
    }

    var current by mutableStateOf(black)
        private set

    suspend fun change(to: Palette) {
        val from = current
        if (from == to) return
        animate(0f, 1f, animationSpec = tween(450)) { v, _ -> current = if (v >= 1f) to else from.mix(to, v) }
        current = to
    }
}

/** Short names for the colors, used all over the app */
object W {
    val accent: Color get() = Themes.current.accent
    val accent2: Color get() = Themes.current.accent
    val onAccent: Color get() = Themes.current.onAccent
    val navy: Color get() = Themes.current.card2
    val deep: Color get() = Themes.current.accent
    val bg: Color get() = Themes.current.bottom
    val card: Color get() = Themes.current.card
    val card2: Color get() = Themes.current.card2
    val line: Color get() = Themes.current.line
    val secondary: Color get() = Themes.current.secondary
    val bar: Color get() = Themes.current.bar
    val mini: Color get() = Themes.current.mini
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val base = Typography()
private val type = Typography(
    headlineSmall = base.headlineSmall.copy(fontFamily = Inter),
    titleLarge = base.titleLarge.copy(fontFamily = Inter),
    titleMedium = base.titleMedium.copy(fontFamily = Inter),
    bodyLarge = TextStyle(fontFamily = Inter, fontSize = 16.sp),
    bodyMedium = base.bodyMedium.copy(fontFamily = Inter),
    bodySmall = base.bodySmall.copy(fontFamily = Inter),
    labelLarge = base.labelLarge.copy(fontFamily = Inter),
)

@Composable
fun EartideTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = W.accent, onPrimary = W.onAccent, secondary = W.accent,
            background = W.bg, surface = W.card, surfaceVariant = W.card2,
            onSurface = Color.White, onBackground = Color.White,
            surfaceContainer = W.card, surfaceContainerHigh = W.card2,
        ),
        typography = type,
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}

/** Background of the main pages: black, or the cover's color fading down */
fun Modifier.screenBackground(): Modifier = this.background(Brush.verticalGradient(listOf(Themes.current.top, Themes.current.bottom)))

/** Switches the app's colors when the theme or the playing cover changes */
@Composable
fun FollowCoverColors() {
    val context = LocalContext.current
    val isDynamic = EartideApp.prefs.theme == "dynamic"
    val url = EartideApp.player.current?.artworkUrl
    LaunchedEffect(isDynamic, url) {
        val target = if (isDynamic) coverPalette(context, url) else null
        Themes.change(target ?: Themes.black)
    }
}

@Composable
fun rememberCoverPalette(url: String?): Palette? {
    val context = LocalContext.current
    val p by produceState<Palette?>(null, url) { value = coverPalette(context, url) }
    return p
}

/** Finds the strongest hue in a cover. Colorful pixels count more than gray, black and white ones. */
suspend fun coverPalette(context: Context, url: String?): Palette? {
    if (url.isNullOrBlank()) return null
    val req = coil.request.ImageRequest.Builder(context).data(smallArtworkUrl(url, 160)).size(160).allowHardware(false).build()
    val result = context.imageLoader.execute(req) as? coil.request.SuccessResult ?: return null
    val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
    return withContext(Dispatchers.Default) {
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 24, 24, true)
        val weight = FloatArray(24)
        val satSum = FloatArray(24)
        val hueSum = FloatArray(24)
        val hsv = FloatArray(3)
        for (y in 0 until 24) for (x in 0 until 24) {
            android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
            val w = hsv[1] * hsv[2]
            if (w < 0.08f) continue
            val i = (hsv[0] / 15f).toInt().coerceIn(0, 23)
            weight[i] += w
            satSum[i] += hsv[1] * w
            hueSum[i] += hsv[0] * w
        }
        val best = weight.indices.maxByOrNull { weight[it] } ?: 0
        // Almost no color at all: a gray cover
        if (weight[best] < 6f) Themes.fromCover(0f, 0.03f)
        else Themes.fromCover(hueSum[best] / weight[best], satSum[best] / weight[best])
    }
}
