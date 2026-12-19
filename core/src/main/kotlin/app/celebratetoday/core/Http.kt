package app.celebratetoday.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpResponse(val status: Int, val body: String, private val headers: Map<String, String>) {
    /** A response header, by case-insensitive name. */
    fun header(name: String): String? = headers[name.lowercase()]
}

/** The one HTTP call the app makes, so tests can stand in for the network. */
fun interface Http {
    @Throws(IOException::class)
    fun request(method: String, url: String, headers: Map<String, String>, form: String?): HttpResponse
}

class UrlConnectionHttp(
    private val userAgent: String,
    private val timeoutMillis: Int = 15_000,
) : Http {
    override fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        form: String?,
    ): HttpResponse {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMillis
            conn.readTimeout = timeoutMillis
            conn.instanceFollowRedirects = true
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (form != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(form.toByteArray()) }
            }
            val status = conn.responseCode
            val stream = if (status >= 400) conn.errorStream else conn.inputStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val out = conn.headerFields
                .filterKeys { it != null }
                .mapKeys { it.key.lowercase() }
                .mapValues { it.value.firstOrNull().orEmpty() }
            return HttpResponse(status, body, out)
        } finally {
            conn.disconnect()
        }
    }
}
