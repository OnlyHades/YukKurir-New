package id.yukkurir.core.util

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val ID_LOCALE: Locale = Locale.forLanguageTag("id-ID")

/** Kesalahan yang pesannya sudah siap ditampilkan ke pengguna. */
class YukException(message: String) : Exception(message)

fun Long.rupiah(): String = "Rp " + NumberFormat.getInstance(ID_LOCALE).format(this)

fun Int.rupiah(): String = this.toLong().rupiah()

/** Rupiah dengan tanda +/-, untuk mutasi dompet. */
fun Long.rupiahSigned(): String = (if (this >= 0) "+ " else "- ") + kotlin.math.abs(this).rupiah()

fun Double.kmText(): String = String.format(ID_LOCALE, "%.1f km", this)

fun formatDateTime(ms: Long): String =
    if (ms <= 0L) "-" else SimpleDateFormat("d MMM yyyy, HH:mm", ID_LOCALE).format(Date(ms))

fun formatTime(ms: Long): String =
    if (ms <= 0L) "-" else SimpleDateFormat("HH:mm", ID_LOCALE).format(Date(ms))

fun startOfToday(): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun startOfDaysAgo(days: Int): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = startOfToday()
    c.add(Calendar.DAY_OF_YEAR, -days)
    return c.timeInMillis
}

fun String.initial(): String = trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

/** Ubah error teknis (Firebase, jaringan) menjadi kalimat Indonesia yang mudah dipahami. */
fun Throwable.friendlyMessage(): String {
    var t: Throwable? = this
    var depth = 0
    while (t != null && depth < 8) {
        if (t is YukException) return t.message ?: "Terjadi kesalahan."
        t = t.cause
        depth++
    }
    return when (this) {
        is FirebaseAuthInvalidCredentialsException -> "Email atau kata sandi salah."
        is FirebaseAuthInvalidUserException -> "Akun tidak ditemukan atau sudah dinonaktifkan."
        is FirebaseAuthUserCollisionException -> "Email ini sudah terdaftar. Silakan masuk."
        is FirebaseAuthWeakPasswordException -> "Kata sandi terlalu lemah. Gunakan minimal 6 karakter."
        is FirebaseTooManyRequestsException -> "Terlalu banyak percobaan. Coba lagi beberapa menit lagi."
        is FirebaseNetworkException, is IOException -> "Tidak ada koneksi internet. Periksa sinyal Anda."
        is FirebaseFirestoreException -> when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Akses ditolak server. Pastikan aturan Firestore (firestore.rules) sudah dipasang."
            FirebaseFirestoreException.Code.UNAVAILABLE -> "Server tidak bisa dihubungi. Periksa koneksi internet."
            else -> "Gagal memproses data (${code.name.lowercase()})."
        }
        else -> message?.takeIf { it.isNotBlank() } ?: "Terjadi kesalahan. Coba lagi."
    }
}
