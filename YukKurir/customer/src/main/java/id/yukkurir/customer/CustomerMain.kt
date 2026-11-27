package id.yukkurir.customer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.geo.Nominatim
import id.yukkurir.core.location.LocationHelper
import id.yukkurir.core.location.rememberLocationPermission
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.Place
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.LoadingBox
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.ui.WalletScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Tab(val emoji: String, val label: String) {
    HOME("🏠", "Beranda"),
    ACTIVITY("🧾", "Aktivitas"),
    WALLET("💳", "Dompet"),
    ACCOUNT("👤", "Akun"),
}

/** Pembungkus supaya "tidak ada pesanan" bisa dibedakan dari "belum dimuat". */
private data class LiveHolder(val order: Order?)

/**
 * Layar utama pelanggan. Jika ada pesanan yang sedang berjalan, layar pelacakan mengambil alih
 * seluruh layar. Jika tidak, tampil 4 tab. Alur memesan berjalan sebagai layar penuh di atas tab.
 */
@Composable
fun CustomerMain(uid: String, profile: UserProfile) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val liveFlow = remember(uid) { OrderRepo.customerLiveFlow(uid).map { LiveHolder(it) } }
    val liveHolder by liveFlow.collectAsState(initial = null as LiveHolder?)
    val historyFlow = remember(uid) { OrderRepo.customerHistoryFlow(uid) }
    val history by historyFlow.collectAsState(initial = emptyList())

    // Jika listener gagal (mis. aturan Firestore belum dipasang), jangan tahan layar selamanya
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(uid) {
        delay(6000)
        timedOut = true
    }

    val perm = rememberLocationPermission()
    var myPos by remember { mutableStateOf<GeoPt?>(null) }
    val flow = remember { OrderFlowState() }
    var step by remember { mutableStateOf(FlowStep.NONE) }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }

    LaunchedEffect(Unit) {
        if (!perm.granted) perm.request()
    }
    LaunchedEffect(perm.granted) {
        if (perm.granted) myPos = LocationHelper.current(ctx)
    }
    // Titik jemput bawaan = posisi saat ini (dicari alamatnya sekali)
    LaunchedEffect(myPos) {
        val pos = myPos
        if (pos != null && flow.pickup == null && !flow.pickupChosenByUser) {
            val place: Place? = try {
                Nominatim.reverse(pos)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (flow.pickup == null && !flow.pickupChosenByUser) {
                flow.pickup = place ?: fallbackPlace(pos)
            }
        }
    }

    val holder = liveHolder
    val live = holder?.order
    LaunchedEffect(live?.id) {
        if (live != null) step = FlowStep.NONE
    }

    BackHandler(enabled = live == null && step == FlowStep.NONE && tab != Tab.HOME) {
        tab = Tab.HOME
    }

    when {
        live != null -> LiveOrderScreen(live)
        holder == null && !timedOut -> LoadingBox(message = "Memuat pesanan…")
        else -> {
            val recents = history.recentDestinations(8)
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach { t ->
                                NavigationBarItem(
                                    selected = tab == t,
                                    onClick = { tab = t },
                                    icon = { Text(t.emoji) },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                    },
                ) { inner ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(inner),
                    ) {
                        when (tab) {
                            Tab.HOME -> HomeScreen(
                                uid = uid,
                                profile = profile,
                                myPos = myPos,
                                perm = perm,
                                recents = recents.take(3),
                                onRefreshPos = {
                                    if (perm.granted) {
                                        scope.launch {
                                            LocationHelper.current(ctx)?.let { myPos = it }
                                        }
                                    } else {
                                        perm.request()
                                    }
                                },
                                onOpenWallet = { tab = Tab.WALLET },
                                onPickService = { s ->
                                    flow.service = s
                                    step = FlowStep.SEARCH_DROPOFF
                                },
                                onSearchDestination = { step = FlowStep.SEARCH_DROPOFF },
                                onPickRecent = { p ->
                                    flow.dropoff = p
                                    step = FlowStep.CONFIRM
                                },
                            )
                            Tab.ACTIVITY -> ActivityTab(history)
                            Tab.WALLET -> Column(Modifier.fillMaxSize()) {
                                YukTopBar("Dompet", null)
                                WalletScreen(uid = uid, isDriver = false, modifier = Modifier.weight(1f))
                            }
                            Tab.ACCOUNT -> AccountTab(uid, profile)
                        }
                    }
                }

                val dropoff = flow.dropoff
                when (step) {
                    FlowStep.NONE -> Unit
                    FlowStep.SEARCH_DROPOFF -> PlaceSearchScreen(
                        title = "Mau kirim ke mana?",
                        myPos = myPos,
                        initialCenter = dropoff?.geo ?: myPos,
                        recents = recents,
                        allowMyLocation = false,
                        onPicked = { place ->
                            flow.dropoff = place
                            step = FlowStep.CONFIRM
                        },
                        onBack = {
                            step = if (flow.dropoff != null) FlowStep.CONFIRM else FlowStep.NONE
                        },
                    )
                    FlowStep.SEARCH_PICKUP -> PlaceSearchScreen(
                        title = "Titik jemput barang",
                        myPos = myPos,
                        initialCenter = flow.pickup?.geo ?: myPos,
                        recents = recents,
                        allowMyLocation = true,
                        onPicked = { place ->
                            flow.pickup = place
                            flow.pickupChosenByUser = true
                            step = FlowStep.CONFIRM
                        },
                        onBack = { step = FlowStep.CONFIRM },
                    )
                    FlowStep.CONFIRM -> {
                        if (dropoff != null) {
                            ConfirmOrderScreen(
                                profile = profile,
                                pickup = flow.pickup,
                                dropoff = dropoff,
                                service = flow.service,
                                onServiceChange = { flow.service = it },
                                onChangePickup = { step = FlowStep.SEARCH_PICKUP },
                                onChangeDropoff = { step = FlowStep.SEARCH_DROPOFF },
                                onBack = {
                                    flow.dropoff = null
                                    step = FlowStep.NONE
                                },
                                onOrdered = {
                                    flow.dropoff = null
                                    step = FlowStep.NONE
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
