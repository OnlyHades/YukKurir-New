package id.yukkurir.customer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.yukkurir.core.geo.GeoMath
import id.yukkurir.core.geo.Nominatim
import id.yukkurir.core.model.GeoPt
import id.yukkurir.core.model.Place
import id.yukkurir.core.ui.BottomPanel
import id.yukkurir.core.ui.InfoBanner
import id.yukkurir.core.ui.MapFab
import id.yukkurir.core.ui.OsmMap
import id.yukkurir.core.ui.SectionTitle
import id.yukkurir.core.ui.YukButton
import id.yukkurir.core.ui.YukOutlinedButton
import id.yukkurir.core.ui.YukTextField
import id.yukkurir.core.ui.YukTopBar
import id.yukkurir.core.ui.theme.DangerRed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SearchMode { LIST, MAP }

// Jakarta, dipakai bila posisi pengguna tidak diketahui
private val DEFAULT_CENTER = GeoPt(-6.2088, 106.8456)

// Titik tengah awal OsmMap sebelum kamera dipindah; kejadian geser dari titik ini diabaikan
private val INDONESIA_CENTER = GeoPt(-2.5, 118.0)

/**
 * Pemilih lokasi: cari alamat (Nominatim), atau pilih langsung di peta dengan pin.
 * Dipakai untuk titik jemput dan titik tujuan.
 */
@Composable
fun PlaceSearchScreen(
    title: String,
    myPos: GeoPt?,
    initialCenter: GeoPt?,
    recents: List<Place>,
    allowMyLocation: Boolean,
    onPicked: (Place) -> Unit,
    onBack: () -> Unit,
) {
    var mode by remember { mutableStateOf(SearchMode.LIST) }
    BackHandler {
        if (mode == SearchMode.MAP) mode = SearchMode.LIST else onBack()
    }
    when (mode) {
        SearchMode.LIST -> SearchListContent(
            title = title,
            myPos = myPos,
            recents = recents,
            allowMyLocation = allowMyLocation,
            onPicked = onPicked,
            onPickOnMap = { mode = SearchMode.MAP },
            onBack = onBack,
        )
        SearchMode.MAP -> MapPickContent(
            title = title,
            startCenter = initialCenter ?: myPos,
            onBack = { mode = SearchMode.LIST },
            onPicked = onPicked,
        )
    }
}

@Composable
private fun SearchListContent(
    title: String,
    myPos: GeoPt?,
    recents: List<Place>,
    allowMyLocation: Boolean,
    onPicked: (Place) -> Unit,
    onPickOnMap: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resolvingMine by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
        } catch (e: Exception) {
            // fokus otomatis hanya kenyamanan; abaikan jika gagal
        }
    }

    // Cari alamat setelah pengguna berhenti mengetik ~700 ms (server publik membatasi laju permintaan)
    LaunchedEffect(query) {
        error = null
        if (query.trim().length < 3) {
            results = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(700)
        try {
            results = Nominatim.search(query, myPos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            results = emptyList()
            error = "Tidak bisa mencari alamat. Periksa koneksi internet Anda lalu coba lagi."
        }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        YukTopBar(title, onBack)

        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            YukTextField(
                value = query,
                onValueChange = { query = it },
                label = "Cari alamat atau nama tempat",
                modifier = Modifier.focusRequester(focus),
                imeAction = ImeAction.Search,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YukOutlinedButton(
                    text = "📍 Pilih di peta",
                    onClick = onPickOnMap,
                    modifier = Modifier.weight(1f),
                )
                if (allowMyLocation && myPos != null) {
                    YukOutlinedButton(
                        text = if (resolvingMine) "Mencari…" else "Lokasi saya",
                        onClick = {
                            scope.launch {
                                resolvingMine = true
                                val place: Place? = try {
                                    Nominatim.reverse(myPos)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    null
                                }
                                resolvingMine = false
                                onPicked(place ?: fallbackPlace(myPos))
                            }
                        },
                        enabled = !resolvingMine,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        ) {
            if (query.trim().length < 3) {
                item { SectionTitle("Terakhir dipakai", Modifier.padding(vertical = 8.dp)) }
                if (recents.isEmpty()) {
                    item {
                        Text(
                            "Ketik minimal 3 huruf untuk mencari alamat, atau pilih langsung di peta.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                } else {
                    items(recents) { place ->
                        PlaceRow("🕘", place) { onPicked(place) }
                    }
                }
            } else {
                if (loading) {
                    item {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Mencari alamat…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                val err = error
                if (err != null) {
                    item { InfoBanner(err, color = DangerRed) }
                }
                if (!loading && err == null && results.isEmpty()) {
                    item {
                        Text(
                            "Alamat tidak ditemukan. Coba kata kunci lain, atau pilih langsung di peta.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                }
                items(results) { place ->
                    PlaceRow("📍", place) { onPicked(place) }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(emoji: String, place: Place, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 20.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                place.name,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                place.address,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Peta dengan pin 📍 tetap di tengah. Alamat dicari setiap kali peta berhenti digeser. */
@Composable
private fun MapPickContent(
    title: String,
    startCenter: GeoPt?,
    onBack: () -> Unit,
    onPicked: (Place) -> Unit,
) {
    val start = startCenter ?: DEFAULT_CENTER
    var center by remember { mutableStateOf(start) }
    var place by remember { mutableStateOf<Place?>(null) }
    var resolving by remember { mutableStateOf(true) }

    LaunchedEffect(center) {
        resolving = true
        place = null
        val resolved: Place? = try {
            Nominatim.reverse(center)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        place = resolved ?: fallbackPlace(center, "Titik di peta")
        resolving = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        OsmMap(
            modifier = Modifier.fillMaxSize(),
            center = start,
            centerKey = "start",
            zoom = if (startCenter != null) 16.0 else 12.0,
            onCenterChanged = { c ->
                // Abaikan kejadian awal saat peta masih di tengah Indonesia
                if (GeoMath.distanceKm(c, INDONESIA_CENTER) > 1.0) center = c
            },
        )

        // Ujung bawah pin tepat di tengah layar peta
        Text(
            "📍",
            fontSize = 40.sp,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-20).dp),
        )

        MapFab(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Kembali",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(12.dp),
        )

        BottomPanel(Modifier.align(Alignment.BottomCenter)) {
            Text(
                title,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            val current = place
            if (resolving || current == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Mencari alamat…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Text(
                    current.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    current.address,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            YukButton(
                text = "Pilih lokasi ini",
                onClick = { place?.let(onPicked) },
                enabled = place != null && !resolving,
            )
        }
    }
}
