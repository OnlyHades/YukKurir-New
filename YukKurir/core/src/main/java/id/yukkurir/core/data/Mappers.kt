package id.yukkurir.core.data

import com.google.firebase.firestore.DocumentSnapshot
import id.yukkurir.core.model.DriverProfile
import id.yukkurir.core.model.DriverStatus
import id.yukkurir.core.model.ItemSize
import id.yukkurir.core.model.Order
import id.yukkurir.core.model.OrderStatus
import id.yukkurir.core.model.PaymentMethod
import id.yukkurir.core.model.Place
import id.yukkurir.core.model.ServiceType
import id.yukkurir.core.model.TxType
import id.yukkurir.core.model.UserProfile
import id.yukkurir.core.model.WalletTx

private fun DocumentSnapshot.str(key: String): String = getString(key) ?: ""
private fun DocumentSnapshot.dbl(key: String): Double = getDouble(key) ?: 0.0
private fun DocumentSnapshot.lng(key: String): Long = getLong(key) ?: 0L
private fun DocumentSnapshot.int(key: String): Int = (getLong(key) ?: 0L).toInt()
private fun DocumentSnapshot.bool(key: String): Boolean = getBoolean(key) ?: false

private fun DocumentSnapshot.place(key: String): Place {
    val m = get(key) as? Map<*, *>
    return Place(
        name = m?.get("name") as? String ?: "",
        address = m?.get("address") as? String ?: "",
        lat = (m?.get("lat") as? Number)?.toDouble() ?: 0.0,
        lon = (m?.get("lon") as? Number)?.toDouble() ?: 0.0,
    )
}

internal fun Place.toMap(): Map<String, Any> =
    mapOf("name" to name, "address" to address, "lat" to lat, "lon" to lon)

internal fun DocumentSnapshot.toProfile(): UserProfile? {
    if (!exists()) return null
    return UserProfile(
        uid = id,
        name = str("name"),
        phone = str("phone"),
        email = str("email"),
        role = str("role"),
    )
}

internal fun DocumentSnapshot.toOrder(): Order? {
    if (!exists()) return null
    return Order(
        id = id,
        customerId = str("customerId"),
        customerName = str("customerName"),
        customerPhone = str("customerPhone"),
        service = ServiceType.from(getString("service")),
        pickup = place("pickup"),
        dropoff = place("dropoff"),
        itemNote = str("itemNote"),
        weightKg = dbl("weightKg"),
        size = ItemSize.from(getString("size")),
        payment = PaymentMethod.from(getString("payment")),
        distanceKm = dbl("distanceKm"),
        durationMin = int("durationMin"),
        fare = int("fare"),
        status = OrderStatus.from(getString("status")),
        driverId = getString("driverId"),
        driverName = str("driverName"),
        driverPhone = str("driverPhone"),
        driverPlate = str("driverPlate"),
        driverVehicle = str("driverVehicle"),
        driverRating = dbl("driverRating"),
        driverLat = getDouble("driverLat"),
        driverLon = getDouble("driverLon"),
        createdAt = lng("createdAt"),
        searchStartedAt = lng("searchStartedAt"),
        acceptedAt = lng("acceptedAt"),
        completedAt = lng("completedAt"),
        rating = int("rating"),
        ratingComment = str("ratingComment"),
        cancelReason = str("cancelReason"),
        settled = bool("settled"),
    )
}

internal fun DocumentSnapshot.toDriver(): DriverProfile? {
    if (!exists()) return null
    return DriverProfile(
        uid = id,
        name = str("name"),
        phone = str("phone"),
        vehicleBrand = str("vehicleBrand"),
        vehiclePlate = str("vehiclePlate"),
        vehicleColor = str("vehicleColor"),
        status = DriverStatus.from(getString("status")),
        rejectReason = str("rejectReason"),
        online = bool("online"),
        busy = bool("busy"),
        lat = getDouble("lat"),
        lon = getDouble("lon"),
        locUpdatedAt = lng("locUpdatedAt"),
        ratingSum = dbl("ratingSum"),
        ratingCount = int("ratingCount"),
    )
}

internal fun DocumentSnapshot.toWalletTx(): WalletTx? {
    if (!exists()) return null
    return WalletTx(
        id = id,
        type = TxType.from(getString("type")),
        amount = lng("amount"),
        orderId = str("orderId"),
        note = str("note"),
        createdAt = lng("createdAt"),
    )
}

internal fun txMap(type: TxType, amount: Long, orderId: String, note: String): Map<String, Any> =
    mapOf(
        "type" to type.key,
        "amount" to amount,
        "orderId" to orderId,
        "note" to note,
        "createdAt" to System.currentTimeMillis(),
    )
