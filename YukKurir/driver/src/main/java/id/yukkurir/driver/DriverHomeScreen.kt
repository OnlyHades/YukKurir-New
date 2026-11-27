package id.yukkurir.driver

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.data.WalletRepo
import id.yukkurir.core.geo.GeoMath
import id.yukkurir.core.geo.Osrm
import id.yukkurir.core.location.LocationHelper
import id.yukkurir.core.location.rememberLocationPermission
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.ui.BottomPanel
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.MapFab
import id.yukkurir.core.ui.MapMarker
import id.yukkurir.core.ui.MarkerKind
import id.yukkurir.core.ui.OsmMap
import id.yukkurir.core.ui.RouteStops
import id.yukkurir.core.ui.ServiceBadge
import id.yukkurir.core.ui.StatusPill
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.theme.BrandOrange
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.ui.theme.SuccessGreen
import id.yukkurir.core.util.friendlyMessage
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah
import id.yukkurir.core.util.startOfToday
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

private const val OFFER_SECONDS = 25

/** Beranda kurir: peta, tombol online/offline, dan tawaran orderan masuk. */
@Composable
fun DriverHomeScreen(
    uid: String,
    driver: DriverProfile,
    history: List<Order>,
    onOpenWallet: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val perm = rememberLocationPermission()

    val sessionPos by DriverSession.position.collectAsState()
    val offers by DriverSession.offers.collectAsState()
    val balanceFlow = remember(uid) { WalletRepo.balanceFlow(uid) }
    val balance by balanceFlow.collectAsState(initial = 0L)

    var idlePos by remember { mutableStateOf<GeoPt?>(null) }
    LaunchedEffect(perm.granted) {
        if (perm.granted) idlePos = LocationHelper.current(ctx)
    }
    val myPos: GeoPt? = sessionPos ?: idlePos ?: driver.pos
    var recenterTick by remember { mutableIntStateOf(0) }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askedNotif by remember { mutableStateOf(false) }

    fun doGoOnline() {
        busy = true
        error = null
        scope.launch {
            val pos = LocationHelper.current(ctx) ?: myPos
            val r = DriverRepo.setOnline(uid, true, pos)
            if (r.isSuccess) {
                DriverOnlineService.start(ctx, uid)
            } else {
                error = r.exceptionOrNull()?.friendlyMessage()
            }
            busy = false
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        doGoOnline()
    }

    fun onStartWork() {
        if (!perm.granted) {
            error = "Izinkan akses lokasi dulu, lalu tekan \"Mulai Bekerja\" lagi."
            perm.request()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission(ctx) && !askedNotif) {
            askedNotif = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        doGoOnline()
    }

    fun goOffline() {
        busy = true
        error = null
        scope.launch {
            DriverOnlineService.stop(ctx)
            val r = DriverRepo.setOnline(uid, false, null)
            busy = false
            r.onFailure { error = it.friendlyMessage() }
        }
    }

    // Statistik hari ini
    val todayStart = remember(history) { startOfToday() }
    val todayDone = history.filter { it.status == OrderStatus.COMPLETED && it.completedAt >= todayStart }
    val todayEarning = todayDone.sumOf { it.driverEarning }

    val offer: Order? = if (driver.online) offers.firstOrNull() else null
    val extraOffers = if (driver.online) max(0, offers.size - 1) else 0

    // Rute pratinjau jemput -> tujuan untuk tawaran yang sedang tampil
    var offerRoute by remember(offer?.id) { mutableStateOf<List<GeoPt>>(emptyList()) }
    LaunchedEffect(offer?.id) {
        val o = offer
        if (o != null) {
            offerRoute = try {
                Osrm.route(o.pickup.geo, o.dropoff.geo).points
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    val markers = ArrayList<MapMarker>()
    if (myPos != null) markers.add(MapMarker("me", myPos, MarkerKind.ME))
    if (offer != null) {
        markers.add(MapMarker("pickup", offer.pickup.geo, MarkerKind.PICKUP))
        markers.add(MapMarker("dropoff", offer.dropoff.geo, MarkerKind.DROPOFF))
    }
    val fitPoints: List<GeoPt> = if (offer != null) {
        listOfNotNull(myPos, offer.pickup.geo, offer.dropoff.geo)
    } else {
        emptyList()
    }

    Box(Modifier.fillMaxSize()) {
        OsmMap(
            modifier = Modifier.fillMaxSize(),
            center = myPos,
            centerKey = Pair(myPos != null, recenterTick),
            markers = markers,
            route = if (offer != null) offerRoute else emptyList(),
            fitPoints = fitPoints,
            fitKey = offer?.id,
        )

        // Chip di atas peta
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(50), shadowElevation = 6.dp) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(if (driver.online) SuccessGreen else DangerRed, CircleShape),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (driver.online) "Online" else "Offline", fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    shadowElevation = 6.dp,
                    modifier = Modifier.clickable { onOpenWallet() },
                ) {
                    Text(
                        "💳 " + balance.rupiah(),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Surface(shape = RoundedCornerShape(50), shadowElevation = 6.dp) {
                Text(
                    "Hari ini " + todayEarning.rupiah() + " • " + todayDone.size + " order",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 13.sp,
                )
            }
        }

        // Tombol posisi saya
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = if (offer != null) 470.dp else 220.dp),
        ) {
            MapFab(
                icon = Icons.Default.LocationOn,
                contentDescription = "Posisi saya",
                onClick = {
                    if (perm.granted) {
                        scope.launch {
                            LocationHelper.current(ctx)?.let { idlePos = it }
                            recenterTick++
                        }
                    } else {
                        perm.request()
                    }
                },
            )
        }

        BottomPanel(modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                error?.let { InfoBanner(it, color = DangerRed) }

                when {
                    !driver.online -> {
                        Text("Kamu sedang offline", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "Mulai bekerja untuk menerima orderan antar barang dan makanan di sekitarmu.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        YukButton(
                            text = "Mulai Bekerja",
                            onClick = { onStartWork() },
                            loading = busy,
                            color = BrandOrange,
                        )
                    }
                    offer == null -> {
                        Text("Menunggu orderan…", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "Tetap di area ramai. Orderan di radius ${OrderRepo.OFFER_RADIUS_KM.toInt()} km akan muncul di sini.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = BrandOrange)
                        if (myPos == null) {
                            InfoBanner("Menunggu sinyal GPS… Pastikan GPS aktif dan Anda berada di tempat terbuka.")
                        }
                        YukOutlinedButton(
                            text = "Berhenti Bekerja",
                            onClick = { goOffline() },
                            enabled = !busy,
                            color = DangerRed,
                        )
                    }
                    else -> {
                        OfferCard(
                            order = offer,
                            driver = driver,
                            myPos = myPos,
                            extraCount = extraOffers,
                            onError = { error = it },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfferCard(
    order: Order,
    driver: DriverProfile,
    myPos: GeoPt?,
    extraCount: Int,
    onError: (String?) -> Unit,
) {
    val now = rememberNow()
    val seenAt = remember(order.id) { System.currentTimeMillis() }
    val left = max(0L, OFFER_SECONDS - (now - seenAt) / 1000)
    var accepting by remember(order.id) { mutableStateOf(false) }

    // Waktu habis: sembunyikan tawaran
    LaunchedEffect(order.id) {
        delay(OFFER_SECONDS * 1000L)
        DriverSession.dismissOffer(order.id)
    }

    val toPickup = if (myPos != null) GeoMath.distanceKm(myPos, order.pickup.geo) else null

    Row(verticalAlignment = Alignment.CenterVertically) {
        ServiceBadge(order.service)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Orderan baru!", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(order.service.label + " • " + order.customerName, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("${left}s", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = BrandOrange)
    }
    LinearProgressIndicator(
        progress = { (left / OFFER_SECONDS.toFloat()).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
        color = BrandOrange,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text("Pendapatan bersih", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(order.driverEarning.rupiah(), fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, color = SuccessGreen)
        }
        if (order.payment == PaymentMethod.CASH) {
            StatusPill("TUNAI", BrandOrange)
        } else {
            StatusPill("YukPay", SuccessGreen)
        }
    }
    RouteStops(
        pickupTitle = order.pickup.name,
        pickupSubtitle = order.pickup.address,
        dropoffTitle = order.dropoff.name,
        dropoffSubtitle = order.dropoff.address,
    )
    if (toPickup != null) KeyValueRow("Ke titik jemput", toPickup.kmText())
    KeyValueRow("Jarak antar", order.distanceKm.kmText())
    KeyValueRow("Barang", order.itemNote.ifBlank { "-" })
    if (order.payment == PaymentMethod.CASH) {
        InfoBanner(
            "Order tunai: biaya layanan ${order.platformFee.rupiah()} dipotong dari saldo dompet Anda saat selesai.",
            color = BrandOrange,
        )
    }
    if (extraCount > 0) {
        Text("+$extraCount orderan lain di sekitar", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        YukOutlinedButton(
            text = "Tolak",
            onClick = { DriverSession.dismissOffer(order.id) },
            enabled = !accepting,
            modifier = Modifier.weight(1f),
        )
        YukButton(
            text = "Terima",
            onClick = {
                accepting = true
                onError(null)
                driverAppScope.launch {
                    val latest = driver.copy(lat = myPos?.lat ?: driver.lat, lon = myPos?.lon ?: driver.lon)
                    val r = OrderRepo.accept(order.id, latest)
                    accepting = false
                    r.onFailure { onError(it.friendlyMessage()) }
                }
            },
            loading = accepting,
            color = BrandOrange,
            modifier = Modifier.weight(1.4f),
        )
    }
}
