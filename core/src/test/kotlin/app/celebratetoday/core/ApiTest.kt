package app.celebratetoday.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private const val TODAY = """
{"v":1,"date":"2026-12-18","label":"18 December","url":"https://celebratetoday.app/12-18",
 "calendars":[{"id":1,"name":"Official","emoji":"🗓️","url":"https://celebratetoday.app/c/official"}],
 "events":[
   {"id":7,"name":"International Migrants Day","emoji":"🌍","scope":"world",
    "description":"A UN day.","url":"https://celebratetoday.app/e/migrants-day","calendars":[1]},
   {"id":9,"name":"Bake Cookies Day","emoji":null,"scope":"us","description":null,
    "url":"https://celebratetoday.app/e/bake-cookies-day","calendars":[1],"later":"ignored"}
 ],
 "missing":[4]}
"""

private class FakeHttp(private val reply: (String, String, Map<String, String>, String?) -> HttpResponse) : Http {
    val calls = mutableListOf<String>()
    val headers = mutableListOf<Map<String, String>>()
    override fun request(method: String, url: String, headers: Map<String, String>, form: String?): HttpResponse {
        calls += "$method $url"
        this.headers += headers
        return reply(method, url, headers, form)
    }
}

private fun ok(body: String, headers: Map<String, String> = emptyMap()) = HttpResponse(200, body, headers)

class ApiTest {
    @Test
    fun parsesTodayAndIgnoresUnknownFields() {
        val t = TodayJson.parse(TODAY)
        assertEquals("18 December", t.label)
        assertEquals(2, t.events.size)
        assertEquals("🌍", t.events[0].emoji)
        assertNull(t.events[1].emoji)
        assertNull(t.events[1].description)
        assertEquals(listOf(4L), t.missing)
        assertTrue(t.isFor(java.time.LocalDate.of(2026, 12, 18)))
    }

    @Test
    fun anonymousUsesTodayJsonWithTimeZone() {
        val http = FakeHttp { _, _, _, _ -> ok(TODAY, mapOf("etag" to "\"abc\"")) }
        val res = CelebrateTodayApi(http).today("Asia/Bangkok", token = null)
        assertEquals("GET https://celebratetoday.app/today.json?tz=Asia%2FBangkok", http.calls.single())
        assertTrue(http.headers.single().isEmpty())
        res as TodayResult.Fresh
        assertEquals("\"abc\"", res.etag)
        assertEquals(TODAY, res.body)
    }

    @Test
    fun asksForAnotherDayWithDate() {
        val http = FakeHttp { _, _, _, _ -> ok(TODAY) }
        CelebrateTodayApi(http).today("UTC", token = null, date = "2026-12-19")
        assertEquals("GET https://celebratetoday.app/today.json?tz=UTC&date=2026-12-19", http.calls.single())
    }

    @Test
    fun linkedUsesMyTodayWithBearerAndEtag() {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(304, "", emptyMap()) }
        val res = CelebrateTodayApi(http, "https://example.test").today("UTC", "tok", etag = "\"e\"")
        assertEquals("GET https://example.test/mytoday.json?tz=UTC", http.calls.single())
        assertEquals(mapOf("Authorization" to "Bearer tok", "If-None-Match" to "\"e\""), http.headers.single())
        assertEquals(TodayResult.NotModified, res)
    }

    @Test
    fun anonymousSendsTheLanguageInTheUrl() {
        val http = FakeHttp { _, _, _, _ -> ok(TODAY) }
        CelebrateTodayApi(http).today("UTC", token = null, date = "2026-12-19", lang = "zh-Hans-CN")
        assertEquals(
            "GET https://celebratetoday.app/today.json?tz=UTC&date=2026-12-19&lang=zh-Hans-CN",
            http.calls.single(),
        )
        assertTrue(http.headers.single().isEmpty())
    }

    @Test
    fun linkedSendsTheLanguageAsAcceptLanguage() {
        val http = FakeHttp { _, _, _, _ -> ok(TODAY) }
        CelebrateTodayApi(http).today("UTC", "tok", lang = "lt-LT")
        // not in the URL: the language saved on the account comes first on the site
        assertEquals("GET https://celebratetoday.app/mytoday.json?tz=UTC", http.calls.single())
        assertEquals(mapOf("Authorization" to "Bearer tok", "Accept-Language" to "lt-LT"), http.headers.single())
    }

    @Test
    fun blankLanguageIsLeftOut() {
        val http = FakeHttp { _, _, _, _ -> ok(TODAY) }
        CelebrateTodayApi(http).today("UTC", token = null, lang = " ")
        assertEquals("GET https://celebratetoday.app/today.json?tz=UTC", http.calls.single())
    }

    @Test
    fun revokedTokenIsUnauthorized() {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(401, """{"error":"Unknown or revoked token."}""", emptyMap()) }
        assertEquals(TodayResult.Unauthorized, CelebrateTodayApi(http).today("UTC", "tok"))
    }

    @Test
    fun errorsCarryTheServersMessage() {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(400, """{"error":"Unknown time zone."}""", emptyMap()) }
        assertEquals(TodayResult.Failed("Unknown time zone."), CelebrateTodayApi(http).today("Nope", null))
        val bad = FakeHttp { _, _, _, _ -> HttpResponse(502, "<html>", emptyMap()) }
        assertEquals(TodayResult.Failed("HTTP 502"), CelebrateTodayApi(bad).today("UTC", null))
        val junk = FakeHttp { _, _, _, _ -> ok("not json") }
        assertTrue(CelebrateTodayApi(junk).today("UTC", null) is TodayResult.Failed)
        val down = FakeHttp { _, _, _, _ -> throw IOException("offline") }
        assertEquals(TodayResult.Failed("offline"), CelebrateTodayApi(down).today("UTC", null))
    }

    @Test
    fun linkFlow() {
        val http = FakeHttp { method, url, _, form ->
            when {
                method == "POST" && url.endsWith("/api/pebble/link?device=android") -> ok(
                    """{"code":"ABCD2345","token":"t0k","expires_in":900,
                        "url":"https://celebratetoday.app/pebble/link?code=ABCD2345"}"""
                )
                url.endsWith("/api/pebble/link/ABCD2345") -> ok("""{"status":"linked"}""")
                url.endsWith("/api/pebble/me") && form == "token=t0k" -> ok("""{"acct":"bernard","calendars":[]}""")
                else -> HttpResponse(401, """{"error":"Unknown or revoked token."}""", emptyMap())
            }
        }
        val api = CelebrateTodayApi(http)
        val link = api.startLink()
        assertEquals("ABCD2345", link.code)
        assertEquals(900L, link.expiresIn)
        assertEquals(LinkStatus.LINKED, api.linkStatus(link.code))
        assertEquals("bernard", api.accountFor("t0k"))
        assertNull(api.accountFor("other"))
    }

    @Test
    fun unknownLinkStatus() {
        val http = FakeHttp { _, _, _, _ -> ok("""{"status":"something new"}""") }
        assertEquals(LinkStatus.UNKNOWN, CelebrateTodayApi(http).linkStatus("X"))
    }
}

class SourceTest {
    private fun day(vararg cals: Long, events: List<List<Long>>) = Today(
        date = "2026-12-20", label = "December 20", url = "u",
        calendars = cals.map { TodayCalendar(it, "Cal$it") },
        events = events.mapIndexed { i, c -> TodayEvent(i.toLong(), "E$i", url = "u", calendars = c) },
    )

    @Test
    fun namesTheCalendarsOnlyWhenThereAreSeveral() {
        val several = day(1, 2, events = listOf(listOf(2L), listOf(1L, 2L), listOf(9L)))
        assertEquals("Cal2", several.sourceOf(several.events[0]))
        assertEquals("Cal1, Cal2", several.sourceOf(several.events[1]))
        assertNull(several.sourceOf(several.events[2]))
        val one = day(1, events = listOf(listOf(1L)))
        assertNull(one.sourceOf(one.events[0]))
    }
}
