package id.yukkurir.customer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.Place
import id.yukkurir.core.model.ServiceType
import java.util.Locale

/** Langkah layar penuh yang tampil di atas tab: cari alamat, lalu konfirmasi pesanan. */
enum class FlowStep { NONE, SEARCH_DROPOFF, SEARCH_PICKUP, CONFIRM }

/** Pilihan pelanggan yang dibawa antar layar selama proses memesan. */
class OrderFlowState {
    var service by mutableStateOf(ServiceType.BOX)
    var pickup by mutableStateOf<Place?>(null)
    var dropoff by mutableStateOf<Place?>(null)
    var pickupChosenByUser by mutableStateOf(false)
}

fun firstName(name: String): String = name.trim().substringBefore(" ").ifBlank { "Sobat" }

fun fallbackPlace(pos: GeoPt, name: String = "Lokasi saya"): Place =
    Place(
        name = name,
        address = String.format(Locale.US, "%.5f, %.5f", pos.lat, pos.lon),
        lat = pos.lat,
        lon = pos.lon,
    )

/** Tujuan terakhir yang unik dari riwayat pesanan (terbaru lebih dulu). */
fun List<Order>.recentDestinations(limit: Int): List<Place> =
    map { it.dropoff }
        .distinctBy { String.format(Locale.US, "%.4f,%.4f", it.lat, it.lon) }
        .take(limit)

fun callNumber(ctx: Context, number: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    } catch (e: Exception) {
        Toast.makeText(ctx, "Tidak bisa membuka aplikasi telepon.", Toast.LENGTH_SHORT).show()
    }
}

/** Kartu pilihan (layanan, ukuran, metode bayar) dengan penanda terpilih. */
@Composable
fun ChoiceCard(
    selected: Boolean,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    Column(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold)
        if (subtitle != null) {
            Text(
                subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
