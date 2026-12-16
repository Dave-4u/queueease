package com.officialdev.queueease.ui.staff

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.Screen
import com.officialdev.queueease.data.CounterState
import com.officialdev.queueease.ui.components.BigButton
import com.officialdev.queueease.ui.components.Card
import com.officialdev.queueease.ui.components.Field
import com.officialdev.queueease.ui.components.Page
import com.officialdev.queueease.ui.components.Pill
import com.officialdev.queueease.ui.components.QuietButton
import com.officialdev.queueease.ui.components.StatTile
import com.officialdev.queueease.ui.components.TicketShape
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif

/*
 * StaffScreens.kt - logging in, picking a counter, and the counter desk.
 *
 * The desk follows the real order of things at a counter:
 *   Call next  ->  (customer walks up)  Start service  ->  Served
 *                   (nobody comes)      No-show
 *   Recall repeats the call on the display if the customer didn't hear.
 */

/** Shared by Staff and Admin. */
@Composable
fun LoginScreen(vm: AppViewModel) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val admin = vm.loginFor == "admin"
    Page(title = if (admin) "Admin login" else "Staff login",
        subtitle = if (admin) "For managing services, counters and reports." else "Log in to open your counter.",
        onBack = { vm.go(Screen.Start) }) {
        Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 520.dp)) {
            Field(username, { username = it }, "Username", tag = "username")
            Spacer(Modifier.height(10.dp))
            Field(password, { password = it }, "Password", password = true, tag = "password")
            Spacer(Modifier.height(18.dp))
            BigButton("Log in", onClick = { vm.login(username, password) }, modifier = Modifier.fillMaxWidth().testTag("loginButton"), busy = vm.busy)
            Spacer(Modifier.height(12.dp))
            Text("Forgot your password? The admin can set a new one in Admin > People.",
                style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
        }
    }
}

@Composable
fun StaffPickScreen(vm: AppViewModel) {
    Page(title = "Hi, " + vm.userName.substringBefore(' ') + "!", subtitle = "Which counter are you at today?",
        onBack = { vm.go(Screen.Start) },
        actions = { TextButton(onClick = vm::logout) { Text("Log out", color = Qe.CoralDeep) } }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (vm.counters.isEmpty()) Text(if (vm.busy) "Loading counters..." else "No counters yet. Ask the admin to add one.", color = Qe.InkSoft)
            vm.counters.forEach { c ->
                val takenByOther = c.open && c.opened_by != null && c.opened_by != vm.userName
                Card(Modifier.fillMaxWidth().testTag("counter_" + c.id), onClick = if (takenByOther) null else ({ vm.pickCounter(c) }),
                    color = if (takenByOther) Qe.Sand else Qe.Paper) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.headlineSmall, color = Qe.Ink)
                            Text(c.services.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
                        }
                        when {
                            takenByOther -> Pill("Open: " + c.opened_by, Qe.Line)
                            c.open -> Pill("Yours. Tap to continue", Qe.LeafTint, Qe.Leaf)
                            else -> Pill("Tap to open", Qe.CoralTint, Qe.CoralDeep)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun StaffDeskScreen(vm: AppViewModel) {
    val d = vm.desk
    Page(title = d?.name ?: "Your counter", subtitle = d?.services?.joinToString(" · "),
        onBack = { vm.go(Screen.StaffPick) },
        actions = { TextButton(onClick = vm::logout) { Text("Log out", color = Qe.CoralDeep) } }) {
        if (d == null) { Text("Loading...", Modifier.padding(20.dp), color = Qe.InkSoft); return@Page }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            NowServing(vm, d)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("Waiting for you", d.waiting_count.toString(), Modifier.weight(1f), tint = Qe.MangoTint)
                StatTile("Served today", d.served_today.toString(), Modifier.weight(1f), tint = Qe.LeafTint)
            }
            if (d.next_labels.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Next in line", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { d.next_labels.forEach { Pill(it, Qe.Paper) } }
            }
            Spacer(Modifier.height(22.dp))
            QuietButton("Close counter for now", onClick = vm::closeCounter, modifier = Modifier.fillMaxWidth(), color = Qe.InkSoft,
                enabled = d.current == null)
            Spacer(Modifier.height(90.dp))
        }
    }
}

@Composable
private fun NowServing(vm: AppViewModel, d: CounterState) {
    val cur = d.current
    Column(Modifier.fillMaxWidth().clip(TicketShape(notch = 14.dp, notchAt = 0.5f)).background(Qe.Paper).padding(22.dp).testTag("deskTicket"),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (cur == null) {
            Text("Your counter is free", style = MaterialTheme.typography.headlineSmall, color = Qe.Ink)
            Text(if (d.waiting_count == 0) "Nobody's waiting right now. Enjoy the breather." else "Ready when you are.",
                style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            BigButton("Call next", onClick = { vm.deskAction("call-next") }, modifier = Modifier.fillMaxWidth().testTag("callNext"),
                enabled = d.waiting_count > 0, busy = vm.busy)
        } else {
            Text(cur.service_name.uppercase(), style = MaterialTheme.typography.labelLarge, color = Qe.Coral, letterSpacing = 2.sp)
            Text(cur.label, fontFamily = Serif, fontSize = 80.sp, color = Qe.Ink, modifier = Modifier.testTag("deskLabel"))
            if (cur.status == "called") {
                Text("Called at " + (cur.called_at?.takeLast(8)?.take(5) ?: "") + ". Waiting for them to walk up.",
                    style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                BigButton("They're here: start service", onClick = { vm.deskAction("start") }, modifier = Modifier.fillMaxWidth().testTag("startService"), busy = vm.busy)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton("Recall", onClick = { vm.deskAction("recall") }, modifier = Modifier.weight(1f).testTag("recall"))
                    QuietButton("No-show", onClick = { vm.deskAction("no-show") }, modifier = Modifier.weight(1f).testTag("noShow"), color = Qe.CoralDeep)
                }
            } else {
                Text("Serving since " + (cur.service_start_at?.takeLast(8)?.take(5) ?: ""),
                    style = MaterialTheme.typography.bodyMedium, color = Qe.InkSoft)
                Spacer(Modifier.height(16.dp))
                BigButton("Served", onClick = { vm.deskAction("served") }, modifier = Modifier.fillMaxWidth().testTag("served"), color = Qe.Leaf, busy = vm.busy)
            }
        }
    }
}
