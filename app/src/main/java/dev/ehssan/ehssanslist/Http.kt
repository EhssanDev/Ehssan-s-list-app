package dev.ehssan.ehssanslist

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/** Tiny blocking JSON HTTP helper — call only from a background thread. No external deps. */
object Http {

    class HttpException(val code: Int, message: String) : Exception(message)

    fun getJson(urlStr: String, headers: Map<String, String> = emptyMap()): JSONObject {
        val conn = open(urlStr, "GET", headers)
        return readJson(conn)
    }

    fun postJson(urlStr: String, body: JSONObject, headers: Map<String, String> = emptyMap()): JSONObject {
        val conn = open(urlStr, "POST", headers)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
        return readJson(conn)
    }

    /** DELETE with no body. Most such responses are "204 No Content", handled by readJson already. */
    fun delete(urlStr: String, headers: Map<String, String> = emptyMap()): JSONObject {
        val conn = open(urlStr, "DELETE", headers)
        return readJson(conn)
    }

    private fun open(urlStr: String, method: String, headers: Map<String, String>): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        for ((k, v) in headers) conn.setRequestProperty(k, v)
        return conn
    }

    private fun readJson(conn: HttpURLConnection): JSONObject {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
        if (code !in 200..299) throw HttpException(code, text.ifBlank { "HTTP $code" })
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }
}
