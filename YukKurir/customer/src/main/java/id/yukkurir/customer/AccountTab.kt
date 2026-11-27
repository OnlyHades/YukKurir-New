package id.yukkurir.customer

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.AuthRepo
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.ui.Avatar
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukCard
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.YukTextField
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.util.friendlyMessage
import kotlinx.coroutines.launch

/** Tab akun: profil, ubah data, tentang aplikasi, keluar. */
@Composable
fun AccountTab(uid: String, profile: UserProfile) {
    var editing by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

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
                    Avatar(profile.name.ifBlank { "?" }, size = 56.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.name.ifBlank { "Pelanggan" }, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(profile.phone, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(profile.email, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                YukOutlinedButton("Ubah profil", onClick = { editing = true })
            }

            YukCard {
                SectionTitle("Tentang YUK KURIR")
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Versi", "1.0")
                KeyValueRow("Peta", "© OpenStreetMap")
                Spacer(Modifier.height(8.dp))
                InfoBanner(
                    "Aplikasi ini masih tahap prototipe. Top up YukPay adalah simulasi dan belum memakai uang sungguhan.",
                )
            }

            YukButton(
                text = "Keluar",
                onClick = { confirmLogout = true },
                color = DangerRed,
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (editing) {
        EditProfileDialog(uid = uid, profile = profile, onClose = { editing = false })
    }
    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Keluar dari akun?") },
            text = { Text("Anda perlu masuk lagi untuk memesan kurir.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    AuthRepo.logout()
                }) { Text("Keluar", color = DangerRed) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun EditProfileDialog(uid: String, profile: UserProfile, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var phone by remember { mutableStateOf(profile.phone) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Ubah profil") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                YukTextField(name, { name = it }, "Nama lengkap")
                YukTextField(phone, { phone = it }, "Nomor HP", keyboardType = KeyboardType.Phone)
                error?.let { InfoBanner(it, color = DangerRed) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (name.trim().length < 3) {
                        error = "Nama lengkap minimal 3 huruf."
                    } else if (phone.filter { it.isDigit() }.length < 9) {
                        error = "Nomor HP tidak valid."
                    } else {
                        busy = true
                        error = null
                        scope.launch {
                            val r = AuthRepo.updateProfile(uid, name, phone)
                            busy = false
                            r.onSuccess { onClose() }.onFailure { error = it.friendlyMessage() }
                        }
                    }
                },
            ) { Text(if (busy) "Menyimpan…" else "Simpan") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Batal") } },
    )
}
