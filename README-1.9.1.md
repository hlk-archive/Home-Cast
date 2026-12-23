# Home Cast 1.9.1

基于 LiteCast 0.3.7 与 Home Cast HC3。原项目文档和许可见 README.md、LICENSE 和 THIRD_PARTY_NOTICES.md。本版本的构建与使用以本文为准。

## 构建

使用 JDK 21 和 Android SDK 37，配置 ANDROID_HOME 或在 local.properties 中设置 sdk.dir。首次构建需要下载 Gradle 和依赖。Linux 或 macOS 执行 `./gradlew :app:assembleDebug`，Windows 执行 `gradlew.bat :app:assembleDebug`。输出为 app/build/outputs/apk/debug/app-debug.apk。

本版直接打包 app/src/main/jniLibs 中的 ARM64 与 ARMv7 原生库，取自上游 LiteCast 0.3.7 APK。保留原项目 C/C++ 源码和 .gitmodules，压缩包未包含第三方子模块源码。当前 Gradle 构建不编译 C/C++。未附签名私钥，使用新密钥自行构建的 APK 无法覆盖不同签名的安装包。

## 遥控器

可定位的视频单按左右键后退或前进 10 秒，按住持续加速。按上打开菜单，上下选画面或倍速，左右调整，确认或返回收起。原比例保留全部画面，填充等比裁切，拉伸铺满。实时镜像不支持进度和倍速。

## 文件传输

手机和电视接入同一可信局域网，保持电视接收页和手机上传页打开。单文件最大 300,000,000 字节。选择「所有文件」可上传其他格式，能否播放取决于设备解码支持。失败时在原网页点继续上传，离开接收页后需重新扫码。请勿分享含临时令牌的网址。

## Windows 接收限制

Fire TV 可在设置中的「显示和声音」查找「启用屏幕镜像」。无此选项时无法依赖系统接收。应用内实验性接收使用 Android 14 起的 Wi-Fi Direct 无线显示接口，需要系统授予 CONFIGURE_WIFI_DISPLAY 以及附近设备权限。电视作为组主时读取对端 IP 还需要 Android 15。支持基本的 RTSP 协商、RTP/MPEG-TS、H.264 和 AAC，不支持 HDCP。未在 Fire TV 或 Windows 真机验证，普通侧载应用可能无法广播，不能保证 Win + K 发现。


## 1.9.1 局域网模式

电脑投屏 → Windows 直连启动仅在此页面有效的 TCP 7250 监听。MS-MICE 接收支持基本的未加密 Source Ready / Stop Projection 及无安全选项的 Session Request，使用 RTSP 和 RTP 播放。未实现 DTLS、HDCP 或 Wi-Fi 固件发现广播，无法保证系统 Win + K 搜到设备。直连工具采用独立的 JPEG 画面传输，使用方法见 windows/使用说明.txt。客户端代码未在 Windows 编译验证。

文件上传使用 64–512 KiB 自适应分片，进度以电视写入为准。在接收页启用高性能 Wi-Fi 锁，退出后释放。网络中断可留在原页面继续上传。
