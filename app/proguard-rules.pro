# MidoNav app ProGuard rules
-keepattributes Signature, InnerClasses, EnclosingMethod
-keep class org.maplibre.** { *; }
-keep class kotlinx.serialization.** { *; }
-dontwarn org.maplibre.**
-dontwarn kotlinx.serialization.**
