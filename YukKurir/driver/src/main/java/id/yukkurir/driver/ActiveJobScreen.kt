package id.yukkurir.driver

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.geo.GeoMath
import id.yukkurir.core.geo.Osrm
import id.yukkurir.core.geo.RouteInfo
import id.yukkurir.core.location.LocationHelper
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.ui.Avatar
import id.yukkurir.core.ui.BottomPanel
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.MapFab
import id.yukkurir.core.ui.MapMarker
import id.yukkurir.core.ui.MarkerKind
import id.yukkurir.core.ui.OrderStatusPill
import id.yukkurir.core.ui.OsmMap
import id.yukkurir.core.ui.RouteStops
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.theme.BrandOrange
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.ui.theme.SuccessGreen
import id.yukkurir.core.util.friendlyMessage
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Layar pekerjaan kurir: menuju lokasi jemput → ambil barang → antar → selesai.
 * [onCompleted] dipanggil dengan data pesanan begitu selesai, karena aliran pesanan aktif
 * langsung kosong setelah itu dan layar ini akan hilang.
 */
@Composable
fun ActiveJobScreen(
    order: Order,
    driver: DriverProfile,
    uid: String,
    onCompleted: (Order) -> Unit,
) {
    val ctx = LocalContext.current

    val sessionPos by DriverSession.position.collectAsState()
    val running by DriverSession.running.collectAsState()

    // Pastikan GPS tetap dikirim selama ada pekerjaan, walau layanan sempat mati
    LaunchedEffect(running) {
        if (!running && LocationHelper.hasPermission(ctx)) {
            DriverOnlineService.start(ctx, uid)
        }
    }

    var fallbackPos by remember { mutableStateOf<GeoPt?>(null) }
    LaunchedEffect(Unit) {
        if (LocationHelper.hasPermission(ctx)) fallbackPos = LocationHelper.current(ctx)
    }
    val myPos: GeoPt? = sessionPos ?: fallbackPos ?: driver.pos

    var busy by remember(order.id) { mutableStateOf(false) }
    var error by remember(order.id) { mutableStateOf<String?>(null) }
    var confirmCancel by remember(order.id) { mutableStateOf(false) }
    var recenterTick by remember { mutableIntStateOf(0) }

    // Tombol kembali tidak boleh menutup aplikasi begitu saja saat bekerja
    BackHandler(enabled = true) { /* abaikan */ }

    val target: GeoPt = if (order.status == OrderStatus.DELIVERING) order.dropoff.geo else order.pickup.geo
    val targetLabel = if (order.status == OrderStatus.DELIVERING) order.dropoff.name else order.pickup.name

    // Rute posisi kurir -> tujuan berikutnya; dihitung ulang hanya bila kurir bergeser ~150 m
    val bucket: String? = myPos?.let { "${(it.lat * 700).roundToInt()}:${(it.lon * 700).roundToInt()}" }
    var route by remember(order.id) { mutableStateOf<RouteInfo?>(null) }
    LaunchedEffect(order.status, bucket) {
        val from = myPos
        route = if (from != null) {
            try {
                Osrm.route(from, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
    }

    // Garis rute pratinjau jemput -> tujuan agar kurir tahu seluruh perjalanan
    var fullRoute by remember(order.id) { mutableStateOf<List<GeoPt>>(emptyList()) }
    LaunchedEffect(order.id) {
        fullRoute = try {
            Osrm.route(order.pickup.geo, order.dropoff.geo).points
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    val markers = ArrayList<MapMarker>()
    if (myPos != null) markers.add(MapMarker("me", myPos, MarkerKind.ME))
    markers.add(MapMarker("pickup", order.pickup.geo, MarkerKind.PICKUP))
    markers.add(MapMarker("dropoff", order.dropoff.geo, MarkerKind.DROPOFF))

    val linePoints: List<GeoPt> = route?.points?.takeIf { it.size >= 2 } ?: fullRoute
    val fitPoints: List<GeoPt> = listOfNotNull(myPos, target)
    val toTargetKm: Double? = route?.distanceKm ?: myPos?.let { GeoMath.distanceKm(it, target) }
    val etaMin: Int? = route?.durationMin

    fun runAction(block: suspend () -> Result<Unit>, after: () -> Unit = {}) {
        if (busy) return
        busy = true
        error = null
        driverAppScope.launch {
            val r = block()
            busy = false
            if (r.isSuccess) after() else error = r.exceptionOrNull()?.friendlyMessage()
        }
    }

    Box(Modifier.fillMaxSize()) {
        OsmMap(
            modifier = Modifier.fillMaxSize(),
            center = myPos ?: target,
            centerKey = Pair(order.id, recenterTick),
            markers = markers,
            route = linePoints,
            fitPoints = fitPoints,
            fitKey = Pair(order.status, recenterTick),
            fitPaddingDp = 96,
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrderStatusPill(order.status)
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 380.dp),
        ) {
            MapFab(
                icon = Icons.Default.LocationOn,
                contentDescription = "Pusatkan peta",
                onClick = { recenterTick++ },
            )
        }

        BottomPanel(modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Judul tahap
                val title = when (order.status) {
                    OrderStatus.ACCEPTED -> "Menuju lokasi jemput"
                    OrderStatus.ARRIVED -> "Ambil barang"
                    OrderStatus.DELIVERING -> "Antar ke tujuan"
                    else -> order.status.label
                }
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Text(
                    targetLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (order.status != OrderStatus.ARRIVED && toTargetKm != null) {
                    val eta = if (etaMin != null) " • ±$etaMin mnt" else ""
                    Text(
                        toTargetKm.kmText() + eta,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandOrange,
                    )
                }

                error?.let { InfoBanner(it, color = DangerRed) }

                // Pelanggan
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(order.customerName)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(order.customerName, fontWeight = FontWeight.Bold)
                        Text(
                            order.service.label + " • " + order.code,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { dialPhone(ctx, order.customerPhone) }) { Text("📞 Telepon") }
                }

                RouteStops(
                    pickupTitle = order.pickup.name,
                    pickupSubtitle = order.pickup.address,
                    dropoffTitle = order.dropoff.name,
                    dropoffSubtitle = order.dropoff.address,
                )
                KeyValueRow("Barang", order.itemNote.ifBlank { "-" })
                KeyValueRow("Ukuran • berat", order.size.label + " • " + order.weightKg + " kg")
                KeyValueRow("Pendapatan bersih", order.driverEarning.rupiah(), bold = true, valueColor = SuccessGreen)

                if (order.payment == PaymentMethod.CASH) {
                    InfoBanner(
                        "TUNAI: terima ${order.fare.rupiah()} dari penerima saat barang diserahkan. " +
                            "Biaya layanan ${order.platformFee.rupiah()} dipotong dari dompet Anda.",
                        color = BrandOrange,
                    )
                } else {
                    InfoBanner("Sudah dibayar lewat YukPay. Tidak perlu menerima uang dari penerima.", color = SuccessGreen)
                }

                // Aksi sesuai tahap
                YukOutlinedButton(
                    text = "🧭 Navigasi ke " + (if (order.status == OrderStatus.DELIVERING) "tujuan" else "lokasi jemput"),
                    onClick = { openNavigation(ctx, target.lat, target.lon, targetLabel) },
                )

                when (order.status) {
                    OrderStatus.ACCEPTED -> {
                        YukButton(
                            text = "Saya sudah tiba di lokasi jemput",
                            onClick = { runAction({ OrderRepo.advance(order.id, OrderStatus.ARRIVED) }) },
                            loading = busy,
                            color = BrandOrange,
                        )
                        YukOutlinedButton(
                            text = "Batalkan pesanan",
                            onClick = { confirmCancel = true },
                            enabled = !busy,
                            color = DangerRed,
                        )
                    }
                    OrderStatus.ARRIVED -> {
                        YukButton(
                            text = "Barang sudah diambil, mulai antar",
                            onClick = { runAction({ OrderRepo.advance(order.id, OrderStatus.DELIVERING) }) },
                            loading = busy,
                            color = BrandOrange,
                        )
                        YukOutlinedButton(
                            text = "Batalkan pesanan",
                            onClick = { confirmCancel = true },
                            enabled = !busy,
                            color = DangerRed,
                        )
                    }
                    OrderStatus.DELIVERING -> {
                        YukButton(
                            text = "Selesai antar",
                            onClick = {
                                runAction(
                                    block = { OrderRepo.complete(order.id, uid) },
                                    after = { onCompleted(order.copy(status = OrderStatus.COMPLETED)) },
                                )
                            },
                            loading = busy,
                            color = SuccessGreen,
                        )
                    }
                    else -> Unit
                }
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text("Batalkan pesanan ini?") },
            text = {
                Text(
                    "Pesanan akan dikembalikan ke pelanggan dan dicarikan kurir lain. " +
                        "Terlalu sering membatalkan bisa menurunkan kualitas akun Anda.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCancel = false
                        runAction({ OrderRepo.driverCancel(order.id, uid) })
                    },
                ) { Text("Ya, batalkan", color = DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancel = false }) { Text("Tidak") }
            },
        )
    }
}
