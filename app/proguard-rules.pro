# Keep native methods
-keepclassmembers class * {
    native <methods>;
}

# Keep classes accessed via JNI in BinaryDictionary / JniUtils
-keep class com.flowlolo.keyboard.latin.dictionary.Dictionary
-keep class com.flowlolo.keyboard.latin.NgramContext
-keep class com.flowlolo.keyboard.latin.makedict.ProbabilityInfo
-keep class com.android.inputmethod.latin.utils.WordInputEventForPersonalization { *; }
-keep class com.android.inputmethod.latin.BinaryDictionary { *; }

# Keep Sherpa-ONNX & Piper-Phonemize JNI data classes and bridges
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.github.csukuangfj.piper.phonemize.** { *; }

# Keep Kotlinx Serialization serializers & DTOs across ALL app packages
-keepattributes *Annotation*, InnerClasses, Signature, SourceFile, LineNumberTable, Exceptions
-keep,allowobfuscation,allowshrinking class kotlinx.serialization.KSerializer
-keep class kotlinx.serialization.** { *; }

-if @kotlinx.serialization.Serializable class com.flowlolo.keyboard.**
-keep class <1> { *; }
-if @kotlinx.serialization.Serializable class com.flowlolo.keyboard.**
-keep class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class com.flowlolo.keyboard.**
-keep,includedescriptorclasses class <1>$$serializer { *; }

-keepclassmembers enum com.flowlolo.keyboard.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static ** getEntries();
}

# Keep Security Crypto / Tink / DataStore / WorkManager / Lifecycle
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-keep class androidx.datastore.** { *; }
-keep class * extends androidx.datastore.core.Serializer { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.work.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.savedstate.** { *; }

# Keep critical IME / Compose / AppUpgrade / Model / Voice runtime classes
-keep class com.flowlolo.keyboard.flowlolo.** { *; }
-keep class com.flowlolo.keyboard.latin.AppUpgrade** { *; }
-keep class com.flowlolo.keyboard.latin.App { *; }
-keep class com.flowlolo.keyboard.latin.LatinIME { *; }
-keep class com.flowlolo.keyboard.keyboard.** { *; }
-keep class com.android.inputmethod.latin.** { *; }

# Suppress optional reflection warnings from OkHttp / Conscrypt / Tink / Annotations
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.apache.commons.compress.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**
-dontwarn javax.annotation.**

-dontobfuscate
