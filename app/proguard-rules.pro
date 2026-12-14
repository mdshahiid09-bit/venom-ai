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

# Universal Venom AI Kotlinx Serialization & Security / Contacts / Auth / Backup / Edge R8 Rules (v1.0.209)
-keep,includedescriptorclasses class com.venomai.free.**$$serializer { *; }
-keepclassmembers class com.venomai.free.** {
    *** Companion;
}
-keepclasseswithmembers class com.venomai.free.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.venomai.free.security.** { *; }
-keep class com.venomai.free.data.contacts.** { *; }
-keep class com.venomai.free.auth.** { *; }
-keep class com.venomai.free.data.backup.** { *; }
-keep class com.venomai.free.overlay.edge.** { *; }

# ONNX Runtime Android (Voice Guardian v1.0.166+) & ScheduledStoryWorker (v1.0.167)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class com.venomai.free.comms.ScheduledStoryWorker { *; }
