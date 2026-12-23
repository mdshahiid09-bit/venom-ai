#!/usr/bin/env python3
"""
Venom Ai — Zero-Tamper LOCKED_MANIFEST.json Generator & Relock Tool.

Usage:
  python3 scripts/generate_locked_manifest.py                  # Full generation from current repo
  python3 scripts/generate_locked_manifest.py --relock <zone>  # Re-hash ONLY one authorized zone
"""
from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import os
import re
import sys
from pathlib import Path
from typing import Dict, List

REPO_ROOT = Path(__file__).resolve().parent.parent
MANIFEST_PATH = REPO_ROOT / "LOCKED_MANIFEST.json"

PROTECTED_ZONES: Dict[str, Dict[str, object]] = {
    "firebase_rtdb": {
        "description": "Firebase Realtime Database schema, paths, repository, and remote tool policy gates",
        "tests": ["RealtimeAdminPhaseBTest", "RealtimeAdminPhaseCTest"],
        "files": [
            "docs/rtdb_contract.json",
            "app/src/main/java/com/venomai/free/data/remote/FirebaseRtdbModels.kt",
            "app/src/main/java/com/venomai/free/data/remote/FirebaseRtdbPaths.kt",
            "app/src/main/java/com/venomai/free/data/remote/FirebaseRtdbRepository.kt",
            "app/src/main/java/com/venomai/free/data/tools/ToolPolicyManager.kt",
        ],
    },
    "security_and_licensing": {
        "description": "Plan entitlements, license vault crypto, customer license models, and encrypted storage",
        "tests": ["PlanEntitlementEngineTest", "MasterAdminAccessTest"],
        "files": [
            "app/src/main/java/com/venomai/free/security/EntitlementManager.kt",
            "app/src/main/java/com/venomai/free/security/LicenseKeyCryptoVault.kt",
            "app/src/main/java/com/venomai/free/data/model/CustomerLicenseModels.kt",
            "app/src/main/java/com/venomai/free/data/model/PlanEntitlementEngine.kt",
            "app/src/main/java/com/venomai/free/data/storage/SecurePreferences.kt",
        ],
    },
    "voice_and_hinglish_lock": {
        "description": "14 female-only voices, 100% Hinglish default, 3-layer noise filter, and female self-pronouns",
        "tests": ["VoiceCatalogTest", "NoiseTranscriptFilterTest", "GirlfriendModeConfigTest"],
        "files": [
            "app/src/main/java/com/venomai/free/data/model/VoiceCatalog.kt",
            "app/src/main/java/com/venomai/free/data/live/NoiseTranscriptFilter.kt",
            "app/src/main/java/com/venomai/free/brain/SystemPromptEngine.kt",
            "app/src/main/java/com/venomai/free/brain/HumanVocalActingEngine.kt",
            "app/src/main/java/com/venomai/free/mood/VenomMoodCatalog.kt",
        ],
    },
    "exact_location": {
        "description": "Indoor NETWORK-first exact location resolver, 10m LastKnown fallback, and Bihar/Indian phonetic hints",
        "tests": [],
        "files": [
            "app/src/main/java/com/venomai/free/data/tools/ExactLocationResolver.kt",
            "app/src/main/java/com/venomai/free/ui/chat/ExactLocationCard.kt",
        ],
    },
    "jarvis_hud_v5": {
        "description": "Strict 3-trigger JARVIS HUD V5 policy, renderer, live data engine, and dual-gate smart dismiss",
        "tests": ["JarvisHudV5PolicyTest", "JarvisHudClassifierTest"],
        "files": [
            "app/src/main/java/com/venomai/free/jarvishud/JarvisHudV5Policy.kt",
            "app/src/main/java/com/venomai/free/jarvishud/JarvisHudOverlayController.kt",
            "app/src/main/java/com/venomai/free/jarvishud/JarvisHudOverlayRenderer.kt",
            "app/src/main/java/com/venomai/free/jarvishud/JarvisHudLiveDataEngine.kt",
            "app/src/main/java/com/venomai/free/jarvishud/JarvisHudModels.kt",
            "app/src/main/java/com/venomai/free/jarvishud/JarvisHudRepository.kt",
        ],
    },
    "deep_phone_scan": {
        "description": "Real-time deep phone storage, junk, duplicate SHA-256 scanner and glass card",
        "tests": ["HomeGuardianAndToolsTest"],
        "files": [
            "app/src/main/java/com/venomai/free/guardian/DeepPhoneScannerEngine.kt",
            "app/src/main/java/com/venomai/free/guardian/DeepScanGlassCard.kt",
        ],
    },
    "accessibility_control": {
        "description": "Human-like AccessibilityService, Live Eyes sight, curved gestures, and 4 safety guardrails",
        "tests": ["AccessibilityControlPolicyTest", "ScreenVisionPrivacyGuardTest"],
        "files": [
            "app/src/main/java/com/venomai/free/automation/AccessibilityControlPolicy.kt",
            "app/src/main/java/com/venomai/free/automation/HumanAccessibilityControlStore.kt",
            "app/src/main/java/com/venomai/free/automation/HumanAccessibilityControlSection.kt",
            "app/src/main/java/com/venomai/free/automation/ScreenVisionPrivacyGuard.kt",
            "app/src/main/java/com/venomai/free/data/tools/ScreenVisionManager.kt",
            "app/src/main/java/com/venomai/free/data/tools/VenomAccessibilityService.kt",
        ],
    },
    "wakeword_engine": {
        "description": "Wake Word Foreground Service, overlay controller, Vosk engine, sleep/wake matchers, and mic policy",
        "tests": ["SleepWakeWordMatcherTest"],
        "files": [
            "app/src/main/java/com/venomai/free/data/wakeword/WakeWordForegroundService.kt",
            "app/src/main/java/com/venomai/free/data/wakeword/VenomOverlayController.kt",
            "app/src/main/java/com/venomai/free/data/wakeword/WakeWordMatcher.kt",
            "app/src/main/java/com/venomai/free/data/wakeword/MicrophoneCoexistencePolicy.kt",
            "app/src/main/java/com/venomai/free/data/wakeword/VoskWakeWordEngine.kt",
            "app/src/main/java/com/venomai/free/brain/SleepWakeWordMatcher.kt",
        ],
    },
    "device_tools_core": {
        "description": "Core device tool executor, dynamic tool gateway/catalog, Gemini Live client, and ViewModel bridges",
        "tests": ["AllToolsBaselineRegistryTest", "HonestCommandExecutionTest"],
        "files": [
            "app/src/main/java/com/venomai/free/data/tools/DeviceToolsExecutor.kt",
            "app/src/main/java/com/venomai/free/data/tools/DynamicToolCatalog.kt",
            "app/src/main/java/com/venomai/free/data/tools/DynamicToolGateway.kt",
            "app/src/main/java/com/venomai/free/data/live/GeminiLiveClient.kt",
            "app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt",
            "app/src/main/java/com/venomai/free/viewmodel/VenomViewModelVoiceAndChat.kt",
            "app/src/main/java/com/venomai/free/viewmodel/VenomViewModelStudiosAndTools.kt",
        ],
    },
    "thermal_cooling_ui": {
        "description": "Adaptive Orb FPS, hardware radial glow, cached Clay blur, and 39C auto-thermal throttle",
        "tests": ["ThermalOrbFpsPolicyTest"],
        "files": [
            "app/src/main/java/com/venomai/free/ui/components/ThermalOrbFpsPolicy.kt",
            "app/src/main/java/com/venomai/free/ui/components/VenomOrb.kt",
            "app/src/main/java/com/venomai/free/ui/components/VenomBottomBar.kt",
            "app/src/main/java/com/venomai/free/ui/components/ClayComponents.kt",
        ],
    },
    "docs_and_contracts": {
        "description": "Tool catalog documentation and Firebase RTDB schema contract",
        "tests": [],
        "files": [
            "docs/TOOLS.md",
            "docs/rtdb_contract.json",
        ],
    },
}

HARD_LOCKED_DIRECTORIES: List[str] = [
    "whatsapp/",
    "whatsapp-bridge/",
    "admin-panel-whatsapp/",
]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def detect_app_version() -> Dict[str, object]:
    gradle = REPO_ROOT / "app" / "build.gradle.kts"
    version_name = "unknown"
    version_code = 0
    if gradle.exists():
        text = gradle.read_text(encoding="utf-8", errors="ignore")
        m_name = re.search(r'versionName\s*=\s*"([^"]+)"', text)
        m_code = re.search(r"versionCode\s*=\s*(\d+)", text)
        if m_name:
            version_name = m_name.group(1)
        if m_code:
            version_code = int(m_code.group(1))
    return {"version_name": version_name, "version_code": version_code}


def hash_zone_files(rel_paths: List[str]) -> Dict[str, Dict[str, object]]:
    entries: Dict[str, Dict[str, object]] = {}
    for rel in sorted(set(rel_paths)):
        fp = REPO_ROOT / rel
        if not fp.is_file():
            continue
        raw = fp.read_bytes()
        entries[rel] = {
            "sha256": hashlib.sha256(raw).hexdigest(),
            "bytes": len(raw),
            "lines": raw.count(b"\n") + (0 if raw.endswith(b"\n") or len(raw) == 0 else 1),
        }
    return entries


def build_manifest(relock_zones: List[str] | None = None) -> Dict[str, object]:
    ver = detect_app_version()
    now_iso = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    if relock_zones:
        if not MANIFEST_PATH.exists():
            print("ERROR: LOCKED_MANIFEST.json does not exist yet. Run without --relock first.", file=sys.stderr)
            sys.exit(1)
        manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
        manifest["updated_at_utc"] = now_iso
        manifest["app_version"] = ver
        zones_obj = manifest.setdefault("zones", {})
        for z in relock_zones:
            if z not in PROTECTED_ZONES:
                print(f"ERROR: Unknown zone '{z}'. Valid zones: {', '.join(sorted(PROTECTED_ZONES))}", file=sys.stderr)
                sys.exit(1)
            cfg = PROTECTED_ZONES[z]
            zones_obj[z] = {
                "status": "LOCKED",
                "description": cfg["description"],
                "locked_version": ver["version_name"],
                "tests": cfg["tests"],
                "files": hash_zone_files(cfg["files"]),
            }
        return manifest

    zones_out: Dict[str, object] = {}
    total_files = 0
    for zone_id, cfg in PROTECTED_ZONES.items():
        hashed = hash_zone_files(cfg["files"])
        total_files += len(hashed)
        zones_out[zone_id] = {
            "status": "LOCKED",
            "description": cfg["description"],
            "locked_version": ver["version_name"],
            "tests": cfg["tests"],
            "files": hashed,
        }

    return {
        "schema_version": 1,
        "policy": "ZERO_TAMPER_MAX_STRICT",
        "updated_at_utc": now_iso,
        "app_version": ver,
        "unlock_tag_format": "[unlock:<zone_id>]",
        "hard_locked_directories": HARD_LOCKED_DIRECTORIES,
        "invariants": {
            "venom_viewmodel_path": "app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt",
            "venom_viewmodel_max_lines": 4000,
            "required_valid_json_files": [
                "docs/rtdb_contract.json",
                "LOCKED_MANIFEST.json",
            ],
        },
        "summary": {
            "zone_count": len(zones_out),
            "locked_file_entries": total_files,
        },
        "zones": zones_out,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate or selectively relock LOCKED_MANIFEST.json")
    parser.add_argument(
        "--relock",
        nargs="+",
        metavar="ZONE_ID",
        help="Re-compute SHA-256 hashes ONLY for the specified authorized zone(s)",
    )
    args = parser.parse_args()
    manifest = build_manifest(relock_zones=args.relock)
    MANIFEST_PATH.write_text(json.dumps(manifest, indent=2, sort_keys=False) + "\n", encoding="utf-8")
    zones = manifest["zones"]
    file_count = sum(len(z["files"]) for z in zones.values())
    print(f"[OK] Wrote {MANIFEST_PATH.name} ({len(zones)} zones, {file_count} SHA-256 locked file entries, app v{manifest['app_version']['version_name']})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
