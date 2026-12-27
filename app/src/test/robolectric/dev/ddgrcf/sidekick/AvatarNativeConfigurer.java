package dev.ddgrcf.sidekick;

import org.robolectric.config.AndroidConfigurer;
import org.robolectric.internal.bytecode.InstrumentationConfiguration;
import org.robolectric.internal.bytecode.Interceptors;
import org.robolectric.internal.bytecode.ShadowProviders;

/** 同一 JVM 中原生库只能归属一个类加载器。仅让 JNI 入口由父加载器持有。 */
public final class AvatarNativeConfigurer extends AndroidConfigurer {
    public AvatarNativeConfigurer(ShadowProviders shadows) {
        super(shadows);
    }

    @Override
    public void configure(InstrumentationConfiguration.Builder configuration, Interceptors interceptors) {
        super.configure(configuration, interceptors);
        configuration.doNotAcquireClass("dev.ddgrcf.sidekick.motion.NativeAvatar");
    }
}
