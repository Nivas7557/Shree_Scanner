# Keep native JNI entry points for LumenScan C++ scanner engine
-keepclassmembers class com.lumenscan.app.nativebridge.NativeScannerEngine {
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
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn com.googlecode.tesseract.android.**
-dontwarn com.googlecode.leptonica.android.**
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
