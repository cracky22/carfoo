package de.cracky.carfoo

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

fun Reminder.js(): JSONObject = JSONObject()
    .put("id", id)
    .put("kind", kind)
    .put("title", title)
    .put("enabled", enabled)
    .put("months", months)
    .put("kmInterval", kmInterval)
    .put("lastDate", lastDate)
    .put("lastKm", lastKm)

fun JSONObject.reminder() = Reminder(
    id = optString("id", UUID.randomUUID().toString()),
    kind = optString("kind", "custom"),
    title = optString("title", "Erinnerung"),
    enabled = optBoolean("enabled", true),
    months = optInt("months", 0),
    kmInterval = optInt("kmInterval", 0),
    lastDate = optLong("lastDate", 0L),
    lastKm = optInt("lastKm", 0)
)

fun Car.js(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("fuel", fuel)
    .put("canUseE10", canUseE10)
    .put("tank", tank)
    .put("km", km)
    .put("reminders", JSONArray(reminders.map { it.js() }))
    .put("upd", upd)
    .put("del", del)

fun JSONObject.car(): Car {
    val rems = optJSONArray("reminders")?.let { a ->
        List(a.length()) { i -> a.getJSONObject(i).reminder() }
    } ?: emptyList()
    return Car(
        id = getString("id"),
        name = optString("name"),
        fuel = optString("fuel"),
        canUseE10 = optBoolean("canUseE10", false),
        tank = optDouble("tank", 0.0),
        km = optInt("km"),
        reminders = rems,
        upd = optLong("upd"),
        del = optBoolean("del")
    )
}

fun Entry.js(): JSONObject = JSONObject()
    .put("id", id)
    .put("carId", carId)
    .put("type", type)
    .put("date", date)
    .put("km", km)
    .put("liters", liters)
    .put("total", total)
    .put("fuel", fuel)
    .put("cat", cat)
    .put("note", note)
    .put("full", full)
    .apply {
        socStart?.let { put("socStart", it) }
        socEnd?.let { put("socEnd", it) }
    }
    .put("upd", upd)
    .put("del", del)

fun JSONObject.entry() = Entry(
    id = getString("id"),
    carId = getString("carId"),
    type = getString("type"),
    date = optLong("date"),
    km = optInt("km"),
    liters = optDouble("liters", 0.0),
    total = optDouble("total", 0.0),
    fuel = optString("fuel"),
    cat = optString("cat"),
    note = optString("note"),
    full = optBoolean("full", true),
    socStart = if (has("socStart") && !isNull("socStart")) optInt("socStart").coerceIn(0, 100) else null,
    socEnd = if (has("socEnd") && !isNull("socEnd")) optInt("socEnd").coerceIn(0, 100) else null,
    upd = optLong("upd"),
    del = optBoolean("del")
)

fun encodeState(cars: List<Car>, entries: List<Entry>): JSONObject =
    JSONObject()
        .put("cars", JSONArray(cars.map { it.js() }))
        .put("entries", JSONArray(entries.map { it.js() }))
