package de.cracky.carfoo

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val MS_PER_DAY = 86_400_000L

fun f(d: Double, n: Int = 2): String = String.format(Locale.GERMANY, "%.${n}f", d)

fun dt(l: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(l))

fun formatTimeOrDate(t: Long, now: Long = System.currentTimeMillis()): String =
    if (dayStart(t) == dayStart(now)) {
        SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(t))
    } else {
        dt(t)
    }

fun dayStart(t: Long): Long = Calendar.getInstance().apply {
    timeInMillis = t
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun addMonths(t: Long, months: Int): Long = Calendar.getInstance().apply {
    timeInMillis = dayStart(t)
    add(Calendar.MONTH, months)
}.timeInMillis

fun entryYear(t: Long): Int = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.YEAR)

fun entryMonth(t: Long): Int = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.MONTH)
