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
