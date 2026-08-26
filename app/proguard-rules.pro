# Proguard rules for SimpleEET2
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
