package app.celebratetoday.core

import java.time.Duration
import java.time.LocalDate

/** How long the widget stays on a day it was paged to before it goes back to today. */
val BROWSE_TTL: Duration = Duration.ofHours(1)

/**
 * The day after paging [step] days from [shown] (null: today), or null when that is today.
 * A [step] of 0 goes back to today.
 */
fun pageTarget(shown: LocalDate?, today: LocalDate, step: Int): LocalDate? {
    val target = if (step == 0) today else (shown ?: today).plusDays(step.toLong())
    return target.takeUnless { it.isEqual(today) }
}

/** Whether a day paged to at [pagedAt] (epoch millis) has been left alone long enough. */
fun browseExpired(pagedAt: Long?, now: Long): Boolean =
    pagedAt == null || now - pagedAt > BROWSE_TTL.toMillis()
