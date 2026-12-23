# LinguaVision AI ProGuard / R8 keep rules
-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}
