# Ultra Launcher OS — Dual Spectrum

Native Android home launcher built around the supplied blue/cyan/purple reference.

- Real system status and navigation bars, live clock, battery and actual internal-filesystem usage.
- Neon ribbon wallpaper, glass widgets, two rows of installed app icons, horizontal pages, and a five-button dock.
- Blue/cyan/purple ↔ black/red theme change every two seconds with a 700 ms crossfade. Turn it off in Ultra settings; it pauses outside Home and when battery saver is active.
- Searchable app drawer, Home-role chooser, Phone, Messages, Contacts, Android settings, and an original U app icon.
- The weather card opens a forecast search; it does not provide an embedded live weather service or fake weather readings.

Android 8+; Android 10+ uses the Home role request, with Home settings fallback. No location, storage or accessibility permissions are required.

Build: `gradle assembleDebug` with JDK 17 and Android SDK 35. GitHub Actions uploads the debug APK. A successful build is not a device-runtime test.

An informational warning in Ultra settings explains that animations can use extra battery and increase warmth. Use the system Home settings to return to your previous launcher.
