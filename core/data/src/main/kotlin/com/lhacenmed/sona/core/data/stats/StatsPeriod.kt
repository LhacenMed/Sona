package com.lhacenmed.sona.core.data.stats

import java.io.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class StatsSpan { WEEK, MONTH, YEAR, ALL_TIME }

/** The days Listening stats shows: the [span] starting on [start], up to but not including [end]. Weeks start on Monday. */
data class StatsPeriod(val span: StatsSpan, val start: LocalDate, val end: LocalDate) : Serializable {

    operator fun contains(day: LocalDate): Boolean = span == StatsSpan.ALL_TIME || (day >= start && day < end)

    fun earlier(): StatsPeriod = of(span, start.minusDays(1))

    fun later(): StatsPeriod = of(span, end)

    /** The days each of the chart's bars covers: a week's days, a month's weeks - cut to the month - a year's months. */
    fun bars(): List<StatsPeriod> {
        val barSpan = when (span) {
            StatsSpan.WEEK -> return (0L until 7L).map { StatsPeriod(StatsSpan.WEEK, start.plusDays(it), start.plusDays(it + 1)) }
            StatsSpan.MONTH -> StatsSpan.WEEK
            StatsSpan.YEAR -> StatsSpan.MONTH
            StatsSpan.ALL_TIME -> return emptyList()
        }
        return generateSequence(of(barSpan, start)) { it.later() }
            .takeWhile { it.start < end }
            .map { it.copy(start = maxOf(it.start, start), end = minOf(it.end, end)) }
            .toList()
    }

    companion object {
        /** The [span] holding [day]. */
        fun of(span: StatsSpan, day: LocalDate): StatsPeriod {
            val start = when (span) {
                StatsSpan.WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                StatsSpan.MONTH -> day.withDayOfMonth(1)
                StatsSpan.YEAR -> day.withDayOfYear(1)
                StatsSpan.ALL_TIME -> LocalDate.MIN
            }
            val end = when (span) {
                StatsSpan.WEEK -> start.plusWeeks(1)
                StatsSpan.MONTH -> start.plusMonths(1)
                StatsSpan.YEAR -> start.plusYears(1)
                StatsSpan.ALL_TIME -> LocalDate.MAX
            }
            return StatsPeriod(span, start, end)
        }
    }
}
