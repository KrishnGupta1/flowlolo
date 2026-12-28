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

# Keep Kotlinx Serialization serializers & FlowLoLo DTOs
-keepattributes *Annotation*, InnerClasses, Signature, SourceFile, LineNumberTable
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keepclassmembers class com.flowlolo.keyboard.flowlolo.** {
    @kotlinx.serialization.Serializable <fields>;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.flowlolo.keyboard.flowlolo.**$$serializer { *; }
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.apache.commons.compress.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

-dontobfuscate
