#!/usr/bin/env python3
"""
Venom Ai — MAX-STRICT Zero-Tamper Lock Verifier (CI + Local Termux Pre-Push Hook).

Checks:
  1. LOCKED_MANIFEST.json exists, is valid JSON, and contains all required zones.
  2. Every locked file exists on disk and matches its recorded SHA-256 byte-for-byte.
  3. Hard-locked directories (whatsapp/, whatsapp-bridge/, admin-panel-whatsapp/) have 0 edits
     unless commit message explicitly carries [unlock:hard_locked_dirs].
  4. If LOCKED_MANIFEST.json itself changed compared to git base, every zone whose file hashes
     changed MUST be explicitly authorized via [unlock:<zone_id>] (or [init:locked_manifest]
     for initial creation). Prevents silent re-hashing of tampered files!
  5. Enforces invariants: VenomViewModel.kt < 4000 lines, docs/rtdb_contract.json valid JSON.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from typing import Dict, List, Set, Tuple

REPO_ROOT = Path(__file__).resolve().parent.parent
MANIFEST_PATH = REPO_ROOT / "LOCKED_MANIFEST.json"

REQUIRED_ZONES = {
    "firebase_rtdb",
    "security_and_licensing",
    "voice_and_hinglish_lock",
    "exact_location",
    "jarvis_hud_v5",
    "deep_phone_scan",
    "accessibility_control",
    "wakeword_engine",
    "device_tools_core",
}


def run_git(args: List[str]) -> Tuple[int, str]:
    try:
        proc = subprocess.run(
            ["git", *args],
            cwd=str(REPO_ROOT),
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            check=False,
        )
        return proc.returncode, proc.stdout.strip()
    except Exception:
        return 1, ""


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def extract_unlock_tags(commit_messages: str) -> Set[str]:
    return {m.lower() for m in re.findall(r"\[unlock:([a-zA-Z0-9_\-]+)\]", commit_messages)}


def has_init_tag(commit_messages: str) -> bool:
    return "[init:locked_manifest]" in commit_messages.lower()


def resolve_git_base() -> str | None:
    # Prefer GitHub Actions base ref or origin/main, else HEAD~1
    gh_base = os.environ.get("GITHUB_BASE_REF", "").strip()
    candidates = []
    if gh_base:
        candidates.append(f"origin/{gh_base}")
    candidates.extend(["origin/main", "main", "HEAD~1"])
    for ref in candidates:
        rc, out = run_git(["rev-parse", "--verify", ref])
        if rc == 0 and out:
            rc_head, head_sha = run_git(["rev-parse", "HEAD"])
            if rc_head == 0 and out != head_sha:
                rc_mb, mb = run_git(["merge-base", ref, "HEAD"])
                if rc_mb == 0 and mb:
                    return mb
    rc_prev, prev = run_git(["rev-parse", "--verify", "HEAD~1"])
    if rc_prev == 0 and prev:
        return prev
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify Venom Ai LOCKED_MANIFEST.json integrity")
    parser.add_argument("--strict", action="store_true", help="Fail on any hash mismatch or unauthorized change")
    parser.add_argument("--ci", action="store_true", help="Enable CI git diff audit against base branch")
    args = parser.parse_args()

    errors: List[str] = []
    warnings: List[str] = []

    if not MANIFEST_PATH.is_file():
        print("[FAIL] LOCKED_MANIFEST.json is missing! Run: python3 scripts/generate_locked_manifest.py", file=sys.stderr)
        return 1

    try:
        manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    except Exception as exc:
        print(f"[FAIL] LOCKED_MANIFEST.json is invalid JSON: {exc}", file=sys.stderr)
        return 1

    zones = manifest.get("zones", {})
    missing_zones = sorted(REQUIRED_ZONES - set(zones.keys()))
    if missing_zones:
        errors.append(f"Missing required protection zones in LOCKED_MANIFEST.json: {', '.join(missing_zones)}")

    # Read recent commit messages for explicit [unlock:<zone_id>] tags
    base_ref = resolve_git_base()
    if base_ref:
        _, commit_msgs = run_git(["log", f"{base_ref}..HEAD", "--pretty=%B"])
        _, changed_files_raw = run_git(["diff", "--name-only", base_ref, "HEAD"])
        changed_files = [l.strip() for l in changed_files_raw.splitlines() if l.strip()]
    else:
        _, commit_msgs = run_git(["log", "-n", "1", "--pretty=%B"])
        changed_files = []

    # Also include uncommitted working-tree changes when running locally
    if not args.ci:
        _, dirty_raw = run_git(["status", "--porcelain"])
        for line in dirty_raw.splitlines():
            if len(line) >= 4:
                changed_files.append(line[3:].strip())
    changed_files = sorted(set(changed_files))
    unlocked_zones = extract_unlock_tags(commit_msgs)
    is_init_commit = has_init_tag(commit_msgs)

    # 1. Verify SHA-256 of EVERY locked file on disk
    total_checked = 0
    for zone_id, zdata in zones.items():
        if zdata.get("status") != "LOCKED":
            continue
        files_map = zdata.get("files", {})
        if not files_map:
            warnings.append(f"Zone '{zone_id}' has 0 locked files.")
        for rel_path, meta in files_map.items():
            total_checked += 1
            fp = REPO_ROOT / rel_path
            expected_sha = meta.get("sha256", "")
            if not fp.is_file():
                errors.append(f"[{zone_id}] MISSING locked file: {rel_path}")
                continue
            actual_sha = sha256_file(fp)
            if actual_sha != expected_sha:
                errors.append(
                    f"[{zone_id}] TAMPERED locked file: {rel_path}\n"
                    f"    expected SHA-256: {expected_sha[:16]}...\n"
                    f"    actual   SHA-256: {actual_sha[:16]}...\n"
                    f"    Fix: revert file OR authorize with [unlock:{zone_id}] + "
                    f"python3 scripts/generate_locked_manifest.py --relock {zone_id}"
                )

    # 2. Hard-locked directories check
    hard_dirs = manifest.get("hard_locked_directories", [])
    for cf in changed_files:
        for hd in hard_dirs:
            if cf.startswith(hd) and "hard_locked_dirs" not in unlocked_zones:
                errors.append(
                    f"[hard_locked_dirs] UNAUTHORIZED edit in locked directory '{hd}': {cf}\n"
                    f"    Revert immediately or authorize with [unlock:hard_locked_dirs]"
                )

    # 3. Anti-cheat: if LOCKED_MANIFEST.json changed vs base_ref, ensure every modified zone has [unlock:<zone_id>]
    if base_ref and "LOCKED_MANIFEST.json" in changed_files and not is_init_commit:
        rc_old, old_manifest_txt = run_git(["show", f"{base_ref}:LOCKED_MANIFEST.json"])
        if rc_old == 0 and old_manifest_txt.strip():
            try:
                old_manifest = json.loads(old_manifest_txt)
                old_zones = old_manifest.get("zones", {})
                for zone_id, old_z in old_zones.items():
                    new_z = zones.get(zone_id)
                    if new_z is None:
                        if zone_id.lower() not in unlocked_zones:
                            errors.append(f"[anti-cheat] Zone '{zone_id}' was removed from LOCKED_MANIFEST.json without [unlock:{zone_id}]")
                        continue
                    old_hashes = {k: v.get("sha256") for k, v in old_z.get("files", {}).items()}
                    new_hashes = {k: v.get("sha256") for k, v in new_z.get("files", {}).items()}
                    if old_hashes != new_hashes and zone_id.lower() not in unlocked_zones:
                        errors.append(
                            f"[anti-cheat] Hashes in zone '{zone_id}' were modified in LOCKED_MANIFEST.json "
                            f"without explicit commit tag [unlock:{zone_id}]!"
                        )
            except Exception as exc:
                warnings.append(f"Could not diff prior LOCKED_MANIFEST.json: {exc}")

    # 4. Invariants check (VenomViewModel.kt < 4000 lines, valid JSON contracts)
    inv = manifest.get("invariants", {})
    vm_rel = inv.get("venom_viewmodel_path", "app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt")
    vm_max = int(inv.get("venom_viewmodel_max_lines", 4000))
    vm_fp = REPO_ROOT / vm_rel
    if vm_fp.is_file():
        vm_lines = len(vm_fp.read_text(encoding="utf-8", errors="ignore").splitlines())
        if vm_lines >= vm_max:
            errors.append(f"[invariant] {vm_rel} has {vm_lines} lines (hard cap < {vm_max})")

    for jrel in inv.get("required_valid_json_files", []):
        jfp = REPO_ROOT / jrel
        if jfp.is_file():
            try:
                json.loads(jfp.read_text(encoding="utf-8"))
            except Exception as exc:
                errors.append(f"[invariant] Invalid JSON in {jrel}: {exc}")

    # Summary output
    print("=" * 68)
    print("VENOM AI — ZERO-TAMPER LOCKED MANIFEST GUARD")
    print("=" * 68)
    print(f"Zones verified : {len(zones)}")
    print(f"Files verified : {total_checked}")
    print(f"Unlock tags    : {', '.join(sorted(unlocked_zones)) if unlocked_zones else 'none'}")
    for w in warnings:
        print(f"[WARN] {w}")

    if errors:
        print("\n[FAILED] ZERO-TAMPER LOCK VIOLATIONS DETECTED:")
        for e in errors:
            print(f"  - {e}")
        return 1

    print("\n[PASS] 100% of locked tools, Firebase/RTDB contracts, and features are intact (0% tampering).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
