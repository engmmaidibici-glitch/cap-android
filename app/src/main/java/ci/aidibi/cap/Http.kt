package ci.aidibi.cap

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** Any HTTP answer, success or not. */
data class Resp(val code: Int, val body: String)

/**
 * The server could not be reached, or the connection broke before the whole answer arrived. [slow]: it was
 * reached, but its answer did not come in time.
 */
class Offline(val slow: Boolean = false) : Exception()

/**
 * A service refused or could not answer; the message is ready to show to the user. [unreadable]: an answer came
 * but could not be used (cut short, not the JSON asked for), so asking once more may work.
 */
class ApiError(val userMessageAr: String, val unreadable: Boolean = false) : Exception(userMessageAr)

/**
 * Blocking UTF-8 JSON requests: never call from the main thread. [connectMs] and [readMs] bound the waits; a
 * request that runs out of either is [Offline].
 */
open class Http(private val connectMs: Int = 15_000, private val readMs: Int = 90_000) {
    open fun get(url: String, headers: Map<String, String>): Resp = send("GET", url, headers, null)

    open fun post(url: String, headers: Map<String, String>, body: String): Resp = send("POST", url, headers, body)

    open fun put(url: String, headers: Map<String, String>, body: String): Resp = send("PUT", url, headers, body)

    private fun send(method: String, url: String, headers: Map<String, String>, body: String?): Resp {
        var c: HttpURLConnection? = null
        var sent = false
        try {
            c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = method
            c.connectTimeout = connectMs
            c.readTimeout = readMs
            for ((name, value) in headers) c.setRequestProperty(name, value)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            else c.connect()
            sent = true
            val code = c.responseCode
            if (code < 0) throw Offline()
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Resp(code, text)
        } catch (e: SocketTimeoutException) {
            throw Offline(slow = sent)
        } catch (e: IOException) {
            throw Offline()
        } finally {
            c?.disconnect()
        }
    }
}
