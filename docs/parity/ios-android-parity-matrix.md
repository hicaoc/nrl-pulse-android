# PTTApp iOS → Android 完整功能对等矩阵

基线：`PTTApp-ios` 提交 `d15e95a`、版本 `3.3.16 (261204001)`。Android 当前版本同为 `3.3.16`，但功能覆盖仍以本矩阵为准。

## 状态定义

- **基础**：已有可复用代码，但仍需达到参考行为、完整测试和异常处理要求。
- **部分**：只覆盖入口、界面或部分协议，不能视为完成。
- **缺失**：尚无对应实现。
- **平台映射**：iOS 专有 API 需用 Android 等价能力实现相同用户目标。

## 实施编号

| 编号 | 工作流 |
|---|---|
| M00 | 基线冻结、模块化、覆盖率门禁、CI 与测试基础设施 |
| M01 | 原生 Opus、AMBE+、G.711、ADPCM 与 DSP 基础 |
| M02 | 统一音频引擎、混音、路由、蓝牙、保活、语音识别 |
| M03 | 数据模型、Room、加密存储、迁移、双语资源 |
| M04 | 完整 NRL API、OIDC、服务器/用户/群组/设备接口 |
| M05 | NRL UDP、WebSocket 监听、抖动缓冲、连接与 PTT 服务 |
| M06 | NRL 登录、房间、消息、记录、设置和完整交互 |
| M07 | 会议房间与 SFU 全双工、多发言人混音 |
| M08 | DMR 全协议、AMBE+ 语音、RadioID、记录和界面 |
| M09 | FMO CBOR、证书、Ed25519、登录激活和安全存储 |
| M10 | FMO APRS、MQTT、服务器发现、语音、QSO 和界面 |
| M11 | 位置、APRS 地图、轨迹、热图、信标与导航 |
| M12 | 设备、局域网、AT、用户、注册、节点和个人资料管理 |
| M13 | Yaesu FT-DX10 远控协议与仪表盘 |
| M14 | Android Auto、Wear OS、Widget 和锁屏状态 |
| M15 | 前台/后台生命周期、系统 PTT、FCM 与双平台推送服务 |
| M16 | 视觉、动效、双语、无障碍、资源、法律文本和商店资料 |
| M17 | 全量测试、真机/硬件联调、性能、安全和发布门禁 |

## 一、应用外壳、视图与 ViewModel

| iOS 参考文件 | 必须覆盖的行为 | 当前 Android 状态 | 实施 |
|---|---|---|---|
| `PTTApp-SwiftUI/PTTApp.swift` | 启动恢复、运行时中英切换、前台刷新、浅色主界面、场景释放 | 部分：启动与基础设置已有，运行时完整双语缺失 | M03/M15/M16 |
| `Views/PTTMainView.swift` | 四标签、三网络串行切换、启动恢复、顶部服务器/房间、讲话人状态、全屏会议/SFU、前后台、深链、Token 过期 | 部分：外壳已有，完整生命周期和高级房间缺失 | M05/M06/M07/M15 |
| `Views/NetworkSwitcher.swift` | NRL/DMR/FMO 分段切换与无障碍标识 | 基础 | M16 |
| `Views/PTTSharedTypes.swift` | 全部设计令牌、四种布局档、五种 PTT 效果、六种频谱、四种会议主题、两种通话风格、稳定菜单 | 部分：只有基础卡片与两种通话风格 | M16 |
| `Views/PTTControlViews.swift` | 语音/文本气泡、多选/举报/屏蔽/转写、波形、混合 PTT 手势、扩大模式、快速尾音、编码切换、网络/成员状态、六种频谱、音量/路由/蓝牙/保活面板 | 部分：基础 PTT 和记录已有，多数交互缺失 | M02/M05/M06/M08/M10/M16 |
| `Views/PTTEffectViews.swift` | 水波、点阵、频谱、粒子、呼吸光环及对应选择页 | 缺失 | M16 |
| `Views/VoiceTabView.swift` | 经典消息时间线、语音/文本合并、自动滚动、多选删除、上下文菜单、转写、举报、屏蔽、输入和 PTT | 部分 | M06 |
| `Views/RadioVoiceView.swift` | 对讲状态环、TX/RX/全双工动画、迷你语音/文本记录、在线成员、宽屏仪表盘、音量面板、风格切换 | 部分 | M02/M06/M16 |
| `Views/NetworkCallHistoryCard.swift` | DMR/FMO 通联记录、身份、位置、统计、回放 | 部分 | M08/M10 |
| `Views/LoginView.swift` | 账密/OIDC、法律同意、记住凭据、平台/自定义服务器、服务器增改删/登录/退出、OIDC 来源校验与回调 | 部分：仅账密、访客和新增服务器 | M03/M04/M06 |
| `Views/GroupViews.swift` | 活跃槽位、15 秒驻留、编号/活跃排序、匿名公共房、监听订阅、全部类型卡片、详情、成员筛选、加入/换组/禁收禁发/删除/配置/AT、我的设备加入 | 部分：列表/创建/基础详情 | M04/M05/M06/M12 |
| `Views/ConferenceViews.swift` | 会议全屏、LED/S 表、成员卡/列表、粒子/声波/霓虹 PTT、音量环、顶部状态、房间切换、弹幕、实时字幕、记录、四种主题 | 缺失 | M07/M16 |
| `Views/SFURoomView.swift` | SFU 全屏、Opus 多人讲话、发言人网格、独立 VU/静音、在线成员、会话计时 | 缺失 | M07 |
| `Views/NRLDMRRoomView.swift` | DMR 双时隙卡、守听、TG 编辑、远端身份/QTH、记录、PTT Dock、宽屏 | 部分 | M08 |
| `Views/NRLDMRConfigView.swift` | 全部网络预设、ESSID、常用 TG、双时隙、模块/BM options、RadioID 下载/导入/状态 | 部分 | M08 |
| `Views/FMOModeView.swift` | FMO 语音/网络页、服务器滑动切换、连接状态、服务器/用户目录、信任/探测/收藏/删除、QSO、证书、登录、个人信标 | 部分：静态服务器与设置表单 | M09/M10 |
| `Views/TailToneSettingsView.swift` | 公共库、内置/自定义 MDC/DTMF/CW/音频、录制/通用音频导入、编辑/删除/重命名、WAV 分享、协议独立选择、莫尔斯预览 | 部分：WAV 与基础库已有，TX/分享/通用音频缺失 | M01/M02/M06/M08/M10/M16 |
| `Views/LocationModels.swift` | 在线状态、轨迹环、WGS84/GCJ02、显示/轨迹设置、轨迹播放 | 部分 | M11 |
| `Views/LocationService.swift` | 权限、本机定位、 peers、轨迹持久化、APRS 独立信标、收藏/筛选/距离 | 部分 | M11 |
| `Views/LocationTabView.swift` | 标准/卫星/混合、搜索、全部/FMO/NRL/APRS 筛选、收藏、符号目录、热图、轨迹、比例尺/指南针、台站详情、测距/方位、导航和完整设置 | 部分：基础 OSM 与标记 | M10/M11/M16 |
| `Views/CallsignTagsView.swift` | 收藏呼号横向标签、选择与测距 | 基础 | M11 |
| `Views/DeviceManagementViews.swift` | 群组增改删、设备列表/筛选/批量禁收禁发/删除、设备资料/优先级/权限、换组、完整 AT 参数/历史/手输/重启 | 缺失 | M04/M12 |
| `Views/LocalDeviceViews.swift` | mDNS/NSD 发现、手工 IP、HTTP/UDP 直连、局域网 AT 参数与历史 | 缺失 | M12 |
| `Views/AdminViews.swift` | 用户 CRUD/搜索/角色/状态、注册审核/备注/拒绝/删除/图片预览 | 缺失 | M04/M12 |
| `Views/SettingsViews.swift` | NRL 设置、节点管理、个人资料、DMR/MDC ID、改密、举报、屏蔽、设备/管理入口 | 部分 | M04/M12/M16 |
| `Views/ProtocolSettingsViews.swift` | 系统功能、音频、协议、按模式/服务器/群组清记录、语言、权限、帮助、关于、法律、DMR 连接页 | 部分 | M03/M06/M12/M15/M16 |
| `Views/AboutView.swift` / `LegalDocumentViews.swift` | 完整关于、协议说明、隐私与 EULA 全部段落 | 部分 | M16 |
| `Views/YaesuViewModel.swift` | NRL 文本承载 hello/state/ack/event、心跳、req 关联、参数查询与设置、CAT/PTT | 缺失 | M13 |
| `Views/YaesuModeView.swift` | FT-DX10 仪表盘、双 VFO、调谐手势/键盘、模式/带宽、表头、参数、收藏、PTT、错误/连接状态 | 缺失 | M13 |
| `CarPlaySceneDelegate.swift` | 对讲/房间两个区域、常用房间、PTT、讲话人、分页房间与实时刷新 | 缺失，映射 Android Auto | M14 |
| `Services/PTTSystemPTTManager.swift` | 单频道、房间/TG/服务器 UUID、加入/离开/恢复、讲话人、TX 回调、音频会话、推送入口 | 缺失，映射媒体按键/前台服务/锁屏控制 | M14/M15 |
| `Shared/ViewModels/PTTViewModel.swift` | NRL 全部应用状态与操作、服务器、群组、监听、音频、记录、转写、资料、Widget、前后台 | 部分：`MainViewModel` 仅核心子集 | M00/M03–M07/M15 |
| `Shared/ViewModels/DMRViewModel.swift` | DMR 连接、PTT guard、配置、双时隙、身份解析、记录、音频生命周期 | 部分 | M02/M08/M15 |
| `Shared/ViewModels/FMOViewModel.swift` | 证书/激活、APRS/MQTT、服务器目录、PTT、记录、QSO、信标、音频生命周期 | 部分 | M02/M09/M10/M15 |
| `Shared/ViewModels/SystemVolumeHelper.swift` | 系统媒体音量读写和同步 | 部分 | M02 |
| `Shared/WatchConnectivity/WatchSessionManager.swift` | 状态、PTT 指令和双向 PCM | 缺失，映射 Wear Data Layer | M14 |

## 二、协议、网络与基础设施

| iOS 参考文件 | 必须覆盖的行为 | 当前状态 | 实施 |
|---|---|---|---|
| `Services/PttApiService.swift` | `/platform/list`、OIDC、用户/密码、群组 CRUD/详情、设备查询/列表/更新/删除/换组/禁收禁发/AT、用户/注册/节点全部 API、全部模型容错 | 部分：约三分之一接口 | M04 |
| `Services/PTTService.swift` | NRL 连接、发送队列、G711/Opus、Type 9、位置、心跳、统计、会议/SFU、记录/回放、文本、尾音、前后台和错误 | 部分 | M05/M07 |
| `Services/SpeakerSession.swift` | 单发言人 RX 缓冲、电平、结束判定与清理 | 缺失 | M02/M07 |
| `Services/SpeechRecognitionService.swift` | 外部 PCM 流式实时字幕、录音文件最终转写、权限/错误/语言 | 缺失 | M02 |
| `Services/GroupTypeCache.swift` | 房间类型 TTL 缓存与并发请求合并 | 缺失 | M04/M05 |
| `Network/NRL21Protocol.swift` | 48 字节头、全部包类型、解析统计、Type 9 原始身份/IP、位置、固定/紧凑文本、G711/Opus 包 | 基础，缺统计和完整兼容测试 | M05 |
| `Network/UDPClient.swift` | 有界发送、统计、网络信息、响应/离线、取消与线程安全 | 部分 | M05 |
| `Network/UDPNetworkInfo.swift` | Wi-Fi/蜂窝/有线/未知名称 | 部分 | M05/M15 |
| `Network/JitterBuffer.swift` | 序列重排、丢包、自适应深度、PLC、统计和溢出 | 缺失 | M05 |
| `Network/CallsMonitorClient.swift` | `/ws/calls` 快照/增量/订阅/ping/二进制 G711、匿名降级、自动重连和音频 | 缺失 | M05 |
| `Network/NRLLocalDiscovery.swift` | `_nrl._tcp`/`_http._tcp` 服务发现、TXT、IPv4/IPv6、去重和移除 | 缺失 | M12 |
| `Network/NRLLocalDevice.swift` | 本地设备模型、UDP/HTTP 自动传输、AT 响应与错误 | 缺失 | M12 |
| `Network/NRLLocalUDPClient.swift` | NRL UDP 本地 AT 查询、关联响应和恢复 | 缺失 | M12 |
| `Network/NRLLocalATCommand.swift` | 全部 legacy/firmware AT 指令、类型/范围、敏感 Wi-Fi 拦截、action-only、回复解析与去重 | 缺失 | M12 |
| `Models/NetworkProfile.swift` | 三网络资料、启动恢复、连接代次、PTT 请求 guard、系统频道状态 | 部分 | M03/M05/M15 |
| `Models/AppLanguageSettings.swift` | system/zh-Hans/en 选择、解析、运行时语言与持久化 | 部分 | M03/M16 |
| `Models/PTTWidgetSnapshot.swift` | Widget 快照兼容解码、共享存储和 action token | 缺失 | M14 |
| `Models/PTTLiveActivityManager.swift` | Live Activity 创建/更新/恢复/前后台与操作门控 | 缺失，映射持续通知/Live Updates | M14/M15 |
| `Models/PTTLiveActivityDisplayState.swift` | 三网络目的地、讲话人、TX/RX/守听显示状态 | 缺失 | M14 |
| `Models/PTTLiveActivityOperationGate.swift` | 更新节流、操作代次与过期操作拒绝 | 缺失 | M14/M15 |
| `Models/SystemPTTSettings.swift` / `SystemPTTChannelUUID.swift` | 系统 PTT 开关、生命周期与三网络稳定频道 UUID | 缺失 | M15 |
| `Models/DMRConfiguration.swift` | 七种网络类型、预设、TG、ESSID、双时隙、options、持久化/重连判断 | 部分 | M08 |
| `Models/NetworkVoiceRecord.swift` | DMR/FMO PCM 记录、30 条上限、分类删除与回放 | 部分 | M03/M08/M10 |
| `Models/SpeakerPresentationState.swift` | RX 开始/滞留/清除状态 | 基础，缺完整状态测试 | M05/M06 |
| `Models/GroupTypeCache` 等存储 | 按服务器隔离、过期与迁移 | 缺失 | M03/M04 |
| `Storage/KeychainHelper.swift` | 仅设备私密存储 | 部分：当前普通 SharedPreferences 不足 | M03 |
| `PTTInfra.swift` | 包级导出/命名空间与模块组装边界 | 缺失，映射 Gradle 模块 API | M00 |

## 三、音频、编解码与尾音

| iOS 参考文件 | 必须覆盖的行为 | 当前状态 | 实施 |
|---|---|---|---|
| `Sources/COpus`（200 个文件） | 原生定点 Opus，16 kHz mono、20 ms、VBR/FEC/DTX、复杂度 8、8/16/48 kHz 相关封装 | 缺失 | M01 |
| `Sources/CDMR`（53 个文件） | DroidStar AMBE+、两帧延迟、连续状态、固定 PCM/AMBE 向量 | 缺失 | M01 |
| `PTTCodec/G711Codec.swift` | A-law 全量 8/16 位转换和边界 | 基础 | M01 |
| `Audio/AudioCodec.swift` | G711/Opus 原始值、标签、持久化与协议选择 | 基础 | M01/M03/M05 |
| `Audio/OpusCodec.swift` / `FMO/FMOOpusCodec.swift` | NRL/FMO 两种 Opus 配置、PLC、错误与释放 | 缺失 | M01/M05/M10 |
| `FMO/IMAADPCMCodec.swift` | IMA ADPCM 连续状态、328 字节块与错误 | 缺失 | M01/M10 |
| `Audio/AudioUnitEngine.swift` | 采集/播放、全双工、路由、增益、静音、统计、打断恢复、空闲释放、回声/降噪、软件混音 | 部分：简单 AudioRecord/Track | M02 |
| `Audio/AudioRingBuffer.swift` | PCM 有界环形缓冲、统计、欠载/溢出 | 缺失 | M02 |
| `Audio/AudioFloatRingBuffer.swift` | 48 kHz float 自适应缓冲与电平 | 缺失 | M02 |
| `Audio/AudioResampler.swift` | 8/16/48 kHz 高质量重采样、连续相位与边界 | 部分：尾音最近邻不足 | M01/M02 |
| `Audio/AudioAGC.swift` | AGC、噪声门、峰值/RMS 与状态复位 | 缺失 | M02 |
| `Audio/MultibandAudioProcessor.swift` | Biquad、Linkwitz-Riley、多频段 AGC、软限幅、人声增强 | 缺失 | M02 |
| `Audio/MultipartyMixer.swift` | SFU 多路独立 PCM 混音、裁剪与发言人清理 | 缺失 | M07 |
| `Audio/UnifiedAudioMixer.swift` | NRL/DMR/FMO/record 四源、48 kHz 混音、10%–200% 增益、独立静音/停止/完成回调 | 缺失 | M02 |
| `Audio/AudioPlaybackSettings.swift` | HFP/A2DP、讲话人显示、后台静音保活设置 | 部分 | M02/M15 |
| `Audio/BackgroundKeepAlive.swift` | 空闲计时、后台保活、活动重置、释放 | 部分 | M02/M15 |
| `Audio/TailToneSettings.swift` | 三协议选择、公共库、内置删除/恢复、旧数据迁移、身份回退 | 部分 | M03/M06 |
| `Audio/TailToneProvider.swift` / `TailToneEncoder.swift` | 按 NRL G711/Opus、DMR AMBE、FMO Opus 预编码与缓存 | 缺失 | M01/M05/M08/M10 |
| `Audio/TailToneAudioImporter.swift` | 系统支持音频解码为 16 kHz mono、0.1–15 秒校验 | 部分：仅 PCM WAV | M01 |
| `Audio/TailToneWAVExporter.swift` | WAV 导出与系统分享 | 缺失 | M06 |
| `Audio/MDC1200Encoder.swift` | MDC1200 精确波形 | 基础 | M01 |
| `Audio/DTMFGenerator.swift` / `CWMorseGenerator.swift` | 参数、包络、时长、全部字符与边界 | 基础 | M01 |

## 四、DMR

| iOS 参考文件 | 必须覆盖的行为 | 当前状态 | 实施 |
|---|---|---|---|
| `DMR/HomebrewProtocol.swift` | RPTL/RPTK/RPTC/RPTO/RPTPING/RPTCL、SHA-256、严格解析与错误 | 基础 | M08 |
| `DMR/HomebrewDMRClient.swift` | 状态机、握手、配置、保活、重连、代次、发送/接收事件 | 部分 | M08 |
| `DMR/DMRDFrame.swift` | 55 字节帧、源/目标/RPT/stream、slot、control、AMBE 提取 | 缺失 | M08 |
| `DMR/DMRFrameCodec.swift` | LC header、六帧 superframe、terminator、BPTC/Golay/RS/CRC/Hamming | 缺失 | M08 |
| `DMR/AMBEPlusVocoder.swift` | JNI AMBE+ 状态封装、长度/性能 | 缺失 | M01/M08 |
| `DMR/DMRVoiceSession.swift` | TX/RX 状态、帧节奏、开始/停止/打断 | 缺失 | M08 |
| `DMR/DMRDirectSession.swift` | 60 ms 三 AMBE 帧、六 burst、双时隙 RX、身份、记录、PTT guard | 缺失 | M08 |
| `DMR/DMRAudioLifecycleState.swift` | DMR 前后台音频动作、保活与释放状态 | 缺失 | M02/M08/M15 |
| `DMR/RadioIDDatabase.swift` | 下载/自定义 URL、本地 CSV 64 MB、索引、缓存、别名、姓名/QTH 解析 | 缺失 | M08 |

## 五、FMO 与 APRS

| iOS 参考文件 | 必须覆盖的行为 | 当前状态 | 实施 |
|---|---|---|---|
| `FMO/FMOProtocol.swift` | Base64URL、CBOR、证书 JSON、服务端身份、严格字段与错误 | 缺失 | M09 |
| `FMO/FMOCertificateStore.swift` | 四槽原子导入、链/私钥/有效期/指纹、验证缓存、秘密与文件隔离 | 缺失 | M09 |
| `FMO/FMOAuthentication.swift` | hamptt 独立登录、token 保存/退出、无重定向与错误 | 缺失 | M09 |
| `FMO/FMOActivation.swift` | 设备绑定、稳定 6 字节 ID、Curve25519/Ed25519、nonce、固件哈希、根证书、激活导入 | 缺失 | M09 |
| `FMO/FMOActivationFlow.swift` | 登录→申请→pending/错误→完成 UI 状态 | 缺失 | M09/M10 |
| `FMO/FMOFrame.swift` | 64 字节头、RAW blocks、CRC32、Opus/ADPCM、严格解析 | 缺失 | M10 |
| `FMO/FMOMQTTClient.swift` | MQTT 编解码、TCP/TLS、凭证、主题、保活、重连、代次、receive gate | 缺失 | M10 |
| `FMO/FMOVoiceSession.swift` | `FMO/RAW`、6 Opus 包/帧、3 ADPCM 块/帧、时间戳、尾音、统计与代次 | 缺失 | M10 |
| `FMO/FMOAPRSClient.swift` | 全消息类型/子类型、行解码、表格/快照、双通道、过滤、上下行、重连 | 缺失 | M10 |
| `FMO/APRSDeviceLocation.swift` | 设备类型、freshness、距离过滤、存储与去重 | 缺失 | M10/M11 |
| `FMO/FMOBeacon.swift` / `NRLAPRSBeacon.swift` | FMO-V4 签名信标、NRL 标准 APRS-IS 信标、频率/坐标/SSID/符号/间隔/限流 | 部分：仅简单位置格式 | M10/M11 |
| `FMO/FMOServerProbeCoordinator.swift` | 有界探测、证书信任、状态排序、重试/超时/目录 | 缺失 | M10 |
| `FMO/FMOPresentation.swift` | 音频生命周期、身份校验、RX 状态、目录/收藏持久化与排序 | 缺失 | M03/M10 |
| `FMO/FMOQSOEngine.swift` | QSO payload、待确认/待回复/互认、主题和本地确认库 | 缺失 | M10 |
| `FMO/FMOSpeakerPresentation.swift` | FMO 讲话人显示与清除 | 缺失 | M10 |

## 六、Widget、Watch、推送与平台扩展

| 参考 | Android 目标 | 当前状态 | 实施 |
|---|---|---|---|
| `PTTWidget/PTTWidget.swift` | Glance 小/中 Widget：网络、目的地、讲话人、TX/RX、讲话/结束安全 action | 缺失 | M14 |
| Live Activity / Dynamic Island | 锁屏/持续通知、TX/RX/守听、目的地/讲话人、支持版本使用 Live Updates，旧版本自定义持续通知 | 缺失 | M14/M15 |
| `PTTWatch/PTTWatchApp.swift`、`ContentView.swift`、`WatchPTTViewModel.swift`、`WatchAudioManager.swift` | Wear OS 独立模块：状态、房间、讲话人、PTT、触觉、双向 PCM、断连释放 | 缺失 | M14 |
| CarPlay | Android for Cars `CarAppService`：对讲与房间、常用/分页、讲话人、PTT | 缺失 | M14 |
| APNs `ptt-push-service`：`main.go`、`handler/handler.go`、`store/redis.go`、`config/config.go`、`push/apns.go` | 保留 APNs，新增 FCM HTTP v1、按平台校验 token、注册/注销、Redis 群组/用户隔离、自我排除、健康检查和测试 | 缺失 | M15 |
| `Resources/Localizable.xcstrings`、应用/Watch 资产、`privacy.html`、fastlane metadata/screenshots | 1,064 个中英 key、全部图标/启动资源、隐私/EULA、双语商店资料与截图 | 部分 | M03/M16/M17 |
| iOS PushToTalk framework | Android 前台麦克风服务、媒体按钮/耳机键、锁屏通知 action、通知来话、代次与权限恢复 | 部分 | M15 |

## 七、现有 Android 代码处置

| Android 文件/区域 | 处置 |
|---|---|
| `MainViewModel.kt` / `AppStateReducer.kt` / `Models.kt` | 拆成 NRL、DMR、FMO、位置、设备、设置各自状态与仓库；保留已验证 reducer 行为并补迁移测试 |
| `network/NrlApi.kt` | 迁移到统一 HTTP 客户端，扩展全部 API、模型与 contract tests；禁止保留只解析字段而不实现操作的入口 |
| `network/NrlUdpClient.kt` | 纳入完整 NRL session，补发送队列、代次、统计、离线和重连 |
| `network/HomebrewClient.kt` | 保留握手基础，替换为完整 DMR session 和语音帧处理 |
| `audio/PttAudioEngine.kt` | 迁移到统一音频引擎，支持三协议、全双工、DSP、混音和生命周期 |
| `data/*Store.kt` | JSON/SharedPreferences 数据迁移到 Room/DataStore/Keystore 包装；首次升级不得丢历史、尾音、身份和服务器 |
| `ui/screens/*` | 保留视觉基础，逐页达到参考交互；移除空点击、静态状态和“尚未启用” |
| `app/src/test` / `androidTest` | 保留现有 31+2 测试，将 468 个参考测试行为映射到对应模块并新增 Android 集成测试 |

## 八、参考测试逐项映射

以下来自 PTTInfra 的 49 个文件共 460 个 `test...`，加 PTTCodec 的 8 个测试，合计 **468 个参考行为**。执行时按测试名建立追踪表，不允许只建同名空类。

| 参考测试文件 | 测试数 | 目标模块 |
|---|---:|---|
| `PTTInfraTests.swift` | 27 | M03/M05/M15 |
| `AppLanguageSettingsTests.swift` | 4 | M03/M16 |
| `AudioSettingsTests.swift` | 5 | M02 |
| `AudioResamplingTests.swift` | 2 | M01/M02 |
| `AudioSessionLifecycleTests.swift` | 23 | M02/M15 |
| `UnifiedAudioMixerTests.swift` | 13 | M02 |
| `AMBEPlusVocoderTests.swift` | 5 | M01 |
| `DMRConfigurationTests.swift` | 16 | M08 |
| `HomebrewProtocolTests.swift` | 7 | M08 |
| `HomebrewDMRClientTests.swift` | 20 | M08 |
| `DMRDFrameTests.swift` | 7 | M08 |
| `DMRFrameCodecTests.swift` | 5 | M08 |
| `DMRDirectSessionTests.swift` | 13 | M08 |
| `DMRPTTGuardTests.swift` | 4 | M08/M15 |
| `DMRAudioLifecycleTests.swift` | 3 | M02/M08 |
| `RadioIDDatabaseTests.swift` | 17 | M08 |
| `FMOAuthenticationTests.swift` | 8 | M09 |
| `FMOActivationTests.swift` | 20 | M09 |
| `FMOCertificateStoreTests.swift` | 21 | M09 |
| `FMOProtocolTests.swift` | 15 | M09 |
| `FMOFrameTests.swift` | 15 | M10 |
| `FMOCodecTests.swift` | 8 | M01/M10 |
| `FMOVoiceSessionTests.swift` | 14 | M10 |
| `FMOMQTTClientTests.swift` | 20 | M10 |
| `FMOTransportReceiveGateTests.swift` | 1 | M10 |
| `FMOAPRSClientTests.swift` | 35 | M10 |
| `FMOBeaconTests.swift` | 4 | M10 |
| `FMOInteropTests.swift` | 7 | M09/M10 |
| `FMOQSOEngineTests.swift` | 3 | M10 |
| `FMOServerProbeCoordinatorTests.swift` | 12 | M10 |
| `FMOPresentationStoreTests.swift` | 20 | M03/M10 |
| `FMOSortingTests.swift` | 2 | M10 |
| `APRSDeviceLocationTests.swift` | 9 | M10/M11 |
| `TailToneTests.swift` | 13 | M01/M03/M06 |
| `CallRecordTests.swift` | 2 | M03/M06 |
| `NetworkVoiceRecordTests.swift` | 1 | M03 |
| `RecordPlaybackLiveTests.swift` | 3 | M02/M06 |
| `RecordPlaybackCrashTests.swift` | 1 | M02/M06 |
| `SpeakerPresentationStateTests.swift` | 4 | M05/M06 |
| `PTTWidgetSnapshotTests.swift` | 4 | M14 |
| `PTTLiveActivityDisplayStateTests.swift` | 10 | M14/M15 |
| `LiveActivityUpdateGateTests.swift` | 5 | M14/M15 |
| `SystemPTTSettingsTests.swift` | 2 | M15 |
| `SystemPTTChannelUUIDTests.swift` | 4 | M15 |
| `PttDeviceTests.swift` | 4 | M04/M12 |
| `PttApiServiceDeviceTests.swift` | 6 | M04/M12 |
| `NRLLocalDeviceTests.swift` | 7 | M12 |
| `NRLLocalATCommandTests.swift` | 8 | M12 |
| `UDPNetworkInfoTests.swift` | 1 | M05/M15 |
| `G711CodecTests.swift`（PTTCodec） | 8 | M01 |

`DMRGuardFakeVocoder.swift` 是 DMR 测试支持实现，不包含独立测试行为；在 M00/M08 中映射为 `core/testing` 的可控 AMBE fake，并用于 DMR PTT guard 与 direct-session 测试。

## 完成判定

每一项必须同时满足：代码实现、对应测试、错误/生命周期处理、用户界面可达、文档状态更新。仅显示页面、仅返回静态状态、仅协议握手、仅构造数据包或点击无动作均不计为完成。
