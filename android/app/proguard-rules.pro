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

# Keep PDFBox-Android encryption handlers and BouncyCastle CMS/PKCS#7 signature verification classes under R8
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.naming.**
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.cms.** { *; }
-keep class org.bouncycastle.cert.** { *; }

