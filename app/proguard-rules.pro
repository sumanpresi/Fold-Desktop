# FoldDesk OS ProGuard / R8 Rules
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-keep class com.folddesk.os.storage.** { *; }
-keep class com.folddesk.os.windowmanager.** { *; }
-keep class kotlinx.serialization.** { *; }
-dontwarn com.google.crypto.tink.**
# Shizuku starts the eject helper by class name in its own process
-keep class com.folddesk.os.androidintegration.eject.EjectService { *; }
# Eject without Shizuku: LibADB loads Conscrypt by name; BouncyCastle/Conscrypt reference optional classes
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.conscrypt.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.naming.**
