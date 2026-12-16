package com.officialdev.queueease

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.officialdev.queueease.data.AdminCounter
import com.officialdev.queueease.data.AdminService
import com.officialdev.queueease.data.AdminUser
import com.officialdev.queueease.data.Api
import com.officialdev.queueease.data.ApiException
import com.officialdev.queueease.data.CounterState
import com.officialdev.queueease.data.DisplayState
import com.officialdev.queueease.data.Health
import com.officialdev.queueease.data.KioskService
import com.officialdev.queueease.data.Prefs
import com.officialdev.queueease.data.Report
import com.officialdev.queueease.data.StaffCounter
import com.officialdev.queueease.data.TicketView
import com.officialdev.queueease.notify.Notifier
import com.officialdev.queueease.notify.TicketWatchService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * AppViewModel.kt - the app's "brain".
 *
 * The screens only DRAW what is in here and call its functions when a button is
 * pressed. This file remembers which screen is showing, talks to the server
 * through Api, and keeps the latest answers (tickets, counters, reports...).
 *
 * Every value marked "by mutableStateOf" is watched by Compose: change it and
 * the screen redraws by itself.
 *
 * Auto-refresh: while a screen is open, we ask the server again every few
 * seconds (the Display every 3 s, Staff every 5 s, Customer every 8 s...).
 * This "polling" is how the app stays up to date without any cloud service.
 */

enum class Screen { Start, Kiosk, Customer, Login, StaffPick, StaffDesk, Display, Admin }

class AppViewModel(app: Application, private val autoRefresh: Boolean = true) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val api = Api(prefs.serverUrl).also { it.token = prefs.token }

    // ---------- where we are ----------
    var screen by mutableStateOf(Screen.Start); private set
    var loginFor by mutableStateOf("staff"); private set    // which mode the login screen leads to
    var message by mutableStateOf<String?>(null); private set
    var messageIsError by mutableStateOf(true); private set
    var busy by mutableStateOf(false); private set

    // ---------- server ----------
    var serverUrl by mutableStateOf(prefs.serverUrl); private set
    var health by mutableStateOf<Health?>(null); private set
    var serverChecked by mutableStateOf(false); private set

    // ---------- kiosk ----------
    var orgName by mutableStateOf("QueueEase"); private set
    val kioskServices = mutableStateListOf<KioskService>()
    var issued by mutableStateOf<TicketView?>(null); private set
    var issuedSecondsLeft by mutableStateOf(0); private set

    // ---------- customer ----------
    var myTicket by mutableStateOf<TicketView?>(null); private set

    // ---------- staff ----------
    val counters = mutableStateListOf<StaffCounter>()
    var desk by mutableStateOf<CounterState?>(null); private set
    val userName: String get() = prefs.fullName ?: "there"
    val isAdmin: Boolean get() = prefs.role == "admin"

    // ---------- display ----------
    var display by mutableStateOf<DisplayState?>(null); private set

    // ---------- admin ----------
    var adminTab by mutableStateOf("Reports")
    var reportRange by mutableStateOf("7 days"); private set
    var report by mutableStateOf<Report?>(null); private set
    val services = mutableStateListOf<AdminService>()
    val adminCounters = mutableStateListOf<AdminCounter>()
    val users = mutableStateListOf<AdminUser>()

    private var pollJob: Job? = null
    private var kioskTimer: Job? = null

    init { checkServer() }

    // =====================================================================
    // Moving between screens
    // =====================================================================

    fun go(to: Screen) {
        message = null
        screen = to
        when (to) {
            Screen.Kiosk -> { issued = null; loadKiosk() }
            Screen.Customer -> loadMyTicket()
            Screen.StaffPick -> loadCounters()
            Screen.StaffDesk -> loadDesk()
            Screen.Display -> loadDisplay()
            Screen.Admin -> loadAdmin()
            Screen.Start -> checkServer()
            Screen.Login -> {}
        }
        restartPolling()
    }

    /** Staff and Admin need a login first; if we're already logged in, skip it. */
    fun openProtected(mode: String) {
        loginFor = mode
        when {
            prefs.token == null -> go(Screen.Login)
            mode == "admin" && !isAdmin -> { go(Screen.Login); say("Please log in with an admin account.") }
            mode == "admin" -> go(Screen.Admin)
            prefs.counterId != 0 -> go(Screen.StaffDesk)
            else -> go(Screen.StaffPick)
        }
    }

    fun back() {
        when (screen) {
            Screen.StaffDesk -> go(Screen.StaffPick)
            Screen.Kiosk -> if (issued != null) dismissTicket() else go(Screen.Start)
            else -> go(Screen.Start)
        }
    }

    fun say(text: String, error: Boolean = true) { message = text; messageIsError = error }
    fun dismissMessage() { message = null }

    /** Runs a server call in the background, shows a friendly message if it fails. */
    private fun work(quiet: Boolean = false, block: suspend () -> Unit) {
        viewModelScope.launch {
            if (!quiet) busy = true
            try {
                block()
            } catch (e: ApiException) {
                if (e.code == 401 && prefs.token != null) {
                    prefs.clearLogin(); api.token = null
                    say("Your login has expired. Please log in again.")
                    if (screen == Screen.StaffPick || screen == Screen.StaffDesk || screen == Screen.Admin) { screen = Screen.Login }
                } else if (!quiet) say(e.message ?: "Something went wrong.")
            } finally {
                if (!quiet) busy = false
            }
        }
    }

    private fun restartPolling() {
        pollJob?.cancel()
        if (!autoRefresh) return
        val every = when (screen) {
            Screen.Display -> 3_000L
            Screen.StaffDesk -> 5_000L
            Screen.Customer -> 8_000L
            Screen.Kiosk, Screen.StaffPick -> 10_000L
            else -> return
        }
        pollJob = viewModelScope.launch {
            while (true) {
                delay(every)
                refreshQuietly()
            }
        }
    }

    /** One quiet refresh of whatever screen is open (no spinner, no error pop-ups). */
    fun refreshQuietly() {
        when (screen) {
            Screen.Display -> work(quiet = true) { display = api.display() }
            Screen.StaffDesk -> work(quiet = true) { desk = api.counterState(prefs.counterId) }
            Screen.Customer -> prefs.ticketCode?.let { code -> work(quiet = true) { updateTicket(api.ticket(code, prefs.installationId)) } }
            Screen.Kiosk -> if (issued == null) work(quiet = true) { val k = api.kioskServices(); orgName = k.org_name; kioskServices.replaceWith(k.services) }
            Screen.StaffPick -> work(quiet = true) { counters.replaceWith(api.staffCounters()) }
            else -> {}
        }
    }

    // =====================================================================
    // The server link (the one setting)
    // =====================================================================

    fun checkServer() = work(quiet = true) {
        serverChecked = false
        health = try { api.health() } catch (e: ApiException) { null }
        if (health != null) orgName = health!!.org_name
        serverChecked = true
    }

    fun saveServer(url: String): Boolean {
        val clean = url.trim().trimEnd('/')
        if (!(clean.startsWith("http://") || clean.startsWith("https://")) || clean.length < 10) {
            say("The link should start with https:// (for example https://queue.trycloudflare.com)")
            return false
        }
        prefs.serverUrl = clean
        serverUrl = clean
        api.baseUrl = clean
        checkServer()
        return true
    }

    // =====================================================================
    // Kiosk
    // =====================================================================

    fun loadKiosk() = work {
        val k = api.kioskServices()
        orgName = k.org_name
        kioskServices.replaceWith(k.services)
    }

    fun issue(service: KioskService) = work {
        issued = api.issueTicket(service.id)
        // The ticket screen clears itself after 60 seconds, ready for the next person.
        kioskTimer?.cancel()
        issuedSecondsLeft = 60
        if (autoRefresh) kioskTimer = viewModelScope.launch {
            while (issuedSecondsLeft > 0) { delay(1_000); issuedSecondsLeft-- }
            dismissTicket()
        }
    }

    fun dismissTicket() {
        kioskTimer?.cancel()
        issued = null
        loadKiosk()
    }

    // =====================================================================
    // Customer
    // =====================================================================

    val hasLinkedTicket: Boolean get() = prefs.ticketCode != null

    fun loadMyTicket() {
        val code = prefs.ticketCode ?: run { myTicket = null; return }
        work { updateTicket(api.ticket(code, prefs.installationId)) }
    }

    private fun updateTicket(t: TicketView) {
        myTicket = t
        Notifier.check(getApplication(), prefs, t)
        if (t.isFinished) TicketWatchService.stop(getApplication())
    }

    /** Scanned or typed a code: link it to this phone and start watching it. */
    fun linkCode(raw: String) {
        if (raw.isBlank()) { say("Type the code from your ticket first."); return }
        work {
            val t = api.linkTicket(raw.trim(), prefs.installationId)
            prefs.ticketCode = t.code
            updateTicket(t)
            say("Got it! We'll let you know when you're next.", error = false)
            if (!t.isFinished && autoRefresh) TicketWatchService.start(getApplication())
        }
    }

    /** "Remove from this phone" (or "Done" after being served). */
    fun forgetTicket() {
        val code = prefs.ticketCode
        val t = myTicket
        prefs.ticketCode = null
        myTicket = null
        TicketWatchService.stop(getApplication())
        if (code != null && t != null && !t.isFinished) work(quiet = true) { api.unlinkTicket(code, prefs.installationId) }
    }

    // =====================================================================
    // Login (staff and admin)
    // =====================================================================

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) { say("Please fill in both boxes."); return }
        work {
            val r = api.login(username.trim(), password)
            if (loginFor == "admin" && r.role != "admin") {
                say("That account is for staff. Ask the admin for admin access.")
                return@work
            }
            prefs.token = r.token; prefs.role = r.role; prefs.fullName = r.full_name.ifBlank { r.username }
            api.token = r.token
            if (loginFor == "admin") go(Screen.Admin) else go(Screen.StaffPick)
        }
    }

    fun logout() {
        val wasLoggedIn = prefs.token != null
        if (wasLoggedIn) work(quiet = true) { api.logout() }
        prefs.clearLogin(); api.token = null
        go(Screen.Start)
    }

    // =====================================================================
    // Staff
    // =====================================================================

    fun loadCounters() = work { counters.replaceWith(api.staffCounters()) }

    fun pickCounter(c: StaffCounter) = work {
        desk = api.counterAction(c.id, "open")
        prefs.counterId = c.id
        go(Screen.StaffDesk)
    }

    fun loadDesk() {
        if (prefs.counterId == 0) { go(Screen.StaffPick); return }
        work {
            val state = api.counterState(prefs.counterId)
            if (!state.open) { prefs.counterId = 0; go(Screen.StaffPick); return@work }
            desk = state
        }
    }

    /** call-next, recall, start, served, no-show */
    fun deskAction(action: String) = work {
        desk = api.counterAction(prefs.counterId, action)
        when (action) {
            "served" -> say("Nice one. Customer served.", error = false)
            "no-show" -> say("Marked as no-show.", error = false)
            "recall" -> say("Called again on the display.", error = false)
            else -> message = null
        }
    }

    fun closeCounter() = work {
        api.counterAction(prefs.counterId, "close")
        prefs.counterId = 0
        desk = null
        go(Screen.StaffPick)
        say("Counter closed. Thanks for today!", error = false)
    }

    // =====================================================================
    // Display
    // =====================================================================

    fun loadDisplay() = work(quiet = true) { display = api.display() }

    // =====================================================================
    // Admin
    // =====================================================================

    fun loadAdmin() {
        when (adminTab) {
            "Reports" -> loadReport(reportRange)
            "Services" -> work { services.replaceWith(api.services()) }
            "Counters" -> work { services.replaceWith(api.services()); adminCounters.replaceWith(api.counters()) }
            "People" -> work { users.replaceWith(api.users()) }
            else -> {}
        }
    }

    fun openAdminTab(tab: String) { adminTab = tab; message = null; loadAdmin() }

    fun loadReport(range: String) {
        reportRange = range
        val today = LocalDate.now()
        val from = when (range) { "Today" -> today; "30 days" -> today.minusDays(29); else -> today.minusDays(6) }
        work { report = api.report(from.toString(), today.toString()) }
    }

    fun saveService(s: AdminService, done: () -> Unit) = work {
        api.saveService(s); services.replaceWith(api.services()); done(); say("Service saved.", error = false)
    }

    fun saveCounter(c: AdminCounter, done: () -> Unit) = work {
        api.saveCounter(c); adminCounters.replaceWith(api.counters()); done(); say("Counter saved.", error = false)
    }

    fun saveUser(u: AdminUser, password: String, done: () -> Unit) = work {
        api.saveUser(u, password); users.replaceWith(api.users()); done(); say("Saved.", error = false)
    }

    fun saveOrgName(name: String) = work {
        api.setOrgName(name); orgName = name.trim(); say("Name updated.", error = false)
    }

    fun backupNow() = work {
        val r = api.backupNow()
        say("Backup saved on the server PC (" + (r["file"]?.toString()?.trim('"') ?: "today") + ").", error = false)
    }
}

/** Swap everything in a list for new items (keeps Compose watching the same list). */
fun <T> MutableList<T>.replaceWith(items: List<T>) { clear(); addAll(items) }
