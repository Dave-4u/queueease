package com.officialdev.queueease.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/*
 * Api.kt - every call the app makes to the QueueEase server.
 *
 * How one call works:
 *   1. build the web address, e.g. https://my-tunnel.trycloudflare.com/api/display
 *   2. send it with OkHttp (the library that does the actual internet part)
 *   3. turn the JSON answer into one of the classes in Models.kt
 *   4. if anything goes wrong, throw ApiException with words a person understands
 *
 * All of this runs on a background thread (Dispatchers.IO) so the screen never freezes.
 */

/** A failed call, with a message that is safe to show on screen. code 401 = please log in again. */
class ApiException(message: String, val code: Int = 0) : Exception(message)

class Api(var baseUrl: String, private val client: OkHttpClient = defaultClient()) {
    var token: String? = null   // the staff/admin login "wristband", sent with protected calls

    // ---------- open to everyone ----------
    suspend fun health(): Health = get("/api/health")
    suspend fun kioskServices(): KioskServices = get("/api/kiosk/services")
    suspend fun issueTicket(serviceId: Int): TicketView =
        post("/api/kiosk/tickets", buildJsonObject { put("service_id", serviceId) })
    suspend fun ticket(code: String, installationId: String): TicketView =
        get("/api/tickets/" + enc(code) + "?installation_id=" + enc(installationId))
    suspend fun linkTicket(code: String, installationId: String): TicketView =
        post("/api/tickets/link", buildJsonObject { put("code", code); put("installation_id", installationId) })
    suspend fun unlinkTicket(code: String, installationId: String): JsonObject =
        post("/api/tickets/unlink", buildJsonObject { put("code", code); put("installation_id", installationId) })
    suspend fun display(): DisplayState = get("/api/display")

    // ---------- logging in ----------
    suspend fun login(username: String, password: String): LoginReply =
        post("/api/auth/login", buildJsonObject { put("username", username); put("password", password) })
    suspend fun logout(): JsonObject = post("/api/auth/logout", JsonObject(emptyMap()))

    // ---------- staff ----------
    suspend fun staffCounters(): List<StaffCounter> = get("/api/staff/counters")
    suspend fun counterState(id: Int): CounterState = get("/api/staff/counters/" + id)
    /** action = open, close, call-next, recall, start, served or no-show */
    suspend fun counterAction(id: Int, action: String): CounterState =
        post("/api/staff/counters/" + id + "/" + action, JsonObject(emptyMap()))

    // ---------- admin ----------
    suspend fun services(): List<AdminService> = get("/api/admin/services")
    suspend fun saveService(s: AdminService): AdminService {
        val body = buildJsonObject {
            put("name", s.name); put("prefix", s.prefix); put("description", s.description)
            put("default_minutes", s.default_minutes); put("active", s.active == 1)
        }
        return if (s.id == 0) post("/api/admin/services", body) else put("/api/admin/services/" + s.id, body)
    }
    suspend fun counters(): List<AdminCounter> = get("/api/admin/counters")
    suspend fun saveCounter(c: AdminCounter): AdminCounter {
        val body = buildJsonObject {
            put("name", c.name); put("active", c.active == 1)
            putJsonArray("service_ids") { c.service_ids.forEach { add(it) } }
        }
        return if (c.id == 0) post("/api/admin/counters", body) else put("/api/admin/counters/" + c.id, body)
    }
    suspend fun users(): List<AdminUser> = get("/api/admin/users")
    suspend fun saveUser(u: AdminUser, password: String): AdminUser {
        val body = buildJsonObject {
            put("username", u.username); put("full_name", u.full_name); put("role", u.role)
            put("password", password); put("active", u.active == 1)
        }
        return if (u.id == 0) post("/api/admin/users", body) else put("/api/admin/users/" + u.id, body)
    }
    suspend fun report(from: String, to: String): Report = get("/api/admin/reports?date_from=" + from + "&date_to=" + to)
    suspend fun setOrgName(name: String): JsonObject = put("/api/admin/settings", buildJsonObject { put("org_name", name) })
    suspend fun backupNow(): JsonObject = post("/api/admin/backup", JsonObject(emptyMap()))

    // ---------- the plumbing ----------
    private suspend inline fun <reified T> get(path: String): T = decode(send("GET", path, null))
    private suspend inline fun <reified T> post(path: String, body: JsonObject): T = decode(send("POST", path, body))
    private suspend inline fun <reified T> put(path: String, body: JsonObject): T = decode(send("PUT", path, body))

    private inline fun <reified T> decode(text: String): T = try {
        JSON.decodeFromString<T>(text)
    } catch (e: Exception) {
        throw ApiException("The server answered in a way the app didn't expect. Is the server link right?")
    }

    /** Sends one request and returns the answer text, or throws ApiException. */
    suspend fun send(method: String, path: String, body: JsonObject?): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(baseUrl.trimEnd('/') + path)
            .header("Accept", "application/json")
            .header("ngrok-skip-browser-warning", "true") // free ngrok links show a warning page to browsers; this skips it
        token?.let { builder.header("Authorization", "Bearer " + it) }
        val requestBody = body?.let { JSON.encodeToString(it).toRequestBody("application/json".toMediaType()) }
        builder.method(method, requestBody)
        val request = try { builder.build() } catch (e: IllegalArgumentException) {
            throw ApiException("That server link doesn't look right. It should start with https://")
        }
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw ApiException(errorMessage(text, response.code), response.code)
                text
            }
        } catch (e: IOException) {
            throw ApiException("Can't reach the server. Check the internet, and that the server and tunnel are running.")
        }
    }

    companion object {
        val JSON = Json { ignoreUnknownKeys = true; explicitNulls = false }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8")

        /** The server sends {"detail": "plain words"}; show those words if we can. */
        fun errorMessage(text: String, code: Int): String {
            val detail: JsonElement? = try { JSON.parseToJsonElement(text).jsonObject["detail"] } catch (e: Exception) { null }
            return when {
                detail is JsonPrimitive && detail.isString -> detail.content
                detail is JsonArray -> "Some of the details aren't filled in correctly."
                code == 401 -> "Please log in again."
                code == 404 -> "Not found on the server. Is the server link right?"
                code in 500..599 -> "The server had a problem (" + code + "). Try again in a moment."
                else -> "Something went wrong (" + code + "). Please try again."
            }
        }
    }
}
