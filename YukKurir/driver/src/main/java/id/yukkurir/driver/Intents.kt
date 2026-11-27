package id.yukkurir.driver

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.Locale

/** Izin notifikasi hanya diwajibkan mulai Android 13 (API 33). */
internal fun hasNotificationPermission(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/** Buka aplikasi navigasi (Google Maps atau aplikasi peta lain) menuju koordinat. */
internal fun openNavigation(ctx: Context, lat: Double, lon: Double, label: String) {
    val coords = String.format(Locale.US, "%.6f,%.6f", lat, lon)
    val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$coords&mode=d"))
    try {
        ctx.startActivity(navIntent)
        return
    } catch (e: Exception) {
        // lanjut ke cadangan
    }
    val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$coords?q=$coords(" + Uri.encode(label) + ")"))
    try {
        ctx.startActivity(geoIntent)
    } catch (e: Exception) {
        Toast.makeText(ctx, "Tidak ada aplikasi peta di HP ini.", Toast.LENGTH_SHORT).show()
    }
}

/** Buka aplikasi telepon dengan nomor terisi (pengguna menekan tombol panggil sendiri). */
internal fun dialPhone(ctx: Context, phone: String) {
    val number = phone.filter { it.isDigit() || it == '+' }
    if (number.isEmpty()) {
        Toast.makeText(ctx, "Nomor telepon tidak tersedia.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (e: Exception) {
        Toast.makeText(ctx, "Tidak bisa membuka aplikasi telepon.", Toast.LENGTH_SHORT).show()
    }
}
