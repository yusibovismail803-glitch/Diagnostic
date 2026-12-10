# Diagnostic

An Android app for quick, clear phone diagnostics: battery, CPU, memory, cameras, sensors, internet speed, and screen/speaker tests. Material 3 UI with 10 languages.

## Features

### Battery
- Charge level, temperature, voltage.
- Design and current capacity (`charge_full` / `energy_full`).
- Battery wear percentage with a rating: excellent, good, normal, poor.
- Health, technology, and power source.
- Real-time heating and charge charts.

### CPU and memory
- Model and core count.
- CPU temperature chart (when the device reports it via sysfs).
- RAM: total, used, free.

### Device
- Manufacturer, model, Android version.
- Display: resolution, density, refresh rate.
- Cameras: megapixels from the largest JPEG size.
- Sensors: list plus current light and accelerometer readings.

### Tests
- Charging power in watts.
- Internet speed: ping, download, and upload (speed.cloudflare.com).
- Multi-touch: full-screen test, each touch drawn as a colored circle.
- Speaker water eject: a sound wave pushes water out of the speaker.

### Appearance
- Light, dark, or system theme.
- Accent color, including wallpaper colors (Material You, Android 12+).
- Separate dark-theme background options.
- 10 languages: Russian, English, Spanish, Portuguese, German, French, Italian, Turkish, Ukrainian, Chinese — or the system language.

## Tech stack
- Kotlin
- Jetpack Compose, Material 3
- Android SDK: `minSdk 21`, `targetSdk 36`, `compileSdk 36`
- Java 17

## Build
Use Android Studio/Gradle as usual, or Hefesto (the "Compilar APK" button under "Archivos").

## Install
Download the APK from [Releases](https://github.com/yusibovismail803-glitch/Diagnostic/releases) — latest version **v1.0.7**.

## Package
`com.ejemplo.proyecto`

## Version
**1.0.7** (`versionCode 8`)
