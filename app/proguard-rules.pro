# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Preserve stack trace line numbers (de-obfuscated via mapping.txt in Play Console)
-keepattributes SourceFile,LineNumberTable

# Fix R8 Full Mode (AGP 9+) stripping WorkDatabase_Impl.<init>() and members
# brought in transitively by WorkManager 2.10.1 -> room-runtime 2.6.1
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.WorkDatabase* {
    public <init>(...);
}

# Keep WorkManager workers & suspend entrypoints from dead-code elimination
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.worker.HealthCheckWorker { *; }

# Keep AndroidX Startup initializers instantiated reflectively by InitializationProvider
-keep class * implements androidx.startup.Initializer {
    public <init>();
    public *;
}

# Keep ViewModel constructors used by ViewModelProvider reflection
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
