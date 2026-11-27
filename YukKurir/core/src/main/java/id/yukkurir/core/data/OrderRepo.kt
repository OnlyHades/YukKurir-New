package id.yukkurir.core.data

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.Fare
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderDraft
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.model.TxType
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.util.YukException
import id.yukkurir.core.util.rupiah
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Semua operasi pesanan.
 *
 * Alur: pelanggan membuat order (status "searching") -> order disiarkan ke semua kurir online di
 * sekitar titik jemput -> kurir pertama yang menerima mendapat order (transaksi atomik) ->
 * accepted -> arrived -> delivering -> completed.
 *
 * CATATAN KEAMANAN: untuk prototipe ini logika saldo dan status dijalankan di aplikasi.
 * Untuk produksi, pindahkan ke Cloud Functions / backend agar tidak bisa dimanipulasi dari HP.
 */
object OrderRepo {

    /** Order yang tidak diterima siapa pun selama ini dianggap "kurir tidak ditemukan". */
    const val SEARCH_TIMEOUT_MS = 120_000L

    /** Kurir hanya ditawari order dengan titik jemput dalam radius ini dari posisinya. */
    const val OFFER_RADIUS_KM = 8.0

    private val col: CollectionReference get() = Fb.db.collection("orders")

    // ------------------------------------------------------------------ aliran data

    fun orderFlow(id: String): Flow<Order?> =
        col.document(id).snapshotFlow().map { it.toOrder() }

    /**
     * Pesanan pelanggan yang masih tampil di layar (sedang berjalan, atau baru selesai/gagal dan
     * belum ditutup pelanggan). Maksimal satu, diambil yang terbaru.
     */
    fun customerLiveFlow(uid: String): Flow<Order?> =
        col.whereEqualTo("customerId", uid)
            .whereEqualTo("live", true)
            .snapshotFlow()
            .map { qs -> qs.documents.mapNotNull { it.toOrder() }.maxByOrNull { it.createdAt } }

    /** Riwayat pesanan pelanggan, terbaru di atas (diurutkan di aplikasi). */
    fun customerHistoryFlow(uid: String): Flow<List<Order>> =
        col.whereEqualTo("customerId", uid)
            .snapshotFlow()
            .map { qs -> qs.documents.mapNotNull { it.toOrder() }.sortedByDescending { it.createdAt } }

    /** Pesanan yang sedang dikerjakan kurir (diterima tapi belum selesai). */
    fun driverActiveFlow(uid: String): Flow<Order?> =
        col.whereEqualTo("driverId", uid)
            .whereEqualTo("active", true)
            .snapshotFlow()
            .map { qs -> qs.documents.mapNotNull { it.toOrder() }.maxByOrNull { it.acceptedAt } }

    /** Riwayat pesanan kurir, terbaru di atas. */
    fun driverHistoryFlow(uid: String): Flow<List<Order>> =
        col.whereEqualTo("driverId", uid)
            .snapshotFlow()
            .map { qs ->
                qs.documents.mapNotNull { it.toOrder() }
                    .sortedByDescending { if (it.completedAt > 0) it.completedAt else it.createdAt }
            }

    /** Semua order yang sedang mencari kurir. Kurir menyaring sendiri berdasarkan jarak dan waktu. */
    fun searchingFlow(): Flow<List<Order>> =
        col.whereEqualTo("status", "searching")
            .snapshotFlow()
            .map { qs -> qs.documents.mapNotNull { it.toOrder() } }

    // ------------------------------------------------------------------ sisi pelanggan

    /** Buat pesanan. Untuk pembayaran YukPay, saldo langsung dipotong dalam satu transaksi. */
    suspend fun create(draft: OrderDraft, customer: UserProfile): Result<String> = runCatching {
        val ref = col.document()
        val now = System.currentTimeMillis()
        val data = HashMap<String, Any>()
        data["customerId"] = customer.uid
        data["customerName"] = customer.name
        data["customerPhone"] = customer.phone
        data["service"] = draft.service.key
        data["pickup"] = draft.pickup.toMap()
        data["dropoff"] = draft.dropoff.toMap()
        data["itemNote"] = draft.itemNote
        data["weightKg"] = draft.weightKg
        data["size"] = draft.size.key
        data["payment"] = draft.payment.key
        data["distanceKm"] = draft.distanceKm
        data["durationMin"] = draft.durationMin
        data["fare"] = draft.fare
        data["status"] = OrderStatus.SEARCHING.key
        data["active"] = true
        data["live"] = true
        data["settled"] = false
        data["rating"] = 0
        data["createdAt"] = now
        data["searchStartedAt"] = now
        data["updatedAt"] = now

        if (draft.payment == PaymentMethod.WALLET) {
            val wallet = WalletRepo.walletDoc(customer.uid)
            Fb.db.runTransaction { tx ->
                val bal = tx.get(wallet).getLong("balance") ?: 0L
                if (bal < draft.fare) {
                    throw YukException("Saldo YukPay tidak cukup. Top up dulu atau pilih bayar tunai.")
                }
                tx.set(
                    wallet,
                    mapOf("balance" to bal - draft.fare, "updatedAt" to now),
                    SetOptions.merge(),
                )
                tx.set(
                    wallet.collection("transactions").document(),
                    txMap(TxType.PAYMENT, -draft.fare.toLong(), ref.id, "Pembayaran pesanan YK-" + ref.id.take(6).uppercase()),
                )
                tx.set(ref, data)
                null
            }.await()
        } else {
            ref.set(data).await()
        }
        ref.id
    }

    /** Batalkan pesanan (hanya sebelum barang diambil). Saldo YukPay dikembalikan penuh. */
    suspend fun cancelByCustomer(orderId: String): Result<Unit> =
        finishWithoutDelivery(orderId, OrderStatus.CANCELLED, "Dibatalkan pelanggan", keepLive = false)

    /** Tidak ada kurir yang menerima. Dipanggil aplikasi pelanggan saat waktu mencari habis. */
    suspend fun markNoDriver(orderId: String): Result<Unit> =
        finishWithoutDelivery(orderId, OrderStatus.NO_DRIVER, "Tidak ada kurir yang menerima", keepLive = true)

    private suspend fun finishWithoutDelivery(
        orderId: String,
        target: OrderStatus,
        reason: String,
        keepLive: Boolean,
    ): Result<Unit> = runCatching {
        val ref = col.document(orderId)
        Fb.db.runTransaction { tx ->
            val order = tx.get(ref).toOrder() ?: return@runTransaction null
            val allowed = when (target) {
                OrderStatus.CANCELLED ->
                    order.status == OrderStatus.SEARCHING ||
                        order.status == OrderStatus.ACCEPTED ||
                        order.status == OrderStatus.ARRIVED
                OrderStatus.NO_DRIVER -> order.status == OrderStatus.SEARCHING
                else -> false
            }
            if (!allowed) {
                if (target == OrderStatus.CANCELLED && order.status == OrderStatus.DELIVERING) {
                    throw YukException("Barang sedang diantar, pesanan tidak bisa dibatalkan.")
                }
                return@runTransaction null
            }
            val refund = order.payment == PaymentMethod.WALLET
            val wallet = WalletRepo.walletDoc(order.customerId)
            // Semua pembacaan harus sebelum penulisan
            val bal = if (refund) tx.get(wallet).getLong("balance") ?: 0L else 0L
            val now = System.currentTimeMillis()
            tx.update(
                ref,
                mapOf(
                    "status" to target.key,
                    "active" to false,
                    "live" to keepLive,
                    "cancelReason" to reason,
                    "updatedAt" to now,
                ),
            )
            if (refund) {
                tx.set(
                    wallet,
                    mapOf("balance" to bal + order.fare, "updatedAt" to now),
                    SetOptions.merge(),
                )
                tx.set(
                    wallet.collection("transactions").document(),
                    txMap(TxType.REFUND, order.fare.toLong(), order.id, "Pengembalian dana " + order.code),
                )
            }
            null
        }.await()
        Unit
    }

    /** Pelanggan menutup layar hasil (selesai tanpa rating / kurir tidak ditemukan). */
    suspend fun dismiss(orderId: String): Result<Unit> = runCatching {
        col.document(orderId).update("live", false).await()
        Unit
    }

    /** Beri rating kurir, lalu tutup layar pesanan. */
    suspend fun rate(order: Order, stars: Int, comment: String): Result<Unit> = runCatching {
        val batch = Fb.db.batch()
        batch.update(
            col.document(order.id),
            mapOf(
                "rating" to stars,
                "ratingComment" to comment.trim(),
                "live" to false,
                "updatedAt" to System.currentTimeMillis(),
            ),
        )
        val driverId = order.driverId
        if (driverId != null && order.rating == 0 && stars in 1..5) {
            batch.update(
                Fb.db.collection("drivers").document(driverId),
                mapOf(
                    "ratingSum" to FieldValue.increment(stars.toDouble()),
                    "ratingCount" to FieldValue.increment(1),
                ),
            )
        }
        batch.commit().await()
        Unit
    }

    /** Cari ulang kurir untuk order yang sebelumnya tidak mendapat kurir. */
    suspend fun retrySearch(orderId: String, order: Order): Result<Unit> = runCatching {
        val now = System.currentTimeMillis()
        val ref = col.document(orderId)
        if (order.payment == PaymentMethod.WALLET) {
            // Saldo sudah dikembalikan saat gagal; potong lagi untuk pencarian baru
            val wallet = WalletRepo.walletDoc(order.customerId)
            Fb.db.runTransaction { tx ->
                val bal = tx.get(wallet).getLong("balance") ?: 0L
                if (bal < order.fare) {
                    throw YukException("Saldo YukPay tidak cukup untuk mencari ulang. Top up dulu.")
                }
                tx.set(
                    wallet,
                    mapOf("balance" to bal - order.fare, "updatedAt" to now),
                    SetOptions.merge(),
                )
                tx.set(
                    wallet.collection("transactions").document(),
                    txMap(TxType.PAYMENT, -order.fare.toLong(), order.id, "Pembayaran pesanan " + order.code),
                )
                tx.update(
                    ref,
                    mapOf(
                        "status" to OrderStatus.SEARCHING.key,
                        "active" to true,
                        "live" to true,
                        "searchStartedAt" to now,
                        "updatedAt" to now,
                    ),
                )
                null
            }.await()
        } else {
            ref.update(
                mapOf(
                    "status" to OrderStatus.SEARCHING.key,
                    "active" to true,
                    "live" to true,
                    "searchStartedAt" to now,
                    "updatedAt" to now,
                ),
            ).await()
        }
        Unit
    }

    // ------------------------------------------------------------------ sisi kurir

    /**
     * Terima order. Atomik: jika dua kurir menekan "Terima" bersamaan, hanya satu yang berhasil.
     * Untuk order tunai, saldo dompet kurir harus cukup untuk biaya layanan (potongan aplikasi).
     */
    suspend fun accept(orderId: String, driver: DriverProfile): Result<Unit> = runCatching {
        val ref = col.document(orderId)
        val driverRef = Fb.db.collection("drivers").document(driver.uid)
        val wallet = WalletRepo.walletDoc(driver.uid)
        Fb.db.runTransaction { tx ->
            val order = tx.get(ref).toOrder() ?: throw YukException("Pesanan tidak ditemukan.")
            val bal = tx.get(wallet).getLong("balance") ?: 0L
            if (order.status != OrderStatus.SEARCHING) {
                throw YukException("Pesanan sudah diambil kurir lain atau dibatalkan.")
            }
            val fee = Fare.platformFee(order.fare)
            if (order.payment == PaymentMethod.CASH && bal < fee) {
                throw YukException(
                    "Saldo dompet kurang untuk biaya layanan order tunai (" + fee.rupiah() + "). Top up dulu.",
                )
            }
            val now = System.currentTimeMillis()
            val update = HashMap<String, Any?>()
            update["status"] = OrderStatus.ACCEPTED.key
            update["driverId"] = driver.uid
            update["driverName"] = driver.name
            update["driverPhone"] = driver.phone
            update["driverPlate"] = driver.vehiclePlate
            update["driverVehicle"] = driver.vehicleLabel
            update["driverRating"] = driver.rating
            update["driverLat"] = driver.lat
            update["driverLon"] = driver.lon
            update["acceptedAt"] = now
            update["updatedAt"] = now
            tx.update(ref, update)
            tx.update(driverRef, mapOf("busy" to true))
            null
        }.await()
        Unit
    }

    /** Majukan status: ARRIVED (tiba di lokasi jemput) atau DELIVERING (barang sudah diambil). */
    suspend fun advance(orderId: String, to: OrderStatus): Result<Unit> = runCatching {
        if (to != OrderStatus.ARRIVED && to != OrderStatus.DELIVERING) {
            throw YukException("Status tidak valid.")
        }
        col.document(orderId).update(
            mapOf("status" to to.key, "updatedAt" to System.currentTimeMillis()),
        ).await()
        Unit
    }

    /** Kurir mengirim posisinya ke order yang sedang berjalan agar pelanggan bisa melacak. */
    suspend fun pushDriverPosition(orderId: String, lat: Double, lon: Double): Result<Unit> = runCatching {
        col.document(orderId).update(mapOf("driverLat" to lat, "driverLon" to lon)).await()
        Unit
    }

    /** Kurir membatalkan setelah menerima: order dikembalikan ke pencarian kurir. */
    suspend fun driverCancel(orderId: String, driverUid: String): Result<Unit> = runCatching {
        val ref = col.document(orderId)
        val driverRef = Fb.db.collection("drivers").document(driverUid)
        Fb.db.runTransaction { tx ->
            val order = tx.get(ref).toOrder() ?: return@runTransaction null
            if (order.driverId != driverUid) return@runTransaction null
            if (order.status != OrderStatus.ACCEPTED && order.status != OrderStatus.ARRIVED) {
                throw YukException("Order tidak bisa dibatalkan setelah barang diambil.")
            }
            val now = System.currentTimeMillis()
            val update = HashMap<String, Any?>()
            update["status"] = OrderStatus.SEARCHING.key
            update["driverId"] = null
            update["driverName"] = ""
            update["driverPhone"] = ""
            update["driverPlate"] = ""
            update["driverVehicle"] = ""
            update["driverRating"] = 0.0
            update["driverLat"] = null
            update["driverLon"] = null
            update["searchStartedAt"] = now
            update["updatedAt"] = now
            tx.update(ref, update)
            tx.update(driverRef, mapOf("busy" to false))
            null
        }.await()
        Unit
    }

    /**
     * Selesaikan pesanan dan lakukan pencairan dalam satu transaksi atomik:
     * - bayar YukPay: bagian kurir (setelah potongan) masuk ke dompet kurir;
     * - bayar tunai : kurir menerima uang dari pelanggan, biaya layanan dipotong dari dompet kurir.
     */
    suspend fun complete(orderId: String, driverUid: String): Result<Unit> = runCatching {
        val ref = col.document(orderId)
        val driverRef = Fb.db.collection("drivers").document(driverUid)
        val wallet = WalletRepo.walletDoc(driverUid)
        Fb.db.runTransaction { tx ->
            val order = tx.get(ref).toOrder() ?: throw YukException("Pesanan tidak ditemukan.")
            val bal = tx.get(wallet).getLong("balance") ?: 0L
            if (order.driverId != driverUid) throw YukException("Pesanan ini bukan milik Anda.")
            if (order.settled || order.status == OrderStatus.COMPLETED) return@runTransaction null
            if (order.status != OrderStatus.DELIVERING) {
                throw YukException("Tandai barang sudah diambil dulu sebelum menyelesaikan pesanan.")
            }
            val now = System.currentTimeMillis()
            val fee = order.platformFee
            val share = order.driverEarning
            val newBalance: Long
            val txData: Map<String, Any>
            if (order.payment == PaymentMethod.WALLET) {
                newBalance = bal + share
                txData = txMap(TxType.EARNING, share.toLong(), order.id, "Pendapatan " + order.code)
            } else {
                newBalance = bal - fee
                txData = txMap(TxType.FEE, -fee.toLong(), order.id, "Biaya layanan " + order.code + " (bayar tunai)")
            }
            tx.update(
                ref,
                mapOf(
                    "status" to OrderStatus.COMPLETED.key,
                    "active" to false,
                    "settled" to true,
                    "completedAt" to now,
                    "updatedAt" to now,
                ),
            )
            tx.set(wallet, mapOf("balance" to newBalance, "updatedAt" to now), SetOptions.merge())
            tx.set(wallet.collection("transactions").document(), txData)
            tx.update(driverRef, mapOf("busy" to false))
            null
        }.await()
        Unit
    }
}
