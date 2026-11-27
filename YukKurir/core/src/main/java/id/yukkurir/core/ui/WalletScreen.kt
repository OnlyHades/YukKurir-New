package id.yukkurir.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.data.WalletRepo
import id.yukkurir.core.model.WalletTx
import id.yukkurir.core.ui.theme.DangerRed
import id.yukkurir.core.ui.theme.SuccessGreen
import id.yukkurir.core.util.formatDateTime
import id.yukkurir.core.util.friendlyMessage
import id.yukkurir.core.util.rupiah
import id.yukkurir.core.util.rupiahSigned
import kotlinx.coroutines.launch

private enum class WalletAction { TOPUP, WITHDRAW }

/**
 * Layar dompet YukPay: saldo, top up (simulasi), tarik saldo (kurir), dan riwayat mutasi.
 * Letakkan di dalam layout yang sudah punya top bar sendiri, atau pasang [onBack] untuk top bar bawaan.
 */
@Composable
fun WalletScreen(
    uid: String,
    isDriver: Boolean,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val balance by WalletRepo.balanceFlow(uid).collectAsState(initial = 0L)
    val txs by WalletRepo.transactionsFlow(uid).collectAsState(initial = emptyList())
    var action by remember { mutableStateOf<WalletAction?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (onBack != null) YukTopBar("Dompet YukPay", onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, Color(0xFF075A56))),
                            RoundedCornerShape(20.dp),
                        )
                        .padding(20.dp),
                ) {
                    Text("Saldo YukPay", color = Color.White.copy(alpha = 0.85f))
                    Text(
                        balance.rupiah(),
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { action = WalletAction.TOPUP }) {
                            Text("＋ Top up", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        if (isDriver) {
                            TextButton(onClick = { action = WalletAction.WITHDRAW }) {
                                Text("↓ Tarik saldo", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item {
                InfoBanner(
                    if (isDriver) {
                        "Top up dan penarikan di sini masih SIMULASI (belum ada uang sungguhan). " +
                            "Order tunai memotong biaya layanan 20% dari saldo ini, jadi pastikan saldo cukup."
                    } else {
                        "Top up di sini masih SIMULASI (belum ada uang sungguhan). " +
                            "Saldo dipakai untuk membayar pesanan dengan metode YukPay."
                    },
                )
            }
            message?.let { msg ->
                item { InfoBanner(msg, color = DangerRed) }
            }
            item { SectionTitle("Riwayat transaksi") }
            if (txs.isEmpty()) {
                item {
                    EmptyState("🧾", "Belum ada transaksi", "Mutasi saldo Anda akan muncul di sini.")
                }
            } else {
                items(txs, key = { it.id }) { tx -> TxRow(tx) }
            }
        }
    }

    action?.let { current ->
        AmountDialog(
            title = if (current == WalletAction.TOPUP) "Top up saldo (simulasi)" else "Tarik saldo (simulasi)",
            confirmText = if (current == WalletAction.TOPUP) "Top up" else "Tarik",
            onDismiss = { action = null },
            onConfirm = { amount ->
                message = null
                if (current == WalletAction.TOPUP) {
                    WalletRepo.topUp(uid, amount)
                } else {
                    WalletRepo.withdraw(uid, amount)
                }
            },
        )
    }
}

@Composable
private fun TxRow(tx: WalletTx) {
    YukCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tx.type.label, fontWeight = FontWeight.SemiBold)
                if (tx.note.isNotBlank()) {
                    Text(tx.note, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    formatDateTime(tx.createdAt),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                tx.amount.rupiahSigned(),
                fontWeight = FontWeight.Bold,
                color = if (tx.amount >= 0) SuccessGreen else DangerRed,
            )
        }
    }
}

@Composable
private fun AmountDialog(
    title: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: suspend (amount: Long) -> Result<Unit>,
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val presets = listOf(20_000L, 50_000L, 100_000L, 200_000L)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.take(2).forEach { p ->
                        FilterChip(
                            selected = text == p.toString(),
                            onClick = { text = p.toString() },
                            label = { Text(p.rupiah()) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.drop(2).forEach { p ->
                        FilterChip(
                            selected = text == p.toString(),
                            onClick = { text = p.toString() },
                            label = { Text(p.rupiah()) },
                        )
                    }
                }
                YukTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() }.take(9) },
                    label = "Nominal (Rp)",
                    keyboardType = KeyboardType.Number,
                    error = error,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    val amount = text.toLongOrNull() ?: 0L
                    if (amount < 1000) {
                        error = "Minimal Rp 1.000."
                    } else {
                        error = null
                        busy = true
                        scope.launch {
                            onConfirm(amount)
                                .onSuccess {
                                    busy = false
                                    onDismiss()
                                }
                                .onFailure {
                                    busy = false
                                    error = it.friendlyMessage()
                                }
                        }
                    }
                },
            ) { Text(if (busy) "Memproses…" else confirmText) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Batal") }
        },
    )
}
