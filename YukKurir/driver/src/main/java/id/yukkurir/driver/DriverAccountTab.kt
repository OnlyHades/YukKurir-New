package id.yukkurir.driver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.AuthRepo
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.Avatar
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.StatusPill
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukCard
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.YukTextField
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.ui.theme.BrandOrange
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.ui.theme.SuccessGreen
import id.yukkurir.core.util.friendlyMessage
import kotlinx.coroutines.launch
import java.util.Locale

/** Tab akun kurir: profil, rating, kendaraan, keluar. */
@Composable
fun DriverAccountTab(uid: String, profile: UserProfile, driver: DriverProfile) {
    val ctx = LocalContext.current
    var editingVehicle by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val displayName = driver.name.ifBlank { profile.name }.ifBlank { "Mitra" }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        YukTopBar("Akun", null)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            YukCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(displayName, size = 56.dp, color = BrandOrange)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(displayName, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(driver.phone.ifBlank { profile.phone }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(profile.email, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(driver.status.label, SuccessGreen)
                }
                Spacer(Modifier.height(12.dp))
                KeyValueRow(
                    "Rating",
                    "★ " + String.format(Locale.US, "%.2f", driver.rating) +
                        (if (driver.ratingCount > 0) " (${driver.ratingCount} penilaian)" else " (belum ada penilaian)"),
                )
            }

            YukCard {
                SectionTitle("Kendaraan")
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Motor", driver.vehicleBrand.ifBlank { "-" })
                KeyValueRow("Plat nomor", driver.vehiclePlate.ifBlank { "-" })
                KeyValueRow("Warna", driver.vehicleColor.ifBlank { "-" })
                Spacer(Modifier.height(8.dp))
                YukOutlinedButton("Ubah data kendaraan", onClick = { editingVehicle = true })
            }

            YukCard {
                SectionTitle("Tentang YUK KURIR Mitra")
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Versi", "1.0")
                KeyValueRow("Peta", "© OpenStreetMap")
                Spacer(Modifier.height(8.dp))
                InfoBanner(
                    "Aplikasi ini masih tahap prototipe. Saldo dompet dan top up adalah simulasi dan belum memakai uang sungguhan.",
                )
            }

            YukButton(
                text = "Keluar",
                onClick = { confirmLogout = true },
                loading = loggingOut,
                color = DangerRed,
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (editingVehicle) {
        EditVehicleDialog(uid = uid, driver = driver, onClose = { editingVehicle = false })
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Keluar dari akun?") },
            text = {
                Text(
                    if (driver.online) {
                        "Anda akan otomatis offline dan tidak lagi menerima orderan."
                    } else {
                        "Anda perlu masuk lagi untuk menerima orderan."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    loggingOut = true
                    scope.launch {
                        // Matikan layanan GPS dan tandai offline SEBELUM keluar (setelah keluar
                        // aturan Firestore tidak lagi mengizinkan penulisan).
                        DriverOnlineService.stop(ctx)
                        if (driver.online) DriverRepo.setOnline(uid, false, null)
                        AuthRepo.logout()
                    }
                }) { Text("Keluar", color = DangerRed) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun EditVehicleDialog(uid: String, driver: DriverProfile, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var brand by remember { mutableStateOf(driver.vehicleBrand) }
    var plate by remember { mutableStateOf(driver.vehiclePlate) }
    var color by remember { mutableStateOf(driver.vehicleColor) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Ubah data kendaraan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                YukTextField(brand, { brand = it }, "Merek & tipe motor")
                YukTextField(plate, { plate = it }, "Plat nomor")
                YukTextField(color, { color = it }, "Warna")
                error?.let { InfoBanner(it, color = DangerRed) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (brand.isBlank() || plate.trim().length < 3 || color.isBlank()) {
                        error = "Lengkapi merek, plat nomor, dan warna."
                    } else {
                        busy = true
                        error = null
                        scope.launch {
                            val r = DriverRepo.updateVehicle(uid, brand, plate, color)
                            busy = false
                            r.onSuccess { onClose() }.onFailure { error = it.friendlyMessage() }
                        }
                    }
                },
            ) { Text(if (busy) "Menyimpan…" else "Simpan") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onClose) { Text("Batal") }
        },
    )
}
