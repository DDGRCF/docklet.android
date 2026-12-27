plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.wire) apply false
}

// JVM 单元测试和 Robolectric 共用一次宿主构建。APK 的 ARM64 库由 app 独立交叉编译。
val avatarDir = file("../avatar")
val avatarJni = file("app/src/main/rust")
val avatarHost = layout.buildDirectory.dir("avatar-host")
val avatarLibrary = avatarHost.map { it.file("release/${System.mapLibraryName("docklet_avatar")}") }
val avatarBackend = providers.gradleProperty("avatarBackend")
    .orElse(providers.environmentVariable("DOCKLET_AVATAR_BACKEND")).orElse("cpu")
val buildAvatarHost = tasks.register<Exec>("buildAvatarHost") {
    workingDir(avatarDir)
    val backend = avatarBackend.get()
    require(backend == "cpu" || backend == "vulkan") { "头像后端只接受 cpu 或 vulkan" }
    inputs.property("avatarBackend", backend)
    for (crate in listOf(avatarDir, avatarJni)) {
        inputs.files(fileTree(crate) {
            include("Cargo.toml", "Cargo.lock", "build.rs", "src/**", "rust-toolchain*", "guard", ".cargo/config*")
        }).withPathSensitivity(PathSensitivity.RELATIVE)
    }
    outputs.file(avatarLibrary)
    commandLine("sh", avatarDir.resolve("guard").absolutePath, "cargo", "build",
        "--manifest-path", avatarJni.resolve("Cargo.toml").absolutePath, "--lib", "--release", "--locked", "--offline",
        "--target-dir", avatarHost.get().asFile.absolutePath)
    if (backend == "vulkan") args("--features", "vulkan")
    doLast {
        check(avatarLibrary.get().asFile.isFile) { "未生成头像引擎宿主库 ${avatarLibrary.get().asFile}" }
    }
}

subprojects {
    if (path == ":app" || path == ":core:motion") {
        tasks.withType<Test>().configureEach {
            dependsOn(buildAvatarHost)
            inputs.file(avatarLibrary).withPathSensitivity(PathSensitivity.NAME_ONLY)
            systemProperty("docklet.avatar.backend", avatarBackend.get())
            systemProperty("java.library.path", avatarLibrary.get().asFile.parent)
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        javaCompiler.set(
            project.extensions.getByType(JavaToolchainService::class.java).compilerFor {
                languageVersion.set(JavaLanguageVersion.of(21))
            },
        )
    }
    tasks.withType<Test>().configureEach {
        maxParallelForks = 1
        jvmArgs(
            "-XX:ActiveProcessorCount=2",
            "-XX:ParallelGCThreads=2",
            "-XX:ConcGCThreads=1",
            "-XX:CICompilerCount=2",
        )
    }
}
