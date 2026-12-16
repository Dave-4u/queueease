package com.officialdev.queueease.ui.admin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.officialdev.queueease.AppViewModel
import com.officialdev.queueease.Screen
import com.officialdev.queueease.data.AdminCounter
import com.officialdev.queueease.data.AdminService
import com.officialdev.queueease.data.AdminUser
import com.officialdev.queueease.data.Report
import com.officialdev.queueease.data.ReportRow
import com.officialdev.queueease.ui.components.BigButton
import com.officialdev.queueease.ui.components.Card
import com.officialdev.queueease.ui.components.ChoiceRow
import com.officialdev.queueease.ui.components.Field
import com.officialdev.queueease.ui.components.LetterBadge
import com.officialdev.queueease.ui.components.Page
import com.officialdev.queueease.ui.components.Pill
import com.officialdev.queueease.ui.components.QuietButton
import com.officialdev.queueease.ui.components.StatTile
import com.officialdev.queueease.ui.theme.Qe
import com.officialdev.queueease.ui.theme.Serif

/*
 * AdminScreens.kt - the admin's corner, in five tabs:
 *   Reports   customers served per day, average wait, average service time, no-shows
 *   Services  what customers can queue for (name, ticket letter, default minutes, on/off)
 *   Counters  the desks, and which services each one handles
 *   People    staff and admin logins (add someone, set a new password, switch off)
 *   Settings  the organisation's name, "back up now", log out
 */
private val tabs = listOf("Reports", "Services", "Counters", "People", "Settings")

@Composable
fun AdminScreen(vm: AppViewModel) {
    Page(title = "Admin", subtitle = "Hello, " + vm.userName + ". Here's how things are going.", onBack = { vm.go(Screen.Start) }) {
        ChoiceRow(tabs, vm.adminTab, vm::openAdminTab, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp))
        Spacer(Modifier.height(14.dp))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            when (vm.adminTab) {
                "Reports" -> ReportsTab(vm)
                "Services" -> ServicesTab(vm)
                "Counters" -> CountersTab(vm)
                "People" -> PeopleTab(vm)
                else -> SettingsTab(vm)
            }
            Spacer(Modifier.height(100.dp))
        }
    }
}

/** 7.25 -> "7.3 min", 0.2 -> "under 1 min", null -> "–" (no data yet). */
private fun mins(v: Double?): String = when {
    v == null -> "–"
    v < 1 -> "under 1 min"
    v < 10 -> String.format("%.1f", v) + " min"
    else -> v.toInt().toString() + " min"
}

// ---------------- Reports ----------------

@Composable
private fun ReportsTab(vm: AppViewModel) {
    ChoiceRow(listOf("Today", "7 days", "30 days"), vm.reportRange, vm::loadReport)
    Spacer(Modifier.height(14.dp))
    val r = vm.report ?: run { Text(if (vm.busy) "Adding up the numbers..." else "No report yet.", color = Qe.InkSoft); return }
    val t = r.totals
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile("Customers served", t.served.toString(), Modifier.weight(1f).testTag("statServed"), tint = Qe.LeafTint, note = "of " + t.issued + " tickets")
        StatTile("No-shows", t.no_shows.toString(), Modifier.weight(1f), tint = Qe.CoralTint,
            note = if (t.served + t.no_shows > 0) (100 * t.no_shows / (t.served + t.no_shows)).toString() + "% of called" else null)
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile("Average wait", mins(t.avg_wait_min), Modifier.weight(1f), tint = Qe.MangoTint, note = "ticket to first call")
        StatTile("Average service", mins(t.avg_service_min), Modifier.weight(1f), note = "served customers only")
    }
    Spacer(Modifier.height(18.dp))
    Card(Modifier.fillMaxWidth()) {
        Text("Customers served per day", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Spacer(Modifier.height(10.dp))
        if (r.days.isEmpty()) Text("No tickets in this period yet.", color = Qe.InkSoft, style = MaterialTheme.typography.bodyMedium)
        else ServedChart(r)
    }
    Spacer(Modifier.height(14.dp))
    if (r.days.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
        Text("Day by day", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Spacer(Modifier.height(6.dp))
        TableHeader("Day")
        r.days.reversed().forEach { TableRow(it.date?.takeLast(5) ?: "", it) }
    }
    Spacer(Modifier.height(14.dp))
    if (r.services.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
        Text("By service", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Spacer(Modifier.height(6.dp))
        TableHeader("Service")
        r.services.forEach { TableRow(it.service ?: "", it) }
        Text("μ (served per hour, one counter): " + r.services.joinToString("  ·  ") { (it.service ?: "") + " " + (it.service_rate_per_hour?.toString() ?: "–") },
            style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TableHeader(first: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        listOf(first to 1.6f, "Served" to 1f, "Missed" to 1f, "Wait" to 1f, "Service" to 1f).forEach { (h, w) ->
            Text(h, Modifier.weight(w), style = MaterialTheme.typography.labelMedium, color = Qe.InkSoft)
        }
    }
}

@Composable
private fun TableRow(first: String, row: ReportRow) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(first, Modifier.weight(1.6f), style = MaterialTheme.typography.bodySmall, color = Qe.Ink, fontWeight = FontWeight.Medium)
        Text(row.served.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(row.no_shows.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(mins(row.avg_wait_min), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(mins(row.avg_service_min), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
    }
}

/** A simple bar chart: one bar per day, height = customers served. */
@Composable
private fun ServedChart(r: Report) {
    val days = r.days
    val top = (days.maxOfOrNull { it.served } ?: 0).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val gap = 10f
        val barW = ((size.width - gap * (days.size + 1)) / days.size).coerceAtMost(90f)
        days.forEachIndexed { i, d ->
            val h = (size.height - 8f) * d.served / top
            val x = gap + i * (barW + gap)
            drawRoundRect(Qe.Line, Offset(x, 0f), Size(barW, size.height), CornerRadius(10f, 10f))
            drawRoundRect(Qe.Coral, Offset(x, size.height - h), Size(barW, h), CornerRadius(10f, 10f))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(days.first().date?.takeLast(5) ?: "", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
        Text("busiest: " + top + " served", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
        Text(days.last().date?.takeLast(5) ?: "", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
    }
}

// ---------------- Services ----------------

@Composable
private fun ServicesTab(vm: AppViewModel) {
    var editing by remember { mutableStateOf<AdminService?>(null) }
    BigButton("Add a service", onClick = { editing = AdminService() }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    vm.services.forEach { s ->
        Card(Modifier.fillMaxWidth(), onClick = { editing = s }, color = if (s.active == 1) Qe.Paper else Qe.Sand) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LetterBadge(s.prefix, if (s.active == 1) Qe.Coral else Qe.InkSoft, 42.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
                    Text("About " + s.default_minutes + " min per customer (until real times come in)", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
                }
                if (s.active != 1) Pill("Hidden", Qe.Line)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    editing?.let { ServiceDialog(vm, it) { editing = null } }
}

@Composable
private fun ServiceDialog(vm: AppViewModel, start: AdminService, close: () -> Unit) {
    var name by remember { mutableStateOf(start.name) }
    var prefix by remember { mutableStateOf(start.prefix) }
    var description by remember { mutableStateOf(start.description) }
    var minutes by remember { mutableStateOf(start.default_minutes.toString()) }
    var active by remember { mutableStateOf(start.active == 1) }
    AlertDialog(onDismissRequest = close, containerColor = Qe.Paper,
        title = { Text(if (start.id == 0) "New service" else "Edit service", fontFamily = Serif) },
        text = {
            Column {
                Field(name, { name = it }, "Name, e.g. Cash Deposit")
                Field(prefix, { prefix = it.uppercase().take(2) }, "Ticket letter, e.g. D")
                Field(description, { description = it }, "Short description (optional)")
                Field(minutes, { minutes = it.filter(Char::isDigit).take(3) }, "Usual minutes per customer", number = true)
                OnOff("Show on the kiosk", active) { active = it }
            }
        },
        confirmButton = { TextButton(onClick = {
            vm.saveService(start.copy(name = name, prefix = prefix, description = description,
                default_minutes = minutes.toIntOrNull() ?: 5, active = if (active) 1 else 0), close)
        }) { Text("Save", color = Qe.Coral) } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel", color = Qe.InkSoft) } })
}

@Composable
private fun OnOff(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Qe.Leaf))
    }
}

// ---------------- Counters ----------------

@Composable
private fun CountersTab(vm: AppViewModel) {
    var editing by remember { mutableStateOf<AdminCounter?>(null) }
    BigButton("Add a counter", onClick = { editing = AdminCounter() }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    vm.adminCounters.forEach { c ->
        val names = vm.services.filter { it.id in c.service_ids }.joinToString(" · ") { it.name }
        Card(Modifier.fillMaxWidth(), onClick = { editing = c }, color = if (c.active == 1) Qe.Paper else Qe.Sand) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
                    Text(names.ifBlank { "No services yet" }, style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
                }
                if (c.active != 1) Pill("Switched off", Qe.Line)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    editing?.let { CounterDialog(vm, it) { editing = null } }
}

@Composable
private fun CounterDialog(vm: AppViewModel, start: AdminCounter, close: () -> Unit) {
    var name by remember { mutableStateOf(start.name) }
    var chosen by remember { mutableStateOf(start.service_ids.toSet()) }
    var active by remember { mutableStateOf(start.active == 1) }
    AlertDialog(onDismissRequest = close, containerColor = Qe.Paper,
        title = { Text(if (start.id == 0) "New counter" else "Edit counter", fontFamily = Serif) },
        text = {
            Column {
                Field(name, { name = it }, "Name, e.g. Counter 4")
                Spacer(Modifier.height(8.dp))
                Text("This counter handles:", style = MaterialTheme.typography.titleMedium)
                vm.services.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable { chosen = if (s.id in chosen) chosen - s.id else chosen + s.id },
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(s.id in chosen, { chosen = if (it) chosen + s.id else chosen - s.id },
                            colors = CheckboxDefaults.colors(checkedColor = Qe.Coral))
                        Text(s.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OnOff("Counter in use", active) { active = it }
            }
        },
        confirmButton = { TextButton(onClick = {
            vm.saveCounter(start.copy(name = name, service_ids = chosen.toList(), active = if (active) 1 else 0), close)
        }) { Text("Save", color = Qe.Coral) } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel", color = Qe.InkSoft) } })
}

// ---------------- People ----------------

@Composable
private fun PeopleTab(vm: AppViewModel) {
    var editing by remember { mutableStateOf<AdminUser?>(null) }
    BigButton("Add a staff member", onClick = { editing = AdminUser() }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    vm.users.forEach { u ->
        Card(Modifier.fillMaxWidth(), onClick = { editing = u }, color = if (u.active == 1) Qe.Paper else Qe.Sand) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(u.full_name.ifBlank { u.username }, style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
                    Text("@" + u.username, style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
                }
                Pill(if (u.active != 1) "Switched off" else if (u.role == "admin") "Admin" else "Staff",
                    if (u.role == "admin") Qe.CoralTint else Qe.MangoTint)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    editing?.let { UserDialog(vm, it) { editing = null } }
}

@Composable
private fun UserDialog(vm: AppViewModel, start: AdminUser, close: () -> Unit) {
    val isNew = start.id == 0
    var username by remember { mutableStateOf(start.username) }
    var fullName by remember { mutableStateOf(start.full_name) }
    var admin by remember { mutableStateOf(start.role == "admin") }
    var active by remember { mutableStateOf(start.active == 1) }
    var password by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, containerColor = Qe.Paper,
        title = { Text(if (isNew) "New person" else (start.full_name.ifBlank { start.username }), fontFamily = Serif) },
        text = {
            Column {
                if (isNew) Field(username, { username = it.lowercase().trim() }, "Username, e.g. amaka")
                Field(fullName, { fullName = it }, "Full name")
                Field(password, { password = it }, if (isNew) "Password (6+ characters)" else "New password (leave empty to keep)", password = true)
                OnOff("Admin access", admin) { admin = it }
                if (!isNew) OnOff("Can log in", active) { active = it }
            }
        },
        confirmButton = { TextButton(onClick = {
            vm.saveUser(start.copy(username = username, full_name = fullName, role = if (admin) "admin" else "staff",
                active = if (active) 1 else 0), password, close)
        }) { Text("Save", color = Qe.Coral) } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel", color = Qe.InkSoft) } })
}

// ---------------- Settings ----------------

@Composable
private fun SettingsTab(vm: AppViewModel) {
    var name by remember { mutableStateOf(vm.orgName) }
    Card(Modifier.fillMaxWidth()) {
        Text("Organisation name", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Text("Shown on the kiosk and the display screen.", style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
        Spacer(Modifier.height(8.dp))
        Field(name, { name = it }, "e.g. Elizade University Bursary")
        Spacer(Modifier.height(10.dp))
        QuietButton("Save name", onClick = { vm.saveOrgName(name) }, modifier = Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(14.dp))
    Card(Modifier.fillMaxWidth()) {
        Text("Backups", style = MaterialTheme.typography.titleMedium, color = Qe.Ink)
        Text("The server PC makes a copy of the database every day by itself. Tap below for an extra copy right now.",
            style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
        Spacer(Modifier.height(10.dp))
        QuietButton("Back up now", onClick = vm::backupNow, modifier = Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(14.dp))
    Text("Server: " + vm.serverUrl, style = MaterialTheme.typography.bodySmall, color = Qe.InkSoft)
    Spacer(Modifier.height(14.dp))
    BigButton("Log out", onClick = vm::logout, modifier = Modifier.fillMaxWidth(), color = Qe.Ink)
}
