package com.danielape.eartide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielape.eartide.EartideApp

/** Settings > Appearance: Black or Dynamic */
@Composable
fun AppearanceScreen() {
    val prefs = EartideApp.prefs
    Column(Modifier.fillMaxSize().screenBackground()) {
        BackBar("Appearance")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalDockHeight.current)) {
            Text("Theme", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = W.secondary, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeOption("Black", Themes.black, prefs.theme != "dynamic", Modifier.weight(1f)) { prefs.updateTheme("black") }
                ThemeOption("Dynamic", Themes.fromCover(251f, 0.7f), prefs.theme == "dynamic", Modifier.weight(1f)) { prefs.updateTheme("dynamic") }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                if (prefs.theme == "dynamic") "Dynamic takes its colors from the cover you are playing. When nothing plays, the app is black."
                else "Black is always pure black with pink details.",
                fontSize = 15.sp, lineHeight = 22.sp, color = W.secondary, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun ThemeOption(name: String, p: Palette, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier.clip(shape).border(2.5.dp, if (on) W.accent else Color.Transparent, shape)
            .semantics { selected = on; role = Role.RadioButton }
            .pressable(haptic = true, onClick = onClick).padding(7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(p.top, p.bottom)))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(54.dp, 9.dp).clip(CircleShape).background(Color.White))
            Spacer(Modifier.height(2.dp))
            repeat(2) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(2) { Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(7.dp)).background(p.card2)) }
                }
            }
            Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(13.dp)).background(p.card2).padding(9.dp)) {
                Box(Modifier.width(46.dp).height(22.dp).clip(CircleShape).background(p.accent))
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height(20.dp).clip(CircleShape).background(p.card2))
        }
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).clip(CircleShape).border(if (on) 7.dp else 2.dp, if (on) W.accent else W.secondary, CircleShape))
            Spacer(Modifier.width(9.dp))
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
