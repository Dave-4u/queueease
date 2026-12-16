package com.officialdev.queueease.ui.kiosk

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.data.KioskService
import com.officialdev.queueease.data.Qr
import com.officialdev.queueease.data.TicketView
import com.officialdev.queueease.ui.components.BigButton
import com.officialdev.queueease.ui.components.Card
import com.officialdev.queueease.ui.components.LetterBadge
import com.officialdev.queueease.ui.components.Pill
import com.officialdev.queueease.ui.components.TicketShape
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif

/*
 * KioskScreen.kt - the self-service tablet by the door.
 *
 * Step 1: big friendly cards, one per service ("What brings you in today?").
 * Step 2: the ticket appears ON SCREEN (no printer): the number, a QR code to
 *         scan with the QueueEase app, and a short code to type if scanning fails.
 *         It clears itself after 60 seconds for the next person.
 *
 * To leave kiosk mode, press and HOLD "Staff: hold to exit" at the bottom
 * (a normal tap does nothing, so customers can't leave by accident).
 */

private val badgeColors = listOf(Qe.Coral, Qe.Leaf, androidx.compose.ui.graphics.Color(0xFF7A4FB5), Qe.CoralDeep, Qe.Ink)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KioskScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().background(Qe.Sand).statusBarsPadding().navigationBarsPadding()) {
        val ticket = vm.issued
        if (ticket == null) ServicePicker(vm) else TicketOnScreen(vm, ticket)
        Text("Staff: hold to exit", Modifier.align(Alignment.CenterHorizontally).padding(10.dp)
            .combinedClickable(onClick = {}, onLongClick = { vm.go(com.officialdev.queueease.Screen.Start) }).testTag("kioskExit"),
            style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft.copy(alpha = 0.6f))
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ServicePicker(vm: AppViewModel) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
        Text("Welcome to " + vm.orgName, style = MaterialTheme.typography.bodyLarge, color = Qe.InkSoft)
        Text("What brings you in today?", style = MaterialTheme.typography.headlineLarge, color = Qe.Ink)
        Text("Tap one. You'll get a ticket number right here on the screen.",
            style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft)
    }
    if (vm.kioskServices.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(if (vm.busy) "Getting the services..." else "No services are open right now.\nPlease ask a member of staff.",
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, color = Qe.InkSoft)
        }
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(minSize = 280.dp), Modifier.weight(1f).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(vm.kioskServices, key = { it.id }) { s ->
            val color = badgeColors[(s.id - 1).mod(badgeColors.size)]
            ServiceCard(s, color, enabled = !vm.busy) { vm.issue(s) }
        }
    }
}

@Composable
private fun ServiceCard(s: KioskService, color: androidx.compose.ui.graphics.Color, enabled: Boolean, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("service_" + s.prefix), onClick = if (enabled) onClick else null, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LetterBadge(s.prefix, color, 54.dp)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleLarge, color = Qe.Ink)
                if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.waiting == 0) Pill("No queue. Walk right up", Qe.LeafTint, Qe.Leaf)
            else {
                Pill(s.waiting.toString() + (if (s.waiting == 1) " person" else " people") + " in line")
                Pill("about " + s.wait_minutes + " min", Qe.CoralTint, Qe.CoralDeep)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.TicketOnScreen(vm: AppViewModel, t: TicketView) {
    val qr = remember(t.qr) { Qr.bitmap(t.qr, 480).asImageBitmap() }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val wide = maxWidth > 700.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Here's your ticket!", style = MaterialTheme.typography.headlineLarge, color = Qe.Ink)
            Text("Take a seat. We'll call your number.", style = MaterialTheme.typography.bodyLarge, color = Qe.InkSoft)
            Spacer(Modifier.height(18.dp))
            // The ticket itself
            Column(Modifier.widthIn(max = if (wide) 760.dp else 420.dp).fillMaxWidth().clip(TicketShape(notch = 16.dp, notchAt = if (wide) 0.5f else 0.42f))
                .background(Qe.Paper).padding(24.dp).testTag("kioskTicket"), horizontalAlignment = Alignment.CenterHorizontally) {
                val numberBlock: @Composable () -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t.service_name.uppercase(), style = MaterialTheme.typography.labelLarge, color = Qe.Coral, letterSpacing = 2.sp)
                        Text(t.label, fontFamily = Serif, fontSize = 88.sp, color = Qe.Ink, modifier = Modifier.testTag("ticketLabel"))
                        Text(when (t.people_ahead) {
                            0 -> "You're first in line!"
                            1 -> "1 person ahead of you"
                            else -> t.people_ahead.toString() + " people ahead of you"
                        }, style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
                        if (t.people_ahead > 0) Text("Roughly " + t.wait_minutes + " minutes", style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft)
                    }
                }
                val qrBlock: @Composable () -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(qr, contentDescription = "QR code for ticket " + t.label, Modifier.size(210.dp))
                        Text("or type this code", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
                        Text(t.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 26.sp,
                            color = Qe.Ink, letterSpacing = 3.sp, modifier = Modifier.testTag("ticketCode"))
                    }
                }
                if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    numberBlock(); qrBlock()
                } else { numberBlock(); Spacer(Modifier.height(26.dp)); qrBlock() }
            }
            Spacer(Modifier.height(16.dp))
            Card(Modifier.widthIn(max = 520.dp).fillMaxWidth(), color = Qe.MangoTint) {
                Text("Want a buzz on your phone?", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
                Text("Open QueueEase, tap Customer, then scan the QR code. We'll tell you when you're next. No sign-up needed.",
                    style = MaterialTheme.typography.bodyMedium, color = Qe.Ink)
            }
            Spacer(Modifier.height(16.dp))
            BigButton("Done", onClick = vm::dismissTicket, modifier = Modifier.widthIn(min = 220.dp))
            Text("This clears by itself in " + vm.issuedSecondsLeft + "s", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}
