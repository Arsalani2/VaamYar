# VaamYar R8 / ProGuard optimization rules

# Preserve readable stack traces for local CrashLogHelper diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room entities & generated database implementation
-keep class com.aistudio.vamyar.model.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Enums serialized by name in AppPreferences and BackupHelper JSON
-keepclassmembers enum com.aistudio.vamyar.ui.theme.AppThemeMode { *; }
-keepclassmembers enum com.aistudio.vamyar.ui.theme.ThemePreset { *; }
-keepclassmembers enum com.aistudio.vamyar.ui.components.LoanViewMode { *; }

# Keep BroadcastReceivers declared in AndroidManifest
-keep public class com.aistudio.vamyar.notification.InstallmentAlarmReceiver
-keep public class com.aistudio.vamyar.notification.BootCompletedReceiver

# Coroutines safety
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
