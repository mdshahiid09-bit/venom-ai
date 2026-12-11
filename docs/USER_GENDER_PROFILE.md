# Venom AI — User's Gender Profile & Grammar Adaptation (`v1.0.160`)

**Version:** `v1.0.160` (`versionCode = 161`)  
**Availability:** **100% FREE across all plans (`FREE`, `PRO`, `MAX`)**  
**Screen Location:** Menu Hub → **Identity & Language Studio** and Settings → **Identity & Language Studio**

---

## 1. Purpose

The **User's Gender** setting allows Venom A.I. to address the user naturally with accurate pronouns, tone, and grammatical verb agreement — especially in gendered languages such as **Hinglish, Hindi, Urdu, Punjabi, Marathi, Arabic, Spanish, and French**.

---

## 2. Supported User Gender Options

| Option | Stored Value | Grammatical & Tone Behavior |
|---|---|---|
| **Male** | `Male` | Uses masculine addressing & verbs (e.g., *"Aap kya kar rahe ho?"*, *"Samajh gaye?"*). |
| **Female** | `Female` | Uses feminine addressing & verbs (e.g., *"Aap kya kar rahi ho?"*, *"Samajh gayi?"*). |
| **Boy** | `Boy` | Uses friendly, youthful masculine addressing & verbs. |
| **Girl** | `Girl` | Uses friendly, youthful feminine addressing & verbs. |
| **Other** | `Other` | Uses respectful, gender-neutral phrasing without gendered assumptions. |

*(Legacy values `"Non-binary"` and `"Prefer not to say"` remain backward-compatible in `UserPersonalProfile.GENDER_OPTIONS`.)*

---

## 3. Architecture & Storage

- **Model:** `UserPersonalProfile.gender` (`data/model/UserPersonalProfile.kt`) and `UserGenderOption` (`data/model/IdentityLanguageModels.kt`).
- **Encrypted Storage:** Saved locally on-device via `SecurePreferences.saveUserProfile(...)` inside `EncryptedSharedPreferences`. Never uploaded to any external server.
- **Prompt Injection:** `SystemPromptEngine.kt` (`buildIdentityLanguageBehaviorSection`) injects the verified user gender into both **Gemini Live Voice** and **Text Chat** system prompts.
- **Choose & Apply Flow:** Changes take effect only when the user taps **Choose & Apply**, saving the profile and immediately refreshing any active Gemini Live Voice session.
