package com.danielape.eartide.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Start screen: the mark settles in on black, then fades to the app */
@Composable
fun SplashScreen(onFinish: () -> Unit) {
    val enter = remember { Animatable(0f) }
    val leave = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, tween(520, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
        delay(350)
        leave.animateTo(1f, tween(260))
        onFinish()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - leave.value }.background(Color.Black).blockTouches(),
        contentAlignment = Alignment.Center,
    ) {
        EartideMark(
            Themes.black.accent, 150.dp,
            Modifier.graphicsLayer {
                alpha = enter.value
                val s = 0.9f + 0.1f * enter.value
                scaleX = s; scaleY = s
            },
        )
    }
}
