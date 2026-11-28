# Bypass Charging

A root app for **bypass charging on OnePlus, Oppo and Realme (Oplus) phones**, with a frosted-glass UI in Jetpack Compose.

With bypass on, the charger powers the phone directly and the battery stops charging. That means less heat while gaming or plugged in for a long time, and less battery wear.

## Features

- **One-tap bypass** from the app or a **Quick Settings tile**.
- **Charge limit:** stop charging at a set level (40–100%). Charging starts again 3% below the limit.
- **Bypass for apps:** pick games or apps; bypass turns on when one opens with the charger connected and off when you leave it.
- **Off when unplugged:** normal charging comes back when the cable is removed, so the next plug-in charges.
- **Live readings:** power, current, voltage and temperature, each with a 60-second graph.
- **Power-flow diagram** showing whether energy goes charger → phone, into the battery, or out of it.
- **Battery health and cycle count** when the kernel exposes them.
- **Auto-detects the control node**, lets you pick a different one if several exist, and logs what it does.
- Glass UI: real backdrop blur on Android 12+ (tinted panels on 10–11), animated aurora background that changes colour with the charging state, iOS-style switches and slider, haptics.

## Requirements

- An Oplus phone (OnePlus / Oppo / Realme on ColorOS, OxygenOS or Realme UI) whose kernel exposes `mmi_charging_enable` or a similar node.
- Root: Magisk, KernelSU or APatch.
- Android 10 or newer.

## How it works

Oplus kernels have a charging switch at:

```
/sys/devices/virtual/oplus_chg/battery/mmi_charging_enable
```

| Value | Meaning |
|---|---|
| `1` | Normal charging |
| `0` | Battery charging stopped; charger keeps powering the phone (bypass) |

The app checks known paths first, then searches `/sys/class/oplus_chg`, `/sys/devices/virtual/oplus_chg` and `/sys/class/power_supply` for similar nodes holding `0` or `1`. Every write is read back to confirm the kernel accepted it.

All root commands go through one persistent `su` shell instead of starting a new one every second.

**Unplug detection, the charge limit and per-app bypass** run in a small foreground service (with a silent notification). Android 8+ no longer delivers "charger disconnected" to apps that aren't running, so a background watcher is the only reliable way to do this. The service runs only while it has something to watch. For per-app bypass it checks which app is in front every 2 seconds, but only while the charger is connected and the screen is on. It uses Android's usage access, which the app grants itself with root.

### Readings

Readings come from Android's `BatteryManager`, which doesn't need root. Some Oplus kernels report current in mA where Android expects µA. The app works out which one your phone uses, and you can set it by hand under **Device → Advanced** if the numbers look 1000× off. Phones with two cells in series (many 100 W+ models) report the voltage of one cell; turn on **Dual-cell battery** to show the pack voltage.

## Build

You don't need Android Studio. Every push to `main` builds an APK on GitHub Actions (changes that only touch docs or license files are skipped). Pushing a version tag (`git tag v1.1` then `git push --tags`) also publishes a GitHub Release, and **Actions → Build APK → Run workflow** builds on demand. Download `BypassCharging.apk` from the run's **Artifacts** section (it downloads as a plain APK, no zip).

To build locally instead, install JDK 17 and the Android SDK, then run:

```
./gradlew :app:assembleRelease
```

### Signing (recommended)

Without a key, CI signs each build with a new throwaway debug key, so Android refuses to update the app ("package conflicts with an existing package") and you'd have to uninstall first. To keep one signature, create a key once. With a JDK:

```
keytool -genkeypair -v -keystore release.jks -alias bypass -keyalg RSA -keysize 2048 -validity 10000
```

Or with just OpenSSL (save it as `.p12`):

```
openssl req -x509 -newkey rsa:2048 -nodes -keyout key.pem -out cert.pem -days 10950 -subj "/CN=Bypass Charging"
openssl pkcs12 -export -in cert.pem -inkey key.pem -name bypass -out release.p12
```

Then add these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | `base64 -w0 release.p12` (or `.jks`) output |
| `SIGNING_STORE_PASSWORD` | keystore password |
| `SIGNING_KEY_ALIAS` | `bypass` |
| `SIGNING_KEY_PASSWORD` | key password |

Never commit the key (`*.jks`, `*.p12` are in `.gitignore`), and back it up: losing it means users must uninstall to update.

## Project layout

```
Bypass-Charging/
├── .github/
│   └── workflows/
│       └── build.yml                  CI: builds the release APK
├── app/
│   ├── build.gradle.kts               App module, dependencies, signing
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/provasish/bypasscharging/
│       │   ├── MainActivity.kt        Entry point, edge-to-edge, polling lifecycle
│       │   ├── core/
│       │   │   ├── RootShell.kt       Persistent su shell
│       │   │   ├── BypassController.kt  Node detection, read/write with verify
│       │   │   ├── Telemetry.kt       Current, voltage, temperature, battery health
│       │   │   ├── Automation.kt      Charge-limit, unplug and per-app rules
│       │   │   ├── ForegroundApp.kt   Detects the app on screen (usage access)
│       │   │   ├── Prefs.kt           Settings
│       │   │   └── Log.kt             In-app activity log
│       │   ├── service/
│       │   │   ├── BypassService.kt   Foreground watcher for automation
│       │   │   ├── BypassTileService.kt  Quick Settings tile
│       │   │   └── BootReceiver.kt    Restarts the watcher after reboot
│       │   └── ui/
│       │       ├── AppPicker.kt       App picker for per-app bypass
│       │       ├── MainScreen.kt      Screen layout and cards
│       │       ├── MainViewModel.kt   State, polling, actions
│       │       ├── Glass.kt           Glass card, switch, slider, sparkline
│       │       ├── Type.kt            Source Serif 4 typography
│       │       └── Visuals.kt         Aurora background, battery ring, power flow
│       └── res/                       Icons, fonts, theme, strings
├── gradle/wrapper/                    Gradle 8.14.3 wrapper
├── licenses/                         Font license (SIL OFL 1.1)
├── LICENSE                           GNU GPL v3
├── NOTICE                            Copyright and attribution terms
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

## License

Copyright (C) 2026 provasish.

Bypass Charging is free software under the [GNU GPL v3](LICENSE), with additional attribution terms in [NOTICE](NOTICE) (GPL-3.0 section 7(b) and 7(c)):

- Forks and modified versions must stay open-source under GPL-3.0.
- They must keep the credit "Based on Bypass Charging by provasish" with a link to this repository, both in their source and visibly inside the app.
- They must be marked as modified and can't be passed off as the original.

Removing the attribution ends your rights under the license.

## Safety

This app writes to a vendor kernel interface. It only uses nodes that read as `0`/`1` and verifies each write, but kernels differ between devices and firmware versions. Use at your own risk, and keep an eye on temperatures the first time you try it.
