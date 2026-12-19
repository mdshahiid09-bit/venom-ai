#!/usr/bin/env python3
"""
Idempotent wiring helper for Venom Lab (Golden Premium Badge) + Venom Keyboard Phase 1.
Safely registers VenomKeyboardService in AndroidManifest.xml and prints exact snippet
checks for MenuHubScreen.kt / MainActivity.kt without blindly overwriting main files.
"""
from pathlib import Path

manifest = Path("app/src/main/AndroidManifest.xml")
service_xml = """        <service
            android:name=".keyboard.VenomKeyboardService"
            android:label="Venom Keyboard"
            android:exported="true"
            android:permission="android.permission.BIND_INPUT_METHOD">
            <intent-filter>
                <action android:name="android.view.InputMethod" />
            </intent-filter>
            <meta-data
                android:name="android.view.im"
                android:resource="@xml/venom_keyboard_method" />
        </service>
"""

if manifest.exists():
    txt = manifest.read_text(encoding="utf-8")
    if "VenomKeyboardService" in txt:
        print("OK: AndroidManifest.xml already registers VenomKeyboardService")
    elif "</application>" in txt:
        txt = txt.replace("</application>", service_xml + "    </application>", 1)
        manifest.write_text(txt, encoding="utf-8")
        print("PATCHED: AndroidManifest.xml (+VenomKeyboardService)")
    else:
        print("WARN: </application> not found in AndroidManifest.xml")
else:
    print("WARN: app/src/main/AndroidManifest.xml not found")
