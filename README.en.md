<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="Home Cast icon">

# Home Cast

**A casting receiver for your TV: cast from phones, computers and video apps.**

[Download APK](https://github.com/hlk-archive/Home-Cast/releases/latest/download/Home-Cast.apk) · [Features](#features) · [Install](#install) · [FAQ](#faq) · [中文说明](README.md)

</div>

| Home | Video casting | AirPlay / DLNA music |
|---|---|---|
| ![Home Cast home: phone & video casting, file transfer, computer casting](docs/screenshots/home.png) | ![Video overlay with title and stream quality](docs/screenshots/player-video.png) | ![Album artwork with matching glow and synced lyrics](docs/screenshots/player-music-lyrics.png) |

<details>
<summary>More TV screenshots</summary>

- [AirPlay music](docs/screenshots/player-music.png) · [Music without cover art](docs/screenshots/player-music-no-cover.png) · [Screen mirroring](docs/screenshots/player-mirror.png)
- [Playback error](docs/screenshots/player-error.png) · [Connection retry](docs/screenshots/player-retry.png)

</details>

## Overview

Home Cast turns an Android TV, TV box or projector into a casting receiver. Screen and video from phones and computers can be cast to it, over **AirPlay**, **DLNA** and a LAN **file transfer** channel. The UI switches between **English and Simplified Chinese**, and the **casting name** shown in sender lists can be changed.

No account, no ads, no time limit. Casting stays on your home network; Home Cast has no server and does not upload data.

## Features

- **Phone & video casting**: iPhone / iPad screen mirroring, AirPlay video and music; the TV / cast button of video apps on Android and iOS (DLNA).
- **Computer casting**: Mac screen mirroring over AirPlay; a Windows compatibility receiver (MS-MICE / Miracast, depending on the TV and PC wireless-display stack).
- **File transfer assistant**: send photos, videos and APKs over the LAN by scanning a code or opening the receiver link on a computer; up to 300 MB per file, APKs open the system install confirmation on the TV.
- **Language switch**: toggle between English and Simplified Chinese from the home screen.
- **Rename the casting device**: tap Rename on the home screen to change the name shown in phone / computer cast lists (default HomeTV).
- **Background standby**: starts at boot, waits quietly in the background, pops up when a cast arrives and closes itself when it ends; it coexists with built-in or other casting apps.

## What can be cast

| From | How | Works |
|---|---|---|
| iPhone / iPad / Mac screen mirroring | Control Center → Screen Mirroring → select this device | ✅ Picture and sound together |
| AirPlay video | AirPlay button in Photos, Safari and AirPlay apps | ✅ The TV streams it; the phone can sleep |
| AirPlay music | AirPlay icon in Apple Music and other music apps | ✅ Cover, title and progress |
| Video app casting (DLNA) | Bilibili, iQiyi, Tencent Video, Youku, Mango TV, live apps and more: tap the cast / TV button while playing | ✅ Mostly, on Android and iOS |
| Computer: Mac screen mirroring | Mac Control Center → Screen Mirroring → select this device | ✅ AirPlay receiver |
| Computer: Windows · Win + K | Press Win + K on the PC, select this device and pair | ⚠️ Compatibility receiver; limited by the TV / PC wireless-display interfaces |
| DRM-protected content: Netflix, Disney+, the Apple TV app | Black even in mirroring | ❌ Certified receivers only |
| Proprietary protocols: Lebo cloud cast, Huawei Cast+, Xiaomi Miaobo, Google Cast (Chromecast) | — | ❌ Closed protocols |
| Android phone system "wireless display" (Miracast) | Quick-settings cast toggle | ❌ Needs system-level access |

The sender decides the quality: DLNA only hands the TV a URL (Bilibili gives third-party receivers 720p at most, Douyin 1080p).

## Supported devices

- **System**: Android 5.0 or later. Android TV / Google TV, Android-based TVs from any brand, boxes and projectors.
- **Common brands**: Sony Android TV / Google TV (X90J, A90J, X90L and others); TCL, Xiaomi, Skyworth, Sharp TVs, Dangbei and XGIMI projectors, Xiaomi boxes and similar — most run an Android-based system: if the TV can install third-party apps, it can install Home Cast.
- **Chips**: ARM (nearly every TV); both arm64-v8a and armeabi-v7a native libraries are bundled.
- **Not supported**: Android 4.4 and older; non-Android systems such as Samsung Tizen, LG webOS and some Hisense VIDAA; old devices that cannot install apps at all.
- **How to tell**: Settings → About shows an Android version, or the TV can install third-party app stores.

## Download

[Download Home-Cast.apk](https://github.com/hlk-archive/Home-Cast/releases/latest/download/Home-Cast.apk) — the file to install on the TV. On the [release page](https://github.com/hlk-archive/Home-Cast/releases/latest) it is the APK under Assets; the "Source code" entries are the source, not the app.

1.9.13 APK SHA-256: `983fcfbc3e696a295169d1747479f3592b814ae3b0203089f3724ae2e1c537f0`.

## Install

### USB drive (easiest)

No computer, developer mode or coding required.

1. Copy Home-Cast.apk to a USB drive and plug it into the TV.
2. Open it with the TV's file manager (sometimes called Media Center, Local Play or My Files). If the TV refuses unknown-source apps, allow that file manager in Settings → Device Preferences → Security & restrictions → Unknown sources (the path differs by brand).
3. Install from the manager; the app appears in the TV app list as Home Cast.

### adb

Enable ADB debugging on the TV first (Sony / Hisense Android TV: Settings → Device Preferences → About → tap Build number 7 times, then enable USB debugging in Developer options; Xiaomi / Redmi: Settings → About → tap Product model; TCL / Thunderbird: Settings → About → tap Up, Down, Left, Right on the remote to open the hidden menu).

```bash
adb connect <TV IP>:5555
adb install -r Home-Cast.apk
adb shell appops set io.github.litecast SYSTEM_ALERT_WINDOW allow   # not needed on Android 5.x, ignore errors
adb shell am start -n io.github.litecast/io.github.litecast.tv.HomeActivity
```

**Updating**: install the new Home-Cast.apk the same way; it replaces the old version and keeps settings. If the TV says the app wasn't installed, an older test build signed with a different key may still be present — uninstall it first.

## Remote

| Scene | Keys |
|---|---|
| Video | ←/→ seek 10 s (hold to accelerate) · OK play/pause · ↑/↓ show progress · Back: hide bar / exit |
| Mirroring | Back twice disconnects |
| Music | OK play/pause · ←/→ previous/next · Back twice disconnects |

## FAQ

**The phone / computer doesn't list the TV?**
Phone, computer and TV must be on the same network; guest networks and AP isolation block discovery. On an iPhone, allow Local Network for the video app on first cast. Turn off the sender's VPN.

**A cast doesn't show up on the TV?**
Allow Display over other apps for Home Cast, or open the Home Cast home screen first.

**Is the picture compressed?**
Mirroring sends the phone's screen as live video, a little softer than an HDMI cable; with a video app's cast button the TV plays the original stream at the quality the app allows.

**4K and HDR?**
If the app hands over a 4K stream and the TV decodes it, it plays in 4K; HDR depends on the video and TV. For mirroring, 1080p is recommended.

**Gaming?**
Mirroring has some latency: fine for video and photos, not for fast games. The frame-rate cap (60 by default) is in Settings.

**One app's casts drop after a while, or it doesn't list Home Cast?**
Some apps only cast to their own TV apps or block third-party receivers. Try mirroring, and tell us which app.

**Security**: no account, no data collected, no ads. Permissions are limited to network and local discovery, boot start, display over other apps (to pop up a cast), a foreground service with notification (to wait in the background), and keeping the screen on while casting; no storage, camera, microphone, contacts or location. Casting protocols have no password (an AirPlay PIN can be enabled in settings), so use it only on your home network and do not map TV ports to the public internet.

## Building from source

JDK 21, Android SDK (Platform 37, NDK 27.0.12077973, CMake 3.22.1; Gradle prompts for anything missing). This snapshot does not include the third-party submodule sources; `jniLibs` holds prebuilt native libraries and the Gradle build does not compile C/C++.

```bash
git clone --recursive https://github.com/hlk-archive/Home-Cast.git
cd Home-Cast
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

No signing key is bundled; an APK built with a new key cannot overwrite an install signed with a different key.

## Credits and License

Built on top of open-source projects:

- **AirPlay**: [jqssun/android-airplay-server](https://github.com/jqssun/android-airplay-server), based on [UxPlay](https://github.com/FDH2/UxPlay) — mirroring, AirPlay video, music and PIN.
- **DLNA**: the renderer from [puppy-store-cast](https://github.com/leiz56638111-create/puppy-store-cast), made tolerant of the sloppy requests real apps send.

Third-party copyrights and notices: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

[GPL-3.0](LICENSE). Not affiliated with Apple, Sony, Lebo or Dangbei. AirPlay is a trademark of Apple Inc.

