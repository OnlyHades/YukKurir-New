package id.yukkurir.driver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.ui.EmptyState
import id.yukkurir.core.ui.KeyValueRow
import id.yukkurir.core.ui.OrderSummaryCard
import id.yukkurir.core.ui.RatingStars
import id.yukkurir.core.ui.RouteStops
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.YukCard
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.ui.theme.BrandOrange
import id.yukkurir.core.ui.theme.SuccessGreen
import id.yukkurir.core.util.ID_LOCALE
import id.yukkurir.core.util.formatDateTime
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah
import id.yukkurir.core.util.startOfDaysAgo
import id.yukkurir.core.util.startOfToday
import java.text.SimpleDateFormat
import java.util.Date

private class DayBar(val label: String, val total: Long, val count: Int)

/** Ringkasan pendapatan: hari ini, 7 hari terakhir (grafik batang), dan daftar pesanan selesai. */
@Composable
fun EarningsTab(history: List<Order>) {
    val done = remember(history) {
        history.filter { it.status == OrderStatus.COMPLETED }.sortedByDescending { it.completedAt }
    }
    val bars = remember(done) {
        val fmt = SimpleDateFormat("EEE", ID_LOCALE)
        (6 downTo 0).map { ago ->
            val from = startOfDaysAgo(ago)
            val to = if (ago == 0) Long.MAX_VALUE else startOfDaysAgo(ago - 1)
            val day = done.filter { it.completedAt in from until to }
            DayBar(
                label = if (ago == 0) "Hari ini" else fmt.format(Date(from)),
                total = day.sumOf { it.driverEarning.toLong() },
                count = day.size,
            )
        }
    }
    val todayStart = remember(done) { startOfToday() }
    val today = done.filter { it.completedAt >= todayStart }
    val weekTotal = bars.sumOf { it.total }
    val weekCount = bars.sumOf { it.count }
    var detail by remember { mutableStateOf<Order?>(null) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        YukTopBar("Pendapatan", null)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            YukCard {
                Text("Pendapatan hari ini", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Text(
                    today.sumOf { it.driverEarning.toLong() }.rupiah(),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 30.sp,
                    color = SuccessGreen,
                )
                Text("${today.size} pesanan selesai", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            YukCard {
                SectionTitle("7 hari terakhir")
                Spacer(Modifier.height(12.dp))
                BarChart(bars)
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Total pekan ini", weekTotal.rupiah(), bold = true)
                KeyValueRow("Jumlah pesanan", "$weekCount")
                if (weekCount > 0) {
                    KeyValueRow("Rata-rata per pesanan", (weekTotal / weekCount).rupiah())
                }
            }

            SectionTitle("Riwayat pesanan")
            if (done.isEmpty()) {
                EmptyState(
                    emoji = "🧾",
                    title = "Belum ada pesanan selesai",
                    subtitle = "Pesanan yang sudah Anda antar akan tampil di sini.",
                )
            } else {
                done.take(50).forEach { o ->
                    OrderSummaryCard(order = o, onClick = { detail = o }, asDriver = true)
                }
            }
        }
    }

    detail?.let { o -> JobDetailDialog(o, onClose = { detail = null }) }
}

@Composable
private fun BarChart(bars: List<DayBar>) {
    val max = (bars.maxOfOrNull { it.total } ?: 0L).coerceAtLeast(1L)
    val chartHeight = 120.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEachIndexed { index, b ->
            val last = index == bars.lastIndex
            val fraction = if (b.total <= 0L) 0.02f else (b.total.toFloat() / max.toFloat()).coerceIn(0.04f, 1f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (b.total > 0L) compact(b.total) else "",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .height(chartHeight)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight(fraction)
                            .width(22.dp)
                            .background(
                                if (last) BrandOrange else MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
                            ),
                    )
                }
                Text(
                    b.label,
                    fontSize = 10.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/** 12500 -> "12,5rb", 1250000 -> "1,3jt" supaya muat di atas batang. */
private fun compact(v: Long): String = when {
    v >= 1_000_000L -> String.format(ID_LOCALE, "%.1fjt", v / 1_000_000.0)
    v >= 1_000L -> String.format(ID_LOCALE, "%.1frb", v / 1_000.0)
    else -> v.toString()
}

@Composable
private fun JobDetailDialog(order: Order, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(order.code) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RouteStops(
                    pickupTitle = order.pickup.name,
                    pickupSubtitle = order.pickup.address,
                    dropoffTitle = order.dropoff.name,
                    dropoffSubtitle = order.dropoff.address,
                )
                KeyValueRow("Selesai", formatDateTime(order.completedAt))
                KeyValueRow("Layanan", order.service.label)
                KeyValueRow("Pelanggan", order.customerName)
                KeyValueRow("Barang", order.itemNote.ifBlank { "-" })
                KeyValueRow("Jarak", order.distanceKm.kmText())
                KeyValueRow("Pembayaran", order.payment.label)
                KeyValueRow("Ongkos", order.fare.rupiah())
                KeyValueRow("Biaya layanan", "- " + order.platformFee.rupiah())
                KeyValueRow("Pendapatan bersih", order.driverEarning.rupiah(), bold = true, valueColor = SuccessGreen)
                if (order.payment == PaymentMethod.CASH) {
                    Text(
                        "Tunai: Anda menerima ongkos langsung dari penerima; biaya layanan dipotong dari dompet.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (order.rating > 0) {
                    Text("Penilaian pelanggan", fontWeight = FontWeight.SemiBold)
                    RatingStars(order.rating, size = 24)
                    if (order.ratingComment.isNotBlank()) Text("“" + order.ratingComment + "”")
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
    )
}
