package id.yukkurir.core.data

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import id.yukkurir.core.model.TxType
import id.yukkurir.core.model.WalletTx
import id.yukkurir.core.util.YukException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Dompet "YukPay". Top up di sini masih SIMULASI (tidak ada uang sungguhan).
 * Untuk produksi, sambungkan top up ke payment gateway (Midtrans/Xendit) lewat server.
 */
object WalletRepo {

    internal fun walletDoc(uid: String): DocumentReference =
        Fb.db.collection("wallets").document(uid)

    fun balanceFlow(uid: String): Flow<Long> =
        walletDoc(uid).snapshotFlow().map { it.getLong("balance") ?: 0L }

    fun transactionsFlow(uid: String): Flow<List<WalletTx>> =
        walletDoc(uid).collection("transactions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .snapshotFlow()
            .map { qs -> qs.documents.mapNotNull { it.toWalletTx() } }

    /** Top up simulasi. */
    suspend fun topUp(uid: String, amount: Long): Result<Unit> = runCatching {
        if (amount < 1000) throw YukException("Minimal top up Rp 1.000.")
        val ref = walletDoc(uid)
        Fb.db.runTransaction { tx ->
            val bal = tx.get(ref).getLong("balance") ?: 0L
            tx.set(
                ref,
                mapOf("balance" to bal + amount, "updatedAt" to System.currentTimeMillis()),
                SetOptions.merge(),
            )
            tx.set(
                ref.collection("transactions").document(),
                txMap(TxType.TOPUP, amount, "", "Top up simulasi"),
            )
            null
        }.await()
        Unit
    }

    /** Penarikan saldo simulasi (untuk kurir). */
    suspend fun withdraw(uid: String, amount: Long): Result<Unit> = runCatching {
        if (amount < 1000) throw YukException("Minimal penarikan Rp 1.000.")
        val ref = walletDoc(uid)
        Fb.db.runTransaction { tx ->
            val bal = tx.get(ref).getLong("balance") ?: 0L
            if (bal < amount) throw YukException("Saldo tidak cukup.")
            tx.set(
                ref,
                mapOf("balance" to bal - amount, "updatedAt" to System.currentTimeMillis()),
                SetOptions.merge(),
            )
            tx.set(
                ref.collection("transactions").document(),
                txMap(TxType.WITHDRAW, -amount, "", "Penarikan saldo simulasi"),
            )
            null
        }.await()
        Unit
    }
}
