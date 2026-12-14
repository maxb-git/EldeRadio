# Keep Kotlinx Serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.elderadio.app.**$$serializer { *; }
-keepclassmembers class com.elderadio.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.elderadio.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
