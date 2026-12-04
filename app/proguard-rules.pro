# Add project specific R8 / ProGuard rules here.

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization rules
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep class space.woodpeckersnest.conkyremote.data.model.** { *; }
-keep class kotlinx.serialization.** { *; }

# JSch SSH library rules
-keep class com.jcraft.jsch.** { *; }
-keep class com.github.mwiede.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn com.github.mwiede.jsch.**
