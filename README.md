# Docklet Android

在 Docklet 主仓根目录运行 `git submodule update --init -- android avatar`，将客户端与 Rust 引擎检出到同级目录。应用模块见 [settings.gradle.kts](settings.gradle.kts)，依赖版本见[版本目录](gradle/libs.versions.toml)。

| 任务 | 入口 |
| --- | --- |
| 查连接、消息同步、会话与群聊 | [Android 设计](../docs/remote-sync-android.md) |
| 调整头像 | [Rust 引擎](../avatar/README.md) 和 [Android 适配](app/src/main/rust) |
| 安装或调试伙伴动作决策模型 | [伙伴本地模型](docs/companion-decision.md) |
| 构建、设备安装、签名和发布 | [主仓更新流程](../docs/update-workflow.md) |

从主仓根目录运行 `./scripts/check` 核对集成，运行 `./scripts/update android --build-only` 验证构建。加 `--focused` 仅做定向回归。协议以主仓 `server/proto/` 为准，通过 [同步脚本](scripts/sync-proto.sh) 更新 Android 副本。
