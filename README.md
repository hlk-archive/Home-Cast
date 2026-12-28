<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="Home Cast icon">

# Home Cast

**装在电视上的投屏接收端：手机、电脑、影音软件都能投过来。**

[下载 APK](https://github.com/hlk-archive/Home-Cast/releases/latest/download/Home-Cast.apk) · [功能](#功能) · [安装](#安装) · [常见问题](#常见问题) · [English](README.en.md)

</div>

| 主页 | 视频投屏 | AirPlay / DLNA 音乐 |
|---|---|---|
| ![Home Cast 主页：手机影视投屏、文件传输助手、电脑投屏](docs/screenshots/home.png) | ![视频投屏的播放进度与清晰度](docs/screenshots/player-video.png) | ![封面光晕与逐行高亮的同步歌词](docs/screenshots/player-music-lyrics.png) |

<details>
<summary>更多电视界面截图</summary>

- [AirPlay 音乐](docs/screenshots/player-music.png) · [无封面时的黑胶唱片](docs/screenshots/player-music-no-cover.png) · [屏幕镜像](docs/screenshots/player-mirror.png)
- [播放失败提示](docs/screenshots/player-error.png) · [连接重试](docs/screenshots/player-retry.png)

</details>

## 简介

Home Cast 把安卓电视、电视盒子或投影仪变成一台投屏接收端。手机、电脑上的画面和视频都可以投到这台设备上，支持 **AirPlay**、**DLNA** 和局域网 **文件传输**；界面可在 **简体中文与 English** 之间一键切换，手机 / 电脑列表里显示的 **投屏名称也可以自行改写**。

不用注册账号、没有广告、不限时长；投屏只在你家局域网内进行，Home Cast 本身没有服务器、也不上传数据。

## 功能

- **手机影视投屏**：iPhone / iPad 屏幕镜像、AirPlay 视频与音乐；安卓和 iPhone 上视频 App 的 TV / 投屏按钮（DLNA）。
- **电脑投屏**：Mac 通过 AirPlay 屏幕镜像；Windows 提供兼容接收（MS-MICE / Miracast，能否被系统发现取决于电视和电脑系统）。
- **文件传输助手**：手机扫码、或电脑访问接收页链接，在局域网内传输照片、视频、安装包（APK）；单个文件最大 300 MB，APK 可直接在电视上打开安装确认页。
- **中英界面切换**：主页语言入口一键切换简体中文与 English，两套界面同步可用。
- **可改写投屏名称**：主页点「改名」，修改在手机 / 电脑投屏列表里显示的设备名（默认 HomeTV）。
- **后台常驻**：开机自启、后台待命；手机一投屏画面自动弹出，投完自动关闭，和电视自带或其他投屏应用可以共存。

## 能投什么

| 来源 | 怎么投 | 能不能投 |
|---|---|---|
| iPhone / iPad / Mac 屏幕镜像 | 控制中心 → 屏幕镜像 → 选择本机名称 | ✅ 画面和声音一起过来 |
| AirPlay 视频 | 相册、Safari、支持 AirPlay 的 App 里点 AirPlay 图标 | ✅ 电视自己播放，手机可以锁屏 |
| AirPlay 音乐 | Apple Music 等音乐 App 里点 AirPlay 图标 | ✅ 显示封面、歌名和进度 |
| 影音软件投屏（DLNA） | B 站、爱奇艺、腾讯视频、优酷、芒果 TV、各类直播 App 等，播放时点投屏 / TV 按钮 | ✅ 大多数（安卓和 iPhone 都可以） |
| 电脑：Mac 屏幕镜像 | Mac 控制中心 → 屏幕镜像 → 选择本机名称 | ✅ AirPlay 接收 |
| 电脑：Windows · Win + K | 电脑按 Win + K，选择本机并配对 | ⚠️ 兼容接收，受电视 / 电脑系统的无线显示接口限制 |
| 有版权保护（DRM）的内容：Netflix、Disney+、Apple TV App 等 | 镜像时也会黑屏 | ❌ 仅认证接收端可播 |
| 私有投屏协议：乐播云投屏、华为 Cast+、小米妙播、Google Cast（Chromecast）等 | — | ❌ 协议不公开 |
| 安卓手机系统自带的「无线投屏 / 屏幕镜像」（Miracast） | 下拉菜单投屏开关 | ❌ 需要系统级权限，普通应用做不到 |

清晰度由发送端决定：DLNA 只是把视频地址交给电视，比如 B 站给第三方设备最高 720P，抖音最高 1080P，会员内容有的只走自家电视端。

## 支持哪些设备

- **系统**：Android 5.0 及以上。各品牌安卓电视、Android TV / Google TV、电视盒子、投影仪都可以。
- **常见品牌**：索尼 Android TV / Google TV（X90J、A90J、X90L 等）；TCL、小米、创维、夏普等电视，当贝、极米等投影仪，小米盒子等盒子，系统大多是安卓改的——能装第三方应用就能装 Home Cast。
- **芯片**：ARM（市面上电视几乎都是），同时提供 arm64-v8a 与 armeabi-v7a 原生库。
- **不支持**：Android 4.4 及更老系统；非安卓系统，比如三星 Tizen、LG webOS、部分海信 VIDAA；连第三方应用都装不了的老设备。
- **怎么判断**：电视 设置 → 关于 里看「Android 版本」，或能装当贝市场这类第三方应用，基本就能用。

## 下载

最简单：点 [下载 Home-Cast.apk](https://github.com/hlk-archive/Home-Cast/releases/latest/download/Home-Cast.apk)，这就是要装到电视上的文件。也可以打开 [发布页](https://github.com/hlk-archive/Home-Cast/releases/latest)，在版本说明下方的 Assets 里取 APK；「Source code」是源代码，不用下载。

1.9.13 安装包 SHA-256：`983fcfbc3e696a295169d1747479f3592b814ae3b0203089f3724ae2e1c537f0`。

## 安装

### 方法一：U 盘（最简单）

不用电脑，不用开发者模式，也不用写代码。

1. 把 Home-Cast.apk 拷到 U 盘，插到电视上。
2. 用电视自带的文件管理器（有的叫「媒体中心」「本地播放」「我的文件」）找到 APK，按确认键打开。索尼国行更简单：插上 U 盘后按遥控器「主菜单」，进主页左上角「我的应用」，打开「应用助手」，它会直接列出 U 盘里的应用，点「安装」。
3. 如果提示不允许安装未知来源的应用，按提示去设置里允许用来打开 APK 的那个应用，再打开一次。不同电视位置不一样，常见路径：索尼 / 其他 Android TV 为 设置 → 设备偏好设置 → 安全性和限制 → 未知来源；小米为 设置 → 账号与安全 → 安装未知来源应用。
4. 装好后，电视应用列表里会出现 Home Cast。

### 方法二：电脑上用 adb

先在电视上打开 ADB 调试（索尼 / 海信等 Android TV：设置 → 设备偏好设置 → 关于 → 连按「内部版本号」7 次，再到开发者选项打开「USB 调试」；小米 / Redmi：设置 → 关于 → 连按「产品型号」进入开发者模式；TCL / 雷鸟：设置 → 关于 → 本机信息，遥控器依次按上、下、左、右，在底部「更多」里打开 ADB）。

```bash
adb connect <电视IP>:5555
adb install -r Home-Cast.apk
adb shell appops set io.github.litecast SYSTEM_ALERT_WINDOW allow   # Android 5.x 不需要，报错可忽略
adb shell am start -n io.github.litecast/io.github.litecast.tv.HomeActivity
```

### 以后升级

有新版本时，下载新的 Home-Cast.apk，按同样方法装一次即可，会直接覆盖旧版并保留设置。若提示「应用未安装」或签名不一致，多半是电视上还留着旧签名的测试版，先卸载旧版再装新的。

## 遥控器

| 场景 | 按键 |
|---|---|
| 视频 | ← → 后退 / 前进 10 秒（按住持续加速）· OK 播放 / 暂停 · ↑ ↓ 显示进度 · 返回：收起进度条 / 退出播放 |
| 屏幕镜像 | 连按两次返回：断开镜像 |
| 音乐 | OK 播放 / 暂停 · ← → 上一首 / 下一首 · 连按两次返回：断开 |

## 常见问题

**手机 / 电脑上找不到电视？**
手机、电脑和电视要在同一个局域网；路由器的访客网络、AP 隔离，以及部分 Mesh 设置会挡住设备发现。iPhone 上视频 App 第一次投屏会询问「允许查找本地网络上的设备」，要点允许。发送端开着 VPN 时可能看不到局域网设备。

**投屏了但电视没反应？**
在电视设置里给 Home Cast 打开「显示在其他应用上层」，或先打开 Home Cast 主页再投屏。

**画质会压缩吗？**
屏幕镜像是把手机屏幕实时压成视频再发过来，比 HDMI 直连略糊；视频 App 投屏是电视直接播放原视频，清晰度由 App 决定。

**支持 4K、HDR 吗？**
视频 App 投屏时，App 给到 4K 流、电视也能解码就会是 4K；HDR 取决于片源和电视。屏幕镜像建议 1080P。

**能投屏打游戏吗？**
镜像有一点延迟，看视频、照片没问题，节奏快的游戏不合适。最高帧率默认 60，可在设置里调整。

**某个 App 投过来一会儿就断，或列表里没有 Home Cast？**
有的 App 只认自家电视端、或限制了第三方接收端。可以改用屏幕镜像，也欢迎反馈是哪个 App。

**安全吗？**
不需要账号，不收集数据，没有广告。申请的权限只有网络和局域网发现、开机启动、显示在其他应用上层（投屏时弹出画面）、后台待命的前台服务和通知、投屏时保持亮屏；不申请存储、相机、麦克风、通讯录、位置权限。投屏协议本身没有密码（可在设置里开启 AirPlay 配对码），请只在自己家里的网络使用，不要把电视端口映射到公网。

**以后会不会收费？**
Home Cast 没有服务器、没有账号，投屏只在你家网络里进行，没有收费环节。代码以 GPL-3.0 开源。

## 从源码构建

需要 JDK 21，以及 Android SDK（Platform 37、NDK 27.0.12077973、CMake 3.22.1；Gradle 会提示缺什么）。本快照的第三方子模块源码未包含在压缩包内，`jniLibs` 中为预编译原生库；当前 Gradle 构建不编译 C/C++。

```bash
git clone --recursive https://github.com/hlk-archive/Home-Cast.git
cd Home-Cast
./gradlew assembleDebug          # 输出 app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # 单元测试
./gradlew lintDebug              # 静态检查
```

未附签名私钥；用新密钥自行构建的 APK 无法覆盖不同签名的安装包。

## 署名与许可

本项目在开源项目基础上改造：

- **AirPlay**：[jqssun/android-airplay-server](https://github.com/jqssun/android-airplay-server)（基于 [UxPlay](https://github.com/FDH2/UxPlay)），镜像、AirPlay 视频、音乐与配对码来自它。
- **DLNA**：渲染器（SSDP、HTTP / SOAP、事件订阅、格式识别）移植自 [小狗便利店投屏 puppy-store-cast](https://github.com/leiz56638111-create/puppy-store-cast)，并放宽了对各家 App 不规范请求的容忍度。

完整组件版权与许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

[GPL-3.0](LICENSE)。本项目与 Apple、索尼、乐播、当贝等公司没有任何关系。AirPlay 是 Apple Inc. 的商标；DLNA、UPnP 在这里只用于说明互通的协议。

