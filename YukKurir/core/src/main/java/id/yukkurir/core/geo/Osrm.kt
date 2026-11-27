package id.yukkurir.core.geo

import id.yukkurir.core.model.GeoPt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

data class RouteInfo(
    val points: List<GeoPt>,
    val distanceKm: Double,
    val durationMin: Int,
    /** true jika server rute gagal dan angka diperkirakan dari garis lurus. */
    val approximate: Boolean,
)

/**
 * Rute jalan memakai OSRM. Server demo publik (router.project-osrm.org) hanya untuk percobaan;
 * untuk produksi pasang server OSRM sendiri atau pakai penyedia rute berbayar.
 */
object Osrm {
    private const val BASE = "https://router.project-osrm.org/route/v1/driving"

    suspend fun route(from: GeoPt, to: GeoPt): RouteInfo = withContext(Dispatchers.IO) {
        try {
            val url = String.format(
                Locale.US,
                "%s/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                BASE, from.lon, from.lat, to.lon, to.lat,
            )
            val root = JSONObject(httpGet(url))
            val route = root.getJSONArray("routes").getJSONObject(0)
            val coords = route.getJSONObject("geometry").getJSONArray("coordinates")
            val pts = ArrayList<GeoPt>(coords.length())
            for (i in 0 until coords.length()) {
                val c = coords.getJSONArray(i)
                pts.add(GeoPt(c.getDouble(1), c.getDouble(0)))
            }
            val km = route.getDouble("distance") / 1000.0
            val min = max(1, ceil(route.getDouble("duration") / 60.0).toInt())
            RouteInfo(pts, km, min, approximate = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fallback(from, to)
        }
    }

    /** Perkiraan kasar saat server rute tidak bisa dihubungi: garis lurus × 1,35, kecepatan 25 km/jam. */
    private fun fallback(from: GeoPt, to: GeoPt): RouteInfo {
        val km = GeoMath.distanceKm(from, to) * 1.35
        val min = max(1, ceil(km / 25.0 * 60.0).toInt())
        return RouteInfo(listOf(from, to), km, min, approximate = true)
    }
}
