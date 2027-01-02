@file:Suppress("unused")
package java.time

import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeZoneWithName

class DateTimeException(message: String) : RuntimeException(message)
enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY; val value get() = ordinal + 1 }

interface Fields { val y: Int get() = no(); val mo: Int get() = no(); val d: Int get() = no(); val h: Int get() = no(); val mi: Int get() = no(); val s: Int get() = no(); val weekday: Int get() = no(); val ms: Int get() = 0 }
private fun no(): Nothing = throw DateTimeException("no such field")

class LocalDate private constructor(val year: Int, val monthValue: Int, val dayOfMonth: Int) : Comparable<LocalDate>, Fields {
    override val y get() = year; override val mo get() = monthValue; override val d get() = dayOfMonth; override val weekday get() = dayOfWeek.value
    fun toEpochDay(): Long {
        val yy = (if (monthValue <= 2) year - 1 else year).toLong(); val era = yy.floorDiv(400L); val yoe = yy - era * 400
        val doy = (153 * (monthValue + (if (monthValue > 2) -3 else 9)) + 2) / 5 + dayOfMonth - 1
        return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
    }
    val dayOfWeek: DayOfWeek get() = DayOfWeek.entries[(toEpochDay() + 3).mod(7)]
    val dayOfYear: Int get() = (toEpochDay() - of(year, 1, 1).toEpochDay()).toInt() + 1
    fun lengthOfMonth() = lengthOf(year, monthValue)
    fun lengthOfYear() = if (leap(year)) 366 else 365
    fun plusDays(n: Long) = ofEpochDay(toEpochDay() + n); fun minusDays(n: Long) = plusDays(-n)
    fun plusWeeks(n: Long) = plusDays(7 * n); fun minusWeeks(n: Long) = plusDays(-7 * n)
    fun plusMonths(n: Long): LocalDate { val m = year * 12L + monthValue - 1 + n; val yy = m.floorDiv(12L).toInt(); val mm = m.mod(12L).toInt() + 1; return of(yy, mm, minOf(dayOfMonth, lengthOf(yy, mm))) }
    fun minusMonths(n: Long) = plusMonths(-n); fun plusYears(n: Long) = plusMonths(12 * n); fun minusYears(n: Long) = plusMonths(-12 * n)
    fun withDayOfMonth(n: Int) = of(year, monthValue, n); fun withDayOfYear(n: Int) = of(year, 1, 1).plusDays(n - 1L)
    fun isBefore(o: LocalDate) = this < o; fun isAfter(o: LocalDate) = this > o; fun isEqual(o: LocalDate) = this == o
    fun atStartOfDay() = LocalDateTime.of(this, LocalTime.of(0, 0)); fun atTime(h: Int, m: Int) = LocalDateTime.of(this, LocalTime.of(h, m)); fun atTime(t: LocalTime) = LocalDateTime.of(this, t)
    fun atStartOfDay(z: ZoneId) = atStartOfDay().atZone(z)
    fun until(o: LocalDate, unit: ChronoUnit) = unit.between(this, o)
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalDate) = compareValuesBy(this, other, { it.year }, { it.monthValue }, { it.dayOfMonth })
    override fun equals(other: Any?) = other is LocalDate && compareTo(other) == 0
    override fun hashCode() = year * 512 + monthValue * 32 + dayOfMonth
    override fun toString() = "${year.toString().padStart(4, '0')}-${two(monthValue)}-${two(dayOfMonth)}"
    companion object {
        val MIN = LocalDate(-999999999, 1, 1); val MAX = LocalDate(999999999, 12, 31); val EPOCH = LocalDate(1970, 1, 1)
        internal fun leap(y: Int) = y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)
        internal fun lengthOf(y: Int, m: Int) = when (m) { 2 -> if (leap(y)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
        fun of(y: Int, m: Int, d: Int): LocalDate { if (m !in 1..12 || d !in 1..lengthOf(y, m)) throw DateTimeException("no such day: $y-$m-$d"); return LocalDate(y, m, d) }
        fun ofEpochDay(n: Long): LocalDate {
            val z = n + 719468; val era = z.floorDiv(146097L); val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365; val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153; val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
            return LocalDate((yoe + era * 400 + if (m <= 2) 1 else 0).toInt(), m, (doy - (153 * mp + 2) / 5 + 1).toInt())
        }
        fun now(): LocalDate = now(ZoneId.systemDefault()); fun now(z: ZoneId): LocalDate = Instant.now().atZone(z).toLocalDate()
        fun parse(t: CharSequence): LocalDate { val m = Regex("([+-]?\\d{4,9})-(\\d\\d)-(\\d\\d)").matchEntire(t) ?: throw DateTimeParseException("$t"); return try { of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) } catch (e: DateTimeException) { throw DateTimeParseException("$t") } }
        fun parse(t: CharSequence, f: DateTimeFormatter): LocalDate = f.read(t).let { of(it['y'] ?: 1970, it['M'] ?: 1, it['d'] ?: 1) }
    }
}
internal fun two(n: Int) = n.toString().padStart(2, '0')

class LocalTime private constructor(val hour: Int, val minute: Int, val second: Int, val nano: Int) : Comparable<LocalTime>, Fields {
    override val h get() = hour; override val mi get() = minute; override val s get() = second; override val ms get() = nano / 1_000_000
    fun toSecondOfDay() = hour * 3600 + minute * 60 + second
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalTime) = compareValuesBy(this, other, { it.toSecondOfDay() }, { it.nano })
    override fun equals(other: Any?) = other is LocalTime && compareTo(other) == 0
    override fun hashCode() = toSecondOfDay() * 31 + nano
    override fun toString() = "${two(hour)}:${two(minute)}" + (if (second > 0 || nano > 0) ":${two(second)}" else "") + fraction(nano)
    companion object {
        fun of(h: Int, m: Int, s: Int = 0, n: Int = 0): LocalTime { if (h !in 0..23 || m !in 0..59 || s !in 0..59) throw DateTimeException("no such hour: $h:$m:$s"); return LocalTime(h, m, s, n) }
        fun ofSecondOfDay(n: Long) = of((n / 3600).toInt(), (n / 60 % 60).toInt(), (n % 60).toInt())
        fun now() = LocalDateTime.now().toLocalTime()
    }
}
internal fun fraction(n: Int) = when { n == 0 -> ""; n % 1_000_000 == 0 -> "." + (n / 1_000_000).toString().padStart(3, '0'); n % 1000 == 0 -> "." + (n / 1000).toString().padStart(6, '0'); else -> "." + n.toString().padStart(9, '0') }

class LocalDateTime private constructor(private val date: LocalDate, private val time: LocalTime) : Comparable<LocalDateTime>, Fields {
    override val y get() = date.y; override val mo get() = date.mo; override val d get() = date.d; override val weekday get() = date.weekday; override val h get() = time.h; override val mi get() = time.mi; override val s get() = time.s; override val ms get() = time.ms
    val year get() = date.year; val monthValue get() = date.monthValue; val dayOfMonth get() = date.dayOfMonth; val hour get() = time.hour; val minute get() = time.minute; val second get() = time.second; val dayOfYear get() = date.dayOfYear
    fun toLocalDate() = date; fun toLocalTime() = time
    private fun seconds() = date.toEpochDay() * 86400 + time.toSecondOfDay()
    fun plusSeconds(n: Long) = at(seconds() + n, time.nano); fun plusMinutes(n: Long) = plusSeconds(60 * n); fun plusHours(n: Long) = plusSeconds(3600 * n); fun plusDays(n: Long) = plusSeconds(86400 * n); fun minusDays(n: Long) = plusDays(-n); fun minusHours(n: Long) = plusHours(-n)
    fun withDayOfMonth(n: Int) = of(date.withDayOfMonth(n), time)
    fun toInstant(o: ZoneOffset) = Instant.ofEpochSecond(seconds() - o.totalSeconds, time.nano.toLong())
    fun atZone(z: ZoneId): ZonedDateTime { val a = z.offset(seconds()); return ZonedDateTime(this, z, z.offset(seconds() - a)) }
    fun atOffset(o: ZoneOffset) = OffsetDateTime.of(this, o)
    fun isBefore(o: LocalDateTime) = this < o; fun isAfter(o: LocalDateTime) = this > o
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalDateTime) = compareValuesBy(this, other, { it.date }, { it.time })
    override fun equals(other: Any?) = other is LocalDateTime && compareTo(other) == 0
    override fun hashCode() = date.hashCode() * 31 + time.hashCode()
    override fun toString() = "${date}T$time"
    companion object {
        internal fun at(s: Long, nano: Int) = LocalDateTime(LocalDate.ofEpochDay(s.floorDiv(86400L)), s.mod(86400L).let { LocalTime.of((it / 3600).toInt(), (it / 60 % 60).toInt(), (it % 60).toInt(), nano) })
        fun of(d: LocalDate, t: LocalTime) = LocalDateTime(d, t)
        fun of(y: Int, m: Int, d: Int, h: Int, mi: Int, s: Int = 0) = LocalDateTime(LocalDate.of(y, m, d), LocalTime.of(h, mi, s))
        fun now() = now(ZoneId.systemDefault()); fun now(z: ZoneId) = Instant.now().atZone(z).toLocalDateTime()
        fun ofInstant(i: Instant, z: ZoneId) = i.atZone(z).toLocalDateTime()
        private val ISO = Regex("([+-]?\\d{4,9}-\\d\\d-\\d\\d)T(\\d\\d):(\\d\\d)(?::(\\d\\d)(?:\\.(\\d{1,9}))?)?")
        fun parse(t: CharSequence): LocalDateTime {
            val m = ISO.matchEntire(t) ?: throw DateTimeParseException("$t"); val g = m.groupValues
            return try { LocalDateTime(LocalDate.parse(g[1]), LocalTime.of(g[2].toInt(), g[3].toInt(), g[4].ifEmpty { "0" }.toInt(), g[5].padEnd(9, '0').toInt())) } catch (e: DateTimeException) { throw DateTimeParseException("$t") }
        }
        fun parse(t: CharSequence?, f: DateTimeFormatter): LocalDateTime = f.read(t ?: throw DateTimeParseException("nothing")).let { try { of(it['y'] ?: 1970, it['M'] ?: 1, it['d'] ?: 1, it['H'] ?: 0, it['m'] ?: 0, it['s'] ?: 0) } catch (e: DateTimeException) { throw DateTimeParseException("$t") } }
    }
}

open class ZoneId internal constructor(val id: String, private val zone: NSTimeZone?) {
    internal open fun offset(utc: Long): Int = zone!!.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(utc.toDouble())).toInt()
    override fun toString() = id
    companion object { fun systemDefault(): ZoneId = NSTimeZone.localTimeZone.let { ZoneId(it.name, it) }; fun of(id: String): ZoneId = if (id == "Z" || id == "UTC") ZoneOffset.UTC else ZoneId(id, NSTimeZone.timeZoneWithName(id) ?: throw DateTimeException(id)) }
}
class ZoneOffset private constructor(val totalSeconds: Int) : ZoneId(name(totalSeconds), null) {
    override fun offset(utc: Long) = totalSeconds
    override fun equals(other: Any?) = other is ZoneOffset && other.totalSeconds == totalSeconds
    override fun hashCode() = totalSeconds
    companion object {
        val UTC = ZoneOffset(0)
        private fun name(s: Int) = if (s == 0) "Z" else (if (s < 0) "-" else "+") + two(kotlin.math.abs(s) / 3600) + ":" + two(kotlin.math.abs(s) / 60 % 60)
        fun ofHours(h: Int) = ZoneOffset(h * 3600); fun ofTotalSeconds(s: Int) = ZoneOffset(s)
        fun of(t: String): ZoneOffset { if (t == "Z") return UTC; val m = Regex("([+-])(\\d\\d):?(\\d\\d)?").matchEntire(t) ?: throw DateTimeException(t); val g = m.groupValues; return ZoneOffset((if (g[1] == "-") -1 else 1) * (g[2].toInt() * 3600 + g[3].ifEmpty { "0" }.toInt() * 60)) }
    }
}
class ZonedDateTime internal constructor(private val local: LocalDateTime, val zone: ZoneId, private val seconds: Int) : Fields by local {
    fun toLocalDateTime() = local; fun toLocalDate() = local.toLocalDate(); fun toLocalTime() = local.toLocalTime()
    val year get() = local.year; val monthValue get() = local.monthValue; val dayOfMonth get() = local.dayOfMonth; val hour get() = local.hour; val minute get() = local.minute; val second get() = local.second; val dayOfYear get() = local.dayOfYear
    val offset get() = ZoneOffset.ofTotalSeconds(seconds)
    fun toInstant() = local.toInstant(offset); fun toOffsetDateTime() = OffsetDateTime.of(local, offset); fun toEpochSecond() = toInstant().epochSecond
    fun format(f: DateTimeFormatter) = f.format(this)
    companion object { fun now(z: ZoneId = ZoneId.systemDefault()) = Instant.now().atZone(z) }
}
class OffsetDateTime private constructor(private val local: LocalDateTime, val offset: ZoneOffset) : Fields by local {
    fun toInstant() = local.toInstant(offset); fun toLocalDateTime() = local; fun toLocalDate() = local.toLocalDate()
    fun withOffsetSameInstant(o: ZoneOffset) = toInstant().atOffset(o)
    companion object { fun of(l: LocalDateTime, o: ZoneOffset) = OffsetDateTime(l, o); fun parse(t: String): OffsetDateTime { val m = Regex("(.+?)(Z|[+-]\\d\\d:?\\d\\d)").matchEntire(t) ?: throw DateTimeParseException(t); return of(LocalDateTime.parse(m.groupValues[1]), ZoneOffset.of(m.groupValues[2])) } }
}
class Instant private constructor(val epochSecond: Long, val nano: Int) : Comparable<Instant> {
    fun toEpochMilli() = epochSecond * 1000 + nano / 1_000_000
    fun atZone(z: ZoneId): ZonedDateTime { val o = if (z is ZoneOffset) z.totalSeconds else z.offset(epochSecond); return ZonedDateTime(LocalDateTime.at(epochSecond + o, nano), z, o) }
    fun atOffset(o: ZoneOffset) = OffsetDateTime.of(LocalDateTime.at(epochSecond + o.totalSeconds, nano), o)
    fun plusMillis(n: Long) = ofEpochMilli(toEpochMilli() + n); fun plusSeconds(n: Long) = Instant(epochSecond + n, nano); fun minusSeconds(n: Long) = plusSeconds(-n); fun minusMillis(n: Long) = plusMillis(-n)
    fun plus(d: Duration) = plusMillis(d.toMillis()); fun minus(d: Duration) = plusMillis(-d.toMillis())
    fun plus(n: Long, u: ChronoUnit) = plusSeconds(n * u.seconds); fun minus(n: Long, u: ChronoUnit) = plusSeconds(-n * u.seconds)
    fun truncatedTo(u: ChronoUnit) = if (u == ChronoUnit.MILLIS) Instant(epochSecond, nano / 1_000_000 * 1_000_000) else Instant(epochSecond.floorDiv(u.seconds) * u.seconds, 0)
    fun isBefore(o: Instant) = this < o; fun isAfter(o: Instant) = this > o
    override fun compareTo(other: Instant) = compareValuesBy(this, other, { it.epochSecond }, { it.nano })
    override fun equals(other: Any?) = other is Instant && compareTo(other) == 0
    override fun hashCode() = epochSecond.hashCode() * 31 + nano
    override fun toString(): String { val l = LocalDateTime.at(epochSecond, 0); return "${l.toLocalDate()}T${two(l.hour)}:${two(l.minute)}:${two(l.second)}${fraction(nano)}Z" }
    companion object {
        val EPOCH = Instant(0, 0); val MIN = Instant(-31557014167219200L, 0); val MAX = Instant(31556889864403199L, 999_999_999)
        fun now() = ofEpochMilli(java.lang.System.currentTimeMillis())
        fun ofEpochMilli(n: Long) = Instant(n.floorDiv(1000L), (n.mod(1000L) * 1_000_000).toInt())
        fun ofEpochSecond(n: Long, nano: Long = 0) = Instant(n, nano.toInt())
        fun parse(t: CharSequence): Instant = OffsetDateTime.parse(t.toString()).toInstant()
    }
}
class YearMonth private constructor(val year: Int, val monthValue: Int) : Comparable<YearMonth>, Fields {
    override val y get() = year; override val mo get() = monthValue
    fun atDay(n: Int) = LocalDate.of(year, monthValue, n); fun atEndOfMonth() = atDay(lengthOfMonth()); fun lengthOfMonth() = LocalDate.lengthOf(year, monthValue)
    fun plusMonths(n: Long): YearMonth { val m = year * 12L + monthValue - 1 + n; return YearMonth(m.floorDiv(12L).toInt(), m.mod(12L).toInt() + 1) }
    fun minusMonths(n: Long) = plusMonths(-n); fun isBefore(o: YearMonth) = this < o; fun isAfter(o: YearMonth) = this > o
    fun until(o: YearMonth, u: ChronoUnit): Long = (o.year - year) * 12L + o.monthValue - monthValue
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.monthValue })
    override fun equals(other: Any?) = other is YearMonth && compareTo(other) == 0
    override fun hashCode() = year * 12 + monthValue
    override fun toString() = "${year.toString().padStart(4, '0')}-${two(monthValue)}"
    companion object { fun of(y: Int, m: Int) = YearMonth(y, m); fun from(d: LocalDate) = YearMonth(d.year, d.monthValue); fun from(d: ZonedDateTime) = from(d.toLocalDate()); fun now() = from(LocalDate.now()); fun parse(t: CharSequence): YearMonth { val m = Regex("(\\d{4})-(\\d\\d)").matchEntire(t) ?: throw DateTimeParseException("$t"); return YearMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt()) } }
}
class Duration private constructor(private val ms: Long) : Comparable<Duration> {
    fun toMillis() = ms; fun toMinutes() = ms / 60_000; fun toHours() = ms / 3_600_000; fun toDays() = ms / 86_400_000; val seconds get() = ms / 1000
    val isNegative get() = ms < 0
    override fun compareTo(other: Duration) = ms.compareTo(other.ms)
    override fun equals(other: Any?) = other is Duration && other.ms == ms
    override fun hashCode() = ms.hashCode()
    companion object { val ZERO = Duration(0); fun ofMillis(n: Long) = Duration(n); fun ofSeconds(n: Long) = Duration(n * 1000); fun ofMinutes(n: Long) = Duration(n * 60_000); fun ofHours(n: Long) = Duration(n * 3_600_000); fun ofDays(n: Long) = Duration(n * 86_400_000); fun between(a: Instant, b: Instant) = Duration(b.toEpochMilli() - a.toEpochMilli()) }
}
