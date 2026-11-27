package id.yukkurir.customer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.geo.Osrm
import id.yukkurir.core.geo.RouteInfo
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.ui.Avatar
import id.yukkurir.core.ui.EmptyState
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.MapMarker
import id.yukkurir.core.ui.MarkerKind
import id.yukkurir.core.ui.OsmMap
import id.yukkurir.core.ui.RatingStars
import id.yukkurir.core.ui.RouteStops
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukCard
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.YukTextField
import id.yukkurir.core.ui.BottomPanel
import id.yukkurir.core.ui.theme.BrandOrange
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.util.friendlyMessage
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** Layar pesanan yang sedang berjalan atau baru selesai. Mengambil alih seluruh layar. */
@Composable
fun LiveOrderScreen(order: Order) {
    when (order.status) {
        OrderStatus.COMPLETED -> RatingScreen(order)
        OrderStatus.NO_DRIVER, OrderStatus.CANCELLED -> NoDriverScreen(order)
        else -> TrackingScreen(order)
    }
}

@Composable
private fun rememberNow(intervalMs: Long = 1000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(intervalMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
private fun PulsingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale",
    )
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(56.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = 0.25f
                }
                .background(color, CircleShape),
        )
        Box(
            Modifier
                .size(24.dp)
                .background(color, CircleShape),
        )
    }
}

@Composable
private fun TrackingScreen(order: Order) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    var showCancel by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Tidak ada kurir yang menerima sampai batas waktu -> tandai "kurir tidak ditemukan".
    LaunchedEffect(order.id, order.status, order.searchStartedAt) {
        if (order.status == OrderStatus.SEARCHING) {
            val remaining = order.searchStartedAt + OrderRepo.SEARCH_TIMEOUT_MS - System.currentTimeMillis()
            if (remaining > 0) delay(remaining)
            OrderRepo.markNoDriver(order.id)
        }
    }

    // Rute pratinjau jemput -> tujuan (sekali per pesanan)
    var preview by remember(order.id) { mutableStateOf<RouteInfo?>(null) }
    LaunchedEffect(order.id) {
        preview = try {
            Osrm.route(order.pickup.geo, order.dropoff.geo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    // Rute langsung kurir -> jemput / tujuan, dihitung ulang hanya bila kurir bergeser ~150 m
    val driverPos: GeoPt? = order.driverPos
    val live = order.status == OrderStatus.ACCEPTED ||
        order.status == OrderStatus.ARRIVED ||
        order.status == OrderStatus.DELIVERING
    val target: GeoPt = if (order.status == OrderStatus.DELIVERING) order.dropoff.geo else order.pickup.geo
    val bucket: String? = driverPos?.let { "${(it.lat * 700).roundToInt()}:${(it.lon * 700).roundToInt()}" }
    var liveRoute by remember(order.id) { mutableStateOf<RouteInfo?>(null) }
    LaunchedEffect(order.status, bucket) {
        if (live && driverPos != null) {
            liveRoute = try {
                Osrm.route(driverPos, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    val routePoints: List<GeoPt> = if (live && liveRoute != null) {
        liveRoute?.points ?: emptyList()
    } else {
        preview?.points ?: emptyList()
    }
    val markers = ArrayList<MapMarker>()
    markers.add(MapMarker("pickup", order.pickup.geo, MarkerKind.PICKUP))
    markers.add(MapMarker("dropoff", order.dropoff.geo, MarkerKind.DROPOFF))
    if (driverPos != null) markers.add(MapMarker("driver", driverPos, MarkerKind.DRIVER))

    val fitPoints: List<GeoPt> = when {
        live && driverPos != null -> listOf(driverPos, target)
        else -> listOf(order.pickup.geo, order.dropoff.geo)
    }
    val fitKey = Pair(order.status, driverPos != null)

    val etaMin: Int = when {
        live && liveRoute != null -> liveRoute?.durationMin ?: order.durationMin
        else -> order.durationMin
    }
    val canCancel = order.status == OrderStatus.SEARCHING ||
        order.status == OrderStatus.ACCEPTED ||
        order.status == OrderStatus.ARRIVED

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            OsmMap(
                modifier = Modifier.fillMaxSize(),
                markers = markers,
                route = routePoints,
                fitPoints = fitPoints,
                fitKey = fitKey,
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp),
                shape = RoundedCornerShape(50),
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    order.status.label,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        BottomPanel {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (order.status == OrderStatus.SEARCHING) {
                    val total = OrderRepo.SEARCH_TIMEOUT_MS.toFloat()
                    val left = max(0L, order.searchStartedAt + OrderRepo.SEARCH_TIMEOUT_MS - now)
                    val fraction = (left / total).coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingDot(BrandOrange)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Mencari kurir terdekat…",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            )
                            Text(
                                "Pesananmu disiarkan ke kurir di sekitar titik jemput. Sisa waktu ${left / 1000} detik.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = BrandOrange,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(order.status.label, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                when (order.status) {
                                    OrderStatus.ACCEPTED -> "Kurir sedang menuju titik jemput."
                                    OrderStatus.ARRIVED -> "Serahkan barang ke kurir."
                                    else -> "Barang dalam perjalanan ke tujuan."
                                },
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (order.status != OrderStatus.ARRIVED) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("$etaMin", fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
                                Text("menit", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    YukCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(order.driverName.ifBlank { "K" })
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(order.driverName.ifBlank { "Kurir" }, fontWeight = FontWeight.Bold)
                                Text(
                                    listOf(order.driverVehicle, order.driverPlate)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • "),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("⭐ " + String.format(java.util.Locale.US, "%.1f", order.driverRating), fontWeight = FontWeight.SemiBold)
                        }
                        if (order.driverPhone.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            YukOutlinedButton("📞  Telepon kurir", onClick = { callNumber(ctx, order.driverPhone) })
                        }
                    }
                }

                RouteStops(
                    pickupTitle = order.pickup.name,
                    pickupSubtitle = order.pickup.address,
                    dropoffTitle = order.dropoff.name,
                    dropoffSubtitle = order.dropoff.address,
                )
                KeyValueRow("Barang", order.itemNote.ifBlank { "-" })
                KeyValueRow("Jarak", order.distanceKm.kmText())
                KeyValueRow("Pembayaran", order.payment.label)
                KeyValueRow("Total", order.fare.rupiah(), bold = true)

                error?.let { InfoBanner(it, color = DangerRed) }
                if (canCancel) {
                    YukOutlinedButton(
                        text = "Batalkan pesanan",
                        onClick = { showCancel = true },
                        color = DangerRed,
                    )
                }
            }
        }
    }

    if (showCancel) {
        AlertDialog(
            onDismissRequest = { if (!cancelling) showCancel = false },
            title = { Text("Batalkan pesanan?") },
            text = {
                Text(
                    if (order.payment == PaymentMethod.WALLET) {
                        "Saldo YukPay sebesar ${order.fare.rupiah()} akan dikembalikan penuh."
                    } else {
                        "Pesanan akan dibatalkan dan kurir diberi tahu."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !cancelling,
                    onClick = {
                        cancelling = true
                        scope.launch {
                            val r = OrderRepo.cancelByCustomer(order.id)
                            cancelling = false
                            showCancel = false
                            r.onFailure { error = it.friendlyMessage() }
                        }
                    },
                ) { Text(if (cancelling) "Memproses…" else "Ya, batalkan", color = DangerRed) }
            },
            dismissButton = {
                TextButton(enabled = !cancelling, onClick = { showCancel = false }) { Text("Tidak") }
            },
        )
    }
}

@Composable
private fun RatingScreen(order: Order) {
    val scope = rememberCoroutineScope()
    var stars by remember { mutableStateOf(5) }
    var comment by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text("🎉", fontSize = 56.sp)
        Text("Pesanan selesai!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Barangmu sudah sampai di ${order.dropoff.name}.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        YukCard {
            SectionTitle("Ringkasan")
            Spacer(Modifier.height(8.dp))
            KeyValueRow("Kode", order.code)
            KeyValueRow("Layanan", order.service.label)
            KeyValueRow("Kurir", order.driverName.ifBlank { "-" })
            KeyValueRow("Jarak", order.distanceKm.kmText())
            KeyValueRow("Pembayaran", order.payment.label)
            KeyValueRow("Total", order.fare.rupiah(), bold = true)
            if (order.payment == PaymentMethod.CASH) {
                Spacer(Modifier.height(8.dp))
                InfoBanner("Bayar tunai ${order.fare.rupiah()} ke kurir jika belum dibayar.")
            }
        }

        Text("Bagaimana layanan kurirnya?", fontWeight = FontWeight.SemiBold)
        RatingStars(rating = stars, onChange = { stars = it })
        YukTextField(
            value = comment,
            onValueChange = { comment = it },
            label = "Komentar (opsional)",
            singleLine = false,
            minLines = 2,
        )

        error?.let { InfoBanner(it, color = DangerRed) }
        YukButton(
            text = "Kirim penilaian",
            loading = busy,
            onClick = {
                busy = true
                error = null
                scope.launch {
                    val r = OrderRepo.rate(order, stars, comment)
                    busy = false
                    r.onFailure { error = it.friendlyMessage() }
                }
            },
        )
        YukOutlinedButton(
            text = "Lewati",
            enabled = !busy,
            onClick = {
                busy = true
                scope.launch {
                    val r = OrderRepo.dismiss(order.id)
                    busy = false
                    r.onFailure { error = it.friendlyMessage() }
                }
            },
        )
    }
}

@Composable
private fun NoDriverScreen(order: Order) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val cancelled = order.status == OrderStatus.CANCELLED
    val baseText = if (cancelled) {
        "Pesanan ${order.code} dibatalkan."
    } else {
        "Belum ada kurir yang bisa mengambil pesananmu. Coba cari lagi sebentar lagi."
    }
    val refundText = if (order.payment == PaymentMethod.WALLET) " Saldo YukPay sudah dikembalikan." else ""

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmptyState(
            emoji = if (cancelled) "🚫" else "😕",
            title = if (cancelled) "Pesanan dibatalkan" else "Kurir tidak ditemukan",
            subtitle = baseText + refundText,
        )
        Spacer(Modifier.height(16.dp))
        error?.let {
            InfoBanner(it, color = DangerRed)
            Spacer(Modifier.height(12.dp))
        }
        if (!cancelled) {
            YukButton(
                text = "Cari kurir lagi",
                loading = busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val r = OrderRepo.retrySearch(order.id, order)
                        busy = false
                        r.onFailure { error = it.friendlyMessage() }
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
        }
        YukOutlinedButton(
            text = "Tutup",
            enabled = !busy,
            onClick = {
                scope.launch {
                    OrderRepo.dismiss(order.id).onFailure { error = it.friendlyMessage() }
                }
            },
        )
    }
}
