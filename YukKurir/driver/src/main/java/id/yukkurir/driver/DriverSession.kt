package id.yukkurir.driver

import android.content.Context
import id.yukkurir.core.data.DriverRepo
import id.yukkurir.core.data.OrderRepo
import id.yukkurir.core.geo.GeoMath
import id.yukkurir.core.location.LocationHelper
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Order
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Cakupan coroutine seumur aplikasi untuk pekerjaan yang tidak boleh ikut batal ketika layar
 * berganti (mis. kirim pendaftaran, selesaikan pesanan). Jangan dipakai untuk pendengar data.
 */
internal val driverAppScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

private data class ActiveInfo(val known: Boolean, val order: Order?)

/**
 * Sesi kerja kurir yang hidup selama kurir ONLINE (dimiliki oleh [DriverOnlineService]):
 * - mengirim posisi GPS ke Firestore (dan ke pesanan aktif agar pelanggan bisa melacak);
 * - mendengarkan order yang sedang mencari kurir, menyaring yang dekat dan masih segar.
 */
object DriverSession {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private val _position = MutableStateFlow<GeoPt?>(null)
    val position: StateFlow<GeoPt?> = _position.asStateFlow()

    private val _offers = MutableStateFlow<List<Order>>(emptyList())

    /** Tawaran order terdekat lebih dulu. Kosong jika kurir sedang mengerjakan order. */
    val offers: StateFlow<List<Order>> = _offers.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val dismissed = MutableStateFlow<Set<String>>(emptySet())

    fun start(ctx: Context, uid: String, onNewOffer: (Order) -> Unit) {
        stop()
        val app = ctx.applicationContext
        _running.value = true

        job = scope.launch {
            val active = MutableStateFlow(ActiveInfo(known = false, order = null))
            val ticker = flow {
                while (true) {
                    emit(Unit)
                    delay(5_000L)
                }
            }

            // (1) pesanan aktif kurir
            launch {
                OrderRepo.driverActiveFlow(uid).collect { active.value = ActiveInfo(known = true, order = it) }
            }

            // (2) posisi GPS -> state + Firestore (tulis berikutnya dilewati bila yang sebelumnya belum selesai)
            launch {
                var writing = false
                LocationHelper.updates(app, 4_000L).conflate().collect { pos ->
                    _position.value = pos
                    if (!writing) {
                        writing = true
                        launch {
                            try {
                                DriverRepo.updateLocation(uid, pos)
                                val current = active.value.order
                                if (current != null) {
                                    OrderRepo.pushDriverPosition(current.id, pos.lat, pos.lon)
                                }
                            } finally {
                                writing = false
                            }
                        }
                    }
                }
            }

            // (3) tawaran order di sekitar
            launch {
                val notified = HashSet<String>()
                combine(
                    OrderRepo.searchingFlow(),
                    _position,
                    active,
                    dismissed,
                    ticker,
                ) { orders, pos, act, dis, _ ->
                    computeOffers(orders, pos, act, dis)
                }.collect { list ->
                    _offers.value = list
                    for (o in list) {
                        if (notified.add(o.id)) onNewOffer(o)
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _running.value = false
        _offers.value = emptyList()
        dismissed.value = emptySet()
    }

    /** Sembunyikan tawaran (ditolak atau waktu habis) agar tidak muncul lagi di sesi ini. */
    fun dismissOffer(orderId: String) {
        dismissed.update { it + orderId }
    }

    private fun computeOffers(
        orders: List<Order>,
        pos: GeoPt?,
        act: ActiveInfo,
        dismissedIds: Set<String>,
    ): List<Order> {
        if (pos == null || !act.known || act.order != null) return emptyList()
        val now = System.currentTimeMillis()
        return orders
            .filter { it.id !in dismissedIds }
            .filter { now - it.searchStartedAt < OrderRepo.SEARCH_TIMEOUT_MS }
            .map { it to GeoMath.distanceKm(pos, it.pickup.geo) }
            .filter { it.second <= OrderRepo.OFFER_RADIUS_KM }
            .sortedBy { it.second }
            .map { it.first }
    }
}
