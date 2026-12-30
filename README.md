# Docklet Android

在 Docklet 主仓根目录运行 `git submodule update --init -- android avatar`，将客户端与 Rust 引擎检出到同级目录。应用模块见 [settings.gradle.kts](settings.gradle.kts)，依赖版本见[版本目录](gradle/libs.versions.toml)。

| 任务 | 入口 |
| --- | --- |
| 查连接、消息同步、会话与群聊 | [Android 设计](../docs/remote-sync-android.md) |
| 调整头像 | [Rust 引擎](../avatar/README.md) 和 [Android 适配](app/src/main/rust) |
| 安装或调试伙伴动作决策模型 | [伙伴本地模型](docs/companion-decision.md) |
| 构建、设备安装、签名和发布 | [主仓更新流程](../docs/update-workflow.md) |

从主仓根目录运行 `./scripts/check` 核对集成，运行 `./scripts/update android --build-only` 验证构建。加 `--focused` 仅做定向回归。协议以主仓 `server/proto/` 为准，通过 [同步脚本](scripts/sync-proto.sh) 更新 Android 副本。

## 目录与职责

模块清单以 [settings.gradle.kts](settings.gradle.kts) 为准。先根据修改目的选择模块，再进入对应的 `src/main`。模块内部的测试放在同模块 `src/test`。

| 目录 | 负责什么 | 从哪里开始读 |
| --- | --- | --- |
| [app/](app/) | Android 入口、依赖注入、导航、单聊和系统集成，组装各模块 | `DockletApp.kt`、`MainActivity.kt` |
| [feature/groups/](feature/groups/) | 群聊、成员、角色、邀请、提及、附件和回复进度 | `AgentGroups.kt`、`GroupChat.kt` |
| [core/protocol/](core/protocol/) | 协议类型、帧编解码、分块和 RPC 请求响应 | `FrameCodec.kt`、`RpcClient.kt` |
| [core/noise/](core/noise/) | Noise 握手与加密会话 | `NoiseHandshake.kt`、`NoiseSession.kt` |
| [core/relay/](core/relay/) | Relay 连接、收发顺序、入站帧和令牌管理 | `RelaySocketManager.kt`、`IncomingFrames.kt` |
| [core/store/](core/store/) | Room 数据库、实体、DAO 和本机密钥存取 | `DockletDatabase.kt`、`SecretStore.kt` |
| [core/ansi/](core/ansi/) | 终端 ANSI 文本与样式解析 | `AnsiParser.kt` |
| [core/motion/](core/motion/) | 伙伴造型、场景、动作播放和渲染接口 | `AvatarPlayer.kt`、`AvatarBackend.kt` |
| [core/stack/](core/stack/) | 将切片和表面数据编译成伙伴渲染用的网格 | `StackMesh.kt`、`SurfaceCompiler.kt` |
| [proto/](proto/) | Android 使用的协议副本 | 修改主仓 `server/proto/docklet/v1/remote.proto` 后运行 `./scripts/sync-proto.sh` |
| [scripts/](scripts/) | Android 专用工具，包括协议同步、引擎分包和 JNI 检查 | `sync-proto.sh`、`engine-pack.py` |
| [gradle/](gradle/) | Gradle Wrapper 配置和依赖版本 | `libs.versions.toml` |

**依赖方向**　`app` 负责组装。群聊只依赖 `core:protocol`，由 App 的 `WorkstationGroups.kt` 接入工作站能力。群聊页面不调用单聊 ViewModel 或终端。基础模块不反向引用 `app`。伙伴渲染由 `core:motion` 使用 `core:stack`。

### 应用内部

以下目录相对于 [app/src/main/kotlin/dev/ddgrcf/docklet/](app/src/main/kotlin/dev/ddgrcf/docklet/)。

| 目录 | 职责和边界 |
| --- | --- |
| `di/`、`nav/` | Hilt 依赖装配、页面路由、外部 Intent 与升级交接。页面跳转从 `DockletNavHost.kt` 追踪。 |
| `data/` | 会话订阅、历史分页、本地缓存、媒体和网页隧道。数据层不引用 Compose、页面或 ViewModel。 |
| `vm/` | 按页面管理状态和任务生命周期。会话通过 `SessionViewModel.kt` 协调，媒体下载由 `MediaController.kt` 管理。 |
| `vm/session/` | 消息写入、流式更新、订阅游标、首条输出和交互请求。通过参数接收所需能力，避免依赖整个 ViewModel。 |
| `ui/`、`ui/theme/` | Compose 页面、可复用组件、主题与交互。键盘焦点、滚动和弹层可见性属于界面状态。 |
| `ui/runtime/` | Agent 设置、思考强度、用量、审批、提问和工作区上下文。组件接收展示状态，通过回调上报操作。 |
| `service/` | 中继前台服务、消息通知、通知操作与推送接收。 |
| `decision/`、`motion/` | 本地伙伴决策模型及其资源管理、Android 侧原生头像适配。JNI 实现在 [app/src/main/rust/](app/src/main/rust/)。 |
| `i18n/`、`util/` | 文案与复数资源访问、聊天链路追踪。文案资源位于 `app/src/main/res/`。 |

### 常见改动从哪里入手

- **进入会话与加载历史**　`ui/SessionScreen.kt` 绑定页面，`vm/SessionViewModel.kt` 管理订阅。`vm/HistorySync.kt` 决定进入时如何同步，`data/HistorySync.kt` 执行分页。滚动定位看 `ui/ChatHistoryScroll.kt`。
- **消息与附件**　`ChatTimeline.kt` 展示消息，`ChatComposer.kt` 处理输入。时间线和预览通过 `MediaDownloadsUi` 读取同一份下载状态，实际下载与缓存分别由 `MediaController` 和 `MediaRepository` 负责。
- **审批和提问**　请求状态看 `vm/session/RuntimeRequests.kt`。界面看 `ui/runtime/ApprovalCard.kt` 和 `UserInputCard.kt`。倒计时和共用按钮在 `RequestCardComponents.kt`。
- **模型、额度和工程**　设置入口在 `ui/runtime/SessionSettingsSheet.kt`，思考强度、用量和工作区分别在 `ThinkingEffort.kt`、`SessionUsage.kt` 和 `WorkspaceContextSheet.kt`。

### 验证与构建文件

App 测试在 [app/src/test/](app/src/test/)。`kotlin/` 包含单元测试与 Compose 界面测试，`robolectric/` 放测试环境配置。修改会话入口可先看 `ChatEntryTest`，审批、提问与附件交互可看 `AppUiTest` 和 `RuntimeRequestsTest`。

正式版和实验版的资源分别在 `app/src/official/` 与 `app/src/lab/`。移动启动路径上的 Kotlin 文件时，同步核对 [baseline-prof.txt](app/src/main/baseline-prof.txt) 中的类路径。各模块的 `build/` 是生成目录，源码和手写资源放在 `src/` 下。
