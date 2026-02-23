# 🕌 KıbleYön — Android Kıble Yönü Uygulaması

![Android](https://img.shields.io/badge/Android-API%2026%2B-brightgreen?logo=android)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-purple?logo=kotlin)
![License](https://img.shields.io/badge/License-MIT-blue)

> **TR:** Kıble yönünü yüksek hassasiyetle gösteren, internet bağlantısı gerektirmeyen Android uygulaması.  
> **EN:** A high-accuracy Qibla direction finder for Android — works fully offline.

---

## 📋 İçindekiler / Table of Contents

1. [Uygulama Özeti / Overview](#-uygulama-özeti--overview)
2. [Özellikler / Features](#-özellikler--features)
3. [Teknik Mimari / Architecture](#-teknik-mimari--architecture)
4. [Kurulum & Build / Setup & Build](#-kurulum--build--setup--build)
5. [İzinler / Permissions](#-izinler--permissions)
6. [Modül Yapısı / Module Structure](#-modül-yapısı--module-structure)
7. [Kıble Formülü / Qibla Formula](#-kıble-formülü--qibla-formula)
8. [Test Çalıştırma / Running Tests](#-test-çalıştırma--running-tests)
9. [Güvenlik / Security](#-güvenlik--security)
10. [Katkıda Bulunma / Contributing](#-katkıda-bulunma--contributing)
11. [Lisans / License](#-lisans--license)

---

## 🌍 Uygulama Özeti / Overview

**TR:** KıbleYön, `TYPE_ROTATION_VECTOR` sensörü ve Fused Location Provider kullanarak kullanıcının konumuna göre Kabe'nin tam yönünü hesaplar ve gerçek zamanlı olarak gösterir. Tüm hesaplamalar cihaz üzerinde yapılır; internet bağlantısı gerekmez.

**EN:** KıbleYön calculates and displays the precise direction to the Kaaba using the device's rotation vector sensor and GPS. All computation runs on-device with no internet connection required.

> TODO: Screenshot — `docs/screenshots/main_screen.png`

---

## ✅ Özellikler / Features

| Özellik / Feature | Açıklama / Description |
|---|---|
| ✅ Rotation Vector Sensor | En hassas pusula yöntemi / Most accurate compass method |
| ✅ Fused Location Provider | Pil dostu GPS / Battery-efficient GPS |
| ✅ Circular Low-Pass Filter | Yumuşak iğne animasyonu / Smooth needle animation (α=0.15) |
| ✅ Great Circle Bearing | Matematiksel doğruluk / Mathematical accuracy |
| ✅ Manyetik Kalibrasyon Uyarısı | Yanlış okuma önleme / Prevents misreadings |
| ✅ Runtime İzin Yönetimi | API 23+ uyumlu / API 23+ compatible |
| ✅ Kabe'ye Mesafe | Haversine formülü ile km cinsinden / km via Haversine |
| ✅ Dark Mode | `values-night/themes.xml` ile otomatik / Automatic |
| ✅ Offline Çalışır | İnternet gerekmez / No internet required |

---

## 🏗️ Teknik Mimari / Architecture

Uygulama **MVVM + StateFlow** mimarisi kullanır. Tek yönlü veri akışı:

```
Rotation Vector Sensor ──→ CompassSensorManager ──→ QiblaViewModel ──→ CompassView
GPS (Fused Location)   ──→ LocationProvider     ──→       │
                                                      QiblaCalculator
                                                     (Great Circle Formula)
```

### Katmanlar / Layers

| Katman | Bileşen | Android Bağımlılığı |
|--------|---------|---------------------|
| Math   | [`QiblaCalculator`](app/src/main/java/com/dursunkatar/kibleyon/calculator/QiblaCalculator.kt) | ❌ Saf Kotlin |
| Sensor | [`CompassSensorManager`](app/src/main/java/com/dursunkatar/kibleyon/sensor/CompassSensorManager.kt) | ✅ SensorManager |
| Location | [`LocationProvider`](app/src/main/java/com/dursunkatar/kibleyon/location/LocationProvider.kt) | ✅ Google Play Services |
| State  | [`QiblaViewModel`](app/src/main/java/com/dursunkatar/kibleyon/viewmodel/QiblaViewModel.kt) | ✅ ViewModel + StateFlow |
| UI     | [`CompassView`](app/src/main/java/com/dursunkatar/kibleyon/ui/CompassView.kt) | ✅ Canvas |
| Entry  | [`MainActivity`](app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt) | ✅ AppCompatActivity |

> Mimari detaylar: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)

---

## 🔧 Kurulum & Build / Setup & Build

### Gereksinimler / Prerequisites

- Android Studio **Hedgehog** veya **Flamingo** (veya üstü)
- Android **SDK 34**
- **JDK 11+**
- **Google Play Services** yüklü cihaz/emülatör

### Adımlar / Steps

```bash
# 1. Projeyi klonla / Clone the repository
git clone https://github.com/dursunkatar/kibleyon.git
cd kibleyon

# 2. Debug APK build et / Build debug APK
./gradlew assembleDebug

# 3. APK çıktısı / APK output:
# app/build/outputs/apk/debug/app-debug.apk

# 4. Cihaza yükle / Install on connected device
./gradlew installDebug
```

> **Windows:** `gradlew.bat assembleDebug` kullanın.

---

## 🔐 İzinler / Permissions

| İzin / Permission | Neden / Reason | Runtime? |
|---|---|---|
| `ACCESS_FINE_LOCATION` | GPS konumu ile Kıble açısı hesaplama / GPS for bearing | ✅ API 23+ |
| `ACCESS_COARSE_LOCATION` | API 31+ fallback / pil tasarrufu | ✅ API 23+ |

> 📌 **Gizlilik / Privacy:** Konum verisi **hiçbir zaman** sunucuya gönderilmez. Tüm hesaplamalar cihazda yapılır.  
> Location data is **never** sent to any server. All computation is on-device.

---

## 📁 Modül Yapısı / Module Structure

```
app/src/main/java/com/dursunkatar/kibleyon/
├── calculator/
│   └── QiblaCalculator.kt          # Kıble açısı + mesafe (saf Kotlin / pure Kotlin)
├── sensor/
│   └── CompassSensorManager.kt     # Rotation Vector + low-pass filter
├── location/
│   └── LocationProvider.kt         # Fused Location sarmalayıcı / wrapper
├── viewmodel/
│   ├── QiblaViewModel.kt           # MVVM ViewModel + StateFlow
│   └── QiblaViewModelFactory.kt    # ViewModel factory (manual DI)
├── ui/
│   └── CompassView.kt              # Özel pusula View (Canvas)
├── model/
│   └── QiblaUiState.kt             # UI state data class
└── MainActivity.kt                  # Ana ekran / entry point
```

---

## 📐 Kıble Formülü / Qibla Formula

**Great Circle Initial Bearing** (Büyük Çember Formülü):

```
X = cos(φ_kaaba) × sin(Δλ)
Y = cos(φ_user)  × sin(φ_kaaba) − sin(φ_user) × cos(φ_kaaba) × cos(Δλ)
bearing = (atan2(X, Y) × 180/π + 360) mod 360
```

**Kabe Koordinatları / Kaaba Coordinates:** `21.4225°N, 39.8262°E`

**İğne Rotasyonu / Needle Rotation:**

```
needleRotation = (qiblaBearing − deviceAzimuth + 360) mod 360
```

> Formula kaynak / source: [`QiblaCalculator.kt`](app/src/main/java/com/dursunkatar/kibleyon/calculator/QiblaCalculator.kt) · Detaylar: [`docs/SPEC.md`](docs/SPEC.md)

---

## 🧪 Test Çalıştırma / Running Tests

```bash
# Unit testler / Unit tests (JVM)
./gradlew :app:testDebugUnitTest

# Test raporu / Test report:
# app/build/reports/tests/testDebugUnitTest/index.html

# Instrumented testler (bağlı cihaz gerekli / requires connected device)
./gradlew :app:connectedDebugAndroidTest
```

### Test Kapsamı / Test Coverage

| Modül | Test Sayısı | Tür |
|-------|------------|-----|
| [`QiblaCalculatorTest`](app/src/test/java/com/dursunkatar/kibleyon/calculator/QiblaCalculatorTest.kt) | 12 | Pure JVM |
| [`CompassSensorManagerTest`](app/src/test/java/com/dursunkatar/kibleyon/sensor/CompassSensorManagerTest.kt) | 16 | Unit + Mock |
| [`QiblaViewModelTest`](app/src/test/java/com/dursunkatar/kibleyon/viewmodel/QiblaViewModelTest.kt) | 18 | Unit + Mock |
| **Toplam / Total** | **70** | |

---

## 🛡️ Güvenlik / Security

- ✅ Konum verisi persist edilmez / Location data not persisted
- ✅ API key veya secret yok / No API keys or secrets
- ✅ Background location istenmez / No background location
- ✅ ProGuard/R8 release build'de etkin / Enabled in release builds
- ✅ Tüm `<uses-feature>` bildirimleri `required="false"` / Graceful degradation

> Tam rapor / Full report: [`docs/SECURITY_REPORT.md`](docs/SECURITY_REPORT.md)

---

## 🤝 Katkıda Bulunma / Contributing

```
1. Fork → 2. Feature branch → 3. Commit → 4. PR
```

- Branch: `feature/your-feature-name`
- Testler geçmeli / All tests must pass: `./gradlew testDebugUnitTest`
- Yeni özellik için test ekleyin / Add tests for new features

> Mimari kararlar için: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)

---

## 📄 Lisans / License

```
MIT License — Copyright (c) 2026 Dursun Katar
```

Detaylar için [`LICENSE`](LICENSE) dosyasına bakın.
