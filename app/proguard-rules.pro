# Keep readable file names and line numbers in release crash logs
-keepattributes SourceFile,LineNumberTable

# Keep native JNI entry points for LumenScan C++ scanner engine
-keepclassmembers class shree.lumenscan.nativebridge.NativeScannerEngine {
    native <methods>;
}

# Keep OAuth, Play Services auth, OCR, Document Scanner, Subject Segmentation, and Parcelable creators under R8
-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.auth.api.identity.** { *; }
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
-keep class com.google.mlkit.vision.documentscanner.** { *; }
-keep class com.google.mlkit.vision.segmentation.** { *; }
-keep class com.google.mlkit.vision.common.** { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
