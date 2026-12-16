# Venom AI: Safe Update Rules

Tum is existing, working app par kaam kar rahe ho. Sabse pehla niyam: **jo chal raha hai wo tootna nahi chahiye.** Har task se pehle ye file padho.

## 0. Pehli baar (ek hi baar karna hai)
- Poora project padho aur `docs/TOOLS.md` banao: har tool ka naam, uski files, permissions, free/paid, aur test kaise karna hai.
- Har existing tool ke liye jitna ho sake automated test likho (tool registered hai, sahi command par sahi tool chalta hai, paid lock kaam karta hai).
- GitHub Actions workflow mein APK build se pehle tests chalao. Test fail to build fail.
- Is step mein kisi tool ka behaviour mat badlo.

## 1. Code shuru karne se pehle
- `git status` check karo, sab commit karo, aur tag lagao: `stable-<version>`.
- Naye branch par kaam karo: `feature/<tool-name>`. `main` par seedha nahi.
- `docs/TOOLS.md` padho.
- Plan batao: kaunsi nayi files banengi, kaunsi purani files badlengi aur kyun. Meri "OK" ka wait karo.

## 2. Code likhte waqt
- Ek baar mein sirf **ek tool**.
- Naya tool apne alag package/folder mein banao.
- Purani files mein sirf zaroori registration lines add karo (tool registry, navigation, settings, manifest).
- Purana code refactor, rename, delete ya "clean up" mat karo.
- Dependencies, Gradle/Kotlin versions aur package name bina poochhe mat badlo.
- Database badle to migration likho. User ka data kabhi delete nahi hona chahiye. Destructive migration mana hai.
- Naye tool ka naam, description aur voice trigger kisi purane tool se takrana nahi chahiye.
- Permissions, mic, wake word, overlay, background service, API keys aur subscription lock: inko chhedne se pehle poochho.
- Koi fake, dummy ya "coming soon" implementation nahi.

## 3. Code ke baad
- Saare tests chalao (sirf naye nahi).
- Debug aur release dono build GitHub Actions par pass hone chahiye.
- `git diff --stat` dikhao. Plan se bahar koi file badli ho to wapas karo.
- Test ko pass karane ke liye purane test ko delete ya kamzor mat karo.
- `docs/TOOLS.md` update karo aur `docs/CHANGELOG.md` mein entry likho.

## 4. Final report
- Kya add hua, kaunsi purani files badli.
- Kya test hua, aur kya phone par manually test karna baaki hai.
- Jo verify nahi hua use "working" mat bolo, saaf likho "not verified".

## 5. Agar kuch toot jaye
- Pehle wajah dhoondo, andaze se code mat badlo.
- Do koshish mein fix na ho to ruk jao, mujhe batao, aur last stable tag par wapas jaane ka option do.
- `main` mein merge sirf tab jab main phone par test karke "merge karo" bolu.
