package id.yukkurir.driver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.AuthRepo
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.DriverStatus
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.PhotoPickerField
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukTextField
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.ui.theme.BrandOrange
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.util.friendlyMessage
import kotlinx.coroutines.launch

/**
 * Foto dokumen disimpan di sini (bukan di rememberSaveable, karena terlalu besar untuk Bundle)
 * supaya tidak hilang saat layar diputar.
 */
private object PhotoDraft {
    val photos = mutableStateMapOf<String, String>()
}

private const val MAX_TOTAL_PHOTO_CHARS = 800_000

/** Formulir pendaftaran mitra kurir: data diri, kendaraan, dan foto dokumen. */
@Composable
fun OnboardingScreen(uid: String, profile: UserProfile, existing: DriverProfile?) {
    var name by rememberSaveable { mutableStateOf(existing?.name?.ifBlank { profile.name } ?: profile.name) }
    var phone by rememberSaveable { mutableStateOf(existing?.phone?.ifBlank { profile.phone } ?: profile.phone) }
    var brand by rememberSaveable { mutableStateOf(existing?.vehicleBrand ?: "") }
    var plate by rememberSaveable { mutableStateOf(existing?.vehiclePlate ?: "") }
    var color by rememberSaveable { mutableStateOf(existing?.vehicleColor ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val photos = PhotoDraft.photos

    fun validate(): String? {
        if (name.trim().length < 3) return "Nama lengkap minimal 3 huruf."
        if (phone.filter { it.isDigit() }.length < 9) return "Nomor HP tidak valid."
        if (brand.isBlank()) return "Isi merek dan tipe motor."
        if (plate.trim().length < 3) return "Isi plat nomor kendaraan."
        if (color.isBlank()) return "Isi warna kendaraan."
        val missing = listOf("ktp", "sim", "vehicle", "selfie").filter { photos[it].isNullOrEmpty() }
        if (missing.isNotEmpty()) return "Lengkapi keempat foto dokumen dulu."
        if (photos.values.sumOf { it.length } > MAX_TOTAL_PHOTO_CHARS) {
            return "Ukuran foto terlalu besar. Ganti beberapa foto dengan yang lebih kecil."
        }
        return null
    }

    fun submit() {
        error = null
        val problem = validate()
        if (problem != null) {
            error = problem
            return
        }
        busy = true
        val snapshot = HashMap<String, String>(photos)
        // Pakai cakupan aplikasi: layar ini akan berganti begitu status menjadi "pending".
        driverAppScope.launch {
            val r = DriverRepo.submitRegistration(
                uid = uid,
                name = name,
                phone = phone,
                vehicleBrand = brand,
                vehiclePlate = plate,
                vehicleColor = color,
                docs = snapshot,
            )
            if (r.isSuccess) {
                DriverRepo.autoApproveIfEnabled(uid)
                photos.clear()
            } else {
                error = r.exceptionOrNull()?.friendlyMessage() ?: "Gagal mengirim data. Coba lagi."
            }
            busy = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        YukTopBar(
            title = "Daftar jadi mitra kurir",
            onBack = null,
            actions = {
                TextButton(onClick = { AuthRepo.logout() }) { Text("Keluar") }
            },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (existing != null && existing.status == DriverStatus.REJECTED) {
                InfoBanner(
                    "Pendaftaran sebelumnya ditolak" +
                        (if (existing.rejectReason.isNotBlank()) ": ${existing.rejectReason}" else ".") +
                        " Perbaiki data lalu kirim ulang.",
                    color = DangerRed,
                )
            } else {
                Text(
                    "Lengkapi data berikut. Setelah dikirim, tim kami memverifikasi sebelum Anda bisa menerima orderan.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Data diri")
            YukTextField(name, { name = it }, "Nama lengkap sesuai KTP")
            YukTextField(phone, { phone = it }, "Nomor HP", keyboardType = KeyboardType.Phone)

            SectionTitle("Kendaraan")
            YukTextField(brand, { brand = it }, "Merek & tipe motor", placeholder = "mis. Honda Beat")
            YukTextField(plate, { plate = it }, "Plat nomor", placeholder = "mis. DD 1234 AB")
            YukTextField(color, { color = it }, "Warna")

            SectionTitle("Dokumen")
            PhotoPickerField(
                label = "Foto KTP",
                hint = "Pastikan tulisan terbaca jelas.",
                base64 = photos["ktp"],
                onPicked = { photos["ktp"] = it },
            )
            PhotoPickerField(
                label = "Foto SIM C",
                hint = "SIM yang masih berlaku.",
                base64 = photos["sim"],
                onPicked = { photos["sim"] = it },
            )
            PhotoPickerField(
                label = "Foto kendaraan",
                hint = "Tampak depan, plat nomor terlihat.",
                base64 = photos["vehicle"],
                onPicked = { photos["vehicle"] = it },
            )
            PhotoPickerField(
                label = "Foto selfie",
                hint = "Wajah terlihat jelas, tanpa masker atau kacamata hitam.",
                base64 = photos["selfie"],
                onPicked = { photos["selfie"] = it },
            )
            Text(
                "Foto dokumen hanya dipakai untuk verifikasi dan hanya bisa dilihat oleh Anda dan admin.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            error?.let { InfoBanner(it, color = DangerRed) }
            YukButton(
                text = "Kirim pendaftaran",
                onClick = { submit() },
                loading = busy,
                color = BrandOrange,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
