# Venom AI — Owner Face Lock & Intruder Guard (`v1.0.220`)

यह डॉक्यूमेंट Venom AI के **Owner Face Lock (Face Lock Owner Only)** सिस्टम की पूरी आर्किटेक्चर, सिक्योरिटी गाइड और टेस्टिंग फ्लो को रिकॉर्ड करता है।

## 1. आर्किटेक्चर और मुख्य फ़ाइलें
- **`app/src/main/java/com/venomai/free/facelock/OwnerFaceLockEngine.kt`**
  - **5-Angle Enrollment (`FacePoseStep`):** `CENTER` (Eyes Open), `LEFT`, `RIGHT`, `UP`, `DOWN`.
  - **ML Kit Face Detection (`com.google.mlkit:face-detection:16.1.7`):** ऑफलाइन, 0ms ऑन-डिवाइस फेस लैंडमार्क (आँखें, नाक, होंठ, गाल) + हेड यॉ/पिच एंगल + आई-ओपन लाइवनैस चेक।
  - **Strict Descriptor Matching (`OwnerFaceDescriptorExtractor`):** 45% नॉर्मलाइज़्ड फेशियल लैंडमार्क ज्योमेट्री (16 फ़्लोट्स) + 55% इल्यूमिनेशन-नॉर्मलाइज़्ड 8x8 फेस अपीयरेंस (64 फ़्लोट्स), **Strict Threshold `>= 78%`** + **Eyes-Open Liveness**।
  - **AES-256-GCM Encrypted Store (`OwnerFaceLockStore`):** Android Keystore `EncryptedSharedPreferences` (`Throwable`-safe ऑटो-रिकवरी + `_fallback`) में Owner Face Profile, Config और Intruder लॉग्स सेव।
  - **Silent Gallery Saver (`IntruderGallerySaver`):** बिना शटर साउंड के साफ फ्रंट-कैमरा फोटो सीधे Gallery के **`Pictures/VenomFaceGuard/`** फ़ोल्डर में सेव।
  - **Voice Announcer (`FaceGuardVoiceAnnouncer`):** अनजान व्यक्ति को तुरंत वॉर्निंग और Owner के वापस आते ही टाइम व फोटो संख्या के साथ **Owner Return Report**।
- **`app/src/main/java/com/venomai/free/facelock/OwnerFaceGuardActivity.kt`**
  - `ScreenUnlockFaceGuardReceiver` (`Intent.ACTION_USER_PRESENT` डायनामिक रिसीवर) + ट्रांसलूसेंट `OwnerFaceGuardActivity` जो ऐप ओपन, Live सेशन या स्क्रीन अनलॉक पर 2.5 सेकंड में साइलेंटली चेहरा चेक करती है (2 लगातार मिसमैच फ़्रेम के बाद ही इंट्रूडर लॉग/फोटो सेव करती है ताकि ब्लर से फॉल्स अलर्ट न हो)।
- **`app/src/main/java/com/venomai/free/ui/screens/OwnerFaceLockScreen.kt`**
  - **Menu Hub -> Owner Face Lock** में फुल डेडिकेटेड स्क्रीन: लाइव CameraX फ्रंट वीडियो प्रीव्यू, 5-एंगल ऑटो-कैप्चर प्रोग्रेस, `Live Verify Test`, सभी टॉगल कंट्रोल्स, भाषा (`Hinglish` / `Hindi` / `English`), और `Intruder Capture Log`।

## 2. सेटअप और इस्तेमाल कैसे करें
1. **Menu -> Owner Face Lock** खोलें।
2. **Enroll Owner Face** पर टैप करें और कैमरा परमिशन दें।
3. लाइव वीडियो प्रीव्यू में स्क्रीन पर दिखने वाले 5 स्टेप्स पूरे करें: **Center (आँखें खुली) -> Left -> Right -> Up -> Down** — हर पोज़ ऑटो-डिटेक्ट होकर अपने-आप सेव होगा।
4. सेव होते ही **Face Lock Owner Only** ऑटोमैटिक ON हो जाएगा।
5. **Live Verify Test** से पहले खुद का चेहरा चेक करें (`OWNER VERIFIED >= 78%`), फिर किसी दूसरे व्यक्ति का चेहरा दिखाकर देखें — तुरंत वॉर्निंग बोलेगी और उसकी फोटो **Gallery -> Pictures/VenomFaceGuard** में सेव हो जाएगी; फिर जैसे ही आप (Owner) वापस चेहरा दिखाएँगे, Venom AI तुरंत पूरी रिपोर्ट बोलकर बताएगा।

## 3. सेफ्टी और क्रैश प्रिवेंशन नियम
- सभी `EncryptedSharedPreferences` `catch (Throwable)` + `deleteSharedPreferences` + `_fallback` से प्रोटेक्टेड हैं।
- `OwnerFaceGuardActivity` में `3.5s` हार्ड सेफ्टी टाइमआउट और `cameraProvider?.unbindAll()` क्लीनअप है ताकि कैमरा कभी लॉक या हैंग न हो।
- कोई बाहरी सर्वर या क्लाउड अपलोड नहीं — Owner का फेस टेम्पलेट 100% लोकल और एन्क्रिप्टेड रहता है।
