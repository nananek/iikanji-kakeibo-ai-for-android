# kotlinx.serialization: 生成 serializer を R8 に消されないようにする
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class work.chromoly.kakeibo.ai.core.** {
    *** Companion;
}
-keepclasseswithmembers class work.chromoly.kakeibo.ai.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class work.chromoly.kakeibo.ai.core.**$$serializer { *; }
