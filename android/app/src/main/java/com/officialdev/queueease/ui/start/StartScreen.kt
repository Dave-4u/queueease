package com.officialdev.queueease.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.Screen
import com.officialdev.queueease.ui.components.Field
import com.officialdev.queueease.ui.components.TicketShape
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif
import java.time.LocalTime

/*
 * StartScreen.kt - the first screen: "who's using this device?"
 * Five ticket-shaped cards, one per mode, plus the server chip at the top
 * (green = connected, coral = can't reach it; tap it to change the link).
 */

private data class Mode(val number: String, val name: String, val line: String, val color: Color, val go: (AppViewModel) -> Unit)

private val modes = listOf(
    Mode("01", "Kiosk", "The tablet at the door. Customers tap a service and get a ticket.", Qe.Coral) { it.go(Screen.Kiosk) },
    Mode("02", "Customer", "Follow your ticket from your seat. We'll buzz you when it's your turn.", Qe.Leaf) { it.go(Screen.Customer) },
    Mode("03", "Staff", "Open your counter and call the next person.", Qe.Ink) { it.openProtected("staff") },
    Mode("04", "Display", "The big screen in the waiting area.", Color(0xFF7A4FB5)) { it.go(Screen.Display) },
    Mode("05", "Admin", "Services, counters, people and the numbers.", Qe.CoralDeep) { it.openProtected("admin") },
)

@Composable
fun StartScreen(vm: AppViewModel) {
    var editing by remember { mutableStateOf(false) }
    val hour = LocalTime.now().hour
    val hello = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }

    Column(Modifier.fillMaxSize().background(Qe.Sand).statusBarsPadding().navigationBarsPadding()
        .verticalScroll(rememberScrollState()).padding(20.dp)) {
        ServerChip(vm) { editing = true }
        Spacer(Modifier.height(22.dp))
        Text("$hello.", style = MaterialTheme.typography.bodyLarge, color = Qe.InkSoft)
        Text("Who's using this device?", style = MaterialTheme.typography.headlineLarge, color = Qe.Ink)
        Spacer(Modifier.height(6.dp))
        Text("QueueEase turns a long line into a short wait you can sit down for.",
            style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft)
        Spacer(Modifier.height(18.dp))
        modes.forEach { m ->
            ModeCard(m) { m.go(vm) }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text("Made for banks, school offices and anywhere people queue.",
            style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
    if (editing) ServerDialog(vm) { editing = false }
}

@Composable
private fun ModeCard(m: Mode, onClick: () -> Unit) {
    val shape = TicketShape(notch = 11.dp, corner = 20.dp, notchAt = 0.5f)
    Row(Modifier.fillMaxWidth().clip(shape).background(Qe.Paper).clickable(onClick = onClick).testTag("mode_" + m.name)
        .padding(horizontal = 22.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(m.number, fontFamily = Serif, fontSize = 34.sp, color = m.color, modifier = Modifier.width(50.dp))
        // the dotted "tear here" line of a ticket
        Column(Modifier.padding(horizontal = 16.dp).height(52.dp), verticalArrangement = Arrangement.SpaceBetween) {
            repeat(6) { Box(Modifier.size(width = 2.dp, height = 4.dp).background(Qe.Line)) }
        }
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.titleLarge, color = Qe.Ink)
            Text(m.line, style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
        }
    }
}

@Composable
private fun ServerChip(vm: AppViewModel, onClick: () -> Unit) {
    val ok = vm.health != null
    val (dot, text) = when {
        !vm.serverChecked && vm.health == null -> Qe.Mango to "Checking the server..."
        ok -> Qe.Leaf to ("Connected to " + vm.health!!.org_name)
        else -> Qe.Coral to "Can't reach the server. Tap to set the link"
    }
    Row(Modifier.clip(RoundedCornerShape(50)).background(Qe.Paper).clickable(onClick = onClick).testTag("serverChip")
        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Qe.Ink, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ServerDialog(vm: AppViewModel, close: () -> Unit) {
    var url by remember { mutableStateOf(vm.serverUrl) }
    AlertDialog(
        onDismissRequest = close,
        containerColor = Qe.Paper,
        title = { Text("Server link", fontFamily = Serif) },
        text = {
            Column {
                Text("Paste the https link the tunnel gave you on the server PC (ngrok or Cloudflare).",
                    style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft)
                Spacer(Modifier.height(12.dp))
                Field(url, { url = it }, "Server link", tag = "serverField")
            }
        },
        confirmButton = { TextButton(onClick = { if (vm.saveServer(url)) close() }) { Text("Save & test", color = Qe.Coral) } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel", color = Qe.InkSoft) } },
    )
}
