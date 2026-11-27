package id.yukkurir.core.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max

/**
 * Kolom foto dokumen (KTP, SIM, dll). Foto diambil dari kamera atau galeri, otomatis diperkecil
 * dan dikompres, lalu dikembalikan sebagai teks base64 lewat [onPicked].
 */
@Composable
fun PhotoPickerField(
    label: String,
    hint: String,
    base64: String?,
    onPicked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var showChooser by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val handleUri: (Uri) -> Unit = { uri ->
        scope.launch {
            busy = true
            error = null
            val result = withContext(Dispatchers.Default) { ImageUtil.compressToBase64(ctx, uri) }
            busy = false
            if (result != null) onPicked(result) else error = "Foto tidak bisa dibaca. Coba foto lain."
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) handleUri(uri)
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) handleUri(uri)
    }

    val preview = remember(base64) { base64?.let { ImageUtil.base64ToBitmap(it) } }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, fontWeight = FontWeight.SemiBold)
        Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                .clickable(enabled = !busy) { showChooser = true },
            contentAlignment = Alignment.Center,
        ) {
            when {
                busy -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
                preview != null -> Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📷", fontSize = 32.sp)
                    Text(
                        "Ketuk untuk menambah foto",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (preview != null && !busy) {
            Text(
                "Ketuk foto untuk mengganti",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }

    if (showChooser) {
        AlertDialog(
            onDismissRequest = { showChooser = false },
            title = { Text(label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showChooser = false
                            try {
                                val dir = File(ctx.cacheDir, "photos")
                                dir.mkdirs()
                                val file = File.createTempFile("doc_", ".jpg", dir)
                                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            } catch (e: Exception) {
                                error = "Kamera tidak bisa dibuka. Pilih dari galeri."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("📷  Ambil foto dengan kamera") }
                    TextButton(
                        onClick = {
                            showChooser = false
                            galleryLauncher.launch("image/*")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("🖼️  Pilih dari galeri") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showChooser = false }) { Text("Batal") } },
        )
    }
}

internal object ImageUtil {
    private const val MAX_SIDE = 960
    private const val TARGET_BYTES = 110_000

    fun base64ToBitmap(data: String): Bitmap? =
        try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }

    /** Baca foto, putar sesuai EXIF, perkecil, kompres JPEG hingga kecil, lalu ubah ke base64. */
    fun compressToBase64(ctx: Context, uri: Uri): String? {
        try {
            val resolver = ctx.contentResolver

            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            val rotation = resolver.openInputStream(uri)?.use { readRotation(it) } ?: 0

            var bmp = scaleAndRotate(decoded, rotation, MAX_SIDE)
            val qualities = intArrayOf(80, 70, 60, 50, 40)
            var bytes = ByteArray(0)
            var round = 0
            while (round < 4) {
                for (q in qualities) {
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, q, out)
                    bytes = out.toByteArray()
                    if (bytes.size <= TARGET_BYTES) break
                }
                if (bytes.size <= TARGET_BYTES) break
                // Masih terlalu besar: kecilkan ukuran gambar 25% lalu coba lagi
                val w = (bmp.width * 0.75f).toInt().coerceAtLeast(200)
                val h = (bmp.height * 0.75f).toInt().coerceAtLeast(200)
                bmp = Bitmap.createScaledBitmap(bmp, w, h, true)
                round++
            }
            return Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            return null
        } catch (e: OutOfMemoryError) {
            return null
        }
    }

    private fun readRotation(stream: InputStream): Int =
        try {
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (e: Exception) {
            0
        }

    private fun scaleAndRotate(src: Bitmap, rotation: Int, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        val scale = if (longest > maxSide) maxSide.toFloat() / longest else 1f
        if (scale == 1f && rotation == 0) return src
        val m = Matrix()
        m.postScale(scale, scale)
        if (rotation != 0) m.postRotate(rotation.toFloat())
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
}
