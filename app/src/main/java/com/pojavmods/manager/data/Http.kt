package com.pojavmods.manager.data

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class DownloadFailedException(cause: Exception?) :
    java.io.IOException("La descarga se cortó varias veces (${cause?.message ?: "red inestable"})", cause)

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

    /**
     * Downloads [url] into [dest], retrying and resuming (HTTP Range) when the connection drops,
     * which is common for big mods on a phone. [progress] gets (bytes so far, total or -1).
     */
    fun downloadTo(url: String, dest: java.io.File, attempts: Int = 5, progress: (Long, Long) -> Unit) {
        dest.parentFile?.mkdirs()
        dest.delete()
        var total = -1L
        var last: Exception? = null
        repeat(attempts) { attempt ->
            if (attempt > 0) Thread.sleep(1500L * attempt)
            val have = if (dest.exists()) dest.length() else 0L
            val c = connect(url, buildMap {
                put("Accept", "*/*")
                if (have > 0) put("Range", "bytes=$have-")
            })
            c.readTimeout = 60_000
            try {
                val code = c.responseCode
                val append = code == 206 && have > 0
                if (code !in 200..299) throw HttpException(code, "")
                if (!append && have > 0) dest.delete() // server ignored Range: start over
                val len = c.getHeaderFieldLong("Content-Length", -1)
                if (len >= 0) total = if (append) have + len else len
                var done = if (append) have else 0L
                c.inputStream.use { input ->
                    java.io.FileOutputStream(dest, append).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var lastReport = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (done - lastReport > 256 * 1024) { progress(done, total); lastReport = done }
                        }
                    }
                }
                if (total >= 0 && dest.length() < total) throw java.io.EOFException("Descarga incompleta")
                progress(dest.length(), total)
                return
            } catch (e: HttpException) {
                if (e.code in 400..499 && e.code != 408 && e.code != 429) { dest.delete(); throw e }
                last = e
            } catch (e: java.io.IOException) {
                last = e
            } finally {
                c.disconnect()
            }
        }
        dest.delete()
        throw DownloadFailedException(last)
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
