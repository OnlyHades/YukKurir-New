# YUK KURIR

Platform kurir antar **barang dan makanan** (tanpa angkut penumpang) dengan mekanisme mirip Grab/Gojek. Terdiri dari dua aplikasi Android:

| Aplikasi | Package | Fungsi |
|---|---|---|
| **YUK KURIR** | `id.yukkurir.customer` | Pelanggan memesan antar barang/makanan, melacak kurir di peta, bayar tunai atau YukPay, memberi rating |
| **YUK KURIR Mitra** | `id.yukkurir.driver` | Kurir mendaftar + verifikasi dokumen, online/offline, menerima orderan, navigasi, pendapatan, dompet |

## Fitur

**Pelanggan**
- Daftar/masuk dengan email dan kata sandi, lupa kata sandi
- Pilih layanan Kirim Barang atau Antar Makanan
- Cari alamat (OpenStreetMap/Nominatim), pilih titik di peta, atau pakai lokasi saat ini
- Estimasi ongkos transparan (jarak, ukuran, berat) sebelum memesan
- Bayar tunai atau YukPay (dompet)
- Pelacakan kurir real-time di peta, rute, kode pesanan, telepon kurir
- Batalkan, cari ulang kurir, beri rating, riwayat pesanan
- Dompet: top up (simulasi), riwayat transaksi

**Mitra Kurir**
- Pendaftaran dengan foto KTP, SIM, kendaraan, selfie. Status: menunggu, disetujui, ditolak, dinonaktifkan
- Tombol Mulai/Berhenti Bekerja, posisi GPS dikirim real-time (layanan latar depan)
- Orderan dalam radius 8 km muncul dengan hitung mundur 25 detik, notifikasi dan getar. Siapa cepat menerima, dia dapat
- Alur kerja: menuju jemput, tiba, ambil barang, antar, selesai, dengan tombol navigasi dan telepon
- Pendapatan bersih 80% per order, grafik 7 hari, riwayat; dompet dengan potongan biaya layanan untuk order tunai

## Struktur

```
core/       modul bersama: model, Firebase (Auth + Firestore), peta OSM, komponen UI
customer/   aplikasi Pelanggan
driver/     aplikasi Mitra Kurir
firestore.rules   aturan keamanan database
docs/       SETUP_FIREBASE.md (panduan setup), ARCHITECTURE.md (rancangan sistem)
```

Teknologi: Kotlin 2.0, Jetpack Compose (Material 3), Firebase Auth + Firestore, osmdroid (OpenStreetMap), OSRM (rute), Nominatim (geocoding), Fused Location.

## Cara membuat APK

1. Ikuti **[docs/SETUP_FIREBASE.md](docs/SETUP_FIREBASE.md)**: buat project Firebase, unduh dua `google-services.json`, taruh di `customer/` dan `driver/`.
2. Push seluruh isi folder ini ke repository GitHub.
3. Tab **Actions > Build APK > Run workflow**.
4. Unduh artifact `YukKurir-Pelanggan-apk` dan `YukKurir-Mitra-apk`, lalu pasang di HP (izinkan "install dari sumber tidak dikenal").

Build lokal (butuh Android SDK dan JDK 17):

```
./gradlew :customer:assembleDebug :driver:assembleDebug
```

APK ada di `customer/build/outputs/apk/debug/` dan `driver/build/outputs/apk/debug/`.

## Status

Prototipe yang berjalan end-to-end, tetapi belum siap produksi: top up adalah simulasi, saldo dihitung di aplikasi, dan notifikasi hanya saat kurir online. Daftar batasan dan langkah menuju produksi ada di `docs/SETUP_FIREBASE.md` dan `docs/ARCHITECTURE.md`.
