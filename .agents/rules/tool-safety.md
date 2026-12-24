---
trigger: always_on
---

# Venom AI: Working Tools Protection Rules

Ye rules har task par laagu hain. Existing working tools ko bachana naye feature se zyada zaroori hai.

## Protected
- `docs/TOOLS.md` aur `LOCKED_MANIFEST.json` (11-zone SHA-256 Zero-Tamper lock) mein har VERIFIED tool protected hai.
- Protected tool ka code, name, parameters, behaviour, UI, permission aur plan gating (free/paid) mat badlo.
- `docs/TOOLS.md`, `LOCKED_MANIFEST.json`, ya existing parity/baseline tests ko galti chhupane ke liye edit, disable ya delete mat karo.
- Never touch `whatsapp/`, `whatsapp-bridge/`, or `admin-panel-whatsapp/`.

## Code likhne se pehle
1. `git status` check karo. Uncommitted kaam ho to pehle commit karo.
2. Verified `main` par kaam na karo — hamesha feature/fix branch banao.
3. Plan do: nayi files, badalne wali purani files (har ek ka reason), aur risk.
4. User ke "OK" ka wait karo.

## Kaam karte waqt
- Ek task mein sirf ek tool ya ek scoped fix.
- Naya tool apni alag files/package mein banao.
- Shared files (`GeminiLiveClient.kt`, `DynamicToolCatalog.kt`, `VenomToolRegistry.kt`, `AndroidManifest.xml`, `build.gradle.kts`, `SystemPromptEngine.kt`) mein sirf zaroori lines **add** karo. Purani lines rewrite, reorder ya rename mat karo.
- Refactor, cleanup, "improvement", dependency upgrade ya architecture change bina pooche nahi.
- Database badle to proper migration do. User data delete ya destructive migration kabhi nahi.
- Naye tool ka naam, description aur voice trigger purane tools se takraye nahi.
- Plan se bahar koi file badalni pade to ruk kar poochho.
- `git reset --hard`, force push ya files delete bina permission nahi.

## Zero-Tamper Manifest & Build Gate
- Agar koi locked file badalni pade: `python3 scripts/generate_locked_manifest.py` run karo, commit message mein explicit `[unlock:<zone>]` tags do, aur push se pehle `python3 scripts/check_locked_manifest.py` exit 0 verify karo.
- Always trigger exact CI workflow: `gh workflow run "Venom Ai Android Build & Release" --ref <branch>`.
- Termux APK download hamesha `$HOME/venom_dl_tmp` se karo (kabhi `/tmp` nahi aur kabhi download se pehle existing APKs `rm -f` nahi).

## Kaam ke baad
1. CI build aur unit tests run karo (`AllToolsBaselineRegistryTest`, `ToolRegistryParityTest`, `GeminiLiveCompactTpmTest` included).
2. `git diff --stat` dikhao. Bina plan wali har file ka change revert karo.
3. Har protected tool ka honest status report do (`PASS` / `FAIL` / `NOT TESTED` — bina run kiye "working" mat likho).
4. Koi purana tool toote aur 2 koshish mein theek na ho, to is task ke changes hata kar report do.
5. Sab pass aur user real-device `PASS ✓` ho tabhi `main` mein merge karo aur `docs/TOOLS.md` update karo.
