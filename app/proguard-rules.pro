# Proguard rules for VajraFS
-keepattributes *Annotation*
-dontwarn java.lang.management.**
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# Shizuku UserService & AIDL (GitHub flavor only)
-keep class rikka.shizuku.** { *; }
-keep class com.prabincode.vajrafs.data.shizuku.** { *; }
