# PTTApp iOS Full Android Parity Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver an Android product whose user-visible behavior, protocol interoperability, audio, management, companion surfaces and release quality fully cover PTTApp-ios 3.3.16, including every item in `docs/parity/ios-android-parity-matrix.md`.

**Architecture:** Incrementally evolve the existing Kotlin/Compose app into bounded core and feature modules. Pure protocol, DSP and state logic stays JVM-testable; Android adapters own media, sockets, security, lifecycle and companion surfaces. Reuse the iOS C/C++ Opus and AMBE+ sources through CMake/JNI so byte-level behavior and stateful codec delay match the reference.

**Tech Stack:** Kotlin, Jetpack Compose, StateFlow, Room, DataStore, Android Keystore, OkHttp/MockWebServer, NDK/CMake C++17, OSMDroid, Glance AppWidget, Wear OS Data Layer, Android for Cars, Vosk offline streaming PCM transcription with Chinese/English models, Bouncy Castle Ed25519, Go/Gin/Redis with APNs and FCM HTTP v1.

## Global Constraints

- Reference baseline is `PTTApp-ios` commit `d15e95a`, version `3.3.16 (261204001)`.
- Android application ID remains `com.nrlptt.pttapp`; minSdk 26, versionCode 261204001, versionName 3.3.16.
- Every iOS production file, native codec source group, resource group and reference test file must have a machine-checked mapping to an Android module, implementation task and tests.
- All 460 PTTInfra test behaviors plus 8 PTTCodec test behaviors must be ported by behavior; platform-specific tests additionally need Android lifecycle/UI equivalents.
- Preserve existing user data when replacing JSON/SharedPreferences storage. Never silently discard records, tones, identities, servers, certificates or favorites.
- No feature is accepted because its screen merely exists. Empty click handlers, static connection states, “not enabled” messages, placeholder success alerts and protocol handshakes without voice are failures.
- NRL, DMR and FMO switching must cancel stale permission results, sockets, audio callbacks, timers and transmissions using generation-based ownership.
- No passwords, FMO seeds, tokens, signing keys, FCM service accounts or internal push keys may be committed. Real-service credentials enter only through environment/secret storage at the relevant verification gate.
- COpus, CDMR and all third-party notices remain with their sources. CDMR GPL-3.0 notices and corresponding source obligations must be preserved in distributed artifacts.
- Each phase starts with failing tests, ends with its complete test/build command passing, and updates the parity matrix only after evidence exists.
- Do not publish, upload, submit for review or modify production servers without a separate explicit release instruction.

---

## Target File Structure

```text
app/                              Android application, navigation and manifest composition
core/common/                      clocks, dispatchers, result/error and generation utilities
core/model/                       shared network/profile/record/location models
core/database/                    Room entities, DAOs, migrations and repositories
core/security/                    AES-GCM secret storage, Ed25519 and certificate validation
core/network/                     HTTP, WebSocket, UDP, TCP/TLS and connectivity adapters
core/protocol/                    NRL2, Homebrew, DMR, FMO, APRS, CBOR and AT codecs
core/codec/                       COpus, CDMR, JNI wrappers and media audio import
core/audio/                       capture/playback, DSP, jitter, mixers, routes and transcription
core/testing/                     fake clocks/transports/engines and golden fixture utilities
feature/shell/                    adaptive four-tab shell and network-switch coordinator
feature/auth/                     NRL local/OIDC login and server management
feature/nrl/                      rooms, voice, messages, records and NRL settings
feature/conference/               conference and SFU screens/state
feature/dmr/                      DMR configuration, session, RadioID and screens
feature/fmo/                      activation, directory, voice, QSO, records and screens
feature/location/                 map, tracks, beacons and station details
feature/devices/                  remote/local devices and AT management
feature/admin/                    users, registrations, nodes and profile administration
feature/yaesu/                    FT-DX10 protocol, state and dashboard
feature/settings/                 audio, history, language, help, about and legal settings
platform/auto/                    Android for Cars service and screens
platform/wear/                    Wear OS companion application
platform/widget/                  Glance widget and lock-screen presentation state
platform/push/                    FCM, notification actions and foreground session coordination
server/ptt-push-service/          dual APNs/FCM push service and tests
tools/parity/                     source/test/string/API coverage checks
fastlane/                         Play metadata and screenshot delivery configuration
```

`settings.gradle.kts`, `gradle/libs.versions.toml` and module build files own dependency versions. Before adding each external library, M00 resolves an available stable version, records it in the version catalog, and verifies its API against the planned adapter. Native Opus/AMBE sources are vendored from the sibling reference rather than substituted with behaviorally different platform codecs.

## Execution Rules and Evidence

1. Work in small, reviewable vertical slices; keep the existing app buildable after each slice.
2. Move code with characterization tests first. Do not rewrite `MainViewModel.kt` in one change.
3. For every protocol codec, run reference golden vectors before integrating a transport.
4. For every transport, test cancellation, timeout, reconnect, malformed data, stale generation and foreground/background transitions.
5. For every screen, test loading, content, empty, error, permission-denied, process-restoration and back-navigation states.
6. Update `docs/parity/source-map.json` with actual test paths and verification evidence after each completed slice.
7. A phase is complete only when its exit gate passes and its parity rows have no remaining unimplemented behavior.

---

## Phase M00 — Baseline, Modularization and Coverage Gates

### Task M00.1 — Machine-readable source and test inventory

**Files:** create `docs/parity/source-map.json`, `docs/parity/test-map.json`, `tools/parity/check_parity.py`, `tools/parity/test_check_parity.py`.

**Interfaces:** the checker accepts `--ios-root`, `--android-root`, `--source-map`, `--test-map`; map arguments default to `docs/parity/source-map.json` and `docs/parity/test-map.json`. Nonzero exit means any reference source/test/resource is unmapped, a mapped Android file is absent, or a completed row lacks evidence.

- [ ] Write failing checker tests for a missing Swift file, missing XCTest method, absent Android test path and incomplete evidence field.
- [ ] Generate mappings for all app/Shared/PTTInfra/PTTCodec/Watch/Widget/server/native/resource/test files. Preserve each of the 468 reference test method names in `test-map.json` with its Android target and M-number.
- [ ] Implement the checker using `git -C <ios-root> ls-files` for the reference inventory and Python `pathlib`/`json` for validation; compare sets and print every unmatched path and test name.
- [ ] Run `python3 -m unittest tools/parity/test_check_parity.py` and then the checker against both projects. Expected: all files mapped, all incomplete rows explicitly marked rather than omitted.

### Task M00.2 — Module and dependency scaffolding

**Files:** modify `settings.gradle.kts`, root/app build files; create `gradle/libs.versions.toml`, `build-logic/`, module build files and `.github/workflows/android.yml`.

**Interfaces:** `core` modules never depend on feature modules; feature modules communicate through repositories/state contracts; app composes all destinations.

- [ ] Add architecture tests that reject dependency cycles and Android framework imports in pure protocol/model source sets.
- [ ] Create modules without deleting existing behavior; point initial implementations at current code through incremental moves. Pin resolved dependency versions and NDK/CMake versions in the catalog.
- [ ] Configure JVM tests, Android instrumented tests, native host tests, Lint, ABI builds and parity checks in CI. Upload test reports and APK/AAB artifacts only within CI.
- [ ] Run `./gradlew test lint :app:assembleDebug` and the parity checker. Expected: current 31 JVM tests and both existing Compose flows still pass.

### Task M00.3 — Shared test doubles and local protocol fixtures

**Files:** create `core/testing/src/main/kotlin/com/nrlptt/pttapp/testing/{FakeClock,FakeDispatcher,FakeAudioEngine,FakeTransport,GoldenFixtures}.kt`; create `server/test-fixtures/{nrl,homebrew,fmo,aprs}` and fixture WAV/JSON/CBOR files.

**Interfaces:** all sessions accept `Clock`, dispatcher and transport factories; production defaults live in factory modules.

- [ ] Write contract tests proving fake transports record exact bytes and can inject timeout, malformed input, disconnect and delayed permission.
- [ ] Implement reusable fakes and local UDP/WebSocket/MQTT/APRS fixtures. Keep production-network tests separate and opt-in.
- [ ] Add tests for all golden-vector loading and UTF-8/hex/base64url/binary fixture integrity.
- [ ] Run `./gradlew :core:testing:check :core:protocol:test` and local fixture smoke tests.

### Task M00.4 — Characterization and migration safety for the current app

**Files:** create `app/src/test/java/com/nrlptt/pttapp/LegacyBehaviorTest.kt`, `core/database/src/androidTest/.../LegacyMigrationTest.kt`; modify current stores only through tested adapters.

- [ ] Capture current server, identity, voice style, codec, DMR, FMO, history, tone selection, blocked users and location settings in fixture files.
- [ ] Test every current `AppAction` before splitting reducers. Test upgrade from the exact current schema and from a fresh install.
- [ ] Implement repository facades behind the current ViewModel, then move one feature state slice at a time.
- [ ] Run all legacy and new tests plus a debug install-upgrade-install check. Expected: no behavior or user-data regression.

**M00 exit:** `./gradlew test lint :app:assembleDebug`, both Compose flows, checker unit tests and source/test/string inventory checks all pass.

---

## Phase M01 — Native Codecs and Binary Audio Primitives

### Task M01.1 — Build COpus and CDMR with host and Android tests

**Files:** create `core/codec/src/main/cpp/{CMakeLists.txt,opus,dmr,jni}`, `core/codec/src/test/cpp/{opus_test.cpp,ambe_test.cpp}`, `core/codec/src/main/kotlin/com/nrlptt/pttapp/codec/{NativeOpusCodec,NativeAmbePlusCodec}.kt`.

**Interfaces:**
```kotlin
interface OpusCodec : AutoCloseable { fun encode(pcm: ShortArray): ByteArray; fun decode(packet: ByteArray): ShortArray }
interface AmbePlusCodec : AutoCloseable { fun encode(pcm: ShortArray): ByteArray; fun decode(ambe: ByteArray): ShortArray }
```
Both are stateful and reject incorrect frame lengths before native calls.

- [ ] Port the 5 AMBE+ tests and reference PCM/AMBE/PCM vectors verbatim, including two-frame delay, state continuity, invalid lengths and 1000-frame performance. Add Opus round-trip, DTX/FEC/PLC, decoder-only, release and concurrent-instance tests.
- [ ] Vendor all 200 COpus files and 53 CDMR files with license/notice files. Reproduce iOS fixed-point Opus definitions and C++17 CDMR settings.
- [ ] Implement ownership-safe JNI create/encode/decode/destroy; no native call after close and no unbounded direct-buffer allocation.
- [ ] Run host CTest and `:core:codec:connectedDebugAndroidTest` on arm64 and x86_64. Expected: exact AMBE vectors and all codec tests pass.

### Task M01.2 — G.711, IMA ADPCM and resampling parity

**Files:** create `core/codec/.../{G711Codec,ImaAdpcmCodec,AudioResampler}.kt` and tests.

- [ ] Port all 8 G711 tests, 8 FMO codec tests and 2 resampling tests; add exhaustive 8-bit A-law decode and signed 16-bit boundaries.
- [ ] Implement IMA ADPCM continuous state and 328-byte FMO blocks, Opus/FMO 320-sample framing, and continuous-phase resampling among 8/16/48 kHz.
- [ ] Compare binary output with reference fixtures instead of only checking output length.
- [ ] Run `./gradlew :core:codec:testDebugUnitTest`. Expected: all ported codec behaviors pass.

### Task M01.3 — Tone generation and universal audio import/export

**Files:** create `core/codec/.../tone/{Mdc1200Encoder,DtmfGenerator,CwMorseGenerator,TailToneEncoder,TailTonePreparedCache}.kt`, `MediaAudioImporter.kt`, `WavExporter.kt` and tests.

**Interfaces:** importer returns 16 kHz mono PCM plus duration; prepared-tone cache key contains clip revision, target network and codec.

- [ ] Port all 13 tail-tone tests and retain current MDC/DTMF/CW tests. Add all supported characters, envelope, 0.1/15-second boundaries and corrupt/truncated media tests.
- [ ] Implement Android `MediaExtractor`/`MediaCodec` import for device-supported audio, PCM WAV compatibility, resampling, WAV export and `FileProvider` sharing.
- [ ] Implement NRL G711/Opus, DMR AMBE and FMO Opus prepared outputs with cache invalidation after edit/delete.
- [ ] Run codec unit tests and instrumented import/share tests using WAV, compressed audio, too-short and over-15-second fixtures.

**M01 exit:** exact native/binary vectors pass on host and Android ABIs; no Opus/AMBE/ADPCM feature remains represented by a placeholder.

---

## Phase M02 — Unified Audio Engine, DSP and Speech

### Task M02.1 — Buffers, DSP and unified four-source mixer

**Files:** create `core/audio/src/main/kotlin/com/nrlptt/pttapp/audio/{AudioRingBuffer,AudioFloatRingBuffer,AudioAgc,MultibandAudioProcessor,MultipartyMixer,UnifiedAudioMixer,SpeakerSession}.kt` and tests.

**Interfaces:** `UnifiedAudioMixer.play(samples, sampleRate, source, onFinish)`, `stop(source)`, `setGain(0.1..2.0)`, `setMuted`, `level`, `stats`.

- [ ] Port 13 mixer tests and add ring overflow/underflow, AGC/limiter, clipping, source generation and 48 kHz resampling tests.
- [ ] Implement NRL/DMR/FMO/record source isolation, gain/mute persistence, record 60-second buffer and clipping-safe mix.
- [ ] Port Biquad, crossover, per-band AGC, soft limiter and voice enhancement; test reset between transmissions.
- [ ] Run `./gradlew :core:audio:testDebugUnitTest`. Expected: no source leaks into another network and completion callbacks fire only for the current generation.

### Task M02.2 — Capture, playback, full duplex and record suppression

**Files:** create `AudioEngine.kt`, `AudioFocusController.kt`, `AudioSessionState.kt`, `RecordPlayer.kt`; update foreground audio service.

- [ ] Port 23 audio lifecycle tests, 3 live playback tests, 1 crash test and DMR/FMO lifecycle tests. Add phone/audio-focus interruption, denied permission, route disconnect and process death cases.
- [ ] Implement 8/16/48 kHz capture/playback, 20 ms NRL and protocol-specific buffering, hardware AEC/NS/AGC where supported with software fallback, microphone/speaker gain, mute and RMS throttling.
- [ ] Implement record playback suppression/restoration of live audio, stop handle ownership and no delayed playback after network switch.
- [ ] Run audio unit tests and instrumented 30-minute mixed TX/RX/record playback soak. Expected: no crashes, stuck TX, double playback or unreleased AudioRecord/AudioTrack.

### Task M02.3 — Routes, Bluetooth, volume and background keep-alive

**Files:** create `AudioRouteController.kt`, `BluetoothAudioController.kt`, `SystemVolumeController.kt`, `BackgroundKeepAlive.kt`; implement full audio settings UI in `feature/settings`.

- [ ] Port 5 audio settings tests and add automatic/receiver/speaker/HFP/A2DP route transitions and gain 10%–200% persistence tests.
- [ ] Implement system route picker, automatic/receiver/speaker, HFP/A2DP selection, current protocol/name display, system volume sync, per-source mix gains and “全部 100%”.
- [ ] Implement background keep-alive and 10-second idle release with immediate recovery on voice; verify microphone foreground-service rules on API 26 and current Android.
- [ ] Test wired headset, Bluetooth HFP, Bluetooth A2DP, speaker and earpiece on physical devices; record evidence in the matrix.

### Task M02.4 — Streaming transcription of received PCM and saved recordings

**Files:** create `speech/{SpeechTranscriber,VoskSpeechTranscriber,SpeechModelManager,TranscriptionRepository}.kt`, model-download UI and tests.

**Interfaces:** `acceptPcm(ShortArray): Flow<TranscriptionSegment>` and `transcribe(record): Flow<TranscriptionResult>` consume app audio directly, never compete for the microphone.

- [ ] Write streaming partial/final, speaker association, record finalization, language/model missing, download failure and cancellation tests using fixed Chinese/English speech fixtures.
- [ ] Integrate Vosk offline streaming recognition with Chinese/English on-demand models, resample incoming G711/Opus/DMR/FMO audio to 16 kHz mono recognizer input, and persist final record transcripts.
- [ ] Wire live captions, conference captions and “转换文字”; expose model size/progress/error and allow cancellation/deletion.
- [ ] Run fake-engine unit tests and physical-device recognition checks for both languages. A recognizer that only opens Android microphone SpeechRecognizer does not satisfy this task.

**M02 exit:** all audio reference behaviors and Android lifecycle cases pass; all three networks share the engine without cross-network playback.

---

## Phase M03 — Data, Security and Complete Localization

### Task M03.1 — Room schema and legacy migration

**Files:** create entities/DAOs for `Server`, `Group`, `Device`, `CallRecord`, `TextMessage`, `NetworkVoiceRecord`, `TailToneClip`, `Peer`, `TrackPoint`, `FmoServer`, `QsoRecord`, `RadioIdRecord`, `YaesuFavorite` and settings metadata.

**Interfaces:** repositories expose Flow queries and transactional mutations; server/network/group keys preserve isolation.

- [ ] Write migration tests for every legacy JSON/SharedPreferences key and large histories, including corrupted optional data and duplicate IDs.
- [ ] Implement Room schemas/indexes, 30-record DMR/FMO limits, NRL history retention, atomic tone/library operations, FMO/QSO/track persistence and cache-size reporting.
- [ ] Implement transactional clear by network, server and group with audio-file deletion only after database commit.
- [ ] Run Room migration tests on API 26 and current Android; verify fresh install and upgrade preserve all fixture data.

### Task M03.2 — Secrets and per-server identity storage

**Files:** create `core/security/.../{SecretStore,KeystoreAesGcmSecretStore,ServerCredentialStore,FmoSecretStore}.kt`.

- [ ] Write encryption/decryption, key invalidation, wrong-server, backup exclusion and logout deletion tests.
- [ ] Wrap private secrets with Android-Keystore-backed AES-GCM; keep NRL tokens/passwords, FMO token, 6-byte device ID, 32-byte device seed and certificate private material out of plaintext preferences and logs.
- [ ] Implement per-host saved login, DMR password and FMO independent identity; update backup rules to exclude secrets and private audio where required.
- [ ] Run security tests and inspect exported logs/fixtures for secret leakage.

### Task M03.3 — Runtime Chinese/English and settings restoration

**Files:** move UI strings to `values/strings.xml` and `values-zh-rCN/strings.xml`; create `tools/parity/check_strings.py`, locale controller and tests.

- [ ] Extract all 1,064 reference keys and Android-specific permission/push/Wear/Auto strings. Write a checker that rejects missing, duplicate or untranslated keys and hardcoded user-facing Chinese/English in Compose sources.
- [ ] Implement system/chinese/english selection, process-recreation locale restoration, plurals/format arguments and runtime updates without losing navigation/session state.
- [ ] Migrate every current screen and new feature to resources; preserve legal formatting and technical labels.
- [ ] Run string checker and screenshot/UI tests in both languages at default and large font scales.

**M03 exit:** migration, security and both-language checks pass with no plaintext secrets or unlocalized user-facing screens.

---

## Phase M04 — Complete NRL API, Authentication and Repositories

### Task M04.1 — HTTP contracts and all API models

**Files:** create `core/network/.../api/{NrlApiClient,ApiError,ApiModels}.kt` and MockWebServer contract tests.

**Required endpoints:** `/platform/list`, `/user/login`, `/user/oidc/config`, `/user/info`, `/user/password`, `/group/list/mini`, `/group/create`, `/group/update`, `/group/delete`, `/group/get`, `/device/get`, `/device/mydevlist`, `/device/db/list`, `/device/query`, `/device/at`, `/device/update`, `/device/delete`, `/user/list`, `/user/create`, `/user/update`, `/user/delete`, `/user/reg/list`, `/user/reg/add`, `/user/reg/delete`, `/server/list`, `/server/create`, `/server/update`, `/server/delete`; device join/mute/change-group operations use query plus full-field update as in the reference.

- [ ] Write request-method/path/header/body and response-variant tests for every endpoint, including 20000/60204, array/object `items`, `devmap`, pagination, nullable fields, redirects, 401/403 and server messages.
- [ ] Implement complete models matching `PttUser`, `PttRegistration`, `PttGroup`, `PttDevice`, `PttServerNode` and `PlatformServer`; preserve full device/node fields on update.
- [ ] Implement timeout, no-redirect, token injection/clearing and server-specific base URLs, including separate API scheme/host/port.
- [ ] Run all API contract tests and a read-only production smoke test for platform list.

### Task M04.2 — Local/OIDC login and complete server management

**Files:** create `feature/auth/.../{AuthRepository,OidcAuthManager,ServerRepository}.kt`, login/server screens and tests.

- [ ] Test login consent gating, remember credentials, restore/expiry, per-server logout, guest restore, custom server add/edit/delete and OIDC expected-origin/callback validation.
- [ ] Implement account and OIDC methods with Custom Tabs, state/nonce/PKCE where supported by the server, safe token callback, legal links and no credential logging.
- [ ] Implement online/custom tabs, UDP/API fields, saved-login indicators, refresh/error/empty states and per-server login/logout.
- [ ] Run local mock OIDC end-to-end and staging-server tests for both auth methods.

### Task M04.3 — Group, device, user, registration and node repositories

**Files:** create repositories under `core/network` and feature-facing use cases under `feature/{nrl,devices,admin}`.

- [ ] Port 4 device-model tests and 6 API-device tests; add every CRUD/status/bitmask/full-update operation test.
- [ ] Implement group CRUD/join/current-device sync, public guest group lookup, device lists/mute bits/group moves/AT, users/registrations/nodes and profile DMR/MDC/password changes.
- [ ] Add group type cache with TTL and concurrent-request sharing; maintain recent rooms per server.
- [ ] Run repository tests with pagination, stale writes and token expiry; no UI may call ad-hoc HTTP outside these repositories.

**M04 exit:** every listed endpoint and operation has a passing contract test and an accessible repository consumer.

---

## Phase M05 — NRL Transport, Monitor and Complete Voice Service

### Task M05.1 — NRL2 binary parity and robust UDP

**Files:** create `core/protocol/.../nrl/Nrl21Protocol.kt`, `core/network/.../nrl/{NrlUdpTransport,UdpStats,NetworkInfo}.kt` and tests.

- [ ] Extend current codec tests with all packet types, fixed 208-byte and compact text, Type 9 original call/SSID/IP, DMR ID, coordinates, short/invalid lengths and parse statistics.
- [ ] Implement exact builders/parsers and a thread-safe UDP adapter with send failure tracking, latency/loss stats, network labels, cancellation and 6-second offline detection.
- [ ] Test delayed/out-of-order packets, malformed datagrams, Wi-Fi/cellular transitions and close-during-receive.
- [ ] Run protocol tests and local UDP integration tests.

### Task M05.2 — Jitter, G711/Opus streaming and NRL session state

**Files:** create `core/audio/.../JitterBuffer.kt`, `core/network/.../nrl/NrlSession.kt`, `feature/nrl/.../NrlSessionController.kt`.

**Interfaces:** session exposes StateFlow connection/speaker/stats and consumes PCM from the unified engine; TX request returns an owner token required by stop.

- [ ] Write tests for 20 ms frames, adaptive jitter, packet loss/PLC, send queue drain, stale PTT permission, TX cancellation, idle timeout and tail-tone ordering.
- [ ] Implement heartbeat every 2 seconds, G711/Opus TX/RX, location headers, server interconnect display, text, record creation, playback suppression and network-switch generation invalidation.
- [ ] Implement conference G711 restriction, SFU Opus requirement, per-speaker sessions and background/foreground recovery.
- [ ] Run two-client local integration for G711, Opus, text, location and tail tones; verify packet captures against golden headers.

### Task M05.3 — `/ws/calls` room monitor and mixed monitor audio

**Files:** create `CallsMonitorClient.kt`, monitor repository/controller and tests.

- [ ] Test snapshot/rooms/room_state/subscriptions/pong, public/private keys, set/subscribe/unsubscribe restore, application ping before 25 seconds, token-invalid anonymous fallback and binary G711 decode.
- [ ] Implement automatic reconnect, desired subscription restoration, monitor state Flow and monitor-audio mixing with NRL voice mute coordination.
- [ ] Implement 15-second active-room linger, stable active slots and recent-activity sorting in state rather than ad-hoc view timers.
- [ ] Run local WebSocket tests for multiple active rooms, monitor plus current-room audio, reconnect and network switch.

### Task M05.4 — NRL records, text and lifecycle integration

**Files:** create `NrlRecordService.kt`, `TextMessageService.kt`, `NrlBackgroundCoordinator.kt` and tests.

- [ ] Port record, speaker presentation, connection-generation and playback tests. Add self/remote/server-interconnect metadata and current-group/server filtering tests.
- [ ] Implement records with codec/DMR ID/model/QTH/name/location, local audio, multi-delete, transcription, block/report integration and all clear dimensions.
- [ ] Implement foreground refresh, background keep-alive, manual reconnect, six-hour idle policy, token-expired recovery and launch restore only when required.
- [ ] Run repeated 100-cycle network/server/group switch tests and a background soak with virtual-clock unit tests plus real-device evidence.

**M05 exit:** real NRL G711 and Opus TX/RX, text, monitoring, records and lifecycle all pass against local fixtures and staging server.

---

## Phase M06 — NRL User Experience, Messages, Records and Tail Tones

### Task M06.1 — Authentication, launch restoration and server UX

**Files:** complete `feature/auth` screens and `feature/shell` launch/session state.

- [ ] Add Compose tests for initial restoring, local/OIDC login, legal consent, guest entry, loading/error, custom server CRUD, saved login, token expiry and back/dismiss behavior.
- [ ] Reproduce the reference visual hierarchy, authentication tabs, server rows and form validation using the complete repositories.
- [ ] Wire server switching to stop TX/audio/monitor, restore the target server login and reconnect only the selected network.
- [ ] Run auth and shell Compose tests in Chinese/English and portrait/landscape.

### Task M06.2 — Complete room list and room details

**Files:** create `feature/nrl/room/{RoomListScreen,RoomDetailScreen,RoomViewModel,ActiveRoomReducer}.kt`.

- [ ] Test active/all tabs, 15-second stable slots, both sort modes, search, pull refresh, guest public rooms, monitor subscriptions and every group type 0–8, 10 and 100.
- [ ] Implement cards/glow/speakers/counts, full-screen detail, online filter, member/device info, join/current device, my-other-devices section and refresh/error states.
- [ ] Wire edit/delete/mute receive/mute transmit/change group/configure/AT actions to M04/M12 with permission gating and confirmation.
- [ ] Run room reducer tests and Compose end-to-end flows for logged-in, guest and admin users.

### Task M06.3 — Classic/radio voice pages and complete message actions

**Files:** create `feature/nrl/voice/{ClassicVoiceScreen,RadioVoiceScreen,VoiceViewModel,RadioState}.kt` and shared bubble/context-menu components.

- [ ] Test combined chronological voice/text items, auto-scroll, playing state, multi-select, delete, transcribe, report, block/unblock, empty/loading/error and draft persistence.
- [ ] Implement classic bubbles and radio mini history, idle/RX/TX/full-duplex animations, online member panel, wide dashboard, audio panel and PTT expand toggle.
- [ ] Implement five report reasons plus optional details through a real support/report delivery contract; until a server endpoint exists, use an explicit email/action intent with populated content and report success only after the handoff, never a local-only success alert.
- [ ] Run Compose tests including rapid incoming audio, long lists, blocked speakers and process recreation.

### Task M06.4 — Complete PTT controls, audio panels and quick tail tones

**Files:** create shared `PttGestureDetector`, `PttDock`, `SpeakingStatusBar`, `AudioRouteSheet`, `QuickTailToneMenu` and tests.

- [ ] Test hold-only and hybrid tap/hold thresholds, cancellation/movement, expand, codec lock during TX/conference, generation ownership and accessibility actions.
- [ ] Implement immediate press feedback, tap-lock/long-hold release, all six spectrum styles, codec/activity colors, last-speaker metadata and network/member status.
- [ ] Implement quick tone list/send on NRL, route/volume/gain/HFP/A2DP/keep-alive controls and all100/reset actions.
- [ ] Run gesture instrumented tests and physical touch/interruption checks.

### Task M06.5 — Public tail-tone library and actual transmission

**Files:** complete `feature/settings/tailtone` screens/view models and integrate `TailToneProvider` with NRL session.

- [ ] Test built-in/custom clip CRUD, stable IDs, login MDC identity restore, legacy migration, duplicate/invalid inputs, deletion fallback, recording while TX, import errors and share intent.
- [ ] Implement MDC/DTMF/CW editors, Morse preview, audio recording/import/rename/delete, WAV share and all three network selection cards.
- [ ] Implement local preview and actual PTT-tail injection after voice, preserving packet cadence and codec; ensure a new PTT cannot start until queued tail frames finish or are cancelled.
- [ ] Run NRL packet-capture tests for G711/Opus tails and UI tests for every editor/action.

**M06 exit:** every NRL reference view action is reachable and functional; no empty `onClick`, static status or local-only success remains.

---

## Phase M07 — Conference Rooms and SFU Full Duplex

### Task M07.1 — Conference state, audio and room navigation

**Files:** create `feature/conference/{ConferenceViewModel,ConferenceScreen,ConferenceAudioState}.kt` and components for members, meters, top bar and room picker.

- [ ] Test type 7 entry/exit, G711 enforcement, online/member refresh, speaking states, session timer, latency display, room switch and audio controls.
- [ ] Implement LED, S-meter, member grid/list, neon PTT, volume ring, top status, room switching and foreground/background lifecycle.
- [ ] Integrate conference audio with unified mixer and live transcription; verify record playback and route changes while in a conference.
- [ ] Run conference state tests and local multi-client audio integration.

### Task M07.2 — Danmaku, records, captions and all declared themes

**Files:** create danmaku/caption/record/theme components and persistence.

- [ ] Test floating/static message ordering, display expiry, send, live partial/final captions, voice-record list/play and theme persistence.
- [ ] Implement radio, modern, military and retro color systems from `PTTSharedTypes.swift`; include the reference neon presentation as a selectable style rather than leaving “coming soon”.
- [ ] Implement particle/audio-wave animations with reduced-motion accessibility behavior and throttled audio-level updates.
- [ ] Run screenshot tests for every theme and interaction tests for danmaku/captions/records.

### Task M07.3 — SFU multi-speaker sessions and mixer

**Files:** create `SfuSessionController.kt`, `SfuRoomScreen.kt`, `SfuSpeakerGrid.kt`, `SfuSpeakerCard.kt` and tests.

- [ ] Test type 10 Opus enforcement, member refresh, speaker join/leave, 50 ms level snapshots, 5-second stale cleanup, independent mute and multi-speaker chronological records.
- [ ] Implement per-speaker jitter/decoder/session, multiparty mixing, active speaker sorting, full-screen grid, VU rings, mute menus and responsive PTT area.
- [ ] Integrate local mutes with mixer state without globally blocking the user; preserve speakers across same-room refresh and clear them on exit/switch.
- [ ] Run three-client simultaneous-speaker integration, packet-level Opus validation and performance/soak tests.

**M07 exit:** type 7 and type 10 rooms work end-to-end with real audio, messages, records, captions, themes and member controls.

---

## Phase M08 — Complete DMR Voice, RadioID and UI

### Task M08.1 — Homebrew transport and strict state machine

**Files:** create `core/protocol/.../dmr/{HomebrewProtocol,DmrFrame,DmrFrameCodec}.kt`, `core/network/.../dmr/HomebrewClient.kt` and tests.

- [ ] Port 7 Homebrew protocol, 20 client, 7 DMRD frame, 5 frame codec and 4 PTT guard tests using the exact reference hex vectors.
- [ ] Implement RPTL/RPTK/RPTC/RPTO/ping/close, SHA-256 salt auth, ACK/PONG/NAK/MSTCL parsing, options/module handling and reconnect generation.
- [ ] Implement LC header, six-burst superframe, terminator, RS/Golay/BPTC/CRC/Hamming and DMRD parsing/AMBE extraction.
- [ ] Run host/JVM tests and local fake-master handshake/reconnect captures.

### Task M08.2 — AMBE+ direct voice and dual-slot receive

**Files:** create `DmrVoiceSession.kt`, `DmrDirectSession.kt`, `DmrPttGuard.kt`, DMR record integration.

- [ ] Port 13 direct-session and 3 DMR audio-lifecycle tests; add exact 60 ms/three-AMBE frame cadence, sequence/superframe rollover, terminator and stale TX tests.
- [ ] Implement microphone PCM→AMBE+, voice header/bursts/terminator, dual-slot RX filtering, AMBE decode/playback, tail-tone AMBE injection and last-heard state.
- [ ] Resolve source ID/slot/TG identity and save PCM records with codec/sample rate/name/QTH/server/TG/self metadata and 30-record retention.
- [ ] Run local DMR loopback and staging NRL-DMR voice tests with captured DMRD frames matching reference vectors.

### Task M08.3 — RadioID database

**Files:** create `feature/dmr/radioid/{RadioIdDatabase,RadioIdRepository,RadioIdCsvParser,RadioIdIndex}.kt`, Room entities and tests.

- [ ] Port all 17 RadioID tests, including aliases, quoted/multiline CSV, metadata, cache/install/update, custom URL and malformed/oversize input.
- [ ] Implement remote update, stale check, custom download URL/reset, local CSV import up to 64 MB, indexed queries and atomic database replacement.
- [ ] Display record count, update time, progress and errors; resolve callsign/name/city/state/country during RX.
- [ ] Run large-database performance tests and import/update UI flows.

### Task M08.4 — Full DMR configuration and voice/network screens

**Files:** complete `feature/dmr/ui/{DmrConfigScreen,DmrVoiceScreen,DmrConnectionScreen,DmrViewModel}.kt`.

- [ ] Port 16 configuration tests; test all NRL-DMR, BrandMeister, FreeDMR, TGIF, HBLink, 8601 and XLX presets, ports/hints, ESSID, BM options, module and favorites.
- [ ] Implement favorite TG add/edit/delete and TS1/TS2 assignment, dual-slot monitor, color code, slot switching, full config save/reconnect and RadioID settings.
- [ ] Implement connection card, remote station/QTH, last-heard records, playback, PTT dock and responsive split layouts.
- [ ] Run all DMR Compose tests and physical audio checks for TS1/TS2, dual watch, RX/TX and tail tones.

**M08 exit:** DMR performs real AMBE+ voice and records, all frame vectors and client/configuration/RadioID tests pass.

---

## Phase M09 — FMO Cryptography, Certificates and Activation

### Task M09.1 — Base64URL, CBOR and certificate protocol

**Files:** create `core/protocol/.../fmo/{Base64Url,Cbor,CborValue,FmoCertificate,FmoServerIdentity,FmoProtocol}.kt` and tests.

- [ ] Port all 15 FMO protocol tests with canonical CBOR sorted-key/signature fixtures, invalid types, truncated input and unsigned-integer boundaries.
- [ ] Implement strict Base64URL/CBOR/certificate parsing, server identity and MQTT password payload construction exactly as reference.
- [ ] Validate signature bytes, expiration, CA constraints, certificate subjects/UID/callsign and error propagation.
- [ ] Run protocol tests independently of Android network or keystore.

### Task M09.2 — Ed25519 security and four-slot certificate store

**Files:** create `core/security/.../fmo/{Ed25519Provider,FmoCertificateStore,FmoIdentityValidator}.kt` and encrypted file/secret adapters.

- [ ] Port all 21 certificate-store tests, including atomic import, missing/duplicate slots, root/intermediate/user chain, private-key match, expiry, cache and invalid replacement rollback.
- [ ] Implement Ed25519 signing and Curve25519-compatible key handling with Bouncy Castle; validate against the reference CryptoKit vectors. Encrypt generated seed with Keystore AES-GCM and never write it to ordinary certificate files/logs.
- [ ] Implement user/deviceKey/intermediate/root import and identity validation, preserving reference JSON bytes needed for signatures.
- [ ] Run security tests, reference interoperability vectors and physical process-restart validation.

### Task M09.3 — Independent hamptt authentication and activation flow

**Files:** create `feature/fmo/activation/{FmoAuthRepository,FmoActivationClient,FmoActivationFlow}.kt` and certificate/auth UI.

- [ ] Port 8 authentication and 20 activation tests, including no redirects, login response variants, stable random device ID, key creation, nonce, bind, pending code 100, root 404 and atomic package import.
- [ ] Implement `/api/auth/login`, `/api/account/devices/bind`, `/api/device/activate`, `/api/ca/root.json`; firmware hash uses `com.nrlptt.pttapp/<version>` and model identifies Android.
- [ ] Implement independent FMO login/logout, token storage, activation progress/error/pending and four-file import with atomic validation.
- [ ] Run local mock activation and staging hamptt activation with a test account; production credentials remain external.

**M09 exit:** valid certificates activate and validate; invalid chains/keys/expiry are rejected; all 64 related reference test behaviors pass.

---

## Phase M10 — FMO APRS, MQTT, Voice, QSO and UI

### Task M10.1 — APRS parser, table and dual-channel client

**Files:** create `core/protocol/.../aprs/{AprsMessage,AprsParser,AprsLineDecoder}.kt`, `core/network/.../aprs/{AprsClient,AprsTable}.kt` and tests.

- [ ] Port all 35 APRS-client tests and 9 device-location tests with compressed/uncompressed position, objects/items, messages, status, telemetry, weather, MIC-E and malformed lines as covered by reference methods.
- [ ] Implement line decoder, snapshot/table freshness, device kinds, distance filter, reader/uplink channels, login/filter, keepalive, reconnect and receive gates.
- [ ] Persist device/cache state and feed FMO directory plus location map without duplicate self markers.
- [ ] Run recorded APRS stream integration and reconnect/filter tests.

### Task M10.2 — MQTT transport and authenticated session

**Files:** create `core/network/.../mqtt/{MqttPacket,MqttPacketDecoder,MqttTransport,MqttClient}.kt`, FMO configuration/credential adapter and tests.

- [ ] Port 20 MQTT tests and receive-gate test; include remaining-length boundaries, fragmented/coalesced TCP reads, CONNACK/SUBACK/PUBLISH/PING, keepalive and stale generation.
- [ ] Implement TCP/TLS transport, role user/super/admin, signed credentials, subscriptions, publish receive gates, reconnect and callback cleanup.
- [ ] Enforce valid identity plus server UID/fingerprint before connection; no fake connected state without CONNACK.
- [ ] Run local broker fixture and staging trusted/untrusted server tests for port 1883/8883 and TLS overrides.

### Task M10.3 — FMO RAW Opus/ADPCM voice and tail tones

**Files:** create `FmoFrame.kt`, `FmoVoiceSession.kt`, FMO audio/record controller and tests.

- [ ] Port 15 frame and 14 voice-session tests plus 7 interop tests; validate CRC32, 64-byte header, block markers/lengths, 6-Opus and 3-ADPCM grouping.
- [ ] Implement `FMO/RAW` TX/RX, timestamps/buffer depth, frame statistics, connection generations, tail Opus scheduling and stale tail cancellation.
- [ ] Connect microphone/playback through unified audio engine; save 30 PCM records with speaker UID/APRS/server/codec/self metadata.
- [ ] Run two-client FMO Opus and ADPCM loopback plus tail-tone packet capture and real staging voice checks.

### Task M10.4 — Server discovery, probes, favorites and directory UI

**Files:** create `FmoServerDirectory.kt`, `FmoServerProbeCoordinator.kt`, directory stores and FMO voice/network screens.

- [ ] Port 12 probe, 20 presentation-store and 2 sorting tests; test trusted/untrusted/unavailable/probing states, timeouts, retries, sorting and deletion/cache isolation.
- [ ] Implement continuous APRS discovery, favorites, bounded probes, directory persistence, selected-server 2-second delayed switch and MQTT reconnect.
- [ ] Implement server/user tabs, search/sort, swipe/page selection, favorite/delete/retry, trust help/commands, online users/UID and complete connection/error cards.
- [ ] Run directory reducer/UI tests and staging discovery/probe verification.

### Task M10.5 — Personal beacons and QSO confirmation

**Files:** create `FmoBeacon.kt`, `NrlAprsBeacon.kt`, `FmoQsoEngine.kt`, beacon/QSO UI and tests.

- [ ] Port 4 beacon and 3 QSO tests; add 60-second manual throttle, frequency/coordinate requirements, signature, Maidenhead, 30-minute mutual window and self-QSO/unknown UID errors.
- [ ] Implement FMO-V4 signed beacon plus APFMO2 status message, intervals 5/10/60 minutes, current location, immediate broadcast and last-send state.
- [ ] Implement `FMO/QSO/UID/<uid>` outgoing/incoming/reply/mutual records, target prefill, manual UID/callsign/comment and pending incoming banner.
- [ ] Run signed beacon interoperability and two-client QSO confirmation tests.

**M10 exit:** FMO performs real APRS, authenticated MQTT, Opus/ADPCM voice, server discovery, beacons, records and QSO flows; no static FMO status remains.

---

## Phase M11 — Location, Maps, Tracks and Beacons

### Task M11.1 — Location models, persistence and independent NRL beacon

**Files:** create `feature/location/{LocationRepository,LocationService,TrackRepository,CoordinateTransformer,LocationSettings}.kt` and tests.

- [ ] Test WGS84/GCJ02 inside/outside China, ring-buffer capacity, freshness, distance/bearing, track playback play/pause/stop/seek/speed and settings migration.
- [ ] Implement location permission/updates, peer cache, local tracks, favorites, display filters, distance filter and independent NRL APRS-IS beacon settings.
- [ ] Implement callsign/SSID/server/port/passcode/symbol/comment/interval, standard WGS84 packets and last-send status without using room text messages.
- [ ] Run unit tests and loopback APRS-IS verification.

### Task M11.2 — Full map rendering and station details

**Files:** create map adapters, symbol catalog, markers, heatmap, polylines, scale/compass and station-detail screens.

- [ ] Test combined NRL/FMO/APRS annotations, deduplication, all/FMO/NRL/other-APRS filters, favorites, freshness and heatmap threshold.
- [ ] Implement standard, terrain and properly attributed satellite tile sources with configuration/attribution; no dead map-type button. Add scale, compass/reset north, zoom/location and preloading.
- [ ] Implement the full APRS symbol catalog, online/recent/offline states, raw packet, device type, coordinates, distance/bearing/RSSI/SNR, favorite/track and external `geo:` navigation.
- [ ] Run screenshot/UI tests at heatmap threshold and with hundreds of markers.

### Task M11.3 — Tracks, playback and complete location settings

**Files:** create track overlays/playback controls and settings screen.

- [ ] Test track toggle, point counts, clear confirmation, display minutes 5/15/30/60/all, distance options and sharing/tracking switches.
- [ ] Implement colored polylines, current-position playback, follow mode, 1x/2x/4x speed, favorite callsign tags and station focus.
- [ ] Implement FMO receive-distance filtering at ingestion and NRL/FMO independent beacon settings with accurate explanatory text.
- [ ] Run physical GPS/mock-location route test, track replay and process-restart persistence checks.

**M11 exit:** all reference map types, station details, filters, tracks, beacons and settings are functional and covered.

---

## Phase M12 — Devices, Local AT, Administration and Profiles

### Task M12.1 — Complete AT catalog and reply parser

**Files:** create `core/protocol/.../at/{AtCommand,AtValueKind,AtCatalog,AtReplyParser}.kt` and tests.

- [ ] Port all 8 AT-command tests and add a catalog-parity test comparing every ID/kind/range/default in `NRLLocalATCommand.swift`, including legacy, firmware, OTA, audio, ESP-NOW, FMO, APRS, radio, UART and SSTV entries.
- [ ] Implement normalization, unknown-command merging, duplicate keys, numeric/options/read-only editors, action-only detection and sensitive Wi-Fi credential blocking for administrators viewing other devices.
- [ ] Implement typed validation and response parsing, including `AT+ERR`, multiline replies and sensitive-value redaction in history/logs.
- [ ] Run catalog/parser tests; expected: exact command-set equality with the reference and no leaked Wi-Fi credentials.

### Task M12.2 — LAN discovery and HTTP/UDP direct management

**Files:** create `core/network/.../local/{NrlLocalDiscovery,NrlLocalDevice,NrlLocalHttpClient,NrlLocalUdpClient}.kt`, local repository and tests.

- [ ] Port 7 local-device tests; add NSD service add/remove/resolve/TXT/IPv4/IPv6, UDP timeout and HTTP fallback tests.
- [ ] Implement `_nrl._tcp` and `_http._tcp` Android NSD discovery, manual IP persistence, UDP 60050 device info, HTTP port handling, AT query/reply correlation and direct reboot.
- [ ] Handle local-network/multicast lock/lifecycle and permission-denied/error states without routing management through the remote server.
- [ ] Run emulator fake-service tests and a physical ESP32/NRL-box LAN check.

### Task M12.3 — Remote/local device screens and shared AT console

**Files:** create `feature/devices/ui/{DeviceListScreen,DeviceEditScreen,DeviceGroupScreen,AtConsoleScreen,LocalDeviceListScreen}.kt` and view models.

- [ ] Test my/all scopes, search/filter/online/model states, auto-refresh, edit mode, multi-select batch mute/unmute/delete, priority 0–255 and full-field update.
- [ ] Implement device cards, edit/config, group move search, all list/batch actions and my-devices-not-in-room join actions.
- [ ] Implement shared parameter/history tabs, read-all/version/reboot, typed parameter selection, manual commands, auto-scroll, history resend and reply correlation for both remote and local transports.
- [ ] Run device/admin permission tests, destructive confirmations and physical device management flows.

### Task M12.4 — Users, registrations, nodes and personal profile

**Files:** create `feature/admin/ui/{UserManagementScreen,RegistrationManagementScreen,NodeManagementScreen,ProfileScreen}.kt` and view models.

- [ ] Test user search/create/edit/delete/enable-disable/roles/callsign/DMR/MDC fields and server error handling.
- [ ] Implement registration list/review/approve/reject-delete, notes and full image preview with loading/error states.
- [ ] Implement node search/create/edit/delete/enable-disable with every full-update field preserved; implement separate local server-node favorites/default/switch/test behavior from `PTTViewModel`.
- [ ] Implement profile callsign/SSID, DMR ID/MDC ID validation, old/new password change and logout; run end-to-end tests for admin and non-admin visibility.

**M12 exit:** all remote/LAN device, AT, user, registration, node and profile actions work against repositories and real/staging hardware.

---

## Phase M13 — Yaesu FT-DX10 Remote Control

### Task M13.1 — NRL-text radio protocol and state machine

**Files:** create `feature/yaesu/{YaesuProtocol,YaesuRepository,YaesuViewModel}.kt` and tests.

- [ ] Write hello/caps/state/ack/event, req correlation, heartbeat, malformed JSON, detach, delayed reply and network-switch tests.
- [ ] Implement `radio_hello` heartbeat, radio capabilities/range, get/set parameter, frequency/mode, raw CAT and manual PTT over `sendRadioText` without treating ordinary room chat as radio protocol.
- [ ] Implement frequency/VFO/mode/bandwidth/S-meter/power/SWR/ALC/DNR/NB/AGC/preamp/comp state and parameter response mapping.
- [ ] Run fake-radio tests and a staging PI2NRL-81 integration check.

### Task M13.2 — Complete dashboard and favorites

**Files:** create `feature/yaesu/ui/{YaesuScreen,FrequencyTuner,FrequencyKeypad,RadioMeters,RadioParameters,YaesuFavorites}.kt`.

- [ ] Test MHz/kHz/Hz segment tuning, acceleration, range clamp, keypad clear/back/confirm, modes/bandwidth, parameter toggles/sliders and favorite CRUD.
- [ ] Implement FT-DX10 dark dashboard, VFO-A/B, LED chips, meters, connection/error display, PTT gesture, favorites and responsive layouts.
- [ ] Persist favorites and detach cleanly on exit/network switch, stopping manual radio PTT first.
- [ ] Run Compose gesture tests and physical/staging radio control verification for every parameter.

**M13 exit:** all reference Yaesu protocol messages, controls, tuning and favorites are functional.

---

## Phase M14 — Android Auto, Wear OS, Widget and Lock-Screen Surfaces

### Task M14.1 — Shared companion snapshot and secure actions

**Files:** create `core/model/.../CompanionSnapshot.kt`, `platform/widget/.../{SnapshotStore,WidgetActionValidator}.kt` and tests.

- [ ] Port 4 widget snapshot, 10 live-activity display and 5 update-gate tests; add stale action/token and network-generation tests.
- [ ] Implement network/destination/speaker/TX/RX/connection snapshot with throttling and process-safe persistence shared by Widget, Wear, Auto and notifications.
- [ ] Implement short-lived validated PTT actions; validate current session and stop stale TX instead of accepting an old deep link.
- [ ] Run snapshot/action tests across NRL/DMR/FMO and process restart.

### Task M14.2 — Glance Widget and lock-screen/live status

**Files:** create `platform/widget/.../{NrlStatusWidget,NrlWidgetReceiver,WidgetViews}.kt`, notification/RemoteViews renderers and manifest entries.

- [ ] Test small/medium layouts, network/destination/speaker/TX/RX, click-to-open and talk/end action.
- [ ] Implement Glance widget updates and deep links; implement ongoing lock-screen notification with NRL/DMR/FMO colors, speaker/destination and TX/RX/idle states.
- [ ] Use Android Live Updates/progress-style ongoing presentation on supported API levels and an equivalent custom ongoing notification on older levels; expose the speaker-display setting.
- [ ] Run widget/notification tests on API 26, a middle API and current Android, including lock screen and Do Not Disturb behavior.

### Task M14.3 — Wear OS companion with streaming audio

**Files:** create `platform/wear` application, phone `WearBridge`, Data Layer message/channel codecs and tests.

- [ ] Test paired/reachable states, start/stop commands, status update, disconnect auto-stop, sequence/order and backpressure.
- [ ] Implement Wear room/speaker/connection UI, PTT button/haptics, microphone capture/playback, phone command bridge and ChannelClient PCM streaming with bounded buffers.
- [ ] Stop watch/phone audio on unreachable, network switch, permission loss or service destruction; do not create a second independent server session.
- [ ] Run Wear emulator tests and a physical watch-phone G711/Opus round-trip.

### Task M14.4 — Android for Cars

**Files:** create `platform/auto/.../{NrlCarAppService,NrlCarSession,TalkScreen,RoomsScreen,CarRepository}.kt` and manifests/tests.

- [ ] Test two driving-safe regions, recent rooms, current speaker, room paging/sorting, PTT toggle and session disconnect.
- [ ] Implement `CarAppService` talk/rooms screens, recent/all rooms, online/speaker states and voice-safe PTT actions using the shared NRL controller.
- [ ] Handle car connection loss and driving restrictions; no text-heavy management interface in the car surface.
- [ ] Run Desktop Head Unit tests and physical Android Auto verification for room join, PTT and incoming speaker updates.

**M14 exit:** Widget, lock-screen state, Wear and Auto are functional companions with audio/actions and lifecycle tests.

---

## Phase M15 — System PTT, Background Lifecycle and Push Service

### Task M15.1 — Foreground sessions, headset keys and channel ownership

**Files:** create `platform/push/.../{PttSessionService,PttMediaButtonReceiver,ChannelStateController,IncomingCallController}.kt` and tests.

- [ ] Port system PTT settings, UUID, lifecycle and delayed-permission tests; add Android media-button double-event, audio-focus and API-level service-start tests.
- [ ] Implement deterministic channel IDs for NRL server/group, DMR server/TG and FMO server; one active channel with ordered stop/leave/join and stale callback rejection.
- [ ] Implement foreground microphone/connected-device/location service types as needed, headset/media-key PTT, notification actions, speaker updates and restoration after process restart.
- [ ] Run 100-cycle channel/network switches, background/foreground and process-death tests on API 26 and current Android.

### Task M15.2 — FCM client registration and incoming speaking notifications

**Files:** create `platform/push/.../{NrlFirebaseMessagingService,PushTokenRepository,SpeakingNotificationHandler}.kt` and tests.

- [ ] Test token refresh/register/unregister, group switch, logout, self exclusion, invalid/stale payload and notification action.
- [ ] Implement FCM data messages for speaker/name/DMR ID/group ID/name, channel/session validation, incoming-speaker display and channel join/wake policy without auto-transmitting.
- [ ] Register with the push service using x-token and X-PTT-Server, platform `android`, current group and server isolation; unregister on logout/group change where required.
- [ ] Run local fake-FCM tests and staging end-to-end push with app foreground, background and stopped states.

### Task M15.3 — Dual APNs/FCM Go push service

**Files:** copy/adapt reference service into `server/ptt-push-service`; create `push/fcm.go`, platform-aware handlers/config, Redis tests and HTTP contract tests.

- [ ] Write tests for platform-specific token validation, server namespace, current-group authorization, self exclusion, internal-key constant-time auth, request limits, disabled tokens and partial batch failures.
- [ ] Preserve APNs PushToTalk and add FCM HTTP v1 service-account auth, high-priority data messages, bounded concurrency, invalid-token cleanup and no secret logging.
- [ ] Update config example/schema for separate APNs/FCM credentials and allowed server whitelist; retain `/health`, graceful shutdown and timeouts.
- [ ] Run `go test ./...`, race detector and a local Redis+fake APNs/FCM integration. Deployment remains a separate authorized action.

### Task M15.4 — Network and power lifecycle end-to-end

**Files:** integrate connectivity, service, sessions and companion controllers.

- [ ] Test offline/online, Wi-Fi/cellular handoff, doze/app-standby, audio focus, phone call, Bluetooth disconnect and reboot restoration for each network.
- [ ] Implement policy-compliant reconnect/backoff and user-visible status; do not use hidden silent-audio loops to evade Android power policy. Keep the user-selected audio keep-alive behavior within foreground-service rules.
- [ ] Verify NRL six-hour idle policy with virtual time and perform real 30-minute background voice/notification soaks per network.
- [ ] Record battery/network/audio statistics and fix any stuck foreground service, wakelock, socket or microphone indicator.

**M15 exit:** background/foreground, lock-screen/headset actions and APNs/FCM push paths are tested without stale transmission or leaked resources.

---

## Phase M16 — Visual, Motion, Accessibility and Store Parity

### Task M16.1 — Adaptive shell and all shared visual systems

**Files:** complete `feature/shell` and `core` Compose design-system components.

- [ ] Test compact portrait, compact landscape, duo split and wide tablet thresholds, including split control widths and short-height content.
- [ ] Implement grouped backgrounds/cards/semantic colors, server/room toolbar, wide single-row network/status bar, full-screen conference/SFU navigation and all room-type colors.
- [ ] Implement stable popup menus under frequent audio/APRS updates and all back/deep-link/navigation-restoration behavior.
- [ ] Run screenshot tests for phone portrait/landscape, foldable outer/inner and tablet in both languages.

### Task M16.2 — All effects, spectrums and motion states

**Files:** create `RippleEffect`, `DotMatrixEffect`, `SpectrumEffect`, `ParticleEffect`, `GlowPulseEffect`, six speaking-spectrum renderers and pickers.

- [ ] Test selection persistence and state-driven idle/RX/TX/full-duplex transitions with a fake clock.
- [ ] Implement all five PTT effects, six receive spectrum styles, idle breathing, RX ripple, TX pulse, full-duplex ring and level bars.
- [ ] Respect reduced-motion settings and throttle level-driven recomposition; avoid per-frame allocations in high-frequency drawing.
- [ ] Run visual golden tests and macrobenchmark scrolling/animation scenarios.

### Task M16.3 — Accessibility, errors and permission UX

**Files:** all feature screens and common semantics/test tags.

- [ ] Add content descriptions, touch-target, keyboard/DPAD, font-scale and screen-reader tests for primary flows and companion surfaces.
- [ ] Implement permission rationale/denied/permanent-denied/settings actions for microphone, location, notifications, Bluetooth and local network.
- [ ] Replace generic errors with reference-compatible localized messages, retry/loading/empty states and destructive confirmations.
- [ ] Run accessibility scanner and manual TalkBack checks for login, room join, PTT, map, settings and AT console.

### Task M16.4 — Resources, legal documents and Play Store material

**Files:** `app/src/main/res`, `fastlane/metadata`, `fastlane/screenshots`, privacy/EULA assets and `fastlane/Fastfile`.

- [ ] Compare every paragraph of `AboutView.swift`, `LegalDocumentViews.swift`, `privacy.html` and fastlane bilingual metadata; add Android platform disclosures and FCM/Wear/Auto data behavior.
- [ ] Reuse original icons/logo, generate Android adaptive/round/Wear/Auto/widget assets and preserve licenses/attributions.
- [ ] Produce zh-Hans and en-US store descriptions, release notes, support/privacy links and representative phone/tablet screenshots from the completed app.
- [ ] Run resource/link checks and visual review; no screenshot may show mock data presented as a live service connection.

**M16 exit:** visual/resource coverage matches the reference, both languages are complete and primary flows pass accessibility review.

---

## Phase M17 — Full Verification, Interoperability, Performance and Release Gate

### Task M17.1 — Automated parity and no-placeholder gate

**Files:** complete `tools/parity/{check_parity.py,check_tests.py,check_api.py,check_strings.py,check_placeholders.py}` and reports.

- [ ] Verify every reference production/test/resource path is mapped, all 468 reference test behaviors have passing Android evidence, every API endpoint has request/response contracts, and all 1,064 reference strings plus Android additions exist in both languages.
- [ ] Scan production code for empty click handlers, hardcoded demo connections, unconditional fake statuses, unsupported-codec guards, local-only success alerts and unimplemented methods. Whitelist only legitimate empty callbacks with a reviewed reason and test.
- [ ] Generate a phase-by-phase coverage report from actual test result XML and source mappings; a missing test result is failure, not a skipped row.
- [ ] Run all parity tools and require zero unmapped/unverified items.

### Task M17.2 — Full local integration matrix

**Files:** `server/test-fixtures` and instrumented integration suites.

- [ ] Run NRL G711/Opus/text/location/Type9/conference/SFU/monitor multi-client tests with packet captures.
- [ ] Run Homebrew all handshake/options/module/PTT/dual-slot/AMBE/tail/record tests plus RadioID import/update.
- [ ] Run FMO activation/CBOR/cert/MQTT/APRS/Opus/ADPCM/beacon/QSO/discovery tests against local fixtures.
- [ ] Run device HTTP/UDP AT, OIDC, FCM, Wear, Auto, Widget and process-restoration suites. Require zero failures and no skipped core suite.

### Task M17.3 — Physical device and hardware sign-off

**Files:** `docs/parity/verification/` evidence checklist and sanitized logs/captures.

- [ ] Test minSdk 26, current Android, arm64 device, x86_64 emulator, phone/foldable/tablet, portrait/landscape, Chinese/English and large fonts.
- [ ] Test NRL staging account/guest/OIDC, public/private/conference/SFU rooms; DMR NRL-DMR plus available configured network presets; FMO staging hamptt activation/trusted server/voice/QSO/APRS.
- [ ] Test speaker/earpiece/wired/HFP/A2DP, microphone permission, audio focus/phone interruption, background/lock screen, headset keys and FCM.
- [ ] Test physical ESP32/NRL box LAN/remote AT, Yaesu/PI2NRL bridge, Wear watch and Android Auto DHU/vehicle. Any unavailable credential or hardware leaves the release gate visibly open; it does not remove scope.

### Task M17.4 — Performance, stress and security

**Files:** macrobenchmark, native benchmarks, sanitized stress reports and threat-model tests.

- [ ] Run 1000-frame codec benchmarks, long radioID/index queries, marker/heatmap loads, message histories and animation/scroll macrobenchmarks; compare against recorded baseline budgets.
- [ ] Run repeated network/server/group switching, multi-hour virtual lifecycle tests and real audio/background soaks; require no increasing native heap, sockets, codecs, jobs or audio devices.
- [ ] Fuzz NRL/DMR/FMO/APRS/CBOR/MQTT/AT parsers with malformed/truncated/oversize input; require bounded memory and no crash.
- [ ] Verify OIDC origin/state, certificate chain/signature/expiry, Keystore secret handling, push auth/server whitelist, sensitive AT redaction, backup rules and no secret logging.

### Task M17.5 — Reproducible release artifacts

**Files:** build/signing configuration, R8 rules, native ABI packaging, baseline profile, release notes and store configuration.

- [ ] Enable and test R8/resource shrinking with JNI/Room/Compose/reflection keep rules; verify native symbols and license notices are packaged appropriately.
- [ ] Build universal and ABI APKs plus signed AAB when release signing secrets are supplied through the environment; verify version/name, deep links, exported components and backup policy.
- [ ] Run the complete gate:
```bash
./gradlew clean test lint connectedDebugAndroidTest assembleDebug assembleRelease bundleRelease
python3 tools/parity/check_parity.py --ios-root /Users/caocheng/Documents/PTTApp-ios --android-root .
(cd server/ptt-push-service && go test -race ./...)
```
Expected: exit 0, zero failed/skipped core tests, all parity reports complete and install/launch/smoke tests pass on the final artifacts.
- [ ] Perform a final fresh install, legacy upgrade, login/guest, NRL/DMR/FMO voice, room/location/settings and companion-surface smoke on the deliverable itself. Stop after evidence is collected; publishing requires a separate user instruction.

**M17 exit:** automated parity reports show zero unmapped or unverified items, all local/staging/physical gates have evidence, and the final Debug/Release/AAB/Wear/server artifacts pass their complete verification commands.

---

## Phase M18 — NRL History Layout and Hardware PTT

### Task M18.1 — Full-size call history

- [x] Remove the radio-style status circle and use the entire content area for call recording history on compact, wide and foldable layouts.
- [x] Preserve online members, message input, playback, selection, reporting and PTT dock behavior with Compose tests.

### Task M18.2 — Learned hardware keys and Hytera broadcasts

- [x] Capture arbitrary key codes through `dispatchKeyEvent`, including Hytera P60 keyCode 634, with manual keyCode fallback and persistence.
- [x] Learn custom PTT down/up broadcast actions and support the standard `PTT_DOWN`/`PTT_UP` and `android.intent.action.PTT` forms.
- [x] Reject duplicate/repeated key events and always stop on key release, disconnect, permission loss or disable.

### Task M18.3 — Software PTT visibility switch and learning UX

- [x] Add bilingual software PTT visibility switch, learn/cancel controls, current binding display and clear-binding action.
- [x] Hide only the on-screen PTT button when software PTT is disabled, while physical PTT continues to use hold-to-transmit and release-to-stop.
- [x] Add reducer, binding, receiver, persistence, dispatch-key and Compose tests; rebuild phone APK and verify on available emulator/hardware.

**M18 exit:** NRL history occupies the full circle-free content area, learned physical/broadcast PTT works with press/release, and software PTT visibility can be changed safely.

---

## Phase M19 — PTT Settings and History Space

- [x] Move the software PTT visibility switch and all key-learning controls into Settings.
- [x] Keep physical PTT strictly hold-to-transmit and release-to-stop, without short-press toggling.
- [x] Keep the four auxiliary controls in a consistent layout and preserve central space for call history.
- [x] Verify settings interaction, button visibility, physical PTT with the screen button hidden, control ordering and the complete device/build gates.

---

## Phase M20 — Compact PTT Side Controls

- [x] Reduce auxiliary control width to 42dp, background size to 30dp and icon size to 18dp.
- [x] Place two vertically stacked controls on each side of the PTT button with identical geometry in NRL, DMR and FMO.
- [x] Run the complete device/build gates, install the final APK and publish it to the configured test server.

---

## Dependency Order

```text
M00 → M01 → M02 → M03 → M04 → M05 → M06
                         M01+M02+M05 → M07
                         M01+M02+M03 → M08
                         M03+M04 → M09 → M10
                         M03+M10 → M11
                         M04+M05 → M12
                         M05 → M13
                         M05+M08+M10 → M14 → M15
                         all feature phases → M16 → M17
```

Work may proceed in parallel only across independent modules with stable contracts. Protocol golden tests must precede transport integration; transport integration must precede UI completion claims.

## Final Definition of Done

1. Every row in `docs/parity/ios-android-parity-matrix.md` is implemented and verified; every machine inventory item has evidence.
2. All 468 reference test behaviors plus Android-specific unit/UI/integration tests pass on the final source and artifacts.
3. All NRL API operations, NRL/WS/UDP, DMR/AMBE+, FMO/CBOR/MQTT/APRS, location, device/admin, Yaesu and companion features are reachable and functional.
4. Opus, AMBE+, ADPCM, G711, DSP, multi-source/SFU mixing, transcription and tail-tone transmission work with real audio.
5. No placeholder, static fake state, unsupported-codec guard, dead button or local-only simulated success remains in a completed flow.
6. Runtime Chinese/English, data migrations, secure secret storage, accessibility, responsive layouts and lifecycle recovery pass.
7. Local integration and required staging/physical hardware checks have evidence. Missing external credentials/hardware keep completion open rather than narrowing the deliverable.
8. Debug/release/AAB/Wear/server builds, native ABI tests, security/stress checks and final fresh-install/upgrade tests pass.

## Assumptions and External Inputs

- The sibling iOS repository at `/Users/caocheng/Documents/PTTApp-ios` remains the authoritative behavior and test-vector source during implementation.
- Test/staging NRL, OIDC, Homebrew, FMO/hamptt and APRS accounts will be used; secrets are read only from user-provided environment or secret managers when needed.
- Physical ESP32/NRL device, Yaesu bridge, Bluetooth/headset, Wear watch and Android Auto checks are explicit release gates. Code and local fake-transport tests can proceed before hardware access, but full completion is not claimed without the required real checks.
- Map satellite/terrain providers and speech models must have their distribution/attribution terms reviewed before store release; provider keys are external configuration.
- Android platform equivalents are used for iOS-only presentation APIs, while preserving the user goal and state behavior. This does not permit dropping Watch, car, widget, lock-screen or push functionality.
