plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    implementation(project(":core:stack"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

// 仅测试及导出工具直接编译应用的 JVM 适配层和服务声明。
sourceSets.named("test") {
    kotlin.srcDir(rootProject.file("app/src/main/kotlin/dev/ddgrcf/sidekick/motion"))
    resources.srcDir(rootProject.file("app/src/main/resources"))
}

// 仅加入两份公开测试样例，既不依赖测试进程工作目录，也不打包训练目录的其他内容。
tasks.named<Copy>("processTestResources") {
    from(rootProject.file("../training/companion")) {
        include("questions.json", "room-replay.json")
        into("docklet/companion")
    }
}

tasks.named<Test>("test") {
    // Gradle 测试进程的 java.class.path 只包含 worker，子进程还要能发现应用的服务提供者。
    val runtime = classpath
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Ddocklet.avatar.testClasspath=${runtime.asPath}")
    })
}

// 图鉴和基准工具只在宿主 JVM 上执行，与单元测试使用同一份 Rust 库。
val hostLibrary = rootProject.layout.buildDirectory.dir("avatar-host/release").get().asFile
val toolClasspath = sourceSets["test"].runtimeClasspath
val toolLauncher = javaToolchains.launcherFor(java.toolchain)
val toolOutput = layout.buildDirectory.get().asFile
val avatarLabels = rootProject.file("app/src/main/res/values-zh/agent_avatar_strings.xml")
for ((taskName, entry) in mapOf(
    "avatarBenchmark" to "AvatarBenchmark",
    "motionBenchmark" to "MotionBenchmark",
    "benchmark" to "BenchmarkKt",
    "petPreview" to "PetPreview",
    "preview" to "PreviewKt",
)) {
    tasks.register<JavaExec>(taskName) {
        group = "verification"
        dependsOn(":buildAvatarHost", "testClasses")
        javaLauncher.set(toolLauncher)
        classpath = toolClasspath
        mainClass.set("dev.ddgrcf.sidekick.motion.tools.$entry")
        systemProperty("java.library.path", hostLibrary.absolutePath)
        systemProperty("java.awt.headless", "true")
        when (taskName) {
            "avatarBenchmark" -> {
                args(toolOutput.resolve("avatar-benchmark.csv"))
                maxHeapSize = "256m"
            }
            "petPreview" -> args(toolOutput, avatarLabels)
            "preview" -> args(toolOutput.resolve("avatars.png"))
            else -> Unit
        }
    }
}
