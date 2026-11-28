# AndroidTV Cleaner — "Storage & Memory"

A tiny, no‑root **cleaner / booster** for Android TV (and phones). It shows how much **RAM** and **storage**
each app is using and lets you **stop background apps** to free memory — all with a simple, remote‑friendly UI.
No ads, no internet permission, nothing leaves the device.

## What it does

- A live **memory** meter (used / free RAM) and a **storage** meter.
- A per‑app list with each app's storage footprint.
- **Boost:** stops the background processes of non‑essential apps in one press (`killBackgroundProcesses`).
- **App info** jumps to the system "App details" screen for a full force‑stop / clear‑cache.
- A small, protected list of apps it will never touch (launcher, itself, cast receivers…).

## Honest limitations (by design, because there is no root)

A normal Android app **cannot**:
- read another app's live RAM on Android ≥ 5 — the app estimates from `ActivityManager.MemoryInfo` and usage
  stats, it does not claim exact per‑app RAM;
- hard "force‑stop" another app — `killBackgroundProcesses` only clears background processes; for a hard stop
  the app opens the system App‑details page.

Per‑app **storage** sizes use `StorageStatsManager`, which needs the one‑time **Usage access** permission:

```bash
adb shell appops set <this.package> android:get_usage_stats allow
```

## Build

No Gradle — just a JDK, `python3` (Pillow, for the generated icon) and the Android SDK (platform android‑28 +
build‑tools):

```bash
export ANDROID_SDK_ROOT=$HOME/Android/Sdk
./build.sh            # -> tv-cleaner.apk   (first run makes a local debug key)
```

## Install

```bash
adb connect <tv-ip>:5555
adb -s <tv-ip>:5555 install -r tv-cleaner.apk
# one-time, so it can read per-app storage sizes:
adb -s <tv-ip>:5555 shell appops set tv.home.cleaner android:get_usage_stats allow
```

It appears on the TV home as **"Storage & Memory."**

## Notes

- Permissions used: `KILL_BACKGROUND_PROCESSES` (normal) and `PACKAGE_USAGE_STATS` (granted via Usage access).
- `keystore/`, `build/` and the generated icon are git‑ignored; the font (Outfit, OFL) is optional — see
  [`assets/README.md`](assets/README.md).

## License

MIT — see [LICENSE](LICENSE).
