package com.lhacenmed.sona.feature.library.stats

import android.content.Context
import android.content.res.Resources
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.StringRes
import com.lhacenmed.sona.core.data.stats.StatsBar
import com.lhacenmed.sona.core.data.stats.StatsPeriod
import com.lhacenmed.sona.core.data.stats.StatsSpan
import com.lhacenmed.sona.core.data.stats.ListeningStats
import com.lhacenmed.sona.feature.library.R
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Formatter
import java.util.Locale
import kotlin.math.abs

private const val MINUTE_MS = 60_000L

/** A time in hours and minutes, the minutes left out where they no longer matter - or there are none. */
internal data class HoursAndMinutes(val hours: Long, val minutes: Long, val showsMinutes: Boolean)

/** [ms] in whole minutes - any time at all at least one - with the minutes left out from [hoursOnlyFrom] hours on. */
internal fun hoursAndMinutesOf(ms: Long, hoursOnlyFrom: Int): HoursAndMinutes {
    val minutes = if (ms in 1 until MINUTE_MS) 1 else (ms + MINUTE_MS / 2) / MINUTE_MS
    val hours = minutes / 60
    return if (hours >= hoursOnlyFrom) HoursAndMinutes((minutes + 30) / 60, 0, showsMinutes = false) else HoursAndMinutes(hours, minutes % 60, showsMinutes = true)
}

/** From how many hours on a time is told in hours alone: the screen's own number, and a chart's bar, which has less room. */
internal const val HERO_HOURS_ONLY_FROM = 100
internal const val BAR_HOURS_ONLY_FROM = 24

/** Everything Listening stats says, in the user's language. */
internal class StatsText(private val context: Context) {
    private val resources: Resources get() = context.resources
    private val locale: Locale = resources.configuration.locales[0]
    private val numbers = NumberFormat.getInstance(locale)

    fun number(value: Number): String = numbers.format(value)

    fun count(plural: Int, count: Int): String = resources.getQuantityString(plural, count, number(count))

    fun duration(ms: Long, hoursOnlyFrom: Int): String {
        val time = hoursAndMinutesOf(ms, hoursOnlyFrom)
        val hours = string(R.string.stats_hours, number(time.hours))
        return when {
            !time.showsMinutes -> hours
            time.hours == 0L -> string(R.string.stats_minutes, number(time.minutes))
            else -> "$hours ${string(R.string.stats_minutes, twoDigits(time.minutes))}"
        }
    }

    /** The screen's number, each part with its unit. */
    fun heroParts(ms: Long): List<Pair<String, String>> {
        val time = hoursAndMinutesOf(ms, HERO_HOURS_ONLY_FROM)
        val hours = number(time.hours) to string(R.string.stats_hour_unit)
        val minutes = (if (time.hours == 0L) number(time.minutes) else twoDigits(time.minutes)) to string(R.string.stats_minute_unit)
        return when {
            !time.showsMinutes -> listOf(hours)
            time.hours == 0L -> listOf(minutes)
            else -> listOf(hours, minutes)
        }
    }

    private fun twoDigits(value: Long): String = (NumberFormat.getIntegerInstance(locale).apply { minimumIntegerDigits = 2 }).format(value)

    /** What [period] is called. */
    fun label(period: StatsPeriod, today: LocalDate): String = when (period.span) {
        StatsSpan.WEEK -> if (today in period) string(R.string.stats_this_week) else range(period)
        StatsSpan.MONTH -> month(period.start, withYear = period.start.year != today.year)
        StatsSpan.YEAR -> year(period.start)
        StatsSpan.ALL_TIME -> string(R.string.stats_all_time)
    }

    /** What stands under [period]'s name, while it is not over. */
    fun tag(period: StatsPeriod, today: LocalDate): String {
        if (period.span == StatsSpan.ALL_TIME || today !in period) return ""
        val soFar = string(R.string.stats_so_far)
        return if (period.span == StatsSpan.WEEK) "${range(period)} · $soFar" else soFar
    }

    fun caption(period: StatsPeriod, today: LocalDate, stats: ListeningStats): String {
        val isNow = today in period
        return when (period.span) {
            StatsSpan.WEEK -> string(if (isNow) R.string.stats_heard_this_week else R.string.stats_heard_that_week)
            StatsSpan.MONTH -> if (isNow) string(R.string.stats_heard_this_month) else string(R.string.stats_heard_in, label(period, today))
            StatsSpan.YEAR -> string(if (isNow) R.string.stats_heard_in_so_far else R.string.stats_heard_in, year(period.start))
            StatsSpan.ALL_TIME -> string(R.string.stats_heard_since, day(stats.firstDay ?: today))
        }
    }

    /** How [period]'s time stands against the one before it - null where there is nothing to say. */
    fun comparison(period: StatsPeriod, today: LocalDate, stats: ListeningStats): String? {
        val earlier = stats.earlierMs ?: return null
        val difference = stats.listenedMs - earlier
        val time = duration(abs(difference), HERO_HOURS_ONLY_FROM)
        if (abs(difference) < MINUTE_MS) return null
        val isMore = difference > 0
        return when {
            period.span != StatsSpan.WEEK -> string(if (isMore) R.string.stats_more_than else R.string.stats_less_than, time, label(period.earlier(), today))
            today in period -> string(if (isMore) R.string.stats_more_than_last_week else R.string.stats_less_than_last_week, time)
            else -> string(if (isMore) R.string.stats_more_than_week_before else R.string.stats_less_than_week_before, time)
        }
    }

    /** What stands under a bar. */
    fun barLabel(span: StatsSpan, bar: StatsBar): String = when (span) {
        StatsSpan.WEEK -> bar.days.start.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale)
        StatsSpan.MONTH -> number(bar.days.start.dayOfMonth)
        else -> bar.days.start.month.getDisplayName(TextStyle.NARROW_STANDALONE, locale)
    }

    /** What a bar is called in full. */
    fun barName(span: StatsSpan, bar: StatsBar): String = when (span) {
        StatsSpan.WEEK -> dayOfWeek(bar.days.start)
        StatsSpan.MONTH -> string(R.string.stats_week_of, dayAndMonth(bar.days.start))
        else -> month(bar.days.start, withYear = false)
    }

    /** Where most of a chart's time is. */
    fun mostOn(span: StatsSpan, bar: StatsBar, isOnlyBar: Boolean): String = when {
        isOnlyBar && bar.isNow && span == StatsSpan.WEEK -> string(R.string.stats_today)
        span == StatsSpan.WEEK -> string(R.string.stats_most_on, dayOfWeek(bar.days.start))
        span == StatsSpan.MONTH -> string(R.string.stats_most_in_week, dayAndMonth(bar.days.start))
        else -> string(R.string.stats_most_in, month(bar.days.start, withYear = false))
    }

    fun hour(hour: Int): String {
        val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "h"
        val text = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(LocalTime.of(hour % 24, 0))
        return text.lowercase(locale)
    }

    /** When most listens begin. */
    fun mostlyAt(hours: List<Int>): String {
        val peak = hours.indices.maxBy { hours[it] }
        if (hours.sum() == 1) return string(R.string.stats_one_listen_at, hour(peak))
        val saying = when (peak) {
            in 5..11 -> R.string.stats_mostly_morning
            in 12..16 -> R.string.stats_mostly_afternoon
            in 17..22 -> R.string.stats_mostly_evening
            else -> R.string.stats_mostly_night
        }
        return string(saying, hour(peak))
    }

    fun newIn(period: StatsPeriod, today: LocalDate): String = when {
        period.span == StatsSpan.WEEK -> string(if (today in period) R.string.stats_new_this_week else R.string.stats_new_that_week)
        period.span == StatsSpan.MONTH && today in period -> string(R.string.stats_new_this_month)
        else -> string(R.string.stats_new_in, label(period, today))
    }

    fun firstSince(lastDay: LocalDate, today: LocalDate): String =
        string(R.string.stats_first_since, month(lastDay, withYear = lastDay.year != today.year))

    fun day(day: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(day)

    private fun dayOfWeek(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)

    private fun month(day: LocalDate, withYear: Boolean): String = pattern(if (withYear) "LLLLy" else "LLLL", day)

    private fun year(day: LocalDate): String = pattern("y", day)

    private fun dayAndMonth(day: LocalDate): String = pattern("dMMM", day)

    private fun pattern(skeleton: String, day: LocalDate): String =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(day)

    private fun range(period: StatsPeriod): String {
        fun millis(day: LocalDate) = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
        return DateUtils.formatDateRange(context, Formatter(StringBuilder(), locale), millis(period.start), millis(period.end), flags, "UTC").toString()
    }

    private fun string(@StringRes id: Int, vararg arguments: Any): String = resources.getString(id, *arguments)
}
