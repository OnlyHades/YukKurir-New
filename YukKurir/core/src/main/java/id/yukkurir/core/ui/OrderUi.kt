package id.yukkurir.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.ServiceType
import id.yukkurir.core.ui.theme.SuccessGreen
import id.yukkurir.core.util.formatDateTime
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah

/** Ikon layanan (emoji dalam kotak bulat). */
@Composable
fun ServiceBadge(service: ServiceType, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(44.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(service.emoji, fontSize = 22.sp)
    }
}

/**
 * Kartu ringkas satu pesanan untuk daftar riwayat.
 * Jika [asDriver] true, nominal yang ditampilkan adalah pendapatan kurir (bukan tarif pelanggan).
 */
@Composable
fun OrderSummaryCard(
    order: Order,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    asDriver: Boolean = false,
) {
    YukCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ServiceBadge(order.service)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(order.service.label, fontWeight = FontWeight.Bold)
                Text(
                    formatDateTime(if (order.completedAt > 0) order.completedAt else order.createdAt) + " • " + order.code,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OrderStatusPill(order.status)
        }
        Spacer(Modifier.height(12.dp))
        RouteStops(
            pickupTitle = order.pickup.name,
            pickupSubtitle = order.pickup.address,
            dropoffTitle = order.dropoff.name,
            dropoffSubtitle = order.dropoff.address,
        )
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val completed = order.status == OrderStatus.COMPLETED
            if (asDriver) {
                Text(
                    if (completed) "+ " + order.driverEarning.rupiah() else order.fare.rupiah(),
                    fontWeight = FontWeight.Bold,
                    color = if (completed) SuccessGreen else MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Text(order.fare.rupiah(), fontWeight = FontWeight.Bold)
            }
            Text(
                order.distanceKm.kmText() + if (order.rating > 0) "  •  " + "★".repeat(order.rating) else "",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
