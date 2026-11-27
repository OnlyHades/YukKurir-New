package id.yukkurir.customer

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
import id.yukkurir.core.data.Fb
import id.yukkurir.core.model.Role
import id.yukkurir.core.ui.AuthFlow
import id.yukkurir.core.ui.EmptyState
import id.yukkurir.core.ui.FirebaseMissingScreen
import id.yukkurir.core.ui.LoadingBox
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukOutlinedButton
import kotlinx.coroutines.delay

/** Akar aplikasi: cek Firebase, login, jenis akun, lalu layar utama pelanggan. */
@Composable
fun CustomerApp() {
    val ctx = LocalContext.current
    if (Fb.isConfigured(ctx)) {
        AuthGate()
    } else {
        FirebaseMissingScreen("YUK KURIR")
    }
}

@Composable
private fun AuthGate() {
    val uidFlow = remember { AuthRepo.uidFlow() }
    val uid by uidFlow.collectAsState(initial = AuthRepo.currentUid)
    val current = uid
    if (current == null) {
        AuthFlow(
            role = Role.CUSTOMER,
            appTitle = "YUK KURIR",
            tagline = "Antar barang & makanan, langsung sampai.",
            emoji = "📦",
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
        p == null -> LoadingProfile(slow)
        p.role != Role.CUSTOMER.key -> WrongRoleScreen()
        else -> CustomerMain(uid, p)
    }
}

@Composable
private fun LoadingProfile(slow: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LoadingBox(message = "Memuat akun…")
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
                    "Memuat akun terlalu lama. Periksa koneksi internet Anda, atau keluar lalu masuk lagi.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                YukOutlinedButton("Keluar", onClick = { AuthRepo.logout() })
            }
        }
    }
}

@Composable
private fun WrongRoleScreen() {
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
            emoji = "🚫",
            title = "Ini bukan akun pelanggan",
            subtitle = "Akun ini terdaftar sebagai kurir. Gunakan aplikasi YUK KURIR Mitra, " +
                "atau keluar lalu masuk dengan akun pelanggan.",
        )
        Spacer(Modifier.height(16.dp))
        YukButton("Keluar", onClick = { AuthRepo.logout() })
    }
}
