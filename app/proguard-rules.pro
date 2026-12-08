# Keep native JNI entry points for LumenScan C++ scanner engine
-keepclassmembers class com.lumenscan.app.nativebridge.NativeScannerEngine {
    native <methods>;
}

# Keep OAuth, Play Services auth, OCR text recognition, and Parcelable creators under R8
-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.auth.api.identity.** { *; }
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
