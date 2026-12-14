# NRL Pulse (NRL互联) for Android

开源业余无线电网络通联 Android 客户端，支持 **NRL**、**DMR**、**FMO** 与 **APRS** 实时地图。

## 主要功能

- **NRL 网络**：多服务器独立登录与快捷切换、群组/房间实时监听与搜索、G.711 / OPUS 编解码、多人会议模式、经典聊天气泡与电台卡片视图、设备/节点/用户管理。
- **DMR 网络**：Homebrew / BrandMeister / DMR+ 连接、双时隙（TS1/TS2）守听与切换、呼号与 DMR ID 实时显示。
- **FMO 网络**：APRS 节点与用户自动发现、后台证书验证与可登录服务器筛选、MQTT 语音通联与 QSO 信标。
- **APRS 地图**：实时设备呼号标注、按网络类型过滤与数量统计、缩放热力图聚合、设备详情卡片与轨迹回放、常用设备收藏与快捷定位、本地持久化与过期淘汰。
- **扩展能力**：音频尾音（MDC / DTMF / CW / 录音）、离线/实时语音转写、Yaesu 电台控制、桌面小组件与 Android Auto 支持。

## 构建说明

- **环境要求**：JDK 17、Android SDK (API 35)、NDK / CMake（用于 `core:codec` 原生编解码）。
- **Debug 构建**：
  ```bash
  ./gradlew :app:assembleDebug
  ```
- **Release 签名构建**：
  通过环境变量 `NRL_KEYSTORE_PATH`、`NRL_KEYSTORE_PASSWORD`、`NRL_KEY_ALIAS`、`NRL_KEY_PASSWORD` 或本地 `signing/keystore.properties` 提供签名配置后运行：
  ```bash
  ./gradlew :app:assembleRelease :app:bundleRelease
  ```

## 开源协议

本项目基于 **GNU General Public License v3.0 (GPL-3.0)** 开源，详见 [LICENSE](LICENSE)。
