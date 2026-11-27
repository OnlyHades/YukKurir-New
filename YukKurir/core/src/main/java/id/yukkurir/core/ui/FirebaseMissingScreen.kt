package id.yukkurir.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Ditampilkan jika APK dibuat tanpa google-services.json. Berisi langkah setup Firebase. */
@Composable
fun FirebaseMissingScreen(appName: String) {
    val pkg = LocalContext.current.packageName
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text("🔧", fontSize = 48.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "Firebase belum dipasang",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "$appName memerlukan Firebase untuk login, data pesanan, dan posisi kurir. " +
                "APK ini dibuat tanpa file konfigurasi Firebase.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        YukCard {
            SectionTitle("Cara memasang")
            Spacer(Modifier.height(8.dp))
            val steps = listOf(
                "1. Buka console.firebase.google.com, buat project baru (gratis).",
                "2. Tambahkan dua aplikasi Android ke project itu dengan nama paket: id.yukkurir.customer dan id.yukkurir.driver.",
                "3. Unduh google-services.json, lalu salin file yang sama ke folder customer/ dan driver/ di repository.",
                "4. Di Firebase: Authentication, aktifkan metode Email/Password.",
                "5. Di Firebase: Firestore Database, buat database, lalu tempel isi file firestore.rules ke tab Rules dan klik Publish.",
                "6. Build ulang APK (GitHub Actions atau Android Studio).",
            )
            steps.forEach {
                Text(it, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Nama paket aplikasi ini: $pkg",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Panduan lengkap ada di docs/SETUP_FIREBASE.md pada repository.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
