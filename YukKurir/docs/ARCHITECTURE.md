# Arsitektur YUK KURIR

Tiga modul Gradle:

| Modul | Isi | applicationId |
|---|---|---|
| `core` | model, tarif, repository Firebase, geo (OpenStreetMap), lokasi GPS, UI bersama | (library) |
| `customer` | aplikasi **YUK KURIR** untuk pelanggan | `id.yukkurir.customer` |
| `driver` | aplikasi **YUK KURIR Mitra** untuk kurir | `id.yukkurir.driver` |

Backend: **Firebase** (Authentication email/password + Cloud Firestore). Peta: **OpenStreetMap**
(osmdroid), pencarian alamat **Nominatim**, rute **OSRM**.

## Model data Firestore

| Koleksi | Dokumen | Isi penting |
|---|---|---|
| `users/{uid}` | profil | name, phone, email, role (`customer` / `driver`) |
| `drivers/{uid}` | profil kurir | status (`incomplete/pending/approved/rejected/suspended`), vehicle*, online, busy, lat, lon, locUpdatedAt, ratingSum, ratingCount |
| `driverDocs/{uid}` | foto KTP/SIM/kendaraan/selfie | base64 JPEG terkompresi (hanya pemilik + admin) |
| `orders/{id}` | pesanan | customerId, pickup/dropoff {name,address,lat,lon}, fare, payment, status, driverId, driverLat/Lon, `active`, `live`, searchStartedAt, ... |
| `wallets/{uid}` | saldo | balance (+ subkoleksi `transactions`) |
| `config/app` | pengaturan | `autoApproveDrivers: true` untuk mode uji |

## Alur pesanan

1. Pelanggan memilih jemput/tujuan, rute dihitung OSRM, tarif dihitung `Fare.estimate`.
2. `OrderRepo.create` -> order `searching` (pembayaran YukPay langsung memotong saldo).
3. **Order disiarkan** ke semua kurir online di radius `OFFER_RADIUS_KM` dari titik jemput; kurir pertama yang menekan
   Terima menang (transaksi atomik `OrderRepo.accept`).
4. `accepted` -> `arrived` -> `delivering` -> `completed` (`advance` / `complete`). Saat selesai, saldo
   dicairkan atomik: YukPay -> bagian kurir masuk dompet; Tunai -> biaya layanan 20% dipotong dari dompet kurir.
5. Tidak ada yang menerima dalam `SEARCH_TIMEOUT_MS` -> pelanggan menandai `no_driver` (saldo dikembalikan).
6. Pelanggan memberi rating -> `OrderRepo.rate`.

Field `live` = pesanan masih tampil di layar pelanggan; `active` = sedang dikerjakan kurir.

## Batasan prototipe

- Logika saldo/status berjalan di aplikasi. Untuk produksi pindahkan ke Cloud Functions.
- Top up dompet = simulasi. Produksi: payment gateway lewat server.
- Server publik Nominatim & OSRM hanya untuk percobaan.
- Notifikasi order masuk memakai foreground service (kurir harus online); belum FCM.
- Foto dokumen disimpan di Firestore (terkompresi) karena Firebase Storage umumnya butuh paket berbayar.
