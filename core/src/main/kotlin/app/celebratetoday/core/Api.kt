package app.celebratetoday.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URLEncoder

const val DEFAULT_BASE_URL = "https://celebratetoday.app"

sealed interface TodayResult {
    /** [body] is the raw JSON, kept as the widget's cache. */
    data class Fresh(val today: Today, val body: String, val etag: String?) : TodayResult
    data object NotModified : TodayResult
    /** The token was revoked (or the account is gone): the phone is no longer linked. */
    data object Unauthorized : TodayResult
    data class Failed(val message: String) : TodayResult
}

@Serializable
data class LinkStart(
    val code: String,
    val token: String,
    /** Seconds until the code expires if nobody confirms it. */
    @SerialName("expires_in") val expiresIn: Long = 900,
    /** The page to open in a browser, where someone logged in confirms the code. */
    val url: String,
)

enum class LinkStatus { PENDING, LINKED, EXPIRED, UNKNOWN }

@Serializable
private class LinkStatusBody(val status: String = "unknown")

@Serializable
private class MeBody(val acct: String? = null)

/**
 * The celebratetoday.app endpoints the widget uses: today's days (anonymous for the Official
 * calendar, or with a linked phone's token for the calendars its owner subscribed to) and the
 * link flow the Pebble app uses too.
 */
class CelebrateTodayApi(
    private val http: Http,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    /**
     * Today in [timeZone] (an IANA id such as `Asia/Bangkok`). With a [token] this is
     * `/mytoday.json` (the account's subscriptions); without, `/today.json` (Official).
     * [date] (`YYYY-MM-DD`) asks for another day than today.
     *
     * [lang] is the phone's (or this app's) language as a BCP 47 tag, such as `lt-LT`. The
     * site picks the closest one it translates into and falls back to English. Anonymous, it
     * goes in the URL (`&lang=`), which keeps the public answer cacheable per language. With a
     * token it goes in `Accept-Language` instead, which the site ranks below the language
     * saved on the account, so a linked phone reads like the website does.
     */
    fun today(
        timeZone: String,
        token: String?,
        etag: String? = null,
        date: String? = null,
        lang: String? = null,
    ): TodayResult {
        val path = if (token != null) "/mytoday.json" else "/today.json"
        val language = lang?.takeIf { it.isNotBlank() }
        val headers = buildMap {
            if (token != null) put("Authorization", "Bearer $token")
            if (etag != null) put("If-None-Match", etag)
            if (token != null && language != null) put("Accept-Language", language)
        }
        val query = buildString {
            append("?tz=").append(enc(timeZone))
            if (date != null) append("&date=").append(enc(date))
            if (token == null && language != null) append("&lang=").append(enc(language))
        }
        val res = try {
            http.request("GET", "$baseUrl$path$query", headers, null)
        } catch (e: IOException) {
            return TodayResult.Failed(e.message ?: e.javaClass.simpleName)
        }
        return when {
            res.status == 304 -> TodayResult.NotModified
            res.status == 401 && token != null -> TodayResult.Unauthorized
            res.status in 200..299 -> {
                val today = TodayJson.parseOrNull(res.body)
                    ?: return TodayResult.Failed("The server sent something unexpected.")
                TodayResult.Fresh(today, res.body, res.header("etag"))
            }
            else -> TodayResult.Failed(errorMessage(res))
        }
    }

    @Throws(IOException::class)
    fun startLink(): LinkStart {
        val res = http.request("POST", "$baseUrl/api/pebble/link?device=android", emptyMap(), "")
        if (res.status !in 200..299) throw IOException(errorMessage(res))
        return TodayJson.json.decodeFromString(LinkStart.serializer(), res.body)
    }

    @Throws(IOException::class)
    fun linkStatus(code: String): LinkStatus {
        val res = http.request("GET", "$baseUrl/api/pebble/link/${enc(code)}", emptyMap(), null)
        if (res.status !in 200..299) throw IOException(errorMessage(res))
        val body = TodayJson.json.decodeFromString(LinkStatusBody.serializer(), res.body)
        return LinkStatus.entries.firstOrNull { it.name.equals(body.status, true) }
            ?: LinkStatus.UNKNOWN
    }

    /** The account a token belongs to, or null when the token is no good. */
    @Throws(IOException::class)
    fun accountFor(token: String): String? {
        val res = http.request("POST", "$baseUrl/api/pebble/me", emptyMap(), "token=${enc(token)}")
        if (res.status == 401) return null
        if (res.status !in 200..299) throw IOException(errorMessage(res))
        return TodayJson.json.decodeFromString(MeBody.serializer(), res.body).acct
    }

    private fun errorMessage(res: HttpResponse): String {
        val detail = runCatching {
            TodayJson.json.parseToJsonElement(res.body).let { el ->
                ((el as? JsonObject)?.get("error") as? JsonPrimitive)?.content
            }
        }.getOrNull()
        return detail ?: "HTTP ${res.status}"
    }

    // The Charset overload is API 33+ on Android.
    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
