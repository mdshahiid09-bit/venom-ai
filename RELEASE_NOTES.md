## What's New in Venom AI v1.0.45

### Personalization Expansion — Part 4: Personal Information & User Profile Memory
- **Dedicated Personal Information Screen (`PersonalInfoScreen.kt`):** Optional local profile for Name, Nickname, Gender, Date of Birth (`YYYY-MM-DD`), Religion (`Muslim`, `Hindu`, `Sikh`, `Christian`), Occupation, and Additional Info (500-char limit), with Save, Edit, per-field Clear, and Clear All confirmation.
- **Dynamic Age & Honest Recall (`UserPersonalProfile.kt` + `SystemPromptEngine.kt`):** Age is always calculated dynamically from DOB (never stored stale); missing or deleted fields are immediately excluded from AI context so Venom AI never guesses; religion and language settings remain strictly independent.
- **Encrypted Local Privacy (`SecurePreferences.kt`):** Stored exclusively in `EncryptedSharedPreferences` on-device (zero Firebase, zero profile values in logs).
- **Automated Tests:** Added `UserPersonalProfileTest` (5 JUnit tests — **24 total automated tests** in CI).
