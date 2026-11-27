package id.yukkurir.driver

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import id.yukkurir.core.data.AuthRepo
import id.yukkurir.core.location.LocationHelper
import id.yukkurir.core.model.Order
import id.yukkurir.core.util.kmText
import id.yukkurir.core.util.rupiah

/**
 * Menjaga GPS dan pendengar orderan tetap hidup selama kurir online, walau aplikasi di latar belakang.
 * Wajib berupa foreground service (ada notifikasi "Anda sedang online").
 */
class DriverOnlineService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uid = intent?.getStringExtra(EXTRA_UID) ?: runCatching { AuthRepo.currentUid }.getOrNull()

        // startForeground harus selalu dipanggil dulu setelah startForegroundService
        var foregroundOk = true
        try {
            val notification = buildOngoingNotification()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ONLINE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ONLINE, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal menjalankan foreground service: ${e.message}")
            foregroundOk = false
        }

        if (!foregroundOk || uid == null || !LocationHelper.hasPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        DriverSession.start(applicationContext, uid) { order -> notifyOffer(order) }
        return START_STICKY
    }

    override fun onDestroy() {
        DriverSession.stop()
        super.onDestroy()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val online = NotificationChannel(CH_ONLINE, "Status online", NotificationManager.IMPORTANCE_LOW)
        online.description = "Tampil selama Anda online dan siap menerima orderan."

        val offers = NotificationChannel(CH_OFFERS, "Orderan masuk", NotificationManager.IMPORTANCE_HIGH)
        offers.description = "Pemberitahuan saat ada orderan baru di dekat Anda."
        offers.enableVibration(true)
        offers.vibrationPattern = longArrayOf(0L, 400L, 200L, 400L)

        nm.createNotificationChannel(online)
        nm.createNotificationChannel(offers)
    }

    private fun mainPendingIntent(): PendingIntent {
        val i = Intent(this, MainActivity::class.java)
        i.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(
            this,
            0,
            i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun buildOngoingNotification(): Notification =
        NotificationCompat.Builder(this, CH_ONLINE)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Anda sedang online")
            .setContentText("Menunggu orderan. Posisi Anda dikirim ke sistem.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(mainPendingIntent())
            .build()

    @SuppressLint("MissingPermission")
    private fun notifyOffer(order: Order) {
        if (!hasNotificationPermission(this)) return
        val text = order.driverEarning.rupiah() + " • " + order.distanceKm.kmText() + " • " + order.pickup.name
        val notification = NotificationCompat.Builder(this, CH_OFFERS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Orderan baru! " + order.service.emoji + " " + order.service.label)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setTimeoutAfter(30_000L)
            .setContentIntent(mainPendingIntent())
            .build()
        try {
            NotificationManagerCompat.from(this).notify(order.id.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifikasi order ditolak sistem: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "DriverOnlineService"
        private const val CH_ONLINE = "online"
        private const val CH_OFFERS = "offers"
        private const val NOTIF_ONLINE = 1001
        private const val EXTRA_UID = "uid"

        /** Mulai layanan. Pastikan izin lokasi sudah diberikan sebelum memanggil ini. */
        fun start(ctx: Context, uid: String) {
            if (!LocationHelper.hasPermission(ctx)) return
            val intent = Intent(ctx, DriverOnlineService::class.java)
            intent.putExtra(EXTRA_UID, uid)
            try {
                ContextCompat.startForegroundService(ctx, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Tidak bisa memulai layanan: ${e.message}")
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, DriverOnlineService::class.java))
        }
    }
}
