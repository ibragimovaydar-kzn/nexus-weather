# NEXUS WEATHER — Samsung Dark / iPhone Clock Edition

Android weather app built with Kotlin + Jetpack Compose.

## Visual update
- Samsung One UI-inspired pure black dark theme and neutral graphite cards.
- Oversized thin iPhone-style digital clock (24-hour format) above the weather dashboard; refreshes every 15 seconds.
- Weather forecast and radar screens retained.
- Existing Android home-screen widget source retained.

## Data
- Forecast/geocoding: Open-Meteo.
- Radar overlay: RainViewer over CARTO dark map tiles.

## Build
- To build locally: open the project in Android Studio with JDK 17 and Gradle 8.9, then run `gradle assembleDebug` or use Build > Build APK(s).
- To build in the cloud without Android Studio: upload this project to GitHub and run the **Build Android APK** workflow in the Actions tab. See `BUILD_APK_RU.md`.

The ZIP contains source code and a cloud-build workflow; it is not itself a prebuilt APK. The APK must be produced by a successful build.
