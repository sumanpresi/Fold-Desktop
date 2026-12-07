# FoldDesk OS ProGuard / R8 Rules
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-keep class com.folddesk.os.storage.** { *; }
-keep class com.folddesk.os.windowmanager.** { *; }
-keep class kotlinx.serialization.** { *; }
-dontwarn com.google.crypto.tink.**
