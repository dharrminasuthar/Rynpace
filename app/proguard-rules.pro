# Rynpace R8 / ProGuard keep rules

# Preserve readable stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Retrofit service interfaces & annotations
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keep,allowobfuscation,allowshrinking interface app.rynpace.github.data.network.OpenFoodFactsApi
-keepclassmembers,allowshrinking,allowobfuscation interface app.rynpace.github.data.network.OpenFoodFactsApi {
    <methods>;
}

# Moshi KSP-generated JsonAdapters, reflective @FromJson/@ToJson adapters, and DTOs
-keep class app.rynpace.github.data.network.*JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-keepclassmembers class app.rynpace.github.data.network.LenientNullableDoubleAdapter {
    @com.squareup.moshi.FromJson *;
    @com.squareup.moshi.ToJson *;
}
-keepclassmembers class app.rynpace.github.data.network.LenientNullableIntAdapter {
    @com.squareup.moshi.FromJson *;
    @com.squareup.moshi.ToJson *;
}
-keepclassmembers class app.rynpace.github.data.network.OpenFoodFacts* {
    <fields>;
    <init>(...);
}

# Room Database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class app.rynpace.github.data.local.** { *; }
-keep @androidx.room.Dao interface app.rynpace.github.data.local.** { *; }

# Android Manifest entry points
-keep public class app.rynpace.github.MainActivity { *; }
-keep public class app.rynpace.github.widget.CoreMetricWidgetProvider { *; }
-keep public class app.rynpace.github.data.platform.CoreMetricReminderReceiver { *; }
-keep public class app.rynpace.github.data.platform.CoreMetricBootReceiver { *; }
-keep public class app.rynpace.github.data.ai.CoreMetricBridgeService { *; }

# ML Kit Barcode Scanning & Barhopper JNI / Protobuf models
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.barhopper.** { *; }
-keep class com.google.photos.vision.barhopper.** { *; }
-keep class com.google.barhopper.deeplearning.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_barcode_bundled.** { *; }

# CameraX Camera2 / CameraPipe providers
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider { *; }

