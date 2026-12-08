# SpotWear ProGuard / R8 Rules
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep class com.spotwear.app.data.api.** { *; }
-keep class com.spotwear.app.data.auth.SpotifyTokenResponse { *; }
-keep class com.spotwear.app.data.auth.SpotifyTokenResponse$$serializer { *; }
-keep class com.spotwear.app.audio.LibrespotNativeBridge { *; }

-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

-dontwarn okhttp3.**
-dontwarn retrofit2.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn java.lang.invoke.StringConcatFactory
