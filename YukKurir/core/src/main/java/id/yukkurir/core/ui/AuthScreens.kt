package id.yukkurir.core.ui

import android.util.Patterns
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.AuthRepo
import id.yukkurir.core.model.Role
import id.yukkurir.core.util.friendlyMessage
import kotlinx.coroutines.launch

private enum class AuthMode { LOGIN, REGISTER, RESET }

/**
 * Layar masuk / daftar / lupa kata sandi yang dipakai kedua aplikasi.
 * Setelah berhasil, status login berubah otomatis dan aplikasi induk berganti layar sendiri.
 */
@Composable
fun AuthFlow(
    role: Role,
    appTitle: String,
    tagline: String,
    emoji: String,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(AuthMode.LOGIN) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var password2 by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    fun validate(): String? {
        if (mode == AuthMode.REGISTER) {
            if (name.trim().length < 3) return "Nama lengkap minimal 3 huruf."
            val digits = phone.filter { it.isDigit() }
            if (digits.length < 9 || digits.length > 15) return "Nomor HP tidak valid."
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) return "Format email tidak valid."
        if (mode != AuthMode.RESET) {
            if (password.length < 6) return "Kata sandi minimal 6 karakter."
            if (mode == AuthMode.REGISTER && password != password2) return "Konfirmasi kata sandi tidak sama."
        }
        return null
    }

    fun submit() {
        error = null
        info = null
        val problem = validate()
        if (problem != null) {
            error = problem
            return
        }
        scope.launch {
            loading = true
            when (mode) {
                AuthMode.LOGIN -> AuthRepo.login(email, password, role)
                    .onFailure { error = it.friendlyMessage() }
                AuthMode.REGISTER -> AuthRepo.register(name, phone, email, password, role)
                    .onFailure { error = it.friendlyMessage() }
                AuthMode.RESET -> AuthRepo.sendPasswordReset(email)
                    .onSuccess { info = "Tautan reset kata sandi sudah dikirim ke email Anda." }
                    .onFailure { error = it.friendlyMessage() }
            }
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .imePadding(),
    ) {
        // Kepala bergradasi
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.82f))),
                    RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
                )
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(emoji, fontSize = 56.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    appTitle,
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    tagline,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                when (mode) {
                    AuthMode.LOGIN -> "Masuk ke akun Anda"
                    AuthMode.REGISTER -> "Buat akun baru"
                    AuthMode.RESET -> "Lupa kata sandi"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            if (mode == AuthMode.REGISTER) {
                YukTextField(name, { name = it }, "Nama lengkap")
                YukTextField(phone, { phone = it }, "Nomor HP", keyboardType = KeyboardType.Phone)
            }
            YukTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
            if (mode != AuthMode.RESET) {
                YukTextField(
                    password,
                    { password = it },
                    "Kata sandi",
                    password = true,
                    imeAction = if (mode == AuthMode.REGISTER) ImeAction.Next else ImeAction.Done,
                )
            }
            if (mode == AuthMode.REGISTER) {
                YukTextField(
                    password2,
                    { password2 = it },
                    "Ulangi kata sandi",
                    password = true,
                    imeAction = ImeAction.Done,
                )
            }

            error?.let { InfoBanner(it, color = MaterialTheme.colorScheme.error) }
            info?.let { InfoBanner(it, color = Color(0xFF2E9E5B)) }

            YukButton(
                text = when (mode) {
                    AuthMode.LOGIN -> "Masuk"
                    AuthMode.REGISTER -> "Daftar"
                    AuthMode.RESET -> "Kirim tautan reset"
                },
                onClick = { submit() },
                loading = loading,
                color = accent,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (mode) {
                    AuthMode.LOGIN -> {
                        TextButton(onClick = { mode = AuthMode.REGISTER; error = null; info = null }) {
                            Text("Belum punya akun? Daftar")
                        }
                    }
                    AuthMode.REGISTER, AuthMode.RESET -> {
                        TextButton(onClick = { mode = AuthMode.LOGIN; error = null; info = null }) {
                            Text("Sudah punya akun? Masuk")
                        }
                    }
                }
            }
            if (mode == AuthMode.LOGIN) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { mode = AuthMode.RESET; error = null; info = null }) {
                        Text("Lupa kata sandi?")
                    }
                }
            }
        }
    }
}
