# ML Kit
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Keep model classes used via reflection by ML Kit
-keep class com.google.android.gms.internal.mlkit_vision_text** { *; }
