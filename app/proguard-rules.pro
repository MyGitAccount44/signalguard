# ProGuard / R8 keep rules for TG Spam Shield

# --- Metadata & Stacktrace Debuggability ---
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- TDLib JNI & Native Model Classes ---
# libtdjni.so instantiates and accesses TdApi$* classes, fields, and Client callbacks via JNI reflection.
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**

# Keep any native method declarations across packages
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# --- Room Database, Entities, and DAOs ---
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# --- Kotlin Coroutines, DataStore & Compose ---
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
    @androidx.annotation.Keep <fields>;
}
-keep @androidx.annotation.Keep class * { *; }
-dontwarn androidx.datastore.**
-dontwarn androidx.compose.**
