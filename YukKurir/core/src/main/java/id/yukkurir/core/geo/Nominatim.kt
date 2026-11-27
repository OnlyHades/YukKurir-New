package id.yukkurir.core.geo

import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * Pencarian alamat dan "alamat dari titik peta" memakai Nominatim (OpenStreetMap).
 *
 * Server publik Nominatim hanya untuk pemakaian ringan (maks. 1 permintaan/detik). Panggil dengan
 * jeda (debounce). Untuk produksi, pakai penyedia berbayar atau pasang server sendiri.
 */
object Nominatim {
    private const val BASE = "https://nominatim.openstreetmap.org"

    suspend fun search(query: String, near: GeoPt?): List<Place> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 3) return@withContext emptyList()
        val sb = StringBuilder("$BASE/search?format=jsonv2&limit=8&countrycodes=id&q=")
        sb.append(URLEncoder.encode(q, "UTF-8"))
        if (near != null) {
            // Prioritaskan hasil di sekitar posisi pengguna (kotak ±0,5 derajat)
            val left = near.lon - 0.5
            val right = near.lon + 0.5
            val top = near.lat + 0.5
            val bottom = near.lat - 0.5
            sb.append("&viewbox=")
                .append(String.format(Locale.US, "%.5f,%.5f,%.5f,%.5f", left, top, right, bottom))
                .append("&bounded=0")
        }
        val arr = JSONArray(httpGet(sb.toString()))
        val out = ArrayList<Place>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parse(o)?.let { out.add(it) }
        }
        out
    }

    suspend fun reverse(pt: GeoPt): Place? = withContext(Dispatchers.IO) {
        val url = String.format(
            Locale.US,
            "%s/reverse?format=jsonv2&zoom=18&lat=%.6f&lon=%.6f",
            BASE, pt.lat, pt.lon,
        )
        val o = JSONObject(httpGet(url))
        if (o.has("error")) return@withContext null
        parse(o)?.copy(lat = pt.lat, lon = pt.lon)
    }

    private fun parse(o: JSONObject): Place? {
        val lat = o.optString("lat").toDoubleOrNull() ?: return null
        val lon = o.optString("lon").toDoubleOrNull() ?: return null
        val display = o.optString("display_name")
        val firstPart = display.substringBefore(",").trim()
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: firstPart
        val address = if (display.isNotBlank()) display else name
        return Place(
            name = name.ifBlank { "Lokasi di peta" },
            address = address.ifBlank { String.format(Locale.US, "%.5f, %.5f", lat, lon) },
            lat = lat,
            lon = lon,
        )
    }
}
