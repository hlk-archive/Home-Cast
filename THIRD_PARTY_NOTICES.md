# Home Cast — 版权与第三方组件说明

Home Cast 以 GNU 通用公共许可证第 3 版（GPL-3.0）发布（见 [LICENSE](LICENSE)），版权年份 2026。

Home Cast 使用了多个第三方开源组件，这些组件各自保留其版权与许可证。

## 原生组件（本版本打包预编译 ARM 库）

| 组件 | 版本 | 许可证 |
|---|---|---|
| [UxPlay](https://github.com/FDH2/UxPlay) | v1.73.7 (`df67c21`)，配合 `app/src/main/cpp/patches/UxPlay` 中的补丁 | GPL-3.0。含 RPiPlay（GPL-3.0）、ShairPlay 与 AirplayServer（LGPL-2.1+）、PlayFair（GPL-3.0）、llhttp（MIT）的代码 |
| [OpenSSL](https://www.openssl.org)（经 [openssl-cmake](https://github.com/viaduck/openssl-cmake)） | OpenSSL 3.4.4 | Apache-2.0（openssl-cmake：MIT） |
| [FFmpeg](https://ffmpeg.org) | 8.1.2 (`38b8833`)，仅 `libavcodec` 的 AAC 与 ALAC 解码器，未启用 GPL 部分 | LGPL-2.1-or-later |
| [libplist](https://github.com/libimobiledevice/libplist) | `f41b1ea` | LGPL-2.1-or-later |

## 歌词数据

[OpenCC 1.1.9](https://github.com/BYVoid/OpenCC/tree/ver.1.1.9/data/dictionary)
（[Apache-2.0](app/src/main/assets/licenses/OpenCC.txt)）。Home Cast 从 TSCharacters 中提取首选
BMP 映射，从 TSPhrases 中选取短语例外，并补充歌词专用规则。

## 依赖库（来自 Maven）

| 库 | 许可证 |
|---|---|
| AndroidX（Core、Activity、Lifecycle、DataStore、Media、Compose、Hilt Navigation） | Apache-2.0 |
| AndroidX Media3（ExoPlayer、HLS、DASH、Transformer、UI） | Apache-2.0 |
| Dagger / Hilt | Apache-2.0 |
| Kotlin 标准库、kotlinx.coroutines | Apache-2.0 |
| Oboe | Apache-2.0 |

测试专用依赖（JUnit、Robolectric、Roborazzi）不随应用分发。

## 商标

AirPlay 是 Apple Inc. 的商标。DLNA 与 UPnP 仅用于描述可互通的协议。Home Cast 与 Apple、
Sony、乐播（Lebo）、当贝及文档中提到的任何应用均无关联关系。
