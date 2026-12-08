package com.pojavmods.manager.data

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpException(val code: Int, body: String) : Exception("HTTP $code: ${body.take(200)}")

object Http {
    private const val USER_AGENT = "pojav-mod-manager/0.1 (Android)"

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun connect(url: String, headers: Map<String, String>): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        return c
    }

    private fun read(c: HttpURLConnection): String {
        val code = c.responseCode
        if (code !in 200..299) {
            val err = c.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            c.disconnect()
            throw HttpException(code, err)
        }
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): String = read(connect(url, headers))

    fun post(url: String, json: String, headers: Map<String, String> = emptyMap()): String {
        val c = connect(url, headers)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(json.toByteArray()) }
        return read(c)
    }

    fun download(url: String): InputStream {
        val c = connect(url, mapOf("Accept" to "*/*"))
        val code = c.responseCode
        if (code !in 200..299) {
            c.disconnect()
            throw HttpException(code, "")
        }
        return c.inputStream
    }
}
