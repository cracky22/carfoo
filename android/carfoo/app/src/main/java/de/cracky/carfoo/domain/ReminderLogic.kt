package de.cracky.carfoo

import java.util.Locale
import kotlin.math.roundToInt

enum class Urgency { OVERDUE, DUE_SOON, OK, UNSET }

data class ReminderStatus(
    val reminder: Reminder,
    val dueDate: Long?,
    val daysLeft: Int?,
    val dueKm: Int?,
    val kmLeft: Int?,
    val urgency: Urgency
)

fun evalReminder(r: Reminder, currentKm: Int, now: Long = System.currentTimeMillis()): ReminderStatus {
    val dueDate = if (r.months > 0 && r.lastDate > 0L) addMonths(r.lastDate, r.months) else null
    val daysLeft = dueDate?.let { ((dayStart(it) - dayStart(now)).toDouble() / MS_PER_DAY).roundToInt() }
    val dueKm = if (r.kmInterval > 0 && (r.lastKm > 0 || r.lastDate > 0L)) r.lastKm + r.kmInterval else null
    val kmLeft = dueKm?.let { it - currentKm }
    val urgency = when {
        dueDate == null && dueKm == null -> Urgency.UNSET
        (daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft <= 0) -> Urgency.OVERDUE
        (daysLeft != null && daysLeft <= 30) || (kmLeft != null && kmLeft <= 1000) -> Urgency.DUE_SOON
        else -> Urgency.OK
    }
    return ReminderStatus(r, dueDate, daysLeft, dueKm, kmLeft, urgency)
}

fun reminderSummary(st: ReminderStatus): String {
    val parts = mutableListOf<String>()
    st.daysLeft?.let { d ->
        parts += when {
            d < 0 -> "seit ${-d} ${if (d == -1) "Tag" else "Tagen"} überfällig (${dt(st.dueDate!!)})"
            d == 0 -> "heute fällig (${dt(st.dueDate!!)})"
            else -> "in $d ${if (d == 1) "Tag" else "Tagen"} (${dt(st.dueDate!!)})"
        }
    }
    st.kmLeft?.let { k ->
        parts += when {
            k <= 0 -> "${f((-k).toDouble(), 0)} km drüber (bei ${f(st.dueKm!!.toDouble(), 0)} km)"
            else -> "in ${f(k.toDouble(), 0)} km (bei ${f(st.dueKm!!.toDouble(), 0)} km)"
        }
    }
    return if (parts.isEmpty()) "Letzter Termin nicht gesetzt" else parts.joinToString(" · ")
}

/** Aktualisiert passende aktive Erinnerungen beim Speichern einer Ausgabe (z. B. TÜV oder Ölwechsel). */
fun applyExpenseToReminders(car: Car, entry: Entry): Car? {
    if (entry.type != "expense" || car.reminders.isEmpty()) return null
    val cLow = entry.cat.lowercase(Locale.GERMANY)
    var changed = false
    val updated = car.reminders.map { r ->
        val matches = r.enabled && (
            (cLow == "tüv" && (r.kind == "tuv" || r.title.lowercase(Locale.GERMANY).contains("tüv"))) ||
            (cLow == "ölwechsel" && (r.kind == "oil" || r.title.lowercase(Locale.GERMANY).contains("öl")))
        )
        if (matches && (entry.date >= r.lastDate || entry.km >= r.lastKm)) {
            changed = true
            r.copy(lastDate = maxOf(r.lastDate, entry.date), lastKm = maxOf(r.lastKm, entry.km))
        } else r
    }
    return if (changed) car.copy(reminders = updated) else null
}
