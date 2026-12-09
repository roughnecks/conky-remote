# ConkyRemote 🖥️📱

[![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-blue.svg?style=flat&logo=kotlin)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-M3-green.svg?style=flat&logo=jetpackcompose)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Material%20Design-3-purple.svg?style=flat&logo=materialdesign)](https://m3.material.io)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20%28API%2026%2B%29-brightgreen.svg?style=flat&logo=android)](https://developer.android.com)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A modern, highly efficient Material 3 Android application designed for real-time remote Linux system statistics monitoring over SSH. Inspired by desktop status monitors such as **Conky** and Linux monitoring dashboards like **btop**, ConkyRemote provides sleek, responsive, and secure telemetry visualization directly on your mobile device.

### 📱 Main Navigation Tabs
The app is organized into four core navigation tabs:
- 🎛️ **Dashboard**: Real-time system metrics, CPU core gauges, top processes, and 0ms profile switching.
- ⚙️ **Profiles**: Connection management, active pre-flight SSH validation, threshold settings, and JSON backup/restore.
- 📈 **CPU Graph**: Real-time CPU usage session recording, canvas-rendered line chart, and session statistics.
- 📋 **Event Log**: Timestamped application log viewer with level filtering (INFO, WARN, ERROR) and clipboard export.

---

## 🌟 Feature Highlights

- 🚀 **Multi-Server SSH Connection Pool**: Instant 0ms profile switching on the dashboard with persistent concurrent SSH sessions across all configured servers.
- 🌐 **Global Multi-Server Background Monitoring**: Foreground service continuously monitors all configured servers in parallel and displays aggregated status notifications.
- 🎯 **Per-Profile Threshold Alerts**: Individual CPU, RAM, and Disk threshold configurations and high-importance warning notifications per server profile.

- 📈 **CPU Graph & Real-time Charting Tab**:
  - **Manual Session Recording**: Manual start/stop session recording (1 server graph at a time).
  - **Fixed Y-Axis Scale**: Fixed 0%–100% Y-axis scale with reference grid lines.
  - **Elapsed Time X-Axis**: Dynamic timeline display (`0s` to `mm:ss`).
  - **Canvas-Rendered Chart**: Smooth line chart with gradient fill rendered on a Compose Canvas.
  - **Real-Time Session Statistics**: Live tracking of Average CPU Usage %, Max CPU Usage %, and Session Duration.
  - **Clean In-Memory Reset**: Automatic reset of recorded points upon stopping recording or closing the app.

- 📊 **Real-Time System Metrics**:
  - **CPU Usage**: Advanced `/proc/stat` delta calculation algorithm inspired by `btop` for precise usage percentage across single and multi-core systems.
  - **Memory & Swap**: Comprehensive RAM and SWAP consumption tracking with breakdown of total, used, free, and cached memory.
  - **Disk Utilization**: Primary storage partition capacity and mount usage tracking.
  - **Load Average**: 1-minute, 5-minute, and 15-minute system load monitoring.
  - **Network Throughput**: Real-time Rx/Tx network bandwidth calculation (KB/s and MB/s).
  - **System Uptime**: Live host uptime counter display.

- ⚙️ **CPU Hardware & Top Process Detection**:
  - **Hardware Inspection**: Detection of CPU model name, current frequency in GHz, and physical/logical core counts.
  - **Process Tracking**: Real-time identification of top CPU and top RAM consumer processes, including running user identification (excluding diagnostic shell wrapper tools).

- 🔐 **Persistent SSH Connections & ED25519 Support**:
  - **SSH Infrastructure**: Powered by **JSch** combined with the **BouncyCastle** security provider for full support of modern key algorithms including `ED25519`, `RSA`, and `ECDSA`.
  - **Performance & Stability**: Optimized sub-30ms polling latency with automated SSH Keep-Alive, session recycling, and automatic reconnect capabilities.

- 🛡️ **Hardware-Backed Encrypted Credential Storage**:
  - Secure credential protection using Android KeyStore-backed AES-256 GCM encryption via `EncryptedSharedPreferences`.
  - Protection for SSH private keys, passphrases, passwords, and custom port configurations.

- 🔔 **Background Service & Threshold Alerts**:
  - **Foreground Service**: Continuous status updates with persistent status bar notification displaying active server stats and total monitored servers count.
  - **Threshold Notifications**: High-importance notifications showing exact server names triggered when system thresholds are exceeded (e.g., CPU > 80% sustained across 5 consecutive ticks, RAM > 75%, Disk > 75%).

- 📋 **Application Event Log Tab**:
  - Comprehensive, timestamped logging for SSH connection state changes, credential events, profile edits, and threshold alert triggers.
  - Interactive log level filtering (INFO, WARN, ERROR) and single-tap log export to the system clipboard.

- ⚙️ **Profile Management & JSON Import/Export**:
  - **Connection Validation**: Active pre-flight SSH verification before saving new host profiles.
  - **Full CRUD Support**: Manage multiple remote host profiles easily with individual threshold configurations.
  - **Backup & Restore**: Portable JSON import and export functionality for quick deployment across devices.

---

## 📋 Prerequisites & Building Instructions

### Prerequisites
- **JDK 17** or higher
- **Android Studio** (Ladybug / Jellyfish or newer recommended)
- **Android SDK**: `compileSdk 35`, `minSdk 26` (Android 8.0 Oreo+)

### Building from Source

#### Debug Build
To build the debug APK:

```bash
./gradlew assembleDebug
```
The output APK will be located in `app/build/outputs/apk/debug/app-debug.apk`.

#### Release Build
To build the release APK:

```bash
./gradlew assembleRelease
```
The output APK will be located in `app/build/outputs/apk/release/app-release-unsigned.apk`.

#### Running Tests
To execute unit tests across the project:

```bash
./gradlew testDebugUnitTest
```

---

## 📜 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
