# S3FS — Adaptive S3-Compatible Android Client

**S3FS** is a native Kotlin + Jetpack Compose Android application (`minSdk 26`, `targetSdk 35`) for browsing, uploading, and downloading files between local device storage and any S3-compatible object storage (AWS S3, MinIO, Ceph RGW, Garage, SeaweedFS, Cloudflare R2, Wasabi, Backblaze B2).

## Implemented Features

- **Connection Manager**: Add, rename, edit, duplicate, remove, ping/test latency, and switch between multiple S3-compatible endpoints (IP or domain, custom port, HTTP/HTTPS, path-style or virtual-host, region, bucket, access key, and Android Keystore-backed secret key).
- **Local ↔ S3 File Browser**:
  - Dual-pane commander on Tablets, Foldables, and **Samsung DeX / Android Desktop** (`WindowWidthSizeClass.Expanded`)
  - Segmented switcher on compact phones
  - Breadcrumbs, quick storage shortcuts, search filters, folder creation, S3 object rename, metadata inspection, and multi-select batch upload/download (including recursive folders)
- **On-Device Chunked Streaming Encryption (`S3FSENC1`)**:
  - Toggle ON/OFF at any time (mix encrypted and plain objects in the same bucket)
  - Algorithms: `AES-256-GCM`, `ChaCha20-Poly1305`, and `AES-256-CTR + HMAC-SHA256`
  - Printable/masked 256-bit key backup, 1-tap copy, key generation, key restore/import, and multi-key keyring so older encrypted files auto-decrypt on download
- **Adaptive Network & Parallel Multipart Engine**:
  - Live `NetworkMonitor` tunes concurrency & multipart chunk size for **LAN/Ethernet (8x)**, **5G (8x)**, **Wi-Fi (6x)**, **4G LTE (4x)**, and **Slow/Constrained (2x)** networks
  - Real-time speed (EMA), average speed, elapsed duration, ETA, and active parallel worker telemetry
  - Persists multipart upload parts in Room (`s3fs.db`), suspends on network loss (`WAITING_NETWORK`), auto-resumes on network restore, and retries transient errors with exponential backoff + jitter
- **Background & System Integration**:
  - Foreground service (`dataSync`) with live notification & WakeLock
  - Onboarding & Settings permission controls for Notifications, Battery Optimization exemption, Display Over Other Apps (Floating Speed HUD), and All Files Storage Access

## Building

Open `/home/aqib/.gemini/antigravity/scratch/S3FS` in **Android Studio** (JDK 17 + Android SDK 35) and run **Build > Make Project** or **Run 'app'**, or via Gradle once Android SDK & JDK 17 are installed:

```bash
gradle testDebugUnitTest assembleDebug
```
