# ProGuard rules for Diagnostic

# Keep Compose
-keep class androidx.compose.** { *; }
-keep interface androidx.compose.** { *; }

# Keep Kotlin coroutines
-keep class kotlinx.coroutines.** { *; }

# Keep our classes
-keep class com.yusibov.diagnostic.** { *; }

# Keep Sensor types
-keep class android.hardware.Sensor { *; }
-keep class android.hardware.camera2.** { *; }

# Keep reflection used for PowerProfile
-keep class com.android.internal.os.PowerProfile { *; }

# Keep Parcelable
-keep class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Keep Enum values
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Don't warn about internal APIs we use via reflection
-dontwarn com.android.internal.os.PowerProfile
-dontwarn android.os.BatteryManager