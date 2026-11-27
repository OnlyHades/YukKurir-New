package id.yukkurir.driver

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.location.LocationHelper
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.LoadingBox
import id.yukkurir.core.ui.WalletScreen
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.util.rupiah
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

private enum class DTab(val emoji: String, val label: String) {
    HOME("🏠", "Beranda"),
    EARNINGS("💰", "Pendapatan"),
    WALLET("💳", "Dompet"),
    ACCOUNT("👤", "Akun"),
}

/** Pembungkus supaya "tidak ada order aktif" bisa dibedakan dari "belum dimuat". */
private data class ActiveHolder(val order: Order?)

/**
 * Layar utama kurir yang sudah terverifikasi. Jika sedang mengerjakan order, layar pekerjaan
 * mengambil alih seluruh layar. Jika tidak, tampil 4 tab.
 */
@Composable
fun DriverMain(uid: String, profile: UserProfile, driver: DriverProfile) {
    val ctx = LocalContext.current

    val activeFlow = remember(uid) { OrderRepo.driverActiveFlow(uid).map { ActiveHolder(it) } }
    val activeHolder by activeFlow.collectAsState(initial = null as ActiveHolder?)
    val historyFlow = remember(uid) { OrderRepo.driverHistoryFlow(uid) }
    val history by historyFlow.collectAsState(initial = emptyList())

    var tab by rememberSaveable { mutableStateOf(DTab.HOME) }
    var summary by remember { mutableStateOf<Order?>(null) }

    // Jika listener gagal (mis. aturan Firestore belum dipasang), jangan tahan layar selamanya
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(uid) {
        delay(6000)
        timedOut = true
    }

    // Pulihkan layanan GPS jika di server kurir tercatat online (mis. aplikasi sempat dimatikan sistem)
    LaunchedEffect(driver.online) {
        if (driver.online && LocationHelper.hasPermission(ctx) && !DriverSession.running.value) {
            DriverOnlineService.start(ctx, uid)
        }
    }

    // Bebaskan status "sibuk" jika tidak ada order aktif (mis. pelanggan membatalkan)
    val holder = activeHolder
    val active = holder?.order
    LaunchedEffect(holder != null, active == null, driver.busy) {
        if (holder != null && active == null && driver.busy) {
            DriverRepo.setBusy(uid, false)
        }
    }

    BackHandler(enabled = active == null && tab != DTab.HOME) {
        tab = DTab.HOME
    }

    Box(Modifier.fillMaxSize()) {
        when {
            active != null -> ActiveJobScreen(
                order = active,
                driver = driver,
                uid = uid,
                onCompleted = { summary = it },
            )
            holder == null && !timedOut -> LoadingBox(message = "Memuat pesanan…")
            else -> Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar {
                        DTab.entries.forEach { t ->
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
                        DTab.HOME -> DriverHomeScreen(
                            uid = uid,
                            driver = driver,
                            history = history,
                            onOpenWallet = { tab = DTab.WALLET },
                        )
                        DTab.EARNINGS -> EarningsTab(history)
                        DTab.WALLET -> Column(Modifier.fillMaxSize()) {
                            YukTopBar("Dompet", null)
                            WalletScreen(uid = uid, isDriver = true, modifier = Modifier.weight(1f))
                        }
                        DTab.ACCOUNT -> DriverAccountTab(uid = uid, profile = profile, driver = driver)
                    }
                }
            }
        }

        summary?.let { done ->
            CompletedDialog(order = done, onClose = { summary = null })
        }
    }
}

@Composable
private fun CompletedDialog(order: Order, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Pesanan selesai ✅") },
        text = {
            Column {
                KeyValueRow("Pendapatan bersih", order.driverEarning.rupiah(), bold = true, valueColor = MaterialTheme.colorScheme.primary)
                if (order.payment == PaymentMethod.CASH) {
                    KeyValueRow("Uang tunai dari penerima", order.fare.rupiah())
                    KeyValueRow("Biaya layanan (dari dompet)", "- " + order.platformFee.rupiah())
                    Text(
                        "Pastikan uang tunai sudah Anda terima dari pelanggan.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    KeyValueRow("Dibayar lewat", "YukPay")
                    Text(
                        "Pendapatan sudah masuk ke dompet Anda.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Oke") } },
    )
}
