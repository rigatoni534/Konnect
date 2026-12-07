-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.konnect.app.** { *** Companion; }
-keepclasseswithmembers class com.konnect.app.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.konnect.app.**$$serializer { *; }

# Wireless ADB (libadb-android + native SPAKE2 pairing): JNI and reflection need original names.
-keep class io.github.muntashirakon.** { *; }
-dontwarn io.github.muntashirakon.**
# BouncyCastle (ADB key/certificate generation) looks up its algorithms by name.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
# Glance widget callbacks are instantiated by class name.
-keep class * extends androidx.glance.appwidget.action.ActionCallback { <init>(); }
