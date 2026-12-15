# Venom AI — Play Store Auto-Install, Confirmed Uninstall, Real WhatsApp Delete & Guaranteed Live Settings Reaction (`v1.0.221`)

यह डॉक्यूमेंट `v1.0.221` (Build `222`) में जोड़े गए चारों रियल ऑटोमेशन व लाइव रिएक्शन फीचर्स का तकनीकी रिकॉर्ड है।

## 1. Play Store Auto-Install + Live Install Monitor + Confirmed App Uninstall
- **`app/src/main/java/com/venomai/free/automation/AppInstallMonitorEngine.kt`:**
  - Android के `ACTION_PACKAGE_ADDED` और `ACTION_PACKAGE_REMOVED` ब्रॉडकास्ट को रियल-टाइम में मॉनिटर करता है।
  - जैसे ही Google Play Store से कोई ऐप डाउनलोड व इंस्टॉल होकर पूरा होता है, Venom AI तुरंत Live सेशन में (या बैकग्राउंड TTS से) अनाउंस करता है — *"Instagram install ho chuka hai, kya main ise open kar doon?"*
- **`VenomAccessibilityService.kt` (`armPlayStoreAutoInstall` & `armUninstallAutoConfirm`):**
  - `com.android.vending` (Play Store) में ऑटो-पोलिंग करके ऐप खोलता है और **Install / इंस्टॉल करें** बटन दबाता है (`INSTALL_STARTED` / `ALREADY_INSTALLED` वेरिफ़ाइड रिज़ल्ट)।
  - ऐप अनइंस्टॉल के लिए पहले यूज़र से स्पष्ट कन्फर्मेशन लेता है (`confirm=true`), फिर Android Package Installer में **OK / Uninstall** दबाकर `ACTION_PACKAGE_REMOVED` वेरिफ़ाई करता है।
- **वॉइस कमांड उदाहरण:**
  - *"Play Store se Instagram download aur install karo"*
  - *"Instagram open karo"*
  - *"Instagram uninstall karo"* -> कन्फर्म करने के बाद *"Haan uninstall kar do"*

## 2. Real WhatsApp Message Delete (`Delete for everyone` + Fallback `Delete for me`)
- **`VenomAccessibilityService.kt` (`armWhatsAppDeleteMessage`):**
  - WhatsApp चैट के अंदर टारगेट/आखिरी भेजे गए मैसेज बबल पर असली `ACTION_LONG_CLICK` करता है -> टॉप बार का Delete ट्रैश आइकन (`id/menuitem_delete` / `"Delete"` / `"मिटाएँ"`) दबाता है -> **"Delete for everyone" / "सभी के लिए मिटाएँ"** चुनता है।
  - अगर `"Delete for everyone"` उपलब्ध न हो (जैसे बहुत पुराना मैसेज या रिसीव्ड मैसेज), तो `DELETE_FOR_EVERYONE_UNAVAILABLE` लौटाकर AI यूज़र से पूछता है कि क्या **"Delete for me"** कर दिया जाए।
- **`WhatsAppVoiceGateway.kt`:** `whatsapp_automation_gateway(action='delete_message', query='<contact_or_text>', enabled=true|false)` के ज़रिए सीधे चलता है (65K-TPM कॉम्पैक्ट मोड में भी उपलब्ध)।

## 3. Guaranteed Live Settings Reaction Fix (Gemini 3.8 Live)
- **असली बग क्या था:** पहले `notifyInstantLiveSettingChange()` सिर्फ़ `realtimeInput.text` (`sendTextMessage`) भेजता था, जिसे Gemini 3.8 Live चलते माइक ऑडियो स्ट्रीम के बीच इग्नोर कर देता था; साथ ही `applyVoice`, `saveGirlfriendMode`, `saveCustomInstructions`, और `updateUltraBatterySaverConfig` हुक नहीं थे।
- **स्थायी फिक्स:**
  - `GeminiLiveClient.kt` में नया **`sendGuaranteedSpokenDirective(text)`** जोड़ा गया जो `clientContent` + `turnComplete = true` भेजता है, जिससे Gemini 3.8 Live हर सेटिंग/फीचर बदलाव पर **100% गारंटीड तुरंत बोलकर रिएक्ट करता है**।
  - `VenomViewModel.kt` में सभी सेटिंग्स और फीचर सेवर्स (`updateSettings`, `applyVoice`, `saveGirlfriendMode`, `saveCustomInstructions`, `setAppDarkMode`, `setReadingModeEnabled`, `setWakeWordEnabled`, `setVoiceGuardianEnabled`, `toggleBargeInEnabled`, `toggleVenomRule`, `toggleEventTriggerRule`, `updateUltraBatterySaverConfig`) को सीधे इससे जोड़ा गया।
