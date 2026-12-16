package com.officialdev.queueease.data

import kotlinx.serialization.Serializable

/*
 * Models.kt - the shapes of the data the server sends back.
 *
 * Each class matches one JSON answer from the backend (see backend/app/main.py).
 * The names use snake_case (people_ahead) because that's what Python sends.
 * "= default" values mean: if the server leaves the field out, use this.
 */

@Serializable
data class Health(val ok: Boolean = false, val version: String = "", val org_name: String = "", val server_time: String = "")

@Serializable
data class KioskService(
    val id: Int,
    val name: String,
    val prefix: String,
    val description: String = "",
    val waiting: Int = 0,          // people in the queue for this service right now
    val wait_minutes: Int = 0,     // rough wait for someone joining now
    val counters_open: Boolean = false,
)

@Serializable
data class KioskServices(val org_name: String = "QueueEase", val services: List<KioskService> = emptyList())

/** One ticket, as a customer sees it. status is waiting / called / serving / served / no_show. */
@Serializable
data class TicketView(
    val id: Int,
    val label: String,             // "D-004"
    val code: String,              // "K7MP-29XQ", typed if the camera can't scan
    val qr: String,                // the text inside the QR code
    val service_id: Int,
    val service_name: String,
    val status: String,
    val issued_at: String = "",
    val called_at: String? = null,
    val counter_name: String? = null,
    val ticket_date: String = "",
    val people_ahead: Int = 0,     // waiting before me + being served now
    val waiting_ahead: Int = 0,    // only the ones still waiting before me
    val position: Int = 0,         // my place among the waiting (1 = next)
    val is_next: Boolean = false,
    val wait_minutes: Int = 0,
    val wait_basis: String? = null,// "measured" (from real Served times) or "default"
    val expired: Boolean = false,  // an old ticket from an earlier day
) {
    val isFinished: Boolean get() = status == "served" || status == "no_show" || expired
}

@Serializable
data class LoginReply(val token: String, val username: String, val role: String, val full_name: String = "")

@Serializable
data class StaffCounter(
    val id: Int,
    val name: String,
    val services: List<String> = emptyList(),
    val open: Boolean = false,
    val opened_by: String? = null,
)

@Serializable
data class CurrentTicket(
    val label: String,
    val service_name: String,
    val status: String,            // called or serving
    val called_at: String? = null,
    val service_start_at: String? = null,
)

@Serializable
data class CounterState(
    val id: Int,
    val name: String,
    val services: List<String> = emptyList(),
    val open: Boolean = false,
    val opened_by: String? = null,
    val current: CurrentTicket? = null,
    val waiting_count: Int = 0,
    val next_labels: List<String> = emptyList(),
    val served_today: Int = 0,
)

@Serializable
data class DisplayCounter(val name: String, val label: String? = null, val status: String? = null)

@Serializable
data class DisplayNext(val label: String, val service_name: String = "")

@Serializable
data class LastCall(val id: Int, val kind: String, val label: String, val counter_name: String)

@Serializable
data class DisplayState(
    val org_name: String = "QueueEase",
    val counters: List<DisplayCounter> = emptyList(),
    val next: List<DisplayNext> = emptyList(),
    val last_call: LastCall? = null,
    val now: String = "",
)

@Serializable
data class AdminService(
    val id: Int = 0,
    val name: String = "",
    val prefix: String = "",
    val description: String = "",
    val default_minutes: Int = 5,
    val active: Int = 1,
)

@Serializable
data class AdminCounter(val id: Int = 0, val name: String = "", val active: Int = 1, val service_ids: List<Int> = emptyList())

@Serializable
data class AdminUser(val id: Int = 0, val username: String = "", val role: String = "staff", val full_name: String = "", val active: Int = 1)

/** One line of the report: a day, a service, or the totals. */
@Serializable
data class ReportRow(
    val date: String? = null,
    val service: String? = null,
    val issued: Int = 0,
    val served: Int = 0,
    val no_shows: Int = 0,
    val still_waiting: Int = 0,
    val avg_wait_min: Double? = null,
    val avg_service_min: Double? = null,
    val service_rate_per_hour: Double? = null,
)

@Serializable
data class Report(
    val date_from: String,
    val date_to: String,
    val totals: ReportRow,
    val days: List<ReportRow> = emptyList(),
    val services: List<ReportRow> = emptyList(),
)
