package id.yukkurir.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.data.WalletRepo
import id.yukkurir.core.geo.GeoMath
import id.yukkurir.core.location.LocationPermissionState
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Place
import id.yukkurir.core.model.ServiceType
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.BottomPanel
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.MapFab
import id.yukkurir.core.ui.MapMarker
import id.yukkurir.core.ui.MarkerKind
import id.yukkurir.core.ui.OsmMap
import id.yukkurir.core.ui.theme.InkMuted
import id.yukkurir.core.ui.theme.SurfaceMuted
import id.yukkurir.core.ui.theme.WarnAmber
import id.yukkurir.core.util.rupiah

/** Beranda: peta penuh dengan kurir di sekitar, lalu panel untuk mulai memesan. */
@Composable
fun HomeScreen(
    uid: String,
    profile: UserProfile,
    myPos: GeoPt?,
    perm: LocationPermissionState,
    recents: List<Place>,
    onRefreshPos: () -> Unit,
    onOpenWallet: () -> Unit,
    onPickService: (ServiceType) -> Unit,
    onSearchDestination: () -> Unit,
    onPickRecent: (Place) -> Unit,
) {
    val balanceFlow = remember(uid) { WalletRepo.balanceFlow(uid) }
    val balance by balanceFlow.collectAsState(initial = 0L)
    val driversFlow = remember { DriverRepo.onlineDriversFlow() }
    val drivers by driversFlow.collectAsState(initial = emptyList())
    var recenter by remember { mutableIntStateOf(0) }

    // Hanya kurir yang online, tidak sibuk, posisinya segar, dan dalam radius 5 km dari pengguna
    val nearby = remember(drivers, myPos) {
        val now = System.currentTimeMillis()
        if (myPos == null) {
            emptyList()
        } else {
            drivers.filter { d ->
                val p = d.pos
                p != null &&
                    !d.busy &&
                    now - d.locUpdatedAt < DriverRepo.LOCATION_STALE_MS &&
                    GeoMath.distanceKm(myPos, p) <= 5.0
            }
        }
    }

    val markers = remember(myPos, nearby) {
        val list = ArrayList<MapMarker>()
        for (d in nearby) {
            val p = d.pos
            if (p != null) list.add(MapMarker("d-" + d.uid, p, MarkerKind.DRIVER_NEARBY))
        }
        if (myPos != null) list.add(MapMarker("me", myPos, MarkerKind.ME))
        list
    }

    Box(Modifier.fillMaxSize()) {
        OsmMap(
            modifier = Modifier.fillMaxSize(),
            center = myPos,
            centerKey = Pair(myPos, recenter),
            zoom = 15.5,
            markers = markers,
        )

        // Chip saldo YukPay
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(12.dp)
                .shadow(6.dp, RoundedCornerShape(50))
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClick = onOpenWallet)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("💳", fontSize = 16.sp)
            Spacer(Modifier.width(8.dp))
            Text(balance.rupiah(), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }

        Column(Modifier.align(Alignment.BottomCenter)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                MapFab(
                    icon = Icons.Default.LocationOn,
                    contentDescription = "Posisi saya",
                    onClick = {
                        onRefreshPos()
                        recenter++
                    },
                )
            }

            BottomPanel {
                Text(
                    "Halo, " + firstName(profile.name) + " 👋",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                val subtitle = when {
                    !perm.granted -> "Aktifkan lokasi untuk melihat kurir di sekitar Anda."
                    myPos == null -> "Mencari posisi Anda…"
                    nearby.isEmpty() -> "Belum ada kurir online di sekitar Anda."
                    else -> nearby.size.toString() + " kurir online di sekitar Anda."
                }
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (!perm.granted) {
                    Spacer(Modifier.height(8.dp))
                    InfoBanner(
                        "Izinkan akses lokasi agar titik jemput terisi otomatis dan kurir terdekat bisa ditemukan.",
                        color = WarnAmber,
                    )
                    TextButton(onClick = perm.request) { Text("Izinkan lokasi") }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ServiceType.entries.forEach { s ->
                        ServiceTile(s, Modifier.weight(1f)) { onPickService(s) }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceMuted)
                        .clickable(onClick = onSearchDestination)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🔍", fontSize = 16.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Mau kirim ke mana?", color = InkMuted, fontWeight = FontWeight.SemiBold)
                }

                recents.forEach { place ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPickRecent(place) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("🕘", fontSize = 16.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                place.name,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                place.address,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceTile(service: ServiceType, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(service.emoji, fontSize = 30.sp)
        Spacer(Modifier.height(6.dp))
        Text(service.label, fontWeight = FontWeight.Bold)
        Text(
            service.subtitle,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
