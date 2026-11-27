package id.yukkurir.core.geo

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** GET sederhana (blocking). Panggil dari Dispatchers.IO. */
internal fun httpGet(urlStr: String): String {
    val conn = URL(urlStr).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 15_000
    conn.requestMethod = "GET"
    // Layanan OpenStreetMap mewajibkan User-Agent yang jelas
    conn.setRequestProperty("User-Agent", "YukKurir/1.0 (Android; id.yukkurir)")
    conn.setRequestProperty("Accept-Language", "id")
    try {
        val code = conn.responseCode
        if (code !in 200..299) throw IOException("HTTP $code")
        return conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conn.disconnect()
    }
}
