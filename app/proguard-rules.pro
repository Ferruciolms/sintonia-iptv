# Keep annotations, signatures, and inner classes needed by Retrofit, Room, Hilt, and Serialization
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization (remote DTOs + LAN sync protocol DTOs)
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sintonia.iptv.data.remote.**$$serializer { *; }
-keepclassmembers class com.sintonia.iptv.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class com.sintonia.iptv.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sintonia.iptv.sync.lan.**$$serializer { *; }
-keepclassmembers class com.sintonia.iptv.sync.lan.** {
    *** Companion;
}
-keepclasseswithmembers class com.sintonia.iptv.sync.lan.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Retrofit service interfaces
-keep,allowobfuscation,allowshrinking interface com.sintonia.iptv.data.remote.** { *; }

# Room entities and database classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep class com.sintonia.iptv.data.local.** { *; }

# WorkManager & Hilt assisted workers
-keep class * extends androidx.work.CoroutineWorker { *; }

# Keep Media3 / OkHttp optional platform refs quiet
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
