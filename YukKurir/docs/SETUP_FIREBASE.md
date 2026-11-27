# Setup Firebase untuk YUK KURIR

Dua aplikasi (Pelanggan dan Mitra) memakai **satu project Firebase** yang sama. Semua langkah di bawah memakai paket gratis (Spark). Tidak perlu kartu kredit, tidak perlu Firebase Storage, tidak perlu Cloud Functions.

## 1. Buat project

1. Buka <https://console.firebase.google.com> lalu **Add project**. Nama bebas, mis. `yuk-kurir`. Google Analytics boleh dimatikan.

## 2. Daftarkan dua aplikasi Android

Di halaman project, klik ikon Android (**Add app**) dua kali:

| Aplikasi | Package name (harus persis) |
|---|---|
| Pelanggan | `id.yukkurir.customer` |
| Mitra Kurir | `id.yukkurir.driver` |

Untuk masing-masing, unduh **`google-services.json`**. Setiap file berbeda karena berisi App ID yang berbeda. Lewati langkah "Add Firebase SDK" karena sudah ada di proyek.

## 3. Taruh `google-services.json`

```
YukKurir/
├── customer/google-services.json   <- file milik id.yukkurir.customer
└── driver/google-services.json     <- file milik id.yukkurir.driver
```

Jangan tertukar. Jika kedua file belum ada, APK tetap jadi, tetapi aplikasi hanya menampilkan layar "Firebase belum disiapkan".

## 4. Aktifkan Authentication

**Build > Authentication > Get started > Sign-in method > Email/Password > Enable.**

## 5. Buat Firestore dan pasang aturan

1. **Build > Firestore Database > Create database**. Pilih lokasi terdekat (mis. `asia-southeast2` Jakarta), mode **production**.
2. Tab **Rules**: hapus isi lama, tempel seluruh isi file `firestore.rules` dari repository ini, klik **Publish**.

## 6. (Disarankan untuk uji coba) Mode setuju otomatis kurir

Supaya Anda tidak perlu menyetujui kurir satu per satu saat menguji:

1. Firestore > **Start collection** > Collection ID: `config`.
2. Document ID: `app`. Tambah field `autoApproveDrivers` bertipe **boolean** bernilai `true`.

Untuk produksi, hapus field itu (atau set `false`) dan setujui kurir secara manual (langkah 7).

## 7. Menyetujui kurir secara manual

1. Kurir mendaftar lewat aplikasi Mitra, mengisi data dan 4 foto. Statusnya menjadi `pending`.
2. Di Firestore buka koleksi `driverDocs`, dokumen dengan UID kurir, periksa foto (base64) bila perlu.
3. Buka koleksi `drivers`, dokumen dengan UID yang sama, ubah field `status` menjadi:
   - `approved` untuk menyetujui,
   - `rejected` dan isi `rejectReason` untuk menolak (kurir bisa memperbaiki dan mengirim ulang),
   - `suspended` untuk menonaktifkan.

Layar kurir otomatis berganti begitu status berubah.

## 8. Build APK

Di GitHub: tab **Actions > Build APK > Run workflow**. Setelah selesai, unduh artifact `YukKurir-Pelanggan-apk` dan `YukKurir-Mitra-apk`.

Penting: `google-services.json` harus ikut di-commit ke repository (private repo sangat disarankan) supaya build GitHub memakainya.

## Tes dua perangkat

1. HP A: pasang aplikasi Pelanggan, daftar akun pelanggan.
2. HP B: pasang aplikasi Mitra, daftar akun kurir, lengkapi dokumen, tunggu/ambil persetujuan.
3. HP B: **Mulai Bekerja** (izinkan lokasi dan notifikasi).
4. HP A: top up YukPay (simulasi) atau pilih bayar tunai, pesan antar. Orderan muncul di HP B dalam hitungan detik.
5. HP B: Terima, lalu ikuti tahap Tiba, Ambil, Antar, Selesai. HP A melihat posisi kurir bergerak, lalu memberi rating.

Catatan: kurir hanya melihat order dalam radius 8 km dari posisinya, jadi pada uji coba satu rumah pastikan lokasi jemput dekat dengan HP kurir.

## Batasan tahap prototipe

- **Top up dan penarikan dompet adalah simulasi**, belum terhubung ke payment gateway (Midtrans/Xendit, dll).
- Saldo dan penyelesaian pesanan dihitung di aplikasi, jadi belum aman dari kecurangan. Untuk produksi pindahkan ke Cloud Functions (paket Blaze).
- Notifikasi orderan memakai layanan latar depan (foreground service) saat kurir online. Jika kurir offline atau aplikasi dimatikan paksa, notifikasi tidak masuk. Untuk itu perlu Firebase Cloud Messaging + Cloud Functions.
- Pencarian alamat memakai server publik Nominatim dan rute memakai server demo OSRM. Keduanya hanya untuk pemakaian ringan; untuk produksi gunakan layanan sendiri atau berbayar.
- Foto dokumen disimpan terkompresi di Firestore (batas 1 MB per dokumen). Untuk produksi pakai Firebase Storage.
