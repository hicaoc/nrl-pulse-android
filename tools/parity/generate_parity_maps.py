#!/usr/bin/env python3
import json
import subprocess
import sys
from pathlib import Path

if __package__ in {None, ""}:
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

from tools.parity import check_parity

MODULES = {
    "M00": "core/common", "M01": "core/codec", "M02": "core/audio",
    "M03": "core/database", "M04": "core/network", "M05": "core/network",
    "M06": "feature/nrl", "M07": "feature/conference", "M08": "feature/dmr",
    "M09": "feature/fmo", "M10": "feature/fmo", "M11": "feature/location",
    "M12": "feature/devices", "M13": "feature/yaesu", "M14": "platform/widget",
    "M15": "platform/push", "M16": "feature/settings", "M17": "core/testing",
}

TEST_TASKS = {
    "PTTInfraTests.swift": "M03", "AppLanguageSettingsTests.swift": "M03",
    "AudioSettingsTests.swift": "M02", "AudioResamplingTests.swift": "M01",
    "AudioSessionLifecycleTests.swift": "M02", "UnifiedAudioMixerTests.swift": "M02",
    "AMBEPlusVocoderTests.swift": "M01", "DMRConfigurationTests.swift": "M08",
    "HomebrewProtocolTests.swift": "M08", "HomebrewDMRClientTests.swift": "M08",
    "DMRDFrameTests.swift": "M08", "DMRFrameCodecTests.swift": "M08",
    "DMRDirectSessionTests.swift": "M08", "DMRPTTGuardTests.swift": "M08",
    "DMRAudioLifecycleTests.swift": "M02", "RadioIDDatabaseTests.swift": "M08",
    "FMOAuthenticationTests.swift": "M09", "FMOActivationTests.swift": "M09",
    "FMOCertificateStoreTests.swift": "M09", "FMOProtocolTests.swift": "M09",
    "FMOFrameTests.swift": "M10", "FMOCodecTests.swift": "M01",
    "FMOVoiceSessionTests.swift": "M10", "FMOMQTTClientTests.swift": "M10",
    "FMOTransportReceiveGateTests.swift": "M10", "FMOAPRSClientTests.swift": "M10",
    "FMOBeaconTests.swift": "M10", "FMOInteropTests.swift": "M10",
    "FMOQSOEngineTests.swift": "M10", "FMOServerProbeCoordinatorTests.swift": "M10",
    "FMOPresentationStoreTests.swift": "M03", "FMOSortingTests.swift": "M10",
    "APRSDeviceLocationTests.swift": "M10", "TailToneTests.swift": "M01",
    "CallRecordTests.swift": "M03", "NetworkVoiceRecordTests.swift": "M03",
    "RecordPlaybackLiveTests.swift": "M02", "RecordPlaybackCrashTests.swift": "M02",
    "SpeakerPresentationStateTests.swift": "M05", "PTTWidgetSnapshotTests.swift": "M14",
    "PTTLiveActivityDisplayStateTests.swift": "M14", "LiveActivityUpdateGateTests.swift": "M14",
    "SystemPTTSettingsTests.swift": "M15", "SystemPTTChannelUUIDTests.swift": "M15",
    "PttDeviceTests.swift": "M04", "PttApiServiceDeviceTests.swift": "M04",
    "NRLLocalDeviceTests.swift": "M12", "NRLLocalATCommandTests.swift": "M12",
    "UDPNetworkInfoTests.swift": "M05", "G711CodecTests.swift": "M01",
}

VIEW_TASKS = {
    "PTTApp.swift": "M03", "PTTMainView.swift": "M06", "NetworkSwitcher.swift": "M16",
    "PTTSharedTypes.swift": "M16", "PTTControlViews.swift": "M06",
    "PTTEffectViews.swift": "M16", "VoiceTabView.swift": "M06",
    "RadioVoiceView.swift": "M06", "NetworkCallHistoryCard.swift": "M08",
    "LoginView.swift": "M04", "GroupViews.swift": "M06",
    "ConferenceViews.swift": "M07", "SFURoomView.swift": "M07",
    "NRLDMRRoomView.swift": "M08", "NRLDMRConfigView.swift": "M08",
    "FMOModeView.swift": "M10", "TailToneSettingsView.swift": "M06",
    "LocationModels.swift": "M11", "LocationService.swift": "M11",
    "LocationTabView.swift": "M11", "CallsignTagsView.swift": "M11",
    "DeviceManagementViews.swift": "M12", "LocalDeviceViews.swift": "M12",
    "AdminViews.swift": "M12", "SettingsViews.swift": "M12",
    "ProtocolSettingsViews.swift": "M16", "AboutView.swift": "M16",
    "LegalDocumentViews.swift": "M16", "YaesuViewModel.swift": "M13",
    "YaesuModeView.swift": "M13", "CarPlaySceneDelegate.swift": "M14",
    "PTTSystemPTTManager.swift": "M15", "SystemVolumeHelper.swift": "M02",
    "PTTViewModel.swift": "M06", "DMRViewModel.swift": "M08",
    "FMOViewModel.swift": "M10", "WatchSessionManager.swift": "M14",
}


def task_for_source(path):
    name = Path(path).name
    if "/Tests/" in path:
        return TEST_TASKS.get(name, "M00")
    if path.startswith(("PTTWatch/", "PTTWidget/")):
        return "M14"
    if path.startswith("server/"):
        return "M15"
    if path.startswith("fastlane/") or name == "privacy.html":
        return "M16"
    if "Sources/COpus/" in path or "Sources/CDMR/" in path or path.startswith("Packages/PTTCodec/Sources/"):
        return "M01"
    if name in VIEW_TASKS:
        return VIEW_TASKS[name]
    if "/Audio/" in path:
        if name in {"OpusCodec.swift", "AudioCodec.swift", "AudioResampler.swift", "MDC1200Encoder.swift", "DTMFGenerator.swift", "CWMorseGenerator.swift", "TailToneEncoder.swift", "TailToneProvider.swift", "TailToneAudioImporter.swift", "TailToneWAVExporter.swift", "TailToneSettings.swift"}:
            return "M01"
        return "M02"
    if "/DMR/" in path:
        return "M08"
    if "/FMO/" in path:
        if name in {"FMOProtocol.swift", "FMOCertificateStore.swift", "FMOAuthentication.swift", "FMOActivation.swift", "FMOActivationFlow.swift"}:
            return "M09"
        return "M10"
    if "/Network/" in path:
        return "M12" if "Local" in name else "M05"
    if "/Services/" in path:
        if name == "PttApiService.swift" or name == "GroupTypeCache.swift":
            return "M04"
        if name == "SpeechRecognitionService.swift" or name == "SpeakerSession.swift":
            return "M02"
        return "M05"
    if "/Models/" in path:
        if "LiveActivity" in name or "Widget" in name:
            return "M14"
        if "SystemPTT" in name:
            return "M15"
        return "M03"
    if name == "Localizable.xcstrings" or "Assets.xcassets" in path:
        return "M16"
    return "M00"


def load_existing(path, key):
    if not path.exists():
        return {}
    return json.loads(path.read_text(encoding="utf-8")).get(key, {})


def generate(ios_root, android_root):
    ios_root = Path(ios_root)
    android_root = Path(android_root)
    source_path = android_root / "docs/parity/source-map.json"
    test_path = android_root / "docs/parity/test-map.json"
    old_sources = load_existing(source_path, "sources")
    old_tests = load_existing(test_path, "tests")
    files = check_parity.discover_reference_files(ios_root)
    sources = {}
    for path in files:
        task = task_for_source(path)
        entry = old_sources.get(path, {})
        entry.update({
            "task": task,
            "module": entry.get("module", MODULES[task]),
            "status": entry.get("status", "pending"),
            "android": entry.get("android", []),
            "evidence": entry.get("evidence", []),
        })
        sources[path] = entry
    commit = subprocess.check_output(
        ["git", "-C", str(ios_root), "rev-parse", "HEAD"], text=True
    ).strip()
    source_document = {
        "baseline": {"repository": str(ios_root), "commit": commit, "version": "3.3.16"},
        "sources": sources,
    }
    tests = {}
    for path, methods in check_parity.discover_reference_tests(ios_root).items():
        name = Path(path).name
        task = TEST_TASKS[name]
        module = MODULES[task]
        old_file = old_tests.get(path, {})
        old_methods = old_file.get("methods", {})
        mapped_methods = {}
        for method in methods:
            entry = old_methods.get(method, {})
            entry.update({
                "target": entry.get("target", f"{module}/src/test/kotlin/com/nrlptt/pttapp/parity/{Path(name).stem}Test.kt"),
                "test": entry.get("test", method),
                "status": entry.get("status", "pending"),
                "android": entry.get("android", []),
                "evidence": entry.get("evidence", []),
            })
            mapped_methods[method] = entry
        tests[path] = {"task": task, "methods": mapped_methods}
    test_document = {
        "baseline": {"commit": commit, "expectedMethodCount": sum(len(v["methods"]) for v in tests.values())},
        "tests": tests,
    }
    source_path.parent.mkdir(parents=True, exist_ok=True)
    source_path.write_text(json.dumps(source_document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    test_path.write_text(json.dumps(test_document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Mapped {len(sources)} source/resource files and {test_document['baseline']['expectedMethodCount']} test methods.")


def main():
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ios-root", default="/Users/caocheng/Documents/PTTApp-ios")
    parser.add_argument("--android-root", default=".")
    args = parser.parse_args()
    generate(args.ios_root, args.android_root)


if __name__ == "__main__":
    main()
