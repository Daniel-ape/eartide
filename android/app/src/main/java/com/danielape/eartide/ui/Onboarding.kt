package com.danielape.eartide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.EartideApp

/** Welcome screen, shown the first time the app is opened */
@Composable
fun OnboardingScreen() {
    Column(
        Modifier.fillMaxSize().background(Color.Black).blockTouches().statusBarsPadding().navigationBarsPadding()
            .padding(start = 26.dp, end = 26.dp, bottom = 28.dp),
    ) {
        Spacer(Modifier.weight(1f))
        EartideIcon(104.dp)
        Spacer(Modifier.height(34.dp))
        Text("Welcome to Eartide", fontSize = 40.sp, lineHeight = 43.sp, letterSpacing = (-1.2).sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.widthIn(max = 320.dp))
        Spacer(Modifier.height(14.dp))
        Text("Podcasts and audiobooks in one place. No account needed.", fontSize = 18.sp, lineHeight = 26.sp,
            color = Color(0xFFB4B4BA), modifier = Modifier.widthIn(max = 320.dp))
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.fillMaxWidth().height(56.dp).clip(CircleShape).background(Themes.black.accent)
                .pressable(haptic = true) { EartideApp.prefs.updateOnboarded(true) },
            contentAlignment = Alignment.Center,
        ) {
            Text("Get started", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Themes.black.onAccent)
        }
    }
}
