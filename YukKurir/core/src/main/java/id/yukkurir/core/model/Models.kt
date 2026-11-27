package id.yukkurir.core.model

/** Koordinat GPS (derajat). */
data class GeoPt(val lat: Double, val lon: Double)

data class Place(
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
) {
    val geo: GeoPt get() = GeoPt(lat, lon)
}

enum class Role(val key: String) {
    CUSTOMER("customer"),
    DRIVER("driver"),
}

data class UserProfile(
    val uid: String,
    val name: String,
    val phone: String,
    val email: String,
    val role: String,
)

enum class ServiceType(val key: String, val label: String, val emoji: String, val subtitle: String) {
    BOX("box", "Kurir Box", "📦", "Paket, dokumen & barang"),
    FOOD("food", "Antar Makanan", "🍱", "Makanan & minuman");

    companion object {
        fun from(key: String?): ServiceType = entries.firstOrNull { it.key == key } ?: BOX
    }
}

enum class ItemSize(val key: String, val label: String, val hint: String, val multiplier: Double) {
    SMALL("small", "Kecil", "Muat di tas atau box kecil", 1.0),
    MEDIUM("medium", "Sedang", "Kardus atau box sedang", 1.25),
    LARGE("large", "Besar", "Box besar di bagasi motor", 1.6);

    companion object {
        fun from(key: String?): ItemSize = entries.firstOrNull { it.key == key } ?: SMALL
    }
}

enum class PaymentMethod(val key: String, val label: String) {
    CASH("cash", "Tunai"),
    WALLET("wallet", "YukPay");

    companion object {
        fun from(key: String?): PaymentMethod = entries.firstOrNull { it.key == key } ?: CASH
    }
}

enum class OrderStatus(val key: String, val label: String) {
    SEARCHING("searching", "Mencari kurir…"),
    ACCEPTED("accepted", "Kurir menuju lokasi jemput"),
    ARRIVED("arrived", "Kurir tiba di lokasi jemput"),
    DELIVERING("delivering", "Barang sedang diantar"),
    COMPLETED("completed", "Pesanan selesai"),
    CANCELLED("cancelled", "Dibatalkan"),
    NO_DRIVER("no_driver", "Kurir tidak ditemukan");

    /** Pesanan masih berjalan (belum selesai / dibatalkan). */
    val inProgress: Boolean
        get() = this == SEARCHING || this == ACCEPTED || this == ARRIVED || this == DELIVERING

    companion object {
        fun from(key: String?): OrderStatus = entries.firstOrNull { it.key == key } ?: SEARCHING
    }
}

/** Data pesanan baru yang disiapkan pelanggan sebelum dikirim ke server. */
data class OrderDraft(
    val service: ServiceType,
    val pickup: Place,
    val dropoff: Place,
    val itemNote: String,
    val weightKg: Double,
    val size: ItemSize,
    val payment: PaymentMethod,
    val distanceKm: Double,
    val durationMin: Int,
    val fare: Int,
)

data class Order(
    val id: String,
    val customerId: String,
    val customerName: String,
    val customerPhone: String,
    val service: ServiceType,
    val pickup: Place,
    val dropoff: Place,
    val itemNote: String,
    val weightKg: Double,
    val size: ItemSize,
    val payment: PaymentMethod,
    val distanceKm: Double,
    val durationMin: Int,
    val fare: Int,
    val status: OrderStatus,
    val driverId: String?,
    val driverName: String,
    val driverPhone: String,
    val driverPlate: String,
    val driverVehicle: String,
    val driverRating: Double,
    val driverLat: Double?,
    val driverLon: Double?,
    val createdAt: Long,
    val searchStartedAt: Long,
    val acceptedAt: Long,
    val completedAt: Long,
    val rating: Int,
    val ratingComment: String,
    val cancelReason: String,
    val settled: Boolean,
) {
    /** Kode pendek yang ditampilkan ke pengguna, mis. YK-A1B2C3. */
    val code: String get() = "YK-" + id.take(6).uppercase()

    val driverPos: GeoPt?
        get() = if (driverLat != null && driverLon != null) GeoPt(driverLat, driverLon) else null

    val platformFee: Int get() = Fare.platformFee(fare)

    /** Pendapatan kurir setelah potongan aplikasi. */
    val driverEarning: Int get() = Fare.driverShare(fare)
}

enum class DriverStatus(val key: String, val label: String) {
    INCOMPLETE("incomplete", "Data belum lengkap"),
    PENDING("pending", "Menunggu verifikasi"),
    APPROVED("approved", "Terverifikasi"),
    REJECTED("rejected", "Ditolak"),
    SUSPENDED("suspended", "Dinonaktifkan");

    companion object {
        fun from(key: String?): DriverStatus = entries.firstOrNull { it.key == key } ?: INCOMPLETE
    }
}

data class DriverProfile(
    val uid: String,
    val name: String,
    val phone: String,
    val vehicleBrand: String,
    val vehiclePlate: String,
    val vehicleColor: String,
    val status: DriverStatus,
    val rejectReason: String,
    val online: Boolean,
    val busy: Boolean,
    val lat: Double?,
    val lon: Double?,
    val locUpdatedAt: Long,
    val ratingSum: Double,
    val ratingCount: Int,
) {
    val rating: Double get() = if (ratingCount <= 0) 5.0 else ratingSum / ratingCount

    val pos: GeoPt? get() = if (lat != null && lon != null) GeoPt(lat, lon) else null

    val vehicleLabel: String get() = listOf(vehicleBrand, vehicleColor).filter { it.isNotBlank() }.joinToString(" ")
}

enum class TxType(val key: String, val label: String) {
    TOPUP("topup", "Top up saldo"),
    PAYMENT("payment", "Pembayaran pesanan"),
    REFUND("refund", "Pengembalian dana"),
    EARNING("earning", "Pendapatan pesanan"),
    FEE("fee", "Biaya layanan (order tunai)"),
    WITHDRAW("withdraw", "Tarik saldo");

    companion object {
        fun from(key: String?): TxType = entries.firstOrNull { it.key == key } ?: TOPUP
    }
}

/** Satu baris mutasi dompet. [amount] positif = uang masuk, negatif = uang keluar. */
data class WalletTx(
    val id: String,
    val type: TxType,
    val amount: Long,
    val orderId: String,
    val note: String,
    val createdAt: Long,
)
