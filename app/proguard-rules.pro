# R8 rules for the release build. Room, WorkManager, Play services and Compose ship their own
# consumer rules, so only app-specific needs are listed here.

# Enum names are stored in Room and in CSV backups (kind, wallet, ...). Keep them stable.
-keepclassmembers enum app.wealthwise.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# WorkManager creates workers by class name.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep line numbers so Play Console crash reports can be de-obfuscated with mapping.txt.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Google Mobile Ads and UMP ship their own consumer R8 rules; nothing extra is needed for them.
