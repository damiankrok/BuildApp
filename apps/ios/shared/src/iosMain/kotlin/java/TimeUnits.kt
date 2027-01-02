package java.time.temporal

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset

enum class ChronoUnit(internal val seconds: Long) {
    MILLIS(0), SECONDS(1), MINUTES(60), HOURS(3600), DAYS(86400), WEEKS(604800), MONTHS(0), YEARS(0);
    fun between(a: LocalDate, b: LocalDate): Long = when (this) {
        MONTHS, YEARS -> { val m = (b.year - a.year) * 12L + b.monthValue - a.monthValue
            val whole = when { m > 0 && b.dayOfMonth < a.dayOfMonth -> m - 1; m < 0 && b.dayOfMonth > a.dayOfMonth -> m + 1; else -> m }; if (this == YEARS) whole / 12 else whole }
        WEEKS -> (b.toEpochDay() - a.toEpochDay()) / 7
        else -> b.toEpochDay() - a.toEpochDay()
    }
    fun between(a: YearMonth, b: YearMonth): Long = a.until(b, this).let { if (this == YEARS) it / 12 else it }
    fun between(a: Instant, b: Instant): Long = (b.toEpochMilli() - a.toEpochMilli()).let { if (this == MILLIS) it else it / (seconds * 1000) }
    fun between(a: LocalDateTime, b: LocalDateTime): Long = between(a.toInstant(ZoneOffset.UTC), b.toInstant(ZoneOffset.UTC))
}
