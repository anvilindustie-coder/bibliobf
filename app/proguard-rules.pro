# ProGuard & R8 Configuration for Release Builds (AAB / APK)
# Optimized for Google Play DEX shrinking, optimization, and obfuscation thresholds (>= 25%).
# Libraries (Firebase, GMS, ML Kit, Room, WorkManager, Coroutines, OkHttp, Coil, Compose)
# already bundle their own consumer-rules.pro inside their AAR/JAR artifacts.

# --- Preserve Stack Traces & Essential Kotlin/Generic Metadata ---
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*
-renamesourcefileattribute SourceFile

# --- BuildConfig fields accessed via reflection in SupabaseService ---
-keepclassmembers class com.example.BuildConfig {
    public static final java.lang.String SUPABASE_URL;
    public static final java.lang.String SUPABASE_ANON_KEY;
}

# --- App Entry Points (Manifest Components) ---
-keep class com.example.MainActivity { *; }
-keep class com.example.util.BootCompletedReceiver { *; }
-keep class com.example.util.ScheduledNotificationReceiver { *; }

# --- Room Database Generated Implementation Constructor ---
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>();
}
-dontwarn androidx.room.paging.**

# --- WorkManager Workers ---
-keepclassmembers class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keepclassmembers class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# --- Kotlin Coroutines ---
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.coroutines.Dispatchers {
    public static <fields>;
}

# --- Firebase & Firestore ---
-dontwarn com.google.firebase.**
-keep class com.google.firebase.** { *; }
-keep class com.example.data.firebase.** { *; }
-keep class com.example.data.model.** { *; }

# --- OkHttp & JSON Networking ---
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class org.json.** { *; }

# --- Targeted Don't-Warn Directives for Optional Platform/Annotation Symbols ---
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
