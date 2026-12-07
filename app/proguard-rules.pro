# Strip verbose/debug/info logging in release builds so internal traces never ship to users.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Preserve runtime annotations and generics for Firebase / Firestore deserialization
-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault

# Preserve @Keep annotated classes and members
-keep @androidx.annotation.Keep class * { *; }

# Preserve Firestore / RTDB / domain data model classes and members
-keep class com.example.data.model.** { *; }

# Preserve Credential Manager & Google Identity classes
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**

# Preserve native WebRTC JNI bindings and callbacks in release builds
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Preserve BuildConfig runtime fields in minified release builds
-keep class com.example.BuildConfig { *; }
