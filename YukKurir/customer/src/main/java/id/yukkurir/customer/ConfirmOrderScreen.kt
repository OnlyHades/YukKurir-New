package id.yukkurir.customer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.data.WalletRepo
import id.yukkurir.core.geo.GeoMath
import id.yukkurir.core.geo.Osrm
import id.yukkurir.core.geo.RouteInfo
import id.yukkurir.core.model.Fare
import id.yukkurir.core.model.ItemSize
import id.yukkurir.core.model.OrderDraft
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.model.Place
import id.yukkurir.core.model.ServiceType
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.MapFab
import id.yukkurir.core.ui.MapMarker
import id.yukkurir.core.ui.MarkerKind
import id.yukkurir.core.ui.OsmMap
import id.yukkurir.core.ui.RouteStops
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukCard
import id.yukkurir.core.ui.YukTextField
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.ui.theme.SurfaceMuted
import id.yukkurir.core.ui.theme.WarnAmber
import id.yukkurir.core.util.ID_LOCALE
import id.yukkurir.core.util.friendlyMessage
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Konfirmasi: pratinjau rute, detail barang, metode bayar, rincian tarif, lalu "Pesan Sekarang". */
@Composable
fun ConfirmOrderScreen(
    profile: UserProfile,
    pickup: Place?,
    dropoff: Place,
    service: ServiceType,
    onServiceChange: (ServiceType) -> Unit,
    onChangePickup: () -> Unit,
    onChangeDropoff: () -> Unit,
    onBack: () -> Unit,
    onOrdered: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val balanceFlow = remember(profile.uid) { WalletRepo.balanceFlow(profile.uid) }
    val balance by balanceFlow.collectAsState(initial = 0L)

    var route by remember { mutableStateOf<RouteInfo?>(null) }
    LaunchedEffect(pickup, dropoff) {
        route = null
        if (pickup != null) {
            route = Osrm.route(pickup.geo, dropoff.geo)
        }
    }

    var note by rememberSaveable { mutableStateOf("") }
    var size by remember { mutableStateOf(ItemSize.SMALL) }
    var weight by remember { mutableFloatStateOf(1f) }
    var payment by remember { mutableStateOf(PaymentMethod.CASH) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val isFood = service == ServiceType.FOOD
    val effSize = if (isFood) ItemSize.SMALL else size
    val effWeight = if (isFood) 1.0 else weight.toDouble()

    val r = route
    val distanceKm = r?.distanceKm ?: 0.0
    val fare = if (r != null) Fare.estimate(distanceKm, service, effSize, effWeight) else 0
    val lines = if (r != null) fareBreakdown(distanceKm, service, effSize, effWeight) else emptyList()

    val tooClose = pickup != null && GeoMath.distanceKm(pickup.geo, dropoff.geo) < 0.03
    val notEnoughBalance = payment == PaymentMethod.WALLET && fare > 0 && balance < fare
    val canOrder = pickup != null && r != null && note.isNotBlank() && !tooClose && !notEnoughBalance && !submitting

    val markers = ArrayList<MapMarker>()
    if (pickup != null) markers.add(MapMarker("p", pickup.geo, MarkerKind.PICKUP))
    markers.add(MapMarker("d", dropoff.geo, MarkerKind.DROPOFF))
    val fitPoints = r?.points ?: listOfNotNull(pickup?.geo, dropoff.geo)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // ---- peta pratinjau rute
        Box(
            Modifier
                .fillMaxWidth()
                .weight(0.4f),
        ) {
            OsmMap(
                modifier = Modifier.fillMaxSize(),
                markers = markers,
                route = r?.points ?: emptyList(),
                fitPoints = fitPoints,
                fitKey = Triple(pickup?.lat, dropoff.lat, r?.points?.size),
            )
            MapFab(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Kembali",
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp),
            )
        }

        // ---- isi yang bisa di-scroll
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.6f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            YukCard {
                RouteStops(
                    pickupTitle = pickup?.name ?: "Titik jemput belum dipilih",
                    pickupSubtitle = pickup?.address ?: "Pilih lokasi barang akan dijemput",
                    dropoffTitle = dropoff.name,
                    dropoffSubtitle = dropoff.address,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onChangePickup) { Text("Ubah jemput") }
                    TextButton(onClick = onChangeDropoff) { Text("Ubah tujuan") }
                }
            }

            if (tooClose) {
                InfoBanner("Titik jemput dan tujuan terlalu dekat. Pilih lokasi yang berbeda.", color = DangerRed)
            }
            if (pickup != null && r == null) {
                Text("Menghitung rute dan tarif…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (r != null && r.approximate) {
                InfoBanner(
                    "Server peta tidak bisa dihubungi, jadi jarak dan tarif adalah perkiraan dan bisa sedikit berbeda.",
                    color = WarnAmber,
                )
            }

            SectionTitle("Layanan")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ServiceType.entries.forEach { s ->
                    ChoiceCard(
                        selected = service == s,
                        title = s.emoji + " " + s.label,
                        subtitle = s.subtitle,
                        onClick = { onServiceChange(s) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            SectionTitle(if (isFood) "Pesanan makanan" else "Detail barang")
            YukTextField(
                value = note,
                onValueChange = { note = it },
                label = if (isFood) "Pesanan (mis. 2 nasi goreng, es teh)" else "Isi paket (mis. dokumen, baju)",
                singleLine = false,
                minLines = 2,
            )

            if (!isFood) {
                Text("Ukuran paket", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ItemSize.entries.forEach { s ->
                        ChoiceCard(
                            selected = size == s,
                            title = s.label,
                            subtitle = null,
                            onClick = { size = s },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    size.hint,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Perkiraan berat: " + String.format(ID_LOCALE, "%.1f", weight) + " kg",
                    fontWeight = FontWeight.SemiBold,
                )
                Slider(
                    value = weight,
                    onValueChange = { weight = (it * 2f).roundToInt() / 2f },
                    valueRange = 0.5f..20f,
                    steps = 38,
                )
                if (weight > Fare.HEAVY_THRESHOLD_KG) {
                    Text(
                        "Ada biaya tambahan " + Fare.HEAVY_PER_KG.rupiah() + " per kg di atas " +
                            Fare.HEAVY_THRESHOLD_KG.toInt() + " kg.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionTitle("Pembayaran")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceCard(
                    selected = payment == PaymentMethod.CASH,
                    title = "Tunai",
                    subtitle = "Bayar langsung ke kurir",
                    onClick = { payment = PaymentMethod.CASH },
                    modifier = Modifier.weight(1f),
                )
                ChoiceCard(
                    selected = payment == PaymentMethod.WALLET,
                    title = "YukPay",
                    subtitle = "Saldo " + balance.rupiah(),
                    onClick = { payment = PaymentMethod.WALLET },
                    modifier = Modifier.weight(1f),
                )
            }
            if (notEnoughBalance) {
                InfoBanner(
                    "Saldo YukPay tidak cukup untuk pesanan ini. Top up di tab Dompet, atau pilih bayar tunai.",
                    color = DangerRed,
                )
            }

            if (r != null) {
                YukCard {
                    SectionTitle("Rincian tarif")
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueRow("Jarak", r.distanceKm.kmText())
                        KeyValueRow("Estimasi waktu", r.durationMin.toString() + " menit")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        lines.forEach { (label, amount) -> KeyValueRow(label, amount.rupiah()) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        KeyValueRow("Total", fare.rupiah(), bold = true)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // ---- bilah bawah: total + tombol pesan
        Surface(shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val err = error
                if (err != null) InfoBanner(err, color = DangerRed)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            "Total (" + payment.label + ")",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (fare > 0) fare.rupiah() else "-",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    if (r != null) {
                        Text(
                            r.distanceKm.kmText() + " • " + r.durationMin + " mnt",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                YukButton(
                    text = "Pesan Sekarang",
                    enabled = canOrder,
                    loading = submitting,
                    onClick = {
                        val p = pickup
                        val route0 = route
                        if (p != null && route0 != null) {
                            scope.launch {
                                submitting = true
                                error = null
                                val draft = OrderDraft(
                                    service = service,
                                    pickup = p,
                                    dropoff = dropoff,
                                    itemNote = note.trim(),
                                    weightKg = effWeight,
                                    size = effSize,
                                    payment = payment,
                                    distanceKm = route0.distanceKm,
                                    durationMin = route0.durationMin,
                                    fare = fare,
                                )
                                OrderRepo.create(draft, profile)
                                    .onSuccess { onOrdered() }
                                    .onFailure { error = it.friendlyMessage() }
                                submitting = false
                            }
                        }
                    },
                )
            }
        }
    }
}

/** Uraikan tarif menjadi baris-baris yang sama dengan rumus di [Fare.estimate]. */
private fun fareBreakdown(
    distanceKm: Double,
    service: ServiceType,
    size: ItemSize,
    weightKg: Double,
): List<Pair<String, Int>> {
    val extraKm = max(0.0, distanceKm - Fare.BASE_KM)
    val base = Fare.BASE_FARE.toDouble()
    val extra = extraKm * Fare.PER_KM
    val sizeExtra = (base + extra) * (size.multiplier - 1.0)

    val out = ArrayList<Pair<String, Int>>()
    out.add(("Tarif dasar (" + Fare.BASE_KM.toInt() + " km pertama)") to base.roundToInt())
    if (extraKm > 0.0) {
        out.add(("Jarak tambahan (" + String.format(ID_LOCALE, "%.1f", extraKm) + " km)") to extra.roundToInt())
    }
    if (size.multiplier > 1.0) {
        val factor = String.format(ID_LOCALE, "%.2f", size.multiplier).trimEnd('0')
        out.add(("Ukuran " + size.label.lowercase() + " (×" + factor + ")") to sizeExtra.roundToInt())
    }
    if (service == ServiceType.FOOD) {
        out.add("Biaya penanganan makanan" to Fare.FOOD_HANDLING)
    }
    if (weightKg > Fare.HEAVY_THRESHOLD_KG) {
        val kg = ceil(weightKg - Fare.HEAVY_THRESHOLD_KG).toInt()
        out.add(("Kelebihan berat (" + kg + " kg)") to kg * Fare.HEAVY_PER_KG)
    }
    val total = Fare.estimate(distanceKm, service, size, weightKg)
    val rounding = total - out.sumOf { it.second }
    if (rounding > 0) out.add("Pembulatan" to rounding)
    return out
}
