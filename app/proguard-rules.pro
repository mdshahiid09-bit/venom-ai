# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.venomai.free.data.model.**$$serializer { *; }
-keepclassmembers class com.venomai.free.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.venomai.free.data.remote.**$$serializer { *; }
-keepclassmembers class com.venomai.free.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Google Tink / EncryptedSharedPreferences R8 rules
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Vosk Offline Wake Word & JNA native bindings (prevents Release UnsatisfiedLinkError)
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-dontwarn com.sun.jna.**
-dontwarn org.vosk.**

# Voice Overlay & Screen Edge Serialization + JNA AWT guard
-keep,includedescriptorclasses class com.venomai.free.overlay.data.**$$serializer { *; }
-keepclassmembers class com.venomai.free.overlay.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.overlay.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn java.awt.**

# Task Agent & Hidden Terminal Serialization (v1.0.143)
-keep,includedescriptorclasses class com.venomai.free.taskagent.**$$serializer { *; }
-keepclassmembers class com.venomai.free.taskagent.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.taskagent.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.venomai.free.terminal.**$$serializer { *; }
-keepclassmembers class com.venomai.free.terminal.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.terminal.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Image Generate Studio Serialization (v1.0.143)
-keep,includedescriptorclasses class com.venomai.free.imagegen.**$$serializer { *; }
-keepclassmembers class com.venomai.free.imagegen.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.imagegen.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Transcript Chat Model Config Serialization (v1.0.144)
-keep,includedescriptorclasses class com.venomai.free.data.chat.**$$serializer { *; }
-keepclassmembers class com.venomai.free.data.chat.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.data.chat.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ONNX Runtime Android (Voice Guardian v1.0.166+) & ScheduledStoryWorker (v1.0.167)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class com.venomai.free.comms.ScheduledStoryWorker { *; }

# Phase 1 & 2 models & crash-safe serialization keep rules (v1.0.208)
-keep class com.venomai.free.data.model.** { *; }
-keep class com.venomai.free.whatsapp.** { *; }
-keep class com.venomai.free.security.** { *; }
-keep class com.venomai.free.taskagent.** { *; }
-keep class com.venomai.free.terminal.** { *; }

# Full Release APK crash-prevention keep rules (v1.0.209)
-keep class com.venomai.free.modes.** { *; }
-keep class com.venomai.free.rules.** { *; }
-keep class com.venomai.free.media.** { *; }
-keep class com.venomai.free.comms.** { *; }
-keep class com.venomai.free.applock.** { *; }
-keep class com.venomai.free.auth.** { *; }
-keep class com.venomai.free.secret.** { *; }
-keep class com.venomai.free.triggers.** { *; }
-keep class com.venomai.free.voiceguardian.** { *; }
-keep class com.venomai.free.data.contacts.** { *; }
-keep class com.venomai.free.data.chat.** { *; }
-keep class com.venomai.free.imagegen.** { *; }
-keep class com.venomai.free.brain.** { *; }
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-keep class com.venomai.free.service.** { *; }

# Advance Venom Brain Serialization (v1.0.323)
-keep,includedescriptorclasses class com.venomai.free.brain.advance.**$$serializer { *; }
-keepclassmembers class com.venomai.free.brain.advance.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.brain.advance.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Venom Skills Studio Serialization (v1.0.325)
-keep,includedescriptorclasses class com.venomai.free.skills.**$$serializer { *; }
-keepclassmembers class com.venomai.free.skills.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.skills.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Admin GitHub Ops Serialization (v1.0.329)
-keep,includedescriptorclasses class com.venomai.free.githubops.**$$serializer { *; }
-keepclassmembers class com.venomai.free.githubops.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.githubops.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Missing @Serializable package keep rules hardening (v1.0.336)
-keep,includedescriptorclasses class com.venomai.free.callerid.**$$serializer { *; }
-keepclassmembers class com.venomai.free.callerid.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.callerid.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.data.backup.**$$serializer { *; }
-keepclassmembers class com.venomai.free.data.backup.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.data.backup.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.facelock.**$$serializer { *; }
-keepclassmembers class com.venomai.free.facelock.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.facelock.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.keyboard.**$$serializer { *; }
-keepclassmembers class com.venomai.free.keyboard.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.keyboard.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.mood.**$$serializer { *; }
-keepclassmembers class com.venomai.free.mood.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.mood.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.overlay.edge.**$$serializer { *; }
-keepclassmembers class com.venomai.free.overlay.edge.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.overlay.edge.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.telegram.**$$serializer { *; }
-keepclassmembers class com.venomai.free.telegram.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.telegram.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.ui.chat.**$$serializer { *; }
-keepclassmembers class com.venomai.free.ui.chat.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.ui.chat.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.venomai.free.youtube.**$$serializer { *; }
-keepclassmembers class com.venomai.free.youtube.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.youtube.** { kotlinx.serialization.KSerializer serializer(...); }

# Voice Macros Studio Serialization (v1.0.339)
-keep,includedescriptorclasses class com.venomai.free.macros.**$$serializer { *; }
-keepclassmembers class com.venomai.free.macros.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.macros.** { kotlinx.serialization.KSerializer serializer(...); }

# Venom Notes Studio Serialization (v1.0.331)
-keep,includedescriptorclasses class com.venomai.free.notes.**$$serializer { *; }
-keepclassmembers class com.venomai.free.notes.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.notes.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# JARVIS Holographic HUD Serialization (v1.0.359)
-keep,includedescriptorclasses class com.venomai.free.jarvishud.**$$serializer { *; }
-keepclassmembers class com.venomai.free.jarvishud.** { *** Companion; }
-keepclasseswithmembers class com.venomai.free.jarvishud.** { kotlinx.serialization.KSerializer serializer(...); }
