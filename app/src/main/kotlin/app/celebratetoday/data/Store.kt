package app.celebratetoday.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.celebratetoday.core.LinkStart
import app.celebratetoday.core.pageTarget
import app.celebratetoday.core.Today
import app.celebratetoday.core.TodayJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.dataStore by preferencesDataStore(name = "today")

/** What the widget draws from: the last day fetched, and whether this phone is linked. */
data class WidgetState(
    val today: Today? = null,
    val etag: String? = null,
    val fetchedAt: Long? = null,
    val error: String? = null,
    val linked: Boolean = false,
    val account: String? = null,
    /** A day other than today the widget was paged to (null: showing today). */
    val browseDate: LocalDate? = null,
    /** That day's events, once fetched. */
    val browse: Today? = null,
    /** When it was paged there (epoch millis), to send the widget back to today after a while. */
    val browsedAt: Long? = null,
    val browseError: String? = null,
)

/** A link code waiting for someone to confirm it in the browser. */
data class PendingLink(val code: String, val token: String, val url: String, val expiresAt: Long)

class Store(context: Context) {
    private val ds = context.applicationContext.dataStore

    val state: Flow<WidgetState> = ds.data.map { p ->
        WidgetState(
            today = TodayJson.parseOrNull(p[BODY]),
            etag = p[ETAG],
            fetchedAt = p[FETCHED_AT],
            error = p[ERROR],
            linked = p[TOKEN] != null,
            account = p[ACCOUNT],
            browseDate = p[BROWSE_DATE]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            browse = TodayJson.parseOrNull(p[BROWSE_BODY]),
            browsedAt = p[BROWSE_AT],
            browseError = p[BROWSE_ERROR],
        )
    }

    val pending: Flow<PendingLink?> = ds.data.map { p ->
        val code = p[PENDING_CODE] ?: return@map null
        val token = p[PENDING_TOKEN] ?: return@map null
        PendingLink(code, token, p[PENDING_URL].orEmpty(), p[PENDING_EXPIRES] ?: 0L)
    }

    suspend fun token(): String? = ds.data.first()[TOKEN]

    /**
     * Keep a fetched day. [usedToken] is the token it was fetched with: if the phone was
     * linked or unlinked in the meantime, the result is for the wrong calendars and is dropped.
     */
    suspend fun saveToday(body: String, etag: String?, usedToken: String?, now: Long) = ds.edit { p ->
        if (p[TOKEN] != usedToken) return@edit
        p[BODY] = body
        if (etag != null) p[ETAG] = etag else p.remove(ETAG)
        p[FETCHED_AT] = now
        p.remove(ERROR)
    }

    suspend fun markFresh(usedToken: String?, now: Long) = ds.edit { p ->
        if (p[TOKEN] != usedToken) return@edit
        p[FETCHED_AT] = now
        p.remove(ERROR)
    }

    /**
     * Page the widget [step] days (0: back to today), in one edit so quick taps add up.
     * Returns the day now shown, or null for today.
     */
    suspend fun pageBy(step: Int, today: LocalDate, now: Long): LocalDate? {
        var target: LocalDate? = null
        ds.edit { p ->
            val shown = p[BROWSE_DATE]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            target = pageTarget(shown, today, step)
            putBrowse(p, target, now)
        }
        return target
    }

    /** Back to today. */
    suspend fun stopBrowsing() = ds.edit { putBrowse(it, null, 0L) }

    private fun putBrowse(p: MutablePreferences, date: LocalDate?, now: Long) {
        if (date != null) {
            p[BROWSE_DATE] = date.toString()
            p[BROWSE_AT] = now
        } else {
            p.remove(BROWSE_DATE)
            p.remove(BROWSE_AT)
        }
        p.remove(BROWSE_BODY)
        p.remove(BROWSE_ERROR)
    }

    /** Keep the paged-to day's events, unless the widget has been paged elsewhere since. */
    suspend fun saveBrowse(body: String, date: LocalDate, usedToken: String?) = ds.edit { p ->
        if (p[TOKEN] != usedToken || p[BROWSE_DATE] != date.toString()) return@edit
        p[BROWSE_BODY] = body
        p.remove(BROWSE_ERROR)
    }

    /** A failed fetch of the paged-to day; dropped like [saveBrowse] if it is out of date. */
    suspend fun saveBrowseError(message: String, date: LocalDate, usedToken: String?) = ds.edit { p ->
        if (p[TOKEN] != usedToken || p[BROWSE_DATE] != date.toString()) return@edit
        p[BROWSE_ERROR] = message
    }

    suspend fun saveError(message: String) = ds.edit { it[ERROR] = message }

    suspend fun startLinking(link: LinkStart, now: Long) = ds.edit { p ->
        p[PENDING_CODE] = link.code
        p[PENDING_TOKEN] = link.token
        p[PENDING_URL] = link.url
        p[PENDING_EXPIRES] = now + link.expiresIn * 1000
    }

    suspend fun cancelLinking() = ds.edit { clearPending(it) }

    suspend fun finishLinking(token: String, account: String?) = ds.edit { p ->
        clearPending(p)
        p[TOKEN] = token
        if (account != null) p[ACCOUNT] = account else p.remove(ACCOUNT)
        forgetDay(p)
    }

    /** Stop using the account. [onlyIf] unlinks only while that token is still the one kept. */
    suspend fun unlink(onlyIf: String? = null) = ds.edit { p ->
        if (onlyIf != null && p[TOKEN] != onlyIf) return@edit
        p.remove(TOKEN)
        p.remove(ACCOUNT)
        forgetDay(p)
    }

    private fun forgetDay(p: MutablePreferences) {
        // A different set of calendars: fetch afresh rather than show the old one as current.
        p.remove(BODY)
        p.remove(BROWSE_BODY)
        p.remove(BROWSE_ERROR)
        p.remove(ETAG)
        p.remove(FETCHED_AT)
        p.remove(ERROR)
    }

    private fun clearPending(p: MutablePreferences) {
        p.remove(PENDING_CODE)
        p.remove(PENDING_TOKEN)
        p.remove(PENDING_URL)
        p.remove(PENDING_EXPIRES)
    }

    private companion object {
        val BODY = stringPreferencesKey("body")
        val ETAG = stringPreferencesKey("etag")
        val FETCHED_AT = longPreferencesKey("fetched_at")
        val BROWSE_DATE = stringPreferencesKey("browse_date")
        val BROWSE_BODY = stringPreferencesKey("browse_body")
        val BROWSE_AT = longPreferencesKey("browse_at")
        val BROWSE_ERROR = stringPreferencesKey("browse_error")
        val ERROR = stringPreferencesKey("error")
        val TOKEN = stringPreferencesKey("token")
        val ACCOUNT = stringPreferencesKey("account")
        val PENDING_CODE = stringPreferencesKey("pending_code")
        val PENDING_TOKEN = stringPreferencesKey("pending_token")
        val PENDING_URL = stringPreferencesKey("pending_url")
        val PENDING_EXPIRES = longPreferencesKey("pending_expires")
    }
}
