package id.yukkurir.core.data

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.SetOptions
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.GeoPt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

object DriverRepo {

    /** Posisi kurir dianggap usang jika tidak diperbarui selama ini. */
    const val LOCATION_STALE_MS = 3 * 60 * 1000L

    private fun doc(uid: String): DocumentReference =
        Fb.db.collection("drivers").document(uid)

    fun profileFlow(uid: String): Flow<DriverProfile?> =
        doc(uid).snapshotFlow().map { it.toDriver() }

    suspend fun get(uid: String): DriverProfile? = doc(uid).get().await().toDriver()

    /** Kurir yang sedang online & terverifikasi (dipakai pelanggan untuk menampilkan kurir di sekitar). */
    fun onlineDriversFlow(): Flow<List<DriverProfile>> =
        Fb.db.collection("drivers")
            .whereEqualTo("online", true)
            .whereEqualTo("status", "approved")
            .snapshotFlow()
            .map { qs -> qs.documents.mapNotNull { it.toDriver() } }

    /**
     * Simpan data pendaftaran kurir + foto dokumen, lalu status menjadi "menunggu verifikasi".
     * [docs] berisi foto (base64, sudah dikompres) dengan kunci: ktp, sim, vehicle, selfie.
     */
    suspend fun submitRegistration(
        uid: String,
        name: String,
        phone: String,
        vehicleBrand: String,
        vehiclePlate: String,
        vehicleColor: String,
        docs: Map<String, String>,
    ): Result<Unit> = runCatching {
        val ref = doc(uid)
        val exists = ref.get().await().exists()
        val data = HashMap<String, Any>()
        data["name"] = name.trim()
        data["phone"] = phone.trim()
        data["vehicleBrand"] = vehicleBrand.trim()
        data["vehiclePlate"] = vehiclePlate.trim().uppercase()
        data["vehicleColor"] = vehicleColor.trim()
        data["status"] = "pending"
        data["rejectReason"] = ""
        data["submittedAt"] = System.currentTimeMillis()
        if (!exists) {
            data["online"] = false
            data["busy"] = false
            data["ratingSum"] = 0.0
            data["ratingCount"] = 0
        }
        // Foto disimpan dulu; baru profil. Dokumen foto hanya bisa dibaca pemiliknya dan admin.
        val docData = HashMap<String, Any>(docs)
        docData["updatedAt"] = System.currentTimeMillis()
        Fb.db.collection("driverDocs").document(uid).set(docData).await()
        ref.set(data, SetOptions.merge()).await()
        Unit
    }

    /**
     * Mode uji: jika dokumen config/app berisi autoApproveDrivers = true, kurir yang baru mendaftar
     * langsung disetujui. Mengembalikan true jika berhasil disetujui otomatis.
     */
    suspend fun autoApproveIfEnabled(uid: String): Boolean =
        try {
            val cfg = Fb.db.collection("config").document("app").get().await()
            if (cfg.getBoolean("autoApproveDrivers") == true) {
                doc(uid).update("status", "approved").await()
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }

    suspend fun setOnline(uid: String, online: Boolean, pos: GeoPt?): Result<Unit> = runCatching {
        val data = HashMap<String, Any>()
        data["online"] = online
        data["locUpdatedAt"] = System.currentTimeMillis()
        if (pos != null) {
            data["lat"] = pos.lat
            data["lon"] = pos.lon
        }
        doc(uid).set(data, SetOptions.merge()).await()
        Unit
    }

    suspend fun updateLocation(uid: String, pos: GeoPt): Result<Unit> = runCatching {
        doc(uid).update(
            mapOf(
                "lat" to pos.lat,
                "lon" to pos.lon,
                "locUpdatedAt" to System.currentTimeMillis(),
            ),
        ).await()
        Unit
    }

    suspend fun setBusy(uid: String, busy: Boolean): Result<Unit> = runCatching {
        doc(uid).update("busy", busy).await()
        Unit
    }

    suspend fun updateVehicle(
        uid: String,
        brand: String,
        plate: String,
        color: String,
    ): Result<Unit> = runCatching {
        doc(uid).update(
            mapOf(
                "vehicleBrand" to brand.trim(),
                "vehiclePlate" to plate.trim().uppercase(),
                "vehicleColor" to color.trim(),
            ),
        ).await()
        Unit
    }
}
