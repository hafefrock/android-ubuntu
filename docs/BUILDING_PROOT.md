# PRoot untuk Ubuntu CLI Android

Runtime aplikasi memanggil biner PRoot sebagai proses anak Android dan mengekstrak rootfs Ubuntu ke penyimpanan privat aplikasi. Tidak ada aplikasi Termux terpisah yang diperlukan pada jalur terminal utama.

## Artefak yang diperlukan

Setiap ABI di `app/src/main/jniLibs/` harus memiliki:

```text
<abi>/libproot.so
<abi>/libtalloc.so
```

Nama `libproot.so` dipakai agar Android mengemas biner bersama native libraries dan mengekstraknya ke direktori yang dapat dijalankan. `libtalloc.so` adalah dependensi dinamisnya. Saat proses dimulai, `ProotRuntime` menambahkan direktori tersebut ke `LD_LIBRARY_PATH`.

ABI saat ini:

- `arm64-v8a` — utama untuk Redmi A3 dan perangkat ARM64.
- `armeabi-v7a` — dukungan kompatibilitas 32-bit.

## Memperbarui biner PRoot

Workflow `.github/workflows/build-proot.yml` mengunduh paket `proot` dan `libtalloc` ARM/ARM64 dari repositori paket Termux, mengekstrak kedua file, lalu menaruhnya ke folder `jniLibs` yang sesuai. Jalankan workflow secara manual dari tab **Actions** setelah memeriksa perubahan artefaknya.

Biner tersebut dibangun untuk Android/Bionic. Jangan menggantinya dengan PRoot Linux/glibc biasa karena binary tersebut tidak kompatibel dengan linker Android.

## Ubuntu rootfs

Perintah `ubuntu-install` memilih Ubuntu Base 24.04 yang sesuai ABI Android dari server image Canonical:

```text
https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.4-base-arm64.tar.gz
https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.4-base-armhf.tar.gz
```

Rootfs `arm64` dipakai jika Android menyediakan ABI `arm64-v8a`; jika tidak, runtime memilih `armhf` untuk `armeabi-v7a`. Rootfs diunduh dan diekstrak ketika diminta pengguna. Setiap command Ubuntu dijalankan melalui `ProcessBuilder` → PRoot → `/bin/sh -c` di rootfs privat aplikasi. Resolver DNS diperbarui dari konfigurasi jaringan aktif Android saat proses dijalankan.

## Penyimpanan bersama (opsional)

Pada Android 11+, pengguna dapat memilih ikon folder di toolbar dan mengaktifkan izin khusus **Kelola semua file** di Setelan. Hanya saat izin itu aktif, runtime meng-bind `/storage/emulated/0` ke `/mnt/android-storage` di dalam Ubuntu dan mengekspor `ANDROID_SHARED_STORAGE=/mnt/android-storage`. Perintah `ubuntu-status` menampilkan status akses. Izin dapat dicabut kapan saja; Android tetap membatasi data privat aplikasi lain dan beberapa direktori sistem/aplikasi.

Saat salah satu command berjalan di foreground, Activity menjaga layar tetap menyala agar tugas tidak terhenti akibat timeout layar. Ini tidak mengubah kebijakan proses latar Android; untuk tugas panjang pengguna perlu membiarkan aplikasi berjalan dan dapat memilih pengaturan baterai **Unrestricted/Tidak dibatasi** secara manual.

## Verifikasi manual

1. Build dan pasang APK debug.
2. Jalankan `ubuntu-status`; PRoot harus tersedia untuk ABI perangkat.
3. Jalankan `ubuntu-install` dengan internet dan ruang penyimpanan yang cukup.
4. Setelah instalasi, jalankan `apt update`, lalu perintah seperti `uname -a`, `pwd`, dan `apt install python3`.

PRoot hanya memberi root virtual di dalam rootfs. Operasi yang membutuhkan hak root perangkat, kernel module, init/systemd, atau kemampuan kernel khusus tetap tidak didukung.
