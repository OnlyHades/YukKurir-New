package id.yukkurir.core.model

import kotlin.math.ceil
import kotlin.math.max

/** Aturan tarif. Ubah angka di sini untuk menyesuaikan harga. */
object Fare {
    const val BASE_FARE = 6000            // tarif dasar (Rp) untuk jarak awal
    const val BASE_KM = 2.0               // jarak yang sudah termasuk tarif dasar
    const val PER_KM = 2500               // tarif per km setelah jarak awal
    const val FOOD_HANDLING = 1000        // biaya penanganan makanan
    const val HEAVY_THRESHOLD_KG = 5.0    // di atas ini kena biaya berat
    const val HEAVY_PER_KG = 1000         // biaya per kg kelebihan
    const val PLATFORM_FEE_RATE = 0.20    // potongan aplikasi (20%)

    fun estimate(distanceKm: Double, service: ServiceType, size: ItemSize, weightKg: Double): Int {
        val extraKm = max(0.0, distanceKm - BASE_KM)
        var fare = (BASE_FARE + extraKm * PER_KM) * size.multiplier
        if (service == ServiceType.FOOD) fare += FOOD_HANDLING
        if (weightKg > HEAVY_THRESHOLD_KG) {
            fare += ceil(weightKg - HEAVY_THRESHOLD_KG) * HEAVY_PER_KG
        }
        // Dibulatkan ke atas per Rp 500
        return (ceil(fare / 500.0) * 500.0).toInt()
    }

    /** Potongan aplikasi, dibulatkan ke atas per Rp 100. */
    fun platformFee(fare: Int): Int = (ceil(fare * PLATFORM_FEE_RATE / 100.0) * 100.0).toInt()

    /** Bagian kurir setelah potongan aplikasi. */
    fun driverShare(fare: Int): Int = fare - platformFee(fare)
}
