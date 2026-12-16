package com.officialdev.queueease

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.officialdev.queueease.ui.QueueEaseApp
import com.officialdev.queueease.ui.theme.QueueEaseTheme
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/*
 * EndToEndTest.kt - the REAL app screens talking to a REAL running QueueEase
 * server (FastAPI + SQLite). Robolectric draws the screens on the computer,
 * so no phone or emulator is needed. It also saves screenshots.
 *
 * Runs only when QUEUEEASE_E2E_URL is set, e.g.
 *     QUEUEEASE_E2E_URL=http://127.0.0.1:8000 ./gradlew testDebugUnitTest
 * Use a FRESH server database for this (it creates tickets).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EndToEndTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val url = System.getProperty("e2eUrl").orEmpty()
    private val shots = File(System.getProperty("shotsDir") ?: "build/e2e-screens")
    private val http = OkHttpClient()
    private lateinit var vm: AppViewModel

    companion object {
        var customerCode = ""      // the ticket the "customer" follows, shared between steps
    }

    @Before fun setUp() {
        assumeTrue("Set QUEUEEASE_E2E_URL to run the end-to-end test", url.isNotEmpty())
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("queueease", Context.MODE_PRIVATE).edit().putString("server", url).commit()
        vm = AppViewModel(app, autoRefresh = false)   // no background polling in tests; we refresh by hand
        rule.setContent { QueueEaseTheme { QueueEaseApp(vm) } }
    }

    // ---------- helpers ----------
    private fun waitText(text: String, timeout: Long = 15_000) =
        rule.waitUntil(timeout) { ShadowLooper.idleMainLooper(); rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    private fun waitTag(tag: String, timeout: Long = 15_000) =
        rule.waitUntil(timeout) { ShadowLooper.idleMainLooper(); rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    private fun waitVm(timeout: Long = 15_000, check: () -> Boolean) =
        rule.waitUntil(timeout) { ShadowLooper.idleMainLooper(); check() }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1500)
        shots.mkdirs()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File(shots, name + ".png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun api(method: String, path: String, body: String? = null, token: String? = null): String {
        val b = Request.Builder().url(url + path)
        token?.let { b.header("Authorization", "Bearer " + it) }
        b.method(method, body?.toRequestBody("application/json".toMediaType()))
        http.newCall(b.build()).execute().use { r ->
            val t = r.body!!.string()
            check(r.isSuccessful) { path + " -> " + r.code + " " + t }
            return t
        }
    }
    private fun token(user: String, pass: String) =
        JSONObject(api("POST", "/api/auth/login", "{\"username\":\"" + user + "\",\"password\":\"" + pass + "\"}")).getString("token")
    private fun serviceId(prefix: String): Int {
        val list = JSONObject(api("GET", "/api/kiosk/services")).getJSONArray("services")
        for (i in 0 until list.length()) if (list.getJSONObject(i).getString("prefix") == prefix) return list.getJSONObject(i).getInt("id")
        error("no service " + prefix)
    }
    private fun loginAs(user: String, pass: String, role: String) {
        val t = token(user, pass)
        vm.prefs.token = t; vm.prefs.role = role; vm.prefs.fullName = if (role == "admin") "Administrator" else "Staff One"
        vm.api.token = t
    }

    // ---------- the journey ----------

    @Test fun a_startScreenConnects() {
        waitText("Connected to QueueEase Bank")
        rule.onNodeWithText("Who's using this device?").assertExists()
        shot("01-start")
    }

    @Test @Config(qualifiers = "w1100dp-h700dp-land-mdpi")
    fun b_kioskIssuesTicketOnScreen() {
        // Two people arrived earlier (issued through the server, like another kiosk):
        // one for Cash Deposit (Counter 1/2) and one for Account Opening (Counter 3)
        api("POST", "/api/kiosk/tickets", "{\"service_id\":" + serviceId("D") + "}")
        api("POST", "/api/kiosk/tickets", "{\"service_id\":" + serviceId("A") + "}")
        rule.runOnUiThread { vm.go(Screen.Kiosk) }
        waitText("Cash Deposit")
        shot("02-kiosk-services")
        rule.onNodeWithTag("service_D").performClick()
        waitTag("ticketLabel")
        waitVm { vm.issued != null }
        assertEquals("D-002", vm.issued!!.label)
        customerCode = vm.issued!!.code
        rule.onNodeWithText(customerCode).assertExists()
        shot("03-kiosk-ticket")
    }

    @Test fun c_customerLinksByCodeAndSeesWait() {
        rule.runOnUiThread { vm.go(Screen.Customer) }
        waitText("Scan the QR code")
        shot("04-customer-link")
        rule.onNodeWithTag("codeField").performTextInput(customerCode.lowercase())   // typed in small letters on purpose
        rule.onNodeWithTag("followButton").performClick()
        waitText("Sit tight")
        waitVm { vm.myTicket != null }
        assertEquals(2, vm.myTicket!!.position)
        assertTrue(vm.myTicket!!.wait_minutes > 0)
        shot("05-customer-waiting")
    }

    @Test fun d_staffLogsInCallsServes() {
        rule.runOnUiThread { vm.openProtected("staff") }
        waitTag("username")
        rule.onNodeWithTag("username").performTextInput("staff1")
        rule.onNodeWithTag("password").performTextInput("staff123")
        shot("06-staff-login")
        rule.onNodeWithTag("loginButton").performClick()
        waitText("Which counter")
        waitText("Counter 1")
        shot("07-staff-pick-counter")
        rule.onNodeWithText("Counter 1").performClick()
        waitTag("callNext")
        shot("08-staff-desk-free")
        rule.onNodeWithTag("callNext").performClick()
        waitTag("deskLabel")
        rule.onNodeWithText("D-001").assertExists()
        shot("09-staff-desk-called")
        rule.onNodeWithTag("startService").performClick()
        waitTag("served")
        shot("10-staff-desk-serving")
    }

    @Test @Config(qualifiers = "w1100dp-h700dp-land-mdpi")
    fun e_displayShowsCounters() {
        rule.runOnUiThread { vm.go(Screen.Display) }
        waitTag("tile_Counter 1")
        rule.onNodeWithText("D-002").assertExists()   // next up
        shot("11-display")
    }

    @Test fun f_customerGetsCalled() {
        // Staff (on another phone) finishes D-001 and calls the next person: our customer.
        val staff = token("staff1", "staff123")
        val counters = JSONArray(api("GET", "/api/staff/counters", token = staff))
        val c1 = (0 until counters.length()).map { counters.getJSONObject(it) }.first { it.getString("name") == "Counter 1" }.getInt("id")
        api("POST", "/api/staff/counters/" + c1 + "/served", "{}", staff)
        // The customer is now next in line
        vm.prefs.ticketCode = customerCode
        rule.runOnUiThread { vm.go(Screen.Customer) }
        waitText("You're next!")
        shot("12-customer-next")
        api("POST", "/api/staff/counters/" + c1 + "/call-next", "{}", staff)
        rule.runOnUiThread { vm.refreshQuietly() }
        waitText("It's your turn!")
        rule.onNodeWithText("Please go to Counter 1 now.").assertExists()
        shot("13-customer-called")
        // The customer never came: no-show, with its own time
        api("POST", "/api/staff/counters/" + c1 + "/no-show", "{}", staff)
        rule.runOnUiThread { vm.refreshQuietly() }
        waitText("We missed you")
        shot("14-customer-no-show")
    }

    @Test fun g_adminSeesReportsAndManages() {
        loginAs("admin", "admin123", "admin")
        rule.runOnUiThread { vm.openProtected("admin") }
        waitTag("statServed")
        waitVm { vm.report != null }
        assertEquals(1, vm.report!!.totals.served)
        assertEquals(1, vm.report!!.totals.no_shows)
        shot("15-admin-reports")
        rule.onNodeWithText("Services").performClick()
        waitText("Account Opening")
        shot("16-admin-services")
        rule.onNodeWithText("Counters").performClick()
        waitText("Counter 3")
        shot("17-admin-counters")
        rule.onNodeWithText("People").performClick()
        waitText("@staff1")
        shot("18-admin-people")
    }
}
