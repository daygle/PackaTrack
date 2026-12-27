# 📦 PackaTrack

[![Android CI](https://github.com/daygle/PackaTrack/actions/workflows/android-ci.yml/badge.svg)](https://github.com/daygle/PackaTrack/actions/workflows/android-ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Kotlin](https://img.shields.io/badge/kotlin-2.4.21-blue.svg?logo=kotlin)](http://kotlinlang.org)
[![Platform](https://img.shields.io/badge/platform-Android-green.svg?logo=android)](https://www.android.com)

**PackaTrack** is a modern, native Android application designed to handle the complexities of international package tracking. It specializes in tracking shipments from **AliExpress**, **Cainiao**, **Australia Post**, and **iMile**, with a focus on solving the "renumbering" and "consolidation" problems that often leave users confused.

---

## ✨ Key Features

- 🔄 **Smart Renumbering Detection**: PackaTrack automatically notices when a parcel receives a new tracking number mid-journey (e.g., transitioning from China to local delivery).
- 📦 **Consolidation Support**: Manage multiple AliExpress orders consolidated into a single physical shipment.
- 🏗️ **Multi-Courier Timelines**: Attach multiple tracking numbers to a single parcel and see a unified, merged timeline of all scans.
- 🔔 **Intelligent Notifications**: Get alerted for delivered parcels, renumbering events, and combined shipments.
- 🎨 **Visual Transit Tracking**: At-a-glance color coding (Green, Yellow, Orange, Red) based on parcel age, with fully customizable day thresholds.
- 🛡️ **Privacy-First & Secure**:
    - **No Servers**: Your tracking data stays on your device.
    - **Encrypted Database**: At-rest encryption using **SQLCipher** (AES-256).
    - **Hardware Security**: Encryption keys are stored in the **Android Keystore System**.
- 🌓 **Modern UI**: Full Material 3 support with Light and Dark modes.

---

## 🛠 Tech Stack

- **Language**: Kotlin 2.4.21
- **UI**: Jetpack Compose (Material 3)
- **Architecture**: MVVM (ViewModels per screen), modularized by layer and feature
- **Database**: Room (with SQLCipher encryption)
- **Networking**: OkHttp 5.5.1
- **Background Work**: WorkManager
- **DI**: Hilt
- **Build**: Gradle 9.9.4 (wrapper) with Android Gradle Plugin 9.5.3, run on JDK 25

---

## 🚀 Getting Started

### Requirements
- **Android Studio Rabbit (2026.2) or newer** — the current stable release, which bundles **JDK 25**.
- **JDK 25** for command-line builds. Android Studio already provides it; for a standalone shell, point `JAVA_HOME` at a JDK 25 install. AGP 9.5 needs JDK 17 or newer, and 25 is the baseline this project is built and tested on (CI uses Temurin 25).
- **Android SDK Platform 37.2** — the project compiles against API 37.2. Android Studio installs it; on CI, AGP downloads it once the SDK licences are accepted.

### Installation
1.  Clone the repository.
2.  Open in Android Studio Rabbit (2026.2) or newer, keeping its bundled JDK 25 as the Gradle JDK (*Settings → Build, Execution, Deployment → Build Tools → Gradle*).
3.  Add your **Australia Post API Key** in the app settings if you need live local tracking.

### Build & Test
```bash
# Build the debug APK
./gradlew :app:assembleDebug

# Run unit tests (Core logic)
./gradlew :core:testDebugUnitTest

# Build the release App Bundle
./gradlew bundleRelease
```

Signing, tagging a release and publishing to Google Play are covered in [RELEASING.md](RELEASING.md).

---

## 📡 Carrier Support

| Carrier | Source | Credentials Required |
| :--- | :--- | :--- |
| **Cainiao UBI** | Public Global Detail API | None |
| **Australia Post** | Official Digital API v2 | `AUTH-KEY` (Free from developers.auspost.com.au) |
| **iMile** | Customer Track Endpoint | None |
| **Aramex** | Public Shipment Endpoint | None |
| **Morning Global** | Web tracker link only (no scans in the app) | None |
| **SpeedPAK** | Web tracker link only (no scans in the app) | None |

---

## 🏗 Project Architecture

PackaTrack is split into layered modules so the tracking logic stays testable on the plain JVM:

### 🧩 `core` (tracking engine)
- **Parsers**: Normalize raw carrier data (Cainiao, AU Post, iMile, Aramex).
- **Detectors**: Carrier detection from number formats, duplicate-leg and shared-number detection.
- **Change Log**: Progress and consolidation detection, and the wording of parcel changes.
- **Database entities**: The Room tables shared by every layer.

### 💾 `data` (infrastructure)
- **Repository**: Orchestrates data flow between the carrier fetchers and the local Room database.
- **Security**: SQLCipher database encryption with a Keystore-wrapped key; Keystore-encrypted secrets.
- **Backup**: Passphrase-encrypted export/import of your tracking history.
- **Background work**: Periodic sync, Gmail Smart Import and notifications.

### 🖼 `feature:*` (UI)
- `feature:home`, `feature:detail`, `feature:settings`: Compose screens with their ViewModels.
- `feature:common`: Shared theme, components, strings and display helpers.

### 📱 `app`
The application shell: Hilt setup, navigation, biometric lock and worker scheduling.

---

## 🔒 Security & Privacy

We value your privacy. PackaTrack does not use any intermediate servers to store your data. Your tracking history is fetched directly from the carriers and stored locally in a secure, encrypted database.

### 🔐 App Lock

App Lock is a UI gate, not encryption. While it is on, PackaTrack asks for a biometric or your
device PIN, pattern or password before showing your parcels, sets `FLAG_SECURE` so screenshots
and the app-switcher thumbnail are blanked, and hides parcel details from notifications while
the device is locked. On Android 11 and newer, each unlock is also confirmed by the Android Keystore,
so the app does not just trust that the prompt succeeded.

It deliberately fails open: if a device has no biometrics and no screen lock at all, the app
opens instead of trapping you outside your own tracking history. It also does not encrypt the
database on its own, so someone holding your unlocked device - or with root or a device backup -
can still read your data. The cryptographic boundary in PackaTrack is the passphrase on portable
backups.

For more information, please see our [SECURITY.md](SECURITY.md) and [LICENSE](LICENSE).

---

## 🤝 Contributing

Contributions are welcome! Please feel free to submit a Pull Request.

1.  Fork the Project.
2.  Create your Feature Branch (`git checkout -b feature/AmazingFeature`).
3.  Commit your Changes (`git commit -m 'Add some AmazingFeature'`).
4.  Push to the Branch (`git push origin feature/AmazingFeature`).
5.  Open a Pull Request.

---

Developed with ❤️ for the global shopping community.
