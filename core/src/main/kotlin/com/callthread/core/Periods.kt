package com.callthread.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** Half-open interval [start, end) in epoch millis, plus a human label. */
data class Period(val start: Long, val end: Long, val label: String) {
    operator fun contains(t: Long) = t >= start && t < end
    val lengthMs get() = end - start
}

enum class PeriodPreset(val label: String) {
    TODAY("Today"), YESTERDAY("Yesterday"), LAST_7("Last 7 days"), LAST_30("Last 30 days"), LAST_90("Last 90 days"),
    THIS_WEEK("This week"), THIS_MONTH("This month"), THIS_QUARTER("This quarter"), THIS_YEAR("This year"),
    THIS_FY("This financial year"), LAST_WEEK("Last week"), LAST_MONTH("Last month"), LAST_QUARTER("Last quarter"),
    LAST_FY("Last financial year"), ALL("All available history"), CUSTOM("Custom range"),
}

object Periods {
    private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

    /**
     * Resolves a preset. "Last N days" includes today. Weeks start on [weekStart] (Monday by default).
     * Financial year is the Indian April–March year.
     */
    fun resolve(preset: PeriodPreset, now: Long, zone: ZoneId, weekStart: DayOfWeek = DayOfWeek.MONDAY,
                customStart: LocalDate? = null, customEndInclusive: LocalDate? = null, allFrom: Long = 0L): Period {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun range(a: LocalDate, bExclusive: LocalDate, label: String) = Period(startOf(a, zone), startOf(bExclusive, zone), label)
        return when (preset) {
            PeriodPreset.TODAY -> range(today, today.plusDays(1), "Today")
            PeriodPreset.YESTERDAY -> range(today.minusDays(1), today, "Yesterday")
            PeriodPreset.LAST_7 -> range(today.minusDays(6), today.plusDays(1), "Last 7 days")
            PeriodPreset.LAST_30 -> range(today.minusDays(29), today.plusDays(1), "Last 30 days")
            PeriodPreset.LAST_90 -> range(today.minusDays(89), today.plusDays(1), "Last 90 days")
            PeriodPreset.THIS_WEEK -> { val s = today.with(TemporalAdjusters.previousOrSame(weekStart)); range(s, s.plusWeeks(1), "This week") }
            PeriodPreset.LAST_WEEK -> { val s = today.with(TemporalAdjusters.previousOrSame(weekStart)).minusWeeks(1); range(s, s.plusWeeks(1), "Last week") }
            PeriodPreset.THIS_MONTH -> { val s = today.withDayOfMonth(1); range(s, s.plusMonths(1), today.month.name.lowercase().replaceFirstChar { it.uppercase() } + " ${today.year}") }
            PeriodPreset.LAST_MONTH -> { val s = today.withDayOfMonth(1).minusMonths(1); range(s, s.plusMonths(1), s.month.name.lowercase().replaceFirstChar { it.uppercase() } + " ${s.year}") }
            PeriodPreset.THIS_QUARTER -> { val s = quarterStart(today); range(s, s.plusMonths(3), "Q${(s.monthValue - 1) / 3 + 1} ${s.year}") }
            PeriodPreset.LAST_QUARTER -> { val s = quarterStart(today).minusMonths(3); range(s, s.plusMonths(3), "Q${(s.monthValue - 1) / 3 + 1} ${s.year}") }
            PeriodPreset.THIS_YEAR -> { val s = today.withDayOfYear(1); range(s, s.plusYears(1), "${today.year}") }
            PeriodPreset.THIS_FY -> { val s = fyStart(today); range(s, s.plusYears(1), fyLabel(s)) }
            PeriodPreset.LAST_FY -> { val s = fyStart(today).minusYears(1); range(s, s.plusYears(1), fyLabel(s)) }
            PeriodPreset.ALL -> Period(allFrom, startOf(today.plusDays(1), zone), "All available history")
            PeriodPreset.CUSTOM -> {
                val a = customStart ?: today
                val b = (customEndInclusive ?: today).let { if (it.isBefore(a)) a else it }
                range(a, b.plusDays(1), "${a.format(dayFmt)} – ${b.format(dayFmt)}")
            }
        }
    }

    /** The equal-length period immediately before [p], for comparisons. */
    fun previous(p: Period): Period = Period(p.start - p.lengthMs, p.start, "Previous period")

    fun fyStart(d: LocalDate): LocalDate = if (d.monthValue >= 4) LocalDate.of(d.year, 4, 1) else LocalDate.of(d.year - 1, 4, 1)
    fun fyLabel(start: LocalDate) = "FY %d-%02d".format(start.year, (start.year + 1) % 100)
    private fun quarterStart(d: LocalDate) = LocalDate.of(d.year, ((d.monthValue - 1) / 3) * 3 + 1, 1)
    fun startOf(d: LocalDate, zone: ZoneId): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

    fun zoned(t: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(t).atZone(zone)
}

/**
 * Work hours as the user defines them. After-hours = outside [start, end) on a workday, or any time on a
 * non-working day or listed holiday.
 */
data class WorkHours(
    val start: LocalTime = LocalTime.of(9, 30),
    val end: LocalTime = LocalTime.of(18, 30),
    val workdays: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY),
    val holidays: Set<LocalDate> = emptySet(),
) {
    fun isWorkTime(t: Long, zone: ZoneId): Boolean {
        val z = Periods.zoned(t, zone)
        if (z.dayOfWeek !in workdays || z.toLocalDate() in holidays) return false
        val lt = z.toLocalTime()
        return !lt.isBefore(start) && lt.isBefore(end)
    }
}
