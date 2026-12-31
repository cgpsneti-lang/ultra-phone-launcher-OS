# Ultra Launcher OS

A polished Android home-screen launcher built with Kotlin and Jetpack Compose.

## Features
- Android Home app registration using the `MAIN`, `HOME`, and `DEFAULT` intent filters.
- Smooth, lightweight Compose animations and an animated aurora-gradient background.
- Live clock, date, app shortcuts, searchable app drawer, and quick app launching.
- Discovers launchable apps without requesting broad package access.
- One informational device-warmth and battery-use notice. It does not monitor temperature, throttle the phone, or block features.

## Build
Open this repository in Android Studio with Android SDK 35 installed, allow Gradle sync, then run the `app` configuration on an Android device.

Minimum Android version: Android 8.0 (API 26).

## Set as your default launcher
Install and open Ultra Launcher, then choose it when Android asks for a Home app. You can also go to **Settings → Apps → Default apps → Home app** and select **Ultra Launcher**. Menu wording can vary by device.

## Performance note
Animations are designed to be lightweight. As with any animated app, extended use can increase battery use and device warmth. The notice is informational only; Android and the device manufacturer remain responsible for actual thermal management.
