# ConkyRemote

[![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-blue.svg?style=flat&logo=kotlin)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-M3-green.svg?style=flat&logo=jetpackcompose)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Material%20Design-3-purple.svg?style=flat&logo=materialdesign)](https://m3.material.io)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20%28API%2026%2B%29-brightgreen.svg?style=flat&logo=android)](https://developer.android.com)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

ConkyRemote is a Material 3 Android application for real-time monitoring of remote Linux systems over SSH. It is inspired by desktop status monitors such as Conky and btop.

## Contents

- [Features](#features)
- [Server Requirements](#server-requirements)
- [Building from Source](#building-from-source)
- [Donate](#donate)
- [License](#license)

## Features

The app is organized into four tabs: Dashboard, Profiles, CPU Graph and Event Log.

### Dashboard

- **CPU:** total usage computed from `/proc/stat` deltas, model name, frequency and core count.
- **Memory:** RAM and swap usage.
- **Disk:** capacity and usage of the root partition.
- **System:** load average (1, 5 and 15 minutes) and uptime.
- **Network:** Rx/Tx throughput.
- **Top processes:**
  - CPU: computed from `/proc/<pid>/stat` deltas between two polls, on the same 0-100% scale as total usage.
  - RAM: the largest memory consumer, excluding common shell and diagnostic tools.
- **Profile switching:** SSH sessions are kept open, so switching between servers is immediate.

### Profiles

- Create, edit, disable and delete server profiles.
- SSH connection check before saving a new profile.
- Per-server CPU, RAM and disk thresholds.
- JSON import and export for backups and moving between devices.

### CPU Graph

- Manual start and stop of a recording session, one server at a time.
- Line chart with a fixed 0-100% Y axis and elapsed time on the X axis.
- Average CPU, maximum CPU and session duration.
- Recorded points are kept in memory only and are cleared when recording stops or the app is closed.

### Event Log

- Timestamped entries for connection changes, credential events, profile edits and threshold alerts.
- Filtering by level (INFO, WARN, ERROR).
- Export to the clipboard.

### Background Monitoring and Alerts

- A foreground service monitors all enabled servers and shows a persistent status notification.
- High-priority notifications name the server which exceeded a threshold. CPU alerts require the threshold to be exceeded for 5 consecutive polls.

### SSH and Security

- SSH is handled by JSch with the BouncyCastle provider, supporting `ED25519`, `RSA` and `ECDSA` keys.
- Keep-alive and automatic reconnection.
- Passwords, private keys and passphrases are stored with AES-256 GCM encryption through `EncryptedSharedPreferences`, backed by the Android KeyStore.

## Server Requirements

A Linux host reachable over SSH, with `/proc`, `free`, `df`, `ps` (procps), `awk` and `nproc` available.

## Building from Source

### Prerequisites

- JDK 17 or higher
- Android Studio (Jellyfish, Ladybug or newer)
- Android SDK: `compileSdk 35`, `minSdk 26` (Android 8.0 or newer)

### Debug Build

```bash
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

### Release Build

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`

### Unit Tests

```bash
./gradlew testDebugUnitTest
```

## Donate

Every donation is greatly appreciated.

- [LiberaPay](https://liberapay.com/roughnecks/)
- [Ko-Fi](https://ko-fi.com/roughnecks)
- [Paypal](https://www.paypal.me/simcana)

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.
