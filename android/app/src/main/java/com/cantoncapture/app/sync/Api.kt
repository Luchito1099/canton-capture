package com.cantoncapture.app.sync

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpError(val code: Int, msg: String) : IOException("HTTP $code: $msg")

/** Cliente mínimo de la API v1 (docs/SPEC.md). Solo habla con tu servidor. */
class Api(private val base: String, private val token: String) {

    fun json(method: String, path: String, body: JSONObject? = null): JSONObject {
        val bytes = body?.toString()?.toByteArray()
        return call(method, path, bytes, "application/json")
    }

    fun binary(method: String, path: String, data: ByteArray, len: Int): JSONObject =
        call(method, path, data, "application/octet-stream", len)

    private fun call(method: String, path: String, body: ByteArray?, type: String, len: Int = body?.size ?: 0): JSONObject {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000
            c.readTimeout = 120_000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(len)
                c.outputStream.use { it.write(body, 0, len) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw HttpError(code, text.take(300))
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            c.disconnect()
        }
    }
}
