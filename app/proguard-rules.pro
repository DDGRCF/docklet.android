# Keep Kotlin serialization metadata & generated serializers
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod

-keep interface dev.ddgrcf.sidekick.motion.AvatarBackend { *; }
-keep class dev.ddgrcf.sidekick.motion.AndroidAvatar { *; }

# libdocklet_avatar.so exports the JNI entry point by class and method name.
-keep class dev.ddgrcf.sidekick.motion.NativeAvatar {
    native *** bind(...);
    native *** draw(...);
    native *** stage(...);
    native *** solve(...);
}

-keep @kotlinx.serialization.Serializable class dev.ddgrcf.sidekick.**
-keepclassmembers @kotlinx.serialization.Serializable class dev.ddgrcf.sidekick.** {
    static final *;
}
-keepclassmembers class dev.ddgrcf.sidekick.** {
    @kotlinx.serialization.SerialName *;
}
-keepclassmembers class dev.ddgrcf.sidekick.**$Companion {
    public kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.ddgrcf.sidekick.**$*$serializer { *; }

# Keep Wire generated Protobuf messages & adapters
-keep class * extends com.squareup.wire.Message {
    public static final com.squareup.wire.ProtoAdapter ADAPTER;
}
-keep class dev.ddgrcf.sidekick.core.protocol.** { *; }

# Keep Room 3 Database & generated _Impl classes
-keep class * extends androidx.room3.RoomDatabase {
    <init>();
}
-keep class dev.ddgrcf.sidekick.core.store.**_Impl {
    <init>(...);
}

# Keep WorkManager workers instantiated via reflection
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Harmless optional JVM / third-party class references pulled by Tink, BouncyCastle, and OkHttp
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.bouncycastle.pqc.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.Unsafe
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement

# LiteRT-LM uses FindClass and GetMethodID for inputs, sampling and exceptions.
# Keeping only native declarations leaves these Kotlin getters unreferenced in R8.
-keep class com.google.ai.edge.litertlm.** { *; }

# The optional native video split resolves WebRTC classes and callbacks through JNI.
-keep class org.webrtc.** { *; }
# libjingle calls these entry points by name during JNI initialization.
-keep class org.jni_zero.JniZero {
    private static java.lang.Object[] init();
    private static void crashIfMultiplexingMisaligned(long, long);
}
