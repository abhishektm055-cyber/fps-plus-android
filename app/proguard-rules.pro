# FrameBoost R8 / ProGuard keep rules

# Keep line numbers for crash stack traces without leaking full file paths
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# ---------------------------------------------------------------------------
# Room (entities, DAOs, database implementations, SQLite queries)
# ---------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class * implements androidx.room.sqlite.SupportSQLiteQuery { *; }
-dontwarn androidx.room.paging.**

# ---------------------------------------------------------------------------
# Dagger / Hilt (entry points, components, aggregated deps, ViewModels)
# ---------------------------------------------------------------------------
-keep class dagger.hilt.** { *; }
-keep class hilt_aggregated_deps.** { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * {
    @javax.inject.Inject <init>(...);
    @javax.inject.Inject <fields>;
    @javax.inject.Inject <methods>;
}
-keepnames class com.frameboost.app.**_HiltModules*
-keep class com.frameboost.app.**_Factory { *; }
-keep class com.frameboost.app.**_MembersInjector { *; }

# ---------------------------------------------------------------------------
# Shizuku 13.1.5 (Provider, Binder wrappers, AIDL stubs, UserService reflection)
# ---------------------------------------------------------------------------
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.server.** { *; }
-keep class * implements android.os.IInterface { *; }
-keepclassmembers class * extends android.os.Binder {
    public static ** asInterface(android.os.IBinder);
}
# Preserve FrameBoost Shizuku UserService / AIDL implementations instantiated via reflection
-keep class com.frameboost.app.shizuku.** { *; }
-keep class com.frameboost.app.**UserService* {
    public <init>(...);
    *;
}

# ---------------------------------------------------------------------------
# Kotlin Coroutines
# ---------------------------------------------------------------------------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.flow.**
