# Hisense 55E3ND Pro (China, JuUI 9 on Android 11): Home falls into 聚好看, and the patch that sends it back

Owner report for a China-market **Hisense 55E3ND Pro** (55E3N-PRO; `ro.product.model` `VIDAA_TV`,
device `T963D4`, board `calla`, Amlogic `t5m`, Android 11, JuUI 9). The tested package list for this
unit is [`examples/hisense-55e3nd-pro/debloat.txt`](../../examples/hisense-55e3nd-pro/debloat.txt):
36 packages disabled for user 0, never uninstalled. The fork also carries the launcher source this
set was configured with (weather line, "我的桌面" shortcut, wallpaper rotation); the Chinese write-up
and the whole archive are in [`tvs/hisense-55e3nd-pro/`](../../tvs/hisense-55e3nd-pro/README.md).

This note is about what a plain launcher swap could not do on this firmware: **the Home key (and
every "go home") ended in 聚好看, JuUI's stock home (`com.jamdeo.tv.vod`), instead of the new
launcher.** The stock launcher has to stay enabled (see "Keep the stock launcher"), so the launcher
runs on top of it with `stock_home_redirect`: `HomeKeyService` sees the stock home's window and sends
it back. Here the helper was bound and had read its config, and still never redirected: the window
this firmware announces for its home screen carries a class name that is **not** the HOME activity
the package declares. `HomeKeyService` only knew the declared one. The fix is `isStockHomeAlias`, a
small addition to `onAccessibilityEvent` (merged upstream as [PR #5284](https://github.com/Gathin23/cleanyourtv/pull/5284)); the diagnosis and the setup are
below.

## Observed firmware

| Field | Observed value |
|---|---|
| Retail model | Hisense 55E3ND Pro (`ro.product.hisense.model` `55E3N-PRO`) |
| Manufacturer / brand | `Hisense` |
| `ro.product.model` / `.name` / `.device` | `VIDAA_TV` / `VIDAA_TV` / `T963D4` |
| Board / platform / hardware | `calla` / `t5m` / `amlogic` |
| Android / API | `11` / `30` |
| Build display id | `RD2A.211001.002.07.02.70.202408292247 release-keys` |
| Build fingerprint | `Hisense/VIDAA_TV/T963D4:11/RD2A.211001.002/07.02.70.202408292247:user/release-keys` |
| Build description | `E3NPRO-user 11 RD2A.211001.002 07.02.70.202408292247 release-keys` |
| Build date | 2024-08-29 |
| Security patch | `2021-10-01` |
| ABI | `armeabi-v7a` (32-bit only) |
| RAM | 3 GB (`dalvik.vm.heapgrowthlimit` 256m) |
| Display | 1920x1080, density 320 |
| `ro.adb.secure` | `1` |
| `persist.sys.start_source` | `0` |
| Installed packages | 112; none disabled at the factory |

`ro.product.model` is only `VIDAA_TV`; the retail name survives in `ro.product.hisense.model`
(`55E3N-PRO`) and `ro.build.description` (`E3NPRO-user`).

## ADB

The **USB debugging** switch opens network ADB on port 5555. With `ro.adb.secure=1` the TV shows the
"Allow USB debugging?" prompt; accept it. After every reboot the key is unauthorized again until the
prompt is accepted on the TV. Turn debugging off when the work is done and confirm the port is closed:
`tools/adb-closed.py <tv ip>`.

## HOME owners on this set

| Priority | Component |
|---|---|
| 50, default | `com.jamdeo.tv.vod/com.ju.main.launcher.LauncherActivity` (聚好看, the stock home) |
| 10 | `com.android.settings/.CryptKeeper` |
| 0 | `com.dangbei.tvlauncher/com.dangbei.launcher.ui.main.MainActivity` (当贝桌面) |
| -100 | `com.meetingroom/.MeetingRoomActivity` (meeting-room mode; disabled by the list) |
| -1000 | `com.android.settings/.FallbackHome` |

## Keep the stock launcher; `set-home-activity` does not stick

`cmd package set-home-activity --user 0 com.gathin.tvhome/.MainActivity` answers `Success`, but the
TV hands Home back to `com.jamdeo.tv.vod`: JuUI's AppSwitch moves its "silo" to vod and starts it,
and HOME resolves to vod again. On the sibling JuUI 9 set [`hisense-65d62qh`](hisense-65d62qh.md)
disabling vod was tried and **nothing started Home at boot** until a key woke the system. So vod is
kept enabled here and the launcher runs on top of it:

```json
"stock_home_redirect": "com.jamdeo.tv.vod"
```

with `HomeKeyService` enabled (`HOME_KEY_SERVICE=1` in `launcher/build-and-install.sh`, or the two
`settings put secure` lines at the top of `HomeKeyService.java`) and no second key-filtering
accessibility service active (two of them froze input on the 65D62QH set). The theme this set runs
with is [`tvs/hisense-55e3nd-pro/theme/config.json`](../../tvs/hisense-55e3nd-pro/theme/config.json):

```json
{
  "source_panel_service": "com.hisense.tv.inputs/com.hisense.tv.InputsUIService",
  "source_panel_action": "com.hisense.tv.start_inputs",
  "handle_view_inputs": true,
  "stock_home_redirect": "com.jamdeo.tv.vod",
  "power_on_home": true,
  "power_on_home_always": true,
  "launcher_settings_button": true,
  "wallpaper": true,
  "weather": true
}
```

`power_on_home_always` brings the launcher up at every wake. `source_panel_service` / `_action` is
the vendor input panel, as on the 65D62QH. `weather` is the fork's weather line, not upstream.
`com.meetingroom` (HOME at -100) is disabled by the list, so the only other HOME candidate left is
the owner's 当贝桌面 at priority 0.

## Why the Home key still reached 聚好看: the window class is an alias

With the setup above the helper (`com.gathin.tvhome/.HomeKeyService`) was connected (`dumpsys
accessibility` listed it) and had read its config:

```text
loadConfig pkg=com.jamdeo.tv.vod stockHome=[com.ju.main.launcher.LauncherActivity] always=true keyFilter=true
```

`stockHome` is the set of HOME activities `HomeKeyService` collects for `stock_home_redirect`
(`queryIntentActivities` with `MATCH_DISABLED_COMPONENTS` over `STOCK_HOME_CATEGORIES`, plus the
firmware's `persist.service.homepage.*` pair). On this TV it holds `com.ju.main.launcher.LauncherActivity`:
`dumpsys package com.jamdeo.tv.vod` resolves HOME to that component and `dumpsys activity` records
it as the `ActivityRecord`.

The accessibility window event the firmware sends when the JuUI home screen comes up says otherwise:

```text
win pkg=com.jamdeo.tv.vod cls=com.ju.homepage.launcher.LauncherActivity match=false stockPkg=com.jamdeo.tv.vod stockSet=[com.ju.main.launcher.LauncherActivity]
```

The app's own log confirms that is the class that runs: `Matrix.AppMethodBeat: [at]
com.ju.homepage.launcher.LauncherActivity@…, isFocus = true` in the vod process. Yet
`com.ju.homepage.launcher.LauncherActivity` is not an activity of the package as far as
PackageManager is concerned (`dumpsys package`; `getActivityInfo` throws `NameNotFoundException`):
only `com.ju.main.launcher.LauncherActivity` is declared, with the **same simple class name**, in
the `main` subpackage. JuUI's silo framework swaps the class at the window layer.

So in `onAccessibilityEvent`:

- `stockHome.contains("com.ju.homepage.launcher.LauncherActivity")` → **false**;
- `isActivity(pkg, cls)` → false, so the deep-link branch (`opensStockHome`) is not taken;
- `isStockHomePanel(pkg, cls)` → **true** (same package, not an activity): the window is filed as a
  view or dialog of the stock launcher, and nothing is scheduled.

No `stockHomeBack`, no redirect, and the JuUI home stays on screen. (In the diagnostic build a
synthetic `input keyevent 3` never showed up in `onKeyEvent`; the redirect depends on this window
event, so it is the path that has to work.)

## The patch: `isStockHomeAlias`

`launcher/app/src/main/java/com/gathin/tvhome/HomeKeyService.java`, in the fork — one changed line in
`onAccessibilityEvent`:

```java
if (stockHome.contains(cls.toString()) || isStockHomeAlias(pkg, cls)) {
```

and two new methods beside `isStockHomePanel`: the instance wrapper and the pure static helper the
unit tests (`HomeKeyServiceTest`) pin:

```java
/**
 * Hisense JuUI 9 (Android 11) shows its stock home in a silo window whose class name is not the declared HOME
 * activity: the window reports com.ju.homepage.launcher.LauncherActivity while com.jamdeo.tv.vod declares
 * com.ju.main.launcher.LauncherActivity in its manifest (same simple class name; the reported class is not an
 * activity of the package, so getActivityInfo throws NameNotFoundException). Such a window counts as the
 * stock home too.
 */
private boolean isStockHomeAlias(CharSequence pkg, CharSequence cls) {
    if (pkg == null || cls == null || !stockHomePackage.contentEquals(pkg)) return false;
    return stockHomeAlias(pkg.toString(), cls.toString(), stockHomePackage, stockHome, isActivity(pkg, cls));
}

/**
 * The pure half of isStockHomeAlias: a window of the stock home package whose class is not in stockHome and
 * not an activity of the package (declaredActivity), but has the simple class name of one of stockHome.
 */
static boolean stockHomeAlias(String pkg, String cls, String stockHomePackage, Set<String> stockHome,
        boolean declaredActivity) {
    if (stockHome.isEmpty() || !stockHomePackage.equals(pkg)) return false;
    if (stockHome.contains(cls) || declaredActivity) return false;
    String simple = cls.substring(cls.lastIndexOf('.') + 1);
    for (String stock : stockHome) {
        if (simple.equals(stock.substring(stock.lastIndexOf('.') + 1))) return true;
    }
    return false;
}
```

The same code is in upstream `main` (merged as [PR #5284](https://github.com/Gathin23/cleanyourtv/pull/5284);
only `HomeKeyService.java` and `HomeKeyServiceTest.java`), with four unit tests for the helper; the whole
`HomeKeyServiceTest` class runs 31 tests, all passing.

It only accepts a window that is the stock launcher's package, is **not** a real activity of it
(dialogs and panels stay with `isStockHomePanel` as before), is not in `stockHome` already, and
whose simple class name equals that of one of the package's declared HOME activities. Nothing else
about the redirect changes: the Assistant / launcherx deep-link exceptions still apply, and the
150 ms delay with the two rechecks at 1200 ms are the upstream ones.

### Verified on the set (diagnostic build)

- Home pressed while the launcher is in front: `win pkg=com.jamdeo.tv.vod
  cls=com.ju.homepage.launcher.LauncherActivity … alias=true` → `redirectFromStockHome` →
  `openHome stays=true` → `startActivity returned` → the launcher's `MainActivity` window event →
  focus back on `com.gathin.tvhome/.MainActivity`, under 0.4 s.
- Home pressed inside another app (Plex): `alias=true` → `openHome` → focus on the launcher.
- Home pressed inside 当贝桌面: the redirect fires, but that launcher pushes its own update dialog
  back on top; its behaviour, not the patch.

`stays=true` is `stockHomeStays()`: Android's Home is still vod, so `openHome()` starts
`MainActivity` with `CATEGORY_HOME` (not a Home intent), the upstream behaviour with
`stock_home_redirect`.

After the diagnostic tag was removed and the release build installed, the set was rebooted from the
remote: the owner confirmed on screen that Home comes back to the launcher and the disabled packages
stayed off. The package list was not re-read over adb afterwards — the key needs the on-screen
prompt again after a reboot.

Two screenshots from the set after the debloat and the launcher install (1920×1080, `screencap`; the
Wi-Fi name in the second one is pixelated):

![The new launcher in front on the 55E3ND Pro](hisense-55e3nd-pro-home.png)

![The launcher settings page: 酷9 theme, 输入源 button, dock; the Wi-Fi name in the top-right pill is blurred](hisense-55e3nd-pro-settings.png)

## "我的桌面": a shortcut in JuUI's own app list (fork)

JuUI's app list (我的应用) lists `MAIN` + `CATEGORY_LAUNCHER` activities only; `MainActivity` declares
`LEANBACK_LAUNCHER`, so the launcher never appears there. The fork adds an alias, not a HOME activity:

```xml
<!-- "我的桌面": shortcut in the TV's own app list (Hisense JuUI lists MAIN + CATEGORY_LAUNCHER
     only) that opens this launcher even when the Home key does nothing. Not a HOME activity. -->
<activity-alias
    android:name=".LauncherShortcut"
    android:targetActivity=".MainActivity"
    android:label="@string/shortcut_name"
    android:exported="true">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity-alias>
```

`shortcut_name` is `我的桌面` in both string files (`values/` and `values-zh-rCN/`). It is the way
back into the launcher from 聚好看 if the Home key ever fails.

## Fork extras (not upstream)

- **Weather line after the date.** `Weather.java` (new): forecast from Open-Meteo; city by public IP
  (pconline, GBK-encoded reply; ipinfo as fallback) or picked in the launcher's settings from an
  offline 324-city table; the last reading is cached and shown offline (fresh for 30 minutes, retry
  after 5). Seven vector weather icons. Settings rows "Weather" and "Weather city" (automatic, or
  province → city); config key `weather`. It needs the `INTERNET` permission, which the upstream
  core deliberately does not hold, so it stays in the fork.
- **Wallpaper rotation row in the launcher's settings** (`wallpaper_rotation_minutes`: 30 minutes,
  1 h, 3 h, 6 h, daily, or the theme's value). The settings screen itself is switched on with
  `launcher_settings_button: true`; wallpaper rotation stays off unless picked there.
- **`launcher/settings.gradle`**: Aliyun Maven mirrors (google / public / gradle-plugin) put in front
  of the upstream repositories for builds from mainland China; the upstream repositories remain as
  fallbacks.

The APK is not in the repository: build it from `launcher/`. The release build with the weather line
measured 656,829 bytes, a little over the 655,360-byte APK limit the project keeps.

## Debloat list

[`examples/hisense-55e3nd-pro/debloat.txt`](../../examples/hisense-55e3nd-pro/debloat.txt) — 36 of the
112 installed packages: ads 2, telemetry 3, push 1, retail / hotel / meeting-room / first-run modes 4,
preloaded entertainment and gimmicks 13, vendor account and payment 2, the voice-assistant chain 8,
background junk 3. Derived from `hisense-e5q-pro`, `vidda-mt9653`, `vidda-vl7r-pro` and
`hisense-amlogict963-android9`, then checked package by package against this set's own package list.
Kept on purpose: `com.hisense.vidaaassistant` (package installer), `com.hisense.tv.tiletransition`
(input switching), `com.hisense.tv.inputs`, the Sogou TV keyboard, Bluetooth pairing, system UI, Live
TV, the OTA packages, casting / multi-screen / NAS, `com.jamdeo.tv.vod` (above) and all third-party
apps. Group notes and the reboot findings are in the list header.

## Credit

The diagnosis, the `isStockHomeAlias` patch, the fork's launcher changes and this write-up were done
in a session with **Qoder** (an AI coding assistant) in December 2026; the owner ran everything on
the TV and verified it, reboot included. Chinese version:
[`tvs/hisense-55e3nd-pro/README.md`](../../tvs/hisense-55e3nd-pro/README.md).
