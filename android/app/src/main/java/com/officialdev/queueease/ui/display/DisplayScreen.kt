package com.officialdev.queueease.ui.display

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.Screen
import com.officialdev.queueease.data.DisplayCounter
import com.officialdev.queueease.data.LastCall
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif
import kotlinx.coroutines.delay

/*
 * DisplayScreen.kt - the big screen in the waiting area (tablet or TV box).
 *
 * Dark background so the numbers glow from across the room. Each open counter
 * gets a tile with the number it's serving. "Next up" lists the people who will
 * be called soon. When a number is called (or recalled), a big banner pops up
 * for a few seconds with a short chime.
 *
 * Press and hold the name at the top to leave this screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DisplayScreen(vm: AppViewModel) {
    val d = vm.display
    var flash by remember { mutableStateOf<LastCall?>(null) }
    var seenId by remember { mutableStateOf<Int?>(null) }

    // A new call arrived? Show the banner and chime. (The first load only remembers it, no chime.)
    LaunchedEffect(d?.last_call?.id) {
        val call = d?.last_call ?: return@LaunchedEffect
        if (seenId == null) { seenId = call.id; return@LaunchedEffect }
        if (call.id != seenId) {
            seenId = call.id
            flash = call
            chime()
            delay(7_000)
            flash = null
        }
    }

    Box(Modifier.fillMaxSize().background(Qe.Night).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).combinedClickable(onClick = {}, onLongClick = { vm.go(Screen.Start) })) {
                    Text(d?.org_name ?: "QueueEase", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                    Text("Please watch for your number", style = MaterialTheme.typography.bodyLarge, color = Qe.Mango)
                }
                Text(d?.now?.takeLast(8)?.take(5) ?: "", fontFamily = Serif, fontSize = 40.sp, color = Color.White.copy(alpha = 0.85f))
            }
            Spacer(Modifier.height(20.dp))
            if (d == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Connecting to the server...", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleLarge)
                }
                return@Column
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val wide = maxWidth > 700.dp
                if (wide) Row(Modifier.fillMaxSize()) {
                    CounterTiles(d.counters, Modifier.weight(2f).fillMaxHeight())
                    Spacer(Modifier.width(20.dp))
                    NextUp(d.next.map { it.label }, Modifier.weight(1f).fillMaxHeight())
                } else Column(Modifier.fillMaxSize()) {
                    CounterTiles(d.counters, Modifier.weight(1f).fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    NextUp(d.next.map { it.label }, Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("No ticket yet? Tap the kiosk by the door.  ·  Follow your ticket on the QueueEase app.",
                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.CenterHorizontally), textAlign = TextAlign.Center)
        }

        AnimatedVisibility(visible = flash != null, enter = fadeIn() + scaleIn(initialScale = 0.85f), exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)) {
            val f = flash
            if (f != null) Column(Modifier.padding(24.dp).clip(RoundedCornerShape(32.dp)).background(Qe.Coral)
                .padding(horizontal = 48.dp, vertical = 28.dp).testTag("callFlash"), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (f.kind == "recall") "Calling again" else "Now calling", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(f.label, fontFamily = Serif, fontSize = 110.sp, color = Color.White)
                Text("Please go to " + f.counter_name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
            }
        }
    }
}

@Composable
private fun CounterTiles(counters: List<DisplayCounter>, modifier: Modifier) {
    if (counters.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Counters will open shortly.\nThanks for waiting!", color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        }
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(220.dp), modifier, horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items(counters) { c ->
            Column(Modifier.clip(RoundedCornerShape(26.dp)).background(Qe.NightCard).padding(22.dp).testTag("tile_" + c.name),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(c.name.uppercase(), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.7f), letterSpacing = 2.sp)
                Text(c.label ?: "—", fontFamily = Serif, fontSize = 72.sp, color = if (c.label != null) Qe.Mango else Color.White.copy(alpha = 0.3f))
                Text(when (c.status) { "called" -> "Please come forward"; "serving" -> "Being served"; else -> "Free" },
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun NextUp(labels: List<String>, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(26.dp)).background(Qe.NightCard).padding(22.dp)) {
        Text("Next up", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Spacer(Modifier.height(10.dp))
        if (labels.isEmpty()) Text("No one waiting", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyLarge)
        labels.take(6).forEachIndexed { i, l ->
            Text(l, fontFamily = Serif, fontSize = if (i == 0) 40.sp else 30.sp,
                color = if (i == 0) Qe.Mango else Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}

/** A short two-note "ding" so people look up. Silent if the device can't play it. */
private var tone: ToneGenerator? = null   // made once and reused

private fun chime() {
    try {
        if (tone == null) tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
    } catch (e: Exception) { }
}
