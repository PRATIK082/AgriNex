# AgriNex Soil Analyser — release rules
#
# kotlinx.serialization emits generated serializers that are referenced through
# the companion serializer() function. Keep them and their annotations.

-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations
-keepclassmembers class **$$serializer {
    *;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.agrinex.soil.core.protocol.**$$serializer { *; }
-keepclassmembers class com.agrinex.soil.core.protocol.** {
    *** Companion;
}
-keepclasseswithmembers class com.agrinex.soil.core.protocol.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Room generated implementations
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**

# Keep line numbers for honest crash diagnosis; no secrets are logged.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
