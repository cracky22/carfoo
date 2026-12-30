package de.cracky.carfoo

import java.util.UUID

val EXPENSE_CATS = listOf("Reifen", "Reparatur", "Ölwechsel", "TÜV", "Sonstiges")
const val ELECTRIC_FUEL = "Elektro"

fun isElectric(car: Car): Boolean = car.fuel == ELECTRIC_FUEL

fun energyUnit(car: Car): String = if (isElectric(car)) "kWh" else "L"
fun energyUnitLong(car: Car): String = if (isElectric(car)) "kWh" else "Liter"
fun consUnit(car: Car): String = if (isElectric(car)) "kWh/100km" else "L/100km"
fun priceUnit(car: Car): String = if (isElectric(car)) "€/kWh" else "€/L"
fun capacityShort(car: Car): String = if (isElectric(car)) "Akku" else "Tank"
fun actionLabel(car: Car): String = if (isElectric(car)) "Laden" else "Tanken"
fun priceLabel(car: Car): String = if (isElectric(car)) "kWh-Preis" else "Literpreis"
fun partialLabel(car: Car): String = if (isElectric(car)) "Teilladung" else "Teilbetankung"
fun expenseCatsForCar(car: Car): List<String> =
    if (isElectric(car)) EXPENSE_CATS.filterNot { it == "Ölwechsel" } else EXPENSE_CATS

data class Reminder(
    val id: String = UUID.randomUUID().toString(),
    val kind: String = "custom", // "tuv", "oil", "custom"
    val title: String,
    val enabled: Boolean = true,
    val months: Int = 0,
    val kmInterval: Int = 0,
    val lastDate: Long = 0L,
    val lastKm: Int = 0
)

data class Car(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val fuel: String,
    val canUseE10: Boolean = false,
    val tank: Double,
    val km: Int,
    val reminders: List<Reminder> = emptyList(),
    val upd: Long = System.currentTimeMillis(),
    val del: Boolean = false
)

data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val carId: String,
    val type: String,
    val date: Long = System.currentTimeMillis(),
    val km: Int,
    val liters: Double = 0.0,
    val total: Double = 0.0,
    val fuel: String = "",
    val cat: String = "",
    val note: String = "",
    val full: Boolean = true,
    val socStart: Int? = null,
    val socEnd: Int? = null,
    val upd: Long = System.currentTimeMillis(),
    val del: Boolean = false
)

fun allowedFuelsForCar(car: Car): List<String> = when (car.fuel) {
    "Super E10" -> listOf("Super E10", "Super E5")
    "Super E5" -> if (car.canUseE10) listOf("Super E5", "Super E10") else listOf("Super E5")
    else -> listOf(car.fuel)
}

fun carFuelSummary(car: Car): String = when {
    car.fuel == "Super E5" && car.canUseE10 -> "Super E5 / E10"
    car.fuel == "Super E10" -> "Super E10 / E5"
    else -> car.fuel
}

fun fuelLabel(car: Car, entry: Entry): String =
    entry.fuel.takeIf { it.isNotBlank() } ?: car.fuel

fun defaultTuvReminder(lastDate: Long = 0L, lastKm: Int = 0) =
    Reminder(kind = "tuv", title = "TÜV", enabled = true, months = 24, kmInterval = 0, lastDate = lastDate, lastKm = lastKm)

fun defaultOilReminder(lastDate: Long = 0L, lastKm: Int = 0) =
    Reminder(kind = "oil", title = "Ölwechsel", enabled = true, months = 12, kmInterval = 15000, lastDate = lastDate, lastKm = lastKm)
