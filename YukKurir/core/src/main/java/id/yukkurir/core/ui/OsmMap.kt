package id.yukkurir.core.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.yukkurir.core.model.GeoPt
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import java.io.File

enum class MarkerKind { PICKUP, DROPOFF, DRIVER, ME, DRIVER_NEARBY }

data class MapMarker(
    val id: String,
    val pos: GeoPt,
    val kind: MarkerKind,
)

internal object OsmInit {
    private var done = false

    fun ensure(ctx: Context) {
        if (done) return
        val app = ctx.applicationContext
        val cfg = Configuration.getInstance()
        cfg.load(app, app.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        cfg.userAgentValue = app.packageName
        // Simpan cache tile di cache aplikasi supaya tidak perlu izin penyimpanan
        val base = File(app.cacheDir, "osmdroid")
        cfg.osmdroidBasePath = base
        cfg.osmdroidTileCache = File(base, "tiles")
        done = true
    }
}

private class MapHolder {
    var centerKey: Any? = null
    var fitKey: Any? = null
    val overlays = ArrayList<Overlay>()
    val icons = HashMap<MarkerKind, Drawable>()
}

private fun MapView.whenLaidOut(block: () -> Unit) {
    if (width > 0 && height > 0) {
        block()
    } else {
        addOnFirstLayoutListener { _, _, _, _, _ -> block() }
    }
}

private fun markerIcon(ctx: Context, kind: MarkerKind, holder: MapHolder): Drawable =
    holder.icons.getOrPut(kind) {
        val density = ctx.resources.displayMetrics.density
        val sizeDp = when (kind) {
            MarkerKind.PICKUP, MarkerKind.DROPOFF -> 26f
            MarkerKind.DRIVER -> 40f
            MarkerKind.ME -> 34f
            MarkerKind.DRIVER_NEARBY -> 26f
        }
        val px = (sizeDp * density).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val c = px / 2f
        when (kind) {
            MarkerKind.PICKUP, MarkerKind.DROPOFF -> {
                val color = if (kind == MarkerKind.PICKUP) 0xFF2E9E5B.toInt() else 0xFFFF7A00.toInt()
                paint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(c, c, c, paint)
                paint.color = color
                canvas.drawCircle(c, c, c - 3f * density, paint)
                paint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(c, c, 4f * density, paint)
            }
            MarkerKind.ME -> {
                paint.color = 0x331E6FD9
                canvas.drawCircle(c, c, c, paint)
                paint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(c, c, 9f * density, paint)
                paint.color = 0xFF1E6FD9.toInt()
                canvas.drawCircle(c, c, 6.5f * density, paint)
            }
            MarkerKind.DRIVER, MarkerKind.DRIVER_NEARBY -> {
                val color = if (kind == MarkerKind.DRIVER) 0xFF0B7A75.toInt() else 0xFFFF7A00.toInt()
                paint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(c, c, c, paint)
                paint.color = color
                canvas.drawCircle(c, c, c - 2.5f * density, paint)
                val emoji = Paint(Paint.ANTI_ALIAS_FLAG)
                emoji.textSize = px * 0.5f
                emoji.textAlign = Paint.Align.CENTER
                val y = c - (emoji.descent() + emoji.ascent()) / 2f
                canvas.drawText("🛵", c, y, emoji)
            }
        }
        BitmapDrawable(ctx.resources, bmp)
    }

/**
 * Peta OpenStreetMap (osmdroid), gratis tanpa API key.
 *
 * - [center] + [centerKey]: peta berpindah ke [center] setiap [centerKey] berubah (bukan setiap recompose).
 * - [fitPoints] + [fitKey]: peta memperbesar/mengecilkan agar semua titik terlihat setiap [fitKey] berubah.
 * - [onCenterChanged]: dipanggil setelah pengguna selesai menggeser/zoom (untuk mode "pilih titik di peta").
 * - [interactive] = false: peta hanya tampilan, tidak bisa digeser (aman diletakkan di dalam layar yang di-scroll).
 *
 * Jangan taruh peta interaktif di dalam kontainer yang bisa di-scroll vertikal.
 */
@Composable
fun OsmMap(
    modifier: Modifier = Modifier,
    center: GeoPt? = null,
    centerKey: Any? = center,
    zoom: Double = 15.5,
    markers: List<MapMarker> = emptyList(),
    route: List<GeoPt> = emptyList(),
    fitPoints: List<GeoPt> = emptyList(),
    fitKey: Any? = null,
    fitPaddingDp: Int = 72,
    interactive: Boolean = true,
    onCenterChanged: ((GeoPt) -> Unit)? = null,
    onTap: ((GeoPt) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    OsmInit.ensure(ctx)

    val holder = remember { MapHolder() }
    val currentOnCenter by rememberUpdatedState(onCenterChanged)
    val currentOnTap by rememberUpdatedState(onTap)
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val mapView = remember {
        val mv = MapView(ctx)
        mv.setTileSource(TileSourceFactory.MAPNIK)
        mv.setMultiTouchControls(true)
        mv.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        mv.isTilesScaledToDpi = true
        mv.minZoomLevel = 4.0
        mv.maxZoomLevel = 19.0
        mv.controller.setZoom(zoom)
        // Tengah Indonesia, dipakai sampai posisi pengguna diketahui
        mv.controller.setCenter(GeoPoint(-2.5, 118.0))

        mv.addMapListener(
            DelayedMapListener(
                object : MapListener {
                    override fun onScroll(event: ScrollEvent?): Boolean {
                        notifyCenter(mv)
                        return false
                    }

                    override fun onZoom(event: ZoomEvent?): Boolean {
                        notifyCenter(mv)
                        return false
                    }

                    private fun notifyCenter(view: MapView) {
                        val c = view.mapCenter
                        currentOnCenter?.invoke(GeoPt(c.latitude, c.longitude))
                    }
                },
                500L,
            ),
        )

        val tapOverlay = MapEventsOverlay(
            object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    val handler = currentOnTap
                    if (p != null && handler != null) {
                        handler(GeoPt(p.latitude, p.longitude))
                        return true
                    }
                    return false
                }

                override fun longPressHelper(p: GeoPoint?): Boolean = false
            },
        )
        mv.overlays.add(tapOverlay)
        mv
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
            update = { view ->
                // 1) Gambar ulang rute dan marker
                view.overlays.removeAll(holder.overlays.toSet())
                holder.overlays.clear()

                if (route.size >= 2) {
                    val line = Polyline()
                    line.setPoints(route.map { GeoPoint(it.lat, it.lon) })
                    line.outlinePaint.color = 0xFF0B7A75.toInt()
                    line.outlinePaint.strokeWidth = 12f
                    line.outlinePaint.strokeCap = Paint.Cap.ROUND
                    holder.overlays.add(line)
                }
                for (m in markers) {
                    val marker = Marker(view)
                    marker.position = GeoPoint(m.pos.lat, m.pos.lon)
                    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    marker.icon = markerIcon(ctx, m.kind, holder)
                    marker.setOnMarkerClickListener { _, _ -> true }
                    holder.overlays.add(marker)
                }
                view.overlays.addAll(holder.overlays)

                // 2) Pindah kamera hanya saat kunci berubah
                if (centerKey != holder.centerKey) {
                    holder.centerKey = centerKey
                    val target = center
                    if (target != null) {
                        view.whenLaidOut {
                            view.controller.setZoom(zoom)
                            view.controller.animateTo(GeoPoint(target.lat, target.lon))
                        }
                    }
                }

                // 3) Sesuaikan zoom agar semua titik terlihat, hanya saat kunci berubah
                if (fitKey != null && fitKey != holder.fitKey && fitPoints.isNotEmpty()) {
                    holder.fitKey = fitKey
                    val pts = fitPoints.map { GeoPoint(it.lat, it.lon) }
                    val pad = (fitPaddingDp * ctx.resources.displayMetrics.density).toInt()
                    view.whenLaidOut {
                        if (pts.size == 1) {
                            view.controller.setZoom(16.0)
                            view.controller.animateTo(pts[0])
                        } else {
                            val box = BoundingBox.fromGeoPoints(pts)
                            view.zoomToBoundingBox(box.increaseByScale(1.25f), true, pad)
                        }
                    }
                }
                view.invalidate()
            },
        )

        if (!interactive) {
            // Lapisan transparan yang menyerap sentuhan agar peta tidak bergeser
            Box(Modifier.matchParentSize().pointerInput(Unit) {})
        }

        Text(
            text = "© OpenStreetMap",
            fontSize = 9.sp,
            color = Color(0xFF444444),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(4.dp)
                .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}
