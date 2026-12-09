# Add project specific ProGuard rules here.

# Tesseract4Android & Leptonica JNI bindings
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }

# Credential Manager & Google Sign-In
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Biometric prompt
-keep class androidx.biometric.** { *; }

# ML Kit Vision (Text / Face / Barcode)
-keep class com.google.mlkit.** { *; }

# Kotlinx Serialization (including Navigation Compose @Serializable routes)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keep,includedescriptorclasses class com.egycloud.secureid.**$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

# Firebase Firestore POJO models & Secure ID models (no-arg constructors + fields)
-keepclassmembers class com.example.data.** {
    public <init>(...);
    <fields>;
    <methods>;
}
-keepclassmembers class com.egycloud.secureid.model.** {
    public <init>(...);
    <fields>;
    <methods>;
}
-keep class com.example.data.** { *; }
-keep class com.egycloud.secureid.model.** { *; }

# Room entities & DAOs
-keep class com.example.data.local.** { *; }

# Suppress harmless optional TLS/annotation warnings
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.errorprone.annotations.**
