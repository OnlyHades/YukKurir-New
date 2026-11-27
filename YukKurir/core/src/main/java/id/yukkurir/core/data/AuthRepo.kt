package id.yukkurir.core.data

import com.google.firebase.auth.FirebaseAuth
import id.yukkurir.core.model.Role
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.util.YukException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

object AuthRepo {

    val currentUid: String? get() = Fb.auth.currentUser?.uid

    /** UID pengguna yang sedang login, atau null jika belum login. Berubah otomatis saat login/logout. */
    fun uidFlow(): Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { auth -> trySend(auth.currentUser?.uid) }
        Fb.auth.addAuthStateListener(listener)
        awaitClose { Fb.auth.removeAuthStateListener(listener) }
    }

    fun profileFlow(uid: String): Flow<UserProfile?> =
        Fb.db.collection("users").document(uid).snapshotFlow().map { it.toProfile() }

    suspend fun getProfile(uid: String): UserProfile? =
        Fb.db.collection("users").document(uid).get().await().toProfile()

    suspend fun register(
        name: String,
        phone: String,
        email: String,
        password: String,
        role: Role,
    ): Result<Unit> = runCatching {
        val cred = Fb.auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val uid = cred.user?.uid ?: throw YukException("Pendaftaran gagal. Coba lagi.")
        Fb.db.collection("users").document(uid).set(
            mapOf(
                "name" to name.trim(),
                "phone" to phone.trim(),
                "email" to email.trim(),
                "role" to role.key,
                "createdAt" to System.currentTimeMillis(),
            ),
        ).await()
    }

    /** Masuk, lalu pastikan jenis akun cocok dengan aplikasi (pelanggan vs kurir). */
    suspend fun login(email: String, password: String, expected: Role): Result<Unit> = runCatching {
        val cred = Fb.auth.signInWithEmailAndPassword(email.trim(), password).await()
        val uid = cred.user?.uid ?: throw YukException("Gagal masuk. Coba lagi.")
        val profile = getProfile(uid)
        if (profile != null && profile.role != expected.key) {
            Fb.auth.signOut()
            throw YukException(
                if (expected == Role.CUSTOMER) {
                    "Akun ini terdaftar sebagai kurir. Gunakan aplikasi YUK KURIR Mitra."
                } else {
                    "Akun ini terdaftar sebagai pelanggan. Gunakan aplikasi YUK KURIR."
                },
            )
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> = runCatching {
        Fb.auth.sendPasswordResetEmail(email.trim()).await()
        Unit
    }

    suspend fun updateProfile(uid: String, name: String, phone: String): Result<Unit> = runCatching {
        Fb.db.collection("users").document(uid)
            .update(mapOf("name" to name.trim(), "phone" to phone.trim()))
            .await()
        Unit
    }

    fun logout() {
        Fb.auth.signOut()
    }
}
