package com.officialdev.queueease.ui.customer

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.Screen
import com.officialdev.queueease.data.TicketView
import com.officialdev.queueease.notify.Notifier
import com.officialdev.queueease.ui.components.BigButton
import com.officialdev.queueease.ui.components.Card
import com.officialdev.queueease.ui.components.Field
import com.officialdev.queueease.ui.components.Page
import com.officialdev.queueease.ui.components.Pill
import com.officialdev.queueease.ui.components.QuietButton
import com.officialdev.queueease.ui.components.TicketShape
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif

/*
 * CustomerScreen.kt - the customer's own phone.
 *
 * No ticket yet:  scan the QR on the kiosk screen (camera), or type the code.
 * Ticket linked:  see your number, how many are ahead, and a rough wait.
 *                 The app checks every few seconds and buzzes when you're next
 *                 and when you're called (see notify/Notifier.kt).
 */
@Composable
fun CustomerScreen(vm: AppViewModel) {
    val t = vm.myTicket
    Page(title = if (t == null) "Follow your ticket" else "Your ticket",
        subtitle = if (t == null) "Sit anywhere. We'll keep watch for you." else "We'll buzz you when it's your turn.",
        onBack = { vm.go(Screen.Start) }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (t == null && !vm.hasLinkedTicket) LinkTicket(vm)
            else if (t == null) Text("Getting your ticket...", color = Qe.InkSoft)
            else TicketStatus(vm, t)
            Spacer(Modifier.height(90.dp))
        }
    }
}

@Composable
private fun LinkTicket(vm: AppViewModel) {
    var code by remember { mutableStateOf("") }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.linkCode(it) }
    }
    Card(Modifier.fillMaxWidth(), color = Qe.CoralTint) {
        Text("1. Get a ticket at the kiosk", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Text("2. Scan the QR code on the kiosk screen", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Text("3. Relax. Your phone will tell you when to go", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
    }
    Spacer(Modifier.height(18.dp))
    BigButton("Scan the QR code", onClick = {
        scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Point your camera at the QR code on the kiosk screen").setBeepEnabled(false).setOrientationLocked(false))
    }, modifier = Modifier.fillMaxWidth().testTag("scanButton"), busy = vm.busy)
    Spacer(Modifier.height(22.dp))
    Text("Camera not working? Type the code under the QR instead.", style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft)
    Spacer(Modifier.height(8.dp))
    Field(code, { code = it.uppercase().take(12) }, "Ticket code, e.g. K7MP-29XQ", tag = "codeField")
    Spacer(Modifier.height(10.dp))
    QuietButton("Follow this ticket", onClick = { vm.linkCode(code) }, modifier = Modifier.fillMaxWidth().testTag("followButton"))
}

@Composable
private fun ColumnScope.TicketStatus(vm: AppViewModel, t: TicketView) {
    val context = LocalContext.current
    var alertsOn by remember { mutableStateOf(Notifier.canPost(context)) }
    val askAlerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { alertsOn = it }

    // Colour and words change with the ticket's state.
    val (headline, line, color) = when {
        t.expired -> Triple("This ticket has expired", "It was from an earlier day. Grab a fresh one at the kiosk.", Qe.InkSoft)
        t.status == "called" -> Triple("It's your turn!", "Please go to " + (t.counter_name ?: "the counter") + " now.", Qe.Coral)
        t.status == "serving" -> Triple("You're being served", "At " + (t.counter_name ?: "the counter") + ". Hope it goes smoothly!", Qe.Leaf)
        t.status == "served" -> Triple("All done!", "Thanks for your patience. Have a lovely day.", Qe.Leaf)
        t.status == "no_show" -> Triple("We missed you", "Your number was called but nobody came. You can get a new ticket at the kiosk.", Qe.CoralDeep)
        t.is_next -> Triple("You're next!", "Start making your way to the counters.", Qe.Coral)
        else -> Triple("Sit tight", (if (t.people_ahead == 1) "1 person is" else t.people_ahead.toString() + " people are") + " ahead of you.", Qe.Ink)
    }

    Column(Modifier.fillMaxWidth().clip(TicketShape(notch = 15.dp, notchAt = 0.56f)).background(Qe.Paper).padding(24.dp).testTag("customerTicket"),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(t.service_name.uppercase(), style = MaterialTheme.typography.labelLarge, color = Qe.Coral, letterSpacing = 2.sp)
        Text(t.label, fontFamily = Serif, fontSize = 76.sp, color = Qe.Ink)
        Spacer(Modifier.height(18.dp))
        Text(headline, style = MaterialTheme.typography.headlineMedium, color = color, textAlign = TextAlign.Center, modifier = Modifier.testTag("ticketHeadline"))
        Text(line, style = MaterialTheme.typography.bodyLarge, color = Qe.Ink, textAlign = TextAlign.Center)
        if (t.status == "waiting" && !t.expired) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Place in line: " + t.position)
                Pill(if (t.wait_minutes == 0) "any moment now" else "about " + t.wait_minutes + " min", Qe.CoralTint, Qe.CoralDeep)
            }
            Spacer(Modifier.height(8.dp))
            Text(if (t.wait_basis == "measured") "Based on how fast the counters have been going today."
                 else "A rough guess for now. It gets sharper as more people are served.",
                style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft, textAlign = TextAlign.Center)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (!t.isFinished && !alertsOn && Build.VERSION.SDK_INT >= 33) {
        Card(Modifier.fillMaxWidth(), color = Qe.MangoTint) {
            Text("Turn on alerts?", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
            Text("So your phone can buzz when you're next, even with the app closed.", style = MaterialTheme.typography.bodyMedium, color = Qe.Ink)
            TextButton(onClick = { askAlerts.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow alerts", color = Qe.CoralDeep) }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (t.isFinished) BigButton("Done", onClick = vm::forgetTicket, modifier = Modifier.fillMaxWidth(), color = if (t.status == "served") Qe.Leaf else Qe.Coral)
    else {
        Text("Ticket code " + t.code + "  ·  updates every few seconds", style = MaterialTheme.typography.bodySmall,
            color = Qe.InkSoft, modifier = Modifier.align(Alignment.CenterHorizontally))
        TextButton(onClick = vm::forgetTicket, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Remove this ticket from my phone", color = Qe.InkSoft)
        }
    }
}

