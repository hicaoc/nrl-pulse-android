# NRL Android Port Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the native Android counterpart of PTTApp-ios 3.3.16 with matching multi-network PTT workflows and visual design.

**Architecture:** A single Compose application observes an immutable `AppUiState`. Pure protocol codecs and reducers are JVM-testable; Android adapters own sockets, audio devices, permissions and private storage.

**Tech Stack:** Kotlin 2.0, Jetpack Compose, Material 3, StateFlow, DataStore, Android 35 SDK, osmdroid, JUnit 4.

## Global Constraints

- Application ID `com.nrlptt.pttapp`, version `3.3.16`, minimum Android 8.0 / API 26.
- Preserve the iOS light grouped-background appearance and four-tab navigation.
- Keep NRL2 and Homebrew packets byte-compatible with their Swift implementations.
- Run `./gradlew testDebugUnitTest assembleDebug` before delivery.

---

### Task 1: Project and protocol foundation

**Files:** Gradle/Manifest files; `app/src/main/java/com/nrlptt/pttapp/protocol/Nrl21Protocol.kt`; `HomebrewProtocol.kt`; tests under `app/src/test/java/com/nrlptt/pttapp/protocol/`.

**Interfaces:** `Nrl21Protocol.parse(ByteArray): NrlPacket?`, `heartbeat`, `voice`, `text`; `HomebrewProtocol.rptl`, `rptk`, `rptc`, `essid`.

- [ ] Write byte-layout and round-trip tests.
- [ ] Run `testDebugUnitTest` and confirm unresolved protocol APIs fail compilation.
- [ ] Implement 48-byte NRL2 headers, UTF-8 payloads, big-endian coordinates and Homebrew fixed-width fields/SHA-256 login.
- [ ] Re-run protocol tests and require all to pass.

### Task 2: Audio and APRS primitives

**Files:** `audio/G711Codec.kt`; `audio/ToneGenerator.kt`; `location/AprsPacket.kt`; corresponding JVM tests.

**Interfaces:** `G711Codec.encodeALaw/decodeALaw`, `ToneGenerator.dtmf/morse`, `AprsPacket.position`.

- [ ] Add failing tests for A-law silence, round-trip amplitude, DTMF duration, Morse timing and APRS hemispheres.
- [ ] Verify the new tests fail before implementation.
- [ ] Port the iOS A-law algorithm and generate 16 kHz mono PCM tones.
- [ ] Run `testDebugUnitTest --tests '*G711*' --tests '*Tone*' --tests '*Aprs*'`.

### Task 3: Shared models and state transitions

**Files:** `model/Models.kt`; `model/AppStateReducer.kt`; model tests.

**Interfaces:** `AppStateReducer.reduce(AppUiState, AppAction): AppUiState`; immutable NRL/DMR/FMO/history/tail-tone models.

- [ ] Test network switching, blank messages, chronological history, DMR slots and tail-tone deletion.
- [ ] Implement immutable models and reducer actions with no Android dependencies.
- [ ] Run model tests and require all to pass.

### Task 4: Android integration adapters

**Files:** `network/NrlApi.kt`; `network/NrlUdpClient.kt`; `network/HomebrewClient.kt`; `audio/PttAudioEngine.kt`; `data/SettingsStore.kt`; `data/HistoryStore.kt`; `MainViewModel.kt`.

**Interfaces:** ViewModel exposes `StateFlow<AppUiState>` and `dispatch(AppAction)`; API parser is covered by `NrlApiParserTest`.

- [ ] Test platform/group JSON variants and successful response codes.
- [ ] Implement timeout-bound HTTP requests, UDP receive/heartbeat loops, AudioRecord/AudioTrack streaming and private persistence.
- [ ] Wire login, guest connect, server/group selection, text, PTT and history actions.
- [ ] Run all JVM tests and `assembleDebug` to catch Android API integration errors.

### Task 5: Main shell and voice workflows

**Files:** `ui/theme/Theme.kt`; `ui/components/`; `ui/screens/MainScreen.kt`; `VoiceScreen.kt`; `ConnectionScreen.kt`; Compose flow tests.

**Interfaces:** `NrlApp(state: AppUiState, onAction: (AppAction) -> Unit)`.

- [ ] Test NRL/DMR switching, message input/send and tail-tone navigation.
- [ ] Build server/room toolbar, segmented network control, speaking status card, radio/classic histories, message input and hold/tap PTT dock.
- [ ] Implement NRL groups, DMR dual-slot cards and FMO server/history cards with responsive split layouts.
- [ ] Run Compose tests on the Android 35 emulator.

### Task 6: Location and settings

**Files:** `LocationScreen.kt`; `SettingsScreen.kt`; `TailToneScreen.kt`; legal assets.

**Interfaces:** Screens consume the shared state/action API and open internal destinations without changing process navigation ownership.

- [ ] Implement OSM markers, search/filter/favorites, location permission and map controls.
- [ ] Implement audio, protocol, history, blocked-user, help/about/privacy rows.
- [ ] Implement shared MDC/DTMF/CW library, editor dialogs, playback and per-network selection.
- [ ] Exercise every destination on emulator and verify process recreation preserves settings.

### Task 7: Assets, responsive verification and release build

**Files:** `app/src/main/res/`; `MainActivity.kt`; `NrlApplication.kt`; generated Gradle wrapper.

- [ ] Reuse iOS logo/app icon and privacy document.
- [ ] Verify portrait, landscape and tablet layouts without clipped PTT or navigation controls.
- [ ] Run `./gradlew testDebugUnitTest connectedDebugAndroidTest assembleDebug assembleRelease`.
- [ ] Install the Debug APK, launch it and exercise server loading, tab/network changes, text messaging and settings navigation.
