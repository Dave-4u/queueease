package com.officialdev.queueease.data

import android.content.Context
import com.officialdev.queueease.BuildConfig
import java.util.UUID

/*
 * Prefs.kt - the few things the app remembers on the phone (in Android's
 * "SharedPreferences", a tiny saved notebook):
 *
 *   server         the server (tunnel) link. The ONE setting people may change.
 *   installation   a random ID made the first time the app opens. The server uses it
 *                  for the "one active ticket per installation" rule. It is not your
 *                  name or phone number - just random letters.
 *   ticket         the code of the ticket this phone is following (Customer mode)
 *   token/role/... the staff or admin login (never the password)
 */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("queueease", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = p.getString("server", null) ?: BuildConfig.DEFAULT_SERVER_URL
        set(value) { p.edit().putString("server", value.trim().trimEnd('/')).apply() }
    val serverWasSet: Boolean get() = p.contains("server")

    /** Made once, then always the same for this installation. */
    val installationId: String
        get() = p.getString("installation", null) ?: UUID.randomUUID().toString().also {
            p.edit().putString("installation", it).apply()
        }

    var ticketCode: String?
        get() = p.getString("ticket", null)
        set(value) { p.edit().putString("ticket", value).apply() }

    var token: String?
        get() = p.getString("token", null)
        set(value) { p.edit().putString("token", value).apply() }
    var role: String?
        get() = p.getString("role", null)
        set(value) { p.edit().putString("role", value).apply() }
    var fullName: String?
        get() = p.getString("full_name", null)
        set(value) { p.edit().putString("full_name", value).apply() }
    var counterId: Int
        get() = p.getInt("counter", 0)
        set(value) { p.edit().putInt("counter", value).apply() }

    fun clearLogin() { p.edit().remove("token").remove("role").remove("full_name").remove("counter").apply() }

    /** Which alerts were already shown for a ticket, so nobody gets the same alert twice. */
    fun alreadyNotified(code: String, event: String): Boolean = p.getBoolean("notified_" + code + "_" + event, false)
    fun markNotified(code: String, event: String) { p.edit().putBoolean("notified_" + code + "_" + event, true).apply() }
}
