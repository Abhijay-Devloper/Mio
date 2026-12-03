# Strip verbose/debug/info logging in release builds so internal traces never ship to users.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Preserve Firestore data model classes annotated with @Keep
-keepclassmembers class com.example.data.model.** {
    *;
}

# Preserve native WebRTC JNI bindings and callbacks in release builds
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Preserve BuildConfig runtime fields in minified release builds
-keepclassmembers class com.example.BuildConfig {
    *;
}
