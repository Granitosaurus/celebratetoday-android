package app.celebratetoday.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** One day from `/today.json` or `/mytoday.json` (version 1 of the format). */
@Serializable
data class Today(
    val v: Int = 1,
    val date: String,
    val label: String,
    val url: String,
    val calendars: List<TodayCalendar> = emptyList(),
    val events: List<TodayEvent> = emptyList(),
    /** Asked-for calendars that are gone or private. */
    val missing: List<Long> = emptyList(),
) {
    /**
     * Where [event] comes from, for a label: the names of the calendars it is in, or null when
     * there is nothing to tell apart (at most one calendar is shown).
     */
    fun sourceOf(event: TodayEvent): String? {
        if (calendars.size < 2) return null
        val names = event.calendars.mapNotNull { id -> calendars.firstOrNull { it.id == id }?.name }
        return names.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    val localDate: LocalDate? get() = runCatching { LocalDate.parse(date) }.getOrNull()

    fun isFor(day: LocalDate): Boolean = localDate?.isEqual(day) == true
}

@Serializable
data class TodayCalendar(
    val id: Long,
    val name: String,
    val emoji: String? = null,
    val url: String? = null,
)

@Serializable
data class TodayEvent(
    val id: Long,
    val name: String,
    val emoji: String? = null,
    val scope: String? = null,
    val description: String? = null,
    val url: String,
    val calendars: List<Long> = emptyList(),
)

object TodayJson {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun parse(body: String): Today = json.decodeFromString(Today.serializer(), body)

    fun parseOrNull(body: String?): Today? = body?.let { runCatching { parse(it) }.getOrNull() }
}
