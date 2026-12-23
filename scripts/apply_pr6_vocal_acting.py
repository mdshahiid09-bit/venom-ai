#!/usr/bin/env python3
"""
Surgical, idempotent PR 6 patcher for SystemPromptEngine.kt, GeminiLiveClient.kt,
and scripts/generate_locked_manifest.py. Preserves 100% of all existing fixes on disk.
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent.parent

# 1. SystemPromptEngine.kt — inject Section 2B right before // 1C. User Gender
p_spe = ROOT / "app/src/main/java/com/venomai/free/brain/SystemPromptEngine.kt"
spe = p_spe.read_text(encoding="utf-8")
if "HumanVocalActingEngine.buildSystemPromptSection" not in spe:
    anchor = "            // 1C. User Gender, Venom Gender & 108+ Language Engine"
    hook = (
        "            // 2B. Expressive Human Vocal Acting & Anti-Naatak Realism (ALL Personas, Auto Time-of-Day)\n"
        "            append(\n"
        "                HumanVocalActingEngine.buildSystemPromptSection(\n"
        "                    personalityLabel = personality.label,\n"
        "                    isGirlfriendMode = activeGirlfriend != null,\n"
        "                    hourOfDay = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)\n"
        "                )\n"
        "            ).append(\"\\n\\n\")\n"
    )
    if anchor not in spe:
        print(f"ERROR: Anchor not found in {p_spe}", file=sys.stderr)
        sys.exit(1)
    spe = spe.replace(anchor, hook + anchor, 1)
    p_spe.write_text(spe, encoding="utf-8")
    print("[OK] Patched SystemPromptEngine.kt with Section 2B HumanVocalActingEngine")
else:
    print("[SKIP] SystemPromptEngine.kt already patched")

# 2. GeminiLiveClient.kt — live mid-call tone-shift detector on user transcription
p_glc = ROOT / "app/src/main/java/com/venomai/free/data/live/GeminiLiveClient.kt"
glc = p_glc.read_text(encoding="utf-8")
if "detectLiveToneShiftCommand(" not in glc:
    anchor2 = "                    listener.onInputTranscription(txt)"
    hook2 = (
        "                    listener.onInputTranscription(txt)\n"
        "                    com.venomai.free.brain.HumanVocalActingEngine\n"
        "                        .detectLiveToneShiftCommand(combinedUtterance)\n"
        "                        ?.let { shift -> injectSilentContext(shift.liveDirective) }"
    )
    if anchor2 not in glc:
        print(f"ERROR: Anchor not found in {p_glc}", file=sys.stderr)
        sys.exit(1)
    glc = glc.replace(anchor2, hook2, 1)
    p_glc.write_text(glc, encoding="utf-8")
    print("[OK] Patched GeminiLiveClient.kt with live mid-call tone shift hook")
else:
    print("[SKIP] GeminiLiveClient.kt already patched")

# 3. Register HumanVocalActingEngine.kt inside scripts/generate_locked_manifest.py (voice_and_hinglish_lock)
p_gen = ROOT / "scripts/generate_locked_manifest.py"
if p_gen.is_file():
    gen = p_gen.read_text(encoding="utf-8")
    entry = '            "app/src/main/java/com/venomai/free/brain/HumanVocalActingEngine.kt",\n'
    if "HumanVocalActingEngine.kt" not in gen:
        target = '            "app/src/main/java/com/venomai/free/brain/SystemPromptEngine.kt",\n'
        if target in gen:
            gen = gen.replace(target, target + entry, 1)
            p_gen.write_text(gen, encoding="utf-8")
            print("[OK] Added HumanVocalActingEngine.kt to voice_and_hinglish_lock in generate_locked_manifest.py")
        else:
            print("[WARN] Could not find SystemPromptEngine.kt in generate_locked_manifest.py")
    else:
        print("[SKIP] HumanVocalActingEngine.kt already registered in generate_locked_manifest.py")

print("[DONE] PR 6 surgical patch applied cleanly.")
