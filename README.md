# Ubuntu CLI Mobile

Aplikasi Android untuk menjalankan Ubuntu CLI rootless langsung di antarmuka terminal. Ubuntu dijalankan dari rootfs di dalam sandbox aplikasi dengan PRoot. Aplikasi tidak mengganti kernel Android dan tidak memerlukan root perangkat atau Termux terpisah.

## Lingkup

- Terminal Android berbasis Compose, sesi multi-tab, riwayat, tombol kontrol, dan warna ANSI.
- Ubuntu Base 24.04 ARM64/armhf sebagai rootfs awal, dipilih sesuai ABI Android dan diunduh ke penyimpanan privat aplikasi.
- Perintah Linux dan `apt` dijalankan melalui runtime PRoot yang dikemas sesuai ABI perangkat.
- Akses penyimpanan bersama Android bersifat opsional: setelah pengguna mengizinkan **Kelola semua file** di Setelan, folder bersama di-bind ke Ubuntu pada `/mnt/android-storage`.
- Ubuntu menggunakan kernel host Android yang sama.
- Tidak ada desktop Ubuntu, XFCE, X11, Termux:X11, VNC/noVNC, atau jendela GUI Linux.

## Memulai

1. Buka aplikasi dan sambungkan ke internet. Pastikan tersedia ruang penyimpanan untuk rootfs dan paket yang akan dipasang.
2. Jalankan `ubuntu-status` untuk memeriksa PRoot serta rootfs.
3. Jalankan `ubuntu-install` satu kali. Aplikasi memilih Ubuntu Base ARM64 atau armhf resmi dari Canonical sesuai ABI Android, lalu mengekstraknya ke data privat aplikasi.
4. Setelah selesai, jalankan `apt update`, kemudian pasang paket CLI yang diperlukan, misalnya `apt install python3 git`.
5. Opsional: ketuk ikon folder pada toolbar dan aktifkan izin akses berkas bila Anda ingin Ubuntu membaca/menulis penyimpanan bersama.
6. Gunakan perintah Linux biasa seperti `pwd`, `ls -la`, `python3 --version`, atau `git --version`. Dengan izin storage, folder bersama tersedia di `/mnt/android-storage`.

```sh
ubuntu-status
ubuntu-install
apt update
apt install python3 git
python3 --version
ls /mnt/android-storage
```

## Arsitektur

```text
Terminal Android (Jetpack Compose)
        │
        └── ProcessBuilder → PRoot native untuk ABI perangkat
                                  │
                                  └── Ubuntu Base ARM64/armhf rootfs
                                           └── apt + aplikasi CLI

Kernel: kernel Android pada perangkat (bersama, tanpa root)
```

Command dijalankan di proses shell Ubuntu untuk setiap pengiriman. Direktori kerja dan variabel yang dikelola aplikasi dipertahankan antar-command. Shell interaktif yang memerlukan TTY penuh seperti `nano`, `top` interaktif, atau `tmux` belum dijamin bekerja sama seperti di terminal Linux desktop.

## Batasan Android rootless

PRoot menyediakan UID root virtual di dalam rootfs, bukan root perangkat. Karena itu, aplikasi tidak dapat memuat modul atau mengganti kernel, melewati izin Android untuk perangkat keras, atau menjamin layanan `systemd`/fitur kernel yang memerlukan init, cgroup, atau akses tingkat sistem. Akses penyimpanan bersama memerlukan persetujuan khusus Android dan tetap tidak membuka data privat aplikasi lain. Saat command aktif, layar ditahan tetap menyala; Android tetap dapat menghentikan proses di latar belakang. Untuk tugas panjang, jangan paksa aplikasi berhenti dan atur baterai ke **Unrestricted/Tidak dibatasi** secara manual jika tersedia.

Paket CLI biasa yang tidak membutuhkan root perangkat atau fitur kernel khusus adalah sasaran utama. Aplikasi ini bukan VM dan bukan instalasi Ubuntu penuh yang mengambil alih Android.

## Build

Persyaratan: JDK 21 dan Android SDK yang cocok dengan `compileSdk` project.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Biner PRoot dan `libtalloc.so` untuk ABI yang didukung berada di `app/src/main/jniLibs/<abi>/`. Lihat [`docs/BUILDING_PROOT.md`](docs/BUILDING_PROOT.md) untuk detail pembaruan biner.

## Keamanan

Rootfs diunduh lewat HTTPS dari server image resmi Ubuntu. Izin akses semua file hanya diminta bila pengguna memilihnya sendiri dan dapat dicabut dari Setelan. Perintah yang dimasukkan pengguna dieksekusi di dalam rootfs melalui PRoot. PRoot bukan batas isolasi sekuat VM; jangan menjalankan skrip dari sumber yang tidak dipercaya.
