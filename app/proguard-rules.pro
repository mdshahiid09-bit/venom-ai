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
