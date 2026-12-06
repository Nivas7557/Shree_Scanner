-keepclassmembers class com.lumenscan.app.nativebridge.NativeScannerEngine {
    native <methods>;
}
-dontwarn com.google.android.gms.**
-keep class com.google.android.gms.auth.api.identity.** { *; }
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
