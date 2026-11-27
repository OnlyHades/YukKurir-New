package id.yukkurir.driver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.yukkurir.core.data.AuthRepo
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.data.Fb
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.DriverStatus
import id.yukkurir.core.model.Role
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.AuthFlow
import id.yukkurir.core.ui.EmptyState
import id.yukkurir.core.ui.FirebaseMissingScreen
import id.yukkurir.core.ui.LoadingBox
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.theme.BrandOrange
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

/** Akar aplikasi kurir: cek Firebase, login, jenis akun, status verifikasi, lalu layar utama. */
@Composable
fun DriverApp() {
    val ctx = LocalContext.current
    if (Fb.isConfigured(ctx)) {
        AuthGate()
    } else {
        FirebaseMissingScreen("YUK KURIR Mitra")
    }
}

@Composable
private fun AuthGate() {
    val uidFlow = remember { AuthRepo.uidFlow() }
    val uid by uidFlow.collectAsState(initial = AuthRepo.currentUid)
    val current = uid
    if (current == null) {
        AuthFlow(
            role = Role.DRIVER,
            appTitle = "YUK KURIR Mitra",
            tagline = "Jadi mitra kurir, penghasilan di tanganmu.",
            emoji = "🛵",
            accent = BrandOrange,
        )
    } else {
        SignedIn(current)
    }
}

@Composable
private fun SignedIn(uid: String) {
    val profileFlow = remember(uid) { AuthRepo.profileFlow(uid) }
    val profile by profileFlow.collectAsState(initial = null)
    var slow by remember(uid) { mutableStateOf(false) }
    LaunchedEffect(uid) {
        delay(8000)
        slow = true
    }

    val p = profile
    when {
        p == null -> LoadingScreen("Memuat akun…", slow)
        p.role != Role.DRIVER.key -> InfoScreen(
            emoji = "🚫",
            title = "Ini bukan akun kurir",
            subtitle = "Akun ini terdaftar sebagai pelanggan. Gunakan aplikasi YUK KURIR, " +
                "atau keluar lalu masuk dengan akun kurir.",
            buttonText = "Keluar",
            onButton = { AuthRepo.logout() },
        )
        else -> DriverGate(uid, p)
    }
}

/** Pembungkus supaya "dokumen kurir belum ada" bisa dibedakan dari "belum dimuat". */
private data class DriverHolder(val driver: DriverProfile?)

@Composable
private fun DriverGate(uid: String, profile: UserProfile) {
    val flow = remember(uid) { DriverRepo.profileFlow(uid).map { DriverHolder(it) } }
    val holder by flow.collectAsState(initial = null as DriverHolder?)
    var slow by remember(uid) { mutableStateOf(false) }
    LaunchedEffect(uid) {
        delay(8000)
        slow = true
    }

    val h = holder
    if (h == null) {
        // Jika listener gagal (mis. aturan Firestore belum dipasang), jangan tahan layar selamanya
        LoadingScreen("Memuat data mitra…", slow)
        return
    }
    val driver = h.driver
    when {
        driver == null || driver.status == DriverStatus.INCOMPLETE || driver.status == DriverStatus.REJECTED ->
            OnboardingScreen(uid = uid, profile = profile, existing = driver)
        driver.status == DriverStatus.PENDING -> InfoScreen(
            emoji = "⏳",
            title = "Menunggu verifikasi",
            subtitle = "Data dan dokumen Anda sedang diperiksa tim kami. " +
                "Layar ini otomatis berganti begitu akun Anda disetujui.",
            buttonText = "Keluar",
            onButton = { AuthRepo.logout() },
        )
        driver.status == DriverStatus.SUSPENDED -> InfoScreen(
            emoji = "⛔",
            title = "Akun dinonaktifkan",
            subtitle = "Akun mitra Anda sedang dinonaktifkan. Hubungi admin YUK KURIR untuk informasi lebih lanjut.",
            buttonText = "Keluar",
            onButton = { AuthRepo.logout() },
        )
        else -> DriverMain(uid = uid, profile = profile, driver = driver)
    }
}

@Composable
private fun LoadingScreen(message: String, slow: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LoadingBox(message = message)
        if (slow) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Memuat terlalu lama. Periksa koneksi internet Anda, atau keluar lalu masuk lagi.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                YukOutlinedButton("Keluar", onClick = { AuthRepo.logout() })
            }
        }
    }
}

@Composable
private fun InfoScreen(
    emoji: String,
    title: String,
    subtitle: String,
    buttonText: String,
    onButton: () -> Unit,
) {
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
        EmptyState(emoji = emoji, title = title, subtitle = subtitle)
        Spacer(Modifier.height(16.dp))
        YukButton(buttonText, onClick = onButton, color = BrandOrange)
    }
}
