package app.celebratetoday.core

import java.time.Duration
import java.time.ZonedDateTime

/**
 * How long until a minute past the next midnight in [now]'s zone, when the day (and so the
 * widget) changes. Uses the zone's rules, so a DST shift that night is accounted for.
 */
fun untilNextDay(now: ZonedDateTime): Duration {
    val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusMinutes(1)
    return Duration.between(now, next)
}
