package id.yukkurir.core.data

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Akses ke Firebase. */
object Fb {
    /** false jika google-services.json belum dipasang saat build. */
    fun isConfigured(context: Context): Boolean =
        try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (e: Exception) {
            false
        }

    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
}

private const val TAG = "YukFirestore"

/**
 * Aliran perubahan dokumen secara real-time.
 * Jika listener gagal (mis. izin ditolak setelah logout), aliran berhenti tanpa melempar error
 * supaya UI tidak crash.
 */
internal fun DocumentReference.snapshotFlow(): Flow<DocumentSnapshot> = callbackFlow {
    val registration = addSnapshotListener { snap, err ->
        if (err != null) {
            Log.w(TAG, "Listener dokumen berhenti: ${err.message}")
            close()
            return@addSnapshotListener
        }
        if (snap != null) trySend(snap)
    }
    awaitClose { registration.remove() }
}

/** Aliran perubahan hasil query secara real-time. Lihat catatan di [snapshotFlow] dokumen. */
internal fun Query.snapshotFlow(): Flow<QuerySnapshot> = callbackFlow {
    val registration = addSnapshotListener { snap, err ->
        if (err != null) {
            Log.w(TAG, "Listener query berhenti: ${err.message}")
            close()
            return@addSnapshotListener
        }
        if (snap != null) trySend(snap)
    }
    awaitClose { registration.remove() }
}
