package dev.ddgrcf.sidekick.motion

import kotlinx.serialization.json.Json

/** 仅加载测试资源中的公开意图定义和房间回放样例。 */
internal fun companionFixture(name: String) = Json.parseToJsonElement(
    checkNotNull(CompanionPerformance::class.java.getResourceAsStream("/docklet/companion/$name")) {
        "缺少训练测试样例 training/companion/$name"
    }.bufferedReader().use { it.readText() }
)
