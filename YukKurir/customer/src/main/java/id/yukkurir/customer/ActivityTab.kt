package id.yukkurir.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.ui.EmptyState
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.OrderStatusPill
import id.yukkurir.core.ui.OrderSummaryCard
import id.yukkurir.core.ui.RouteStops
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.util.formatDateTime
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah

/** Tab riwayat pesanan pelanggan. */
@Composable
fun ActivityTab(history: List<Order>) {
    var selected by remember { mutableStateOf<Order?>(null) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        YukTopBar("Aktivitas", null)
        if (history.isEmpty()) {
            EmptyState(
                emoji = "🧾",
                title = "Belum ada pesanan",
                subtitle = "Yuk, kirim barang atau pesan makanan pertamamu. Riwayat pesanan akan muncul di sini.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(history, key = { it.id }) { order ->
                    OrderSummaryCard(order = order, onClick = { selected = order })
                }
            }
        }
    }

    selected?.let { order ->
        OrderDetailDialog(order = order, onClose = { selected = null })
    }
}

@Composable
private fun OrderDetailDialog(order: Order, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Detail ${order.code}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OrderStatusPill(order.status)
                RouteStops(
                    pickupTitle = order.pickup.name,
                    pickupSubtitle = order.pickup.address,
                    dropoffTitle = order.dropoff.name,
                    dropoffSubtitle = order.dropoff.address,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow("Layanan", order.service.label)
                KeyValueRow("Barang", order.itemNote.ifBlank { "-" })
                if (order.service == id.yukkurir.core.model.ServiceType.BOX) {
                    KeyValueRow("Ukuran", order.size.label)
                    KeyValueRow("Berat", String.format(java.util.Locale.US, "%.1f kg", order.weightKg))
                }
                KeyValueRow("Jarak", order.distanceKm.kmText())
                KeyValueRow("Dibuat", formatDateTime(order.createdAt))
                if (order.completedAt > 0) KeyValueRow("Selesai", formatDateTime(order.completedAt))
                KeyValueRow("Pembayaran", order.payment.label)
                KeyValueRow("Total", order.fare.rupiah(), bold = true)
                if (!order.driverId.isNullOrBlank() && order.driverName.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueRow("Kurir", order.driverName)
                    if (order.driverPlate.isNotBlank()) KeyValueRow("Plat", order.driverPlate)
                }
                if (order.rating > 0) {
                    KeyValueRow("Penilaian", "★".repeat(order.rating))
                    if (order.ratingComment.isNotBlank()) {
                        Text(order.ratingComment, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (order.status == OrderStatus.CANCELLED || order.status == OrderStatus.NO_DRIVER) {
                    if (order.cancelReason.isNotBlank()) KeyValueRow("Alasan", order.cancelReason)
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
    )
}
