# 伙伴本地模型

单聊和群聊共用 [Docklet d1-2B Social](https://huggingface.co/DDGRCF/Docklet-d1-2B-Social-GGUF/tree/0663af81cadc778d5933f58903172de54c3d5175)。需要 arm64 Android 设备和约 1.18 GB 的模型存储空间。

1. 在「设置 → 外观 → 伙伴本地模型」点击「后台下载」，支持断点续传。已有 `Docklet-d1-2B-Social.gguf` 时也可以导入同一文件。
2. 等待校验完成，打开「根据对话做动作」，为会话设置像素伙伴。应用不会自行下载或启用模型。

应用只接受长度为 1,181,190,816 字节、SHA-256 为 `9a9c19a7055663e6cc632e8a5ebf4544e77666a8890bfd8964ac15c3220283f1` 的文件。校验通过后清理旧文件和旧断点。

所有伙伴共用一份内存映射和一个 llama.cpp 上下文。预加载、推理和卸载在后台串行执行。手动释放、关闭或空闲 60 秒后卸载。设置里的「本机测速」使用合成消息，从构造提示开始计时，不含模型加载。

## 数据边界

- 单聊只在当前前台普通 RPC 聊天中接收本页发送的文字和对应的公开最终回复，排除标有群任务来源的消息。支持 Codex、Claude、Pi、OMP、Devin、OpenCode、Grok 和 Antigravity 的工具标识。
- 群聊中，Codex、Claude 和 Pi 各自在自己的视角里读取新问题与成员公开回复。只为配置了像素形象的成员运行模型。定向发送按收件名单分派，公开讨论保留点名对象。没有发言位置的旁听伙伴显示在最新问题下方。发送请求号和主题序号只用于本机归属核对，回执丢失时可以通过同页轮询确认已提交的问题。退出页面后不补做历史动作。
- 同一个场景里，某成员的发言在自己的输入中是 `assistant`，在其他人的输入中是 `peer`。各自的伙伴配置和最近 8 条对话独立维护。成员表变化或退出页面会清空相应窗口。不会采集终端、工具参数和输出、附件、思考、流式草稿或历史回放，不上传对话。
- 只把工具标识、当前形象编号、性格类型和工作状态作为成员字段。性格取自当前形象的养成属性。不会把昵称、简介、工作站或会话编号作为成员字段。
- 触摸、切换页面、审批和中断会撤销待展示反应。模型关闭时，伙伴仍能响应原有的手势和工作事件。

## 决策接口

`DecisionModel.evaluate(input: DecisionInput): DecisionChoice?` 接收一次成员视角，返回意图、朝向和幅度。下面是用户点名 Claude 后，Codex 看到的一段合成输入。

```json
{
  "scene": "group",
  "self": {"agent": "codex", "character": "cat", "personality": "curious", "state": "idle"},
  "peers": [{"agent": "claude", "character": "fox", "personality": "calm", "state": "working"}],
  "turns": [
    {"role": "user", "agent": "user", "text": "查到原因了吗？", "audience": ["claude"]},
    {"role": "peer", "agent": "claude", "text": "定位到一处差异了。", "audience": []}
  ]
}
```

JNI 从 GGUF 的 `docklet.questions` 读取选项，按训练顺序分别渲染两道 System One 单选题。每次请求总预算为 1,024 token，包含问题、选项和模板。超长时只删最早的完整消息，最后一句仍放不下时跳过。两道题使用同一段上下文。

| 选择题 | 语义 | 播放 |
| --- | --- | --- |
| intent | 24 个意图 | quiet 立即静默，其他 23 个意图各自对应一个已有动作 |
| expression | none，或 4 种目标与 3 档幅度的组合 | user、self、peer1、peer2，幅度为 0.35、0.60 或 1.00 |

`peer1` 和 `peer2` 按本次输入的 peers 顺序绑定实际成员。目标无效或返回 none 时不播放，不改派给别人。朝向按席位表示，幅度控制视线偏移和循环片段时长。最终由各身体自己的动作能力适配片段。不会依据关键词修改模型意图。

## 构建和复验

- 推理使用 llama.cpp b13718、JNI、CPU 4 线程，纯文本。目标为 arm64-v8a、API 26、16 KB 页对齐。
- 在 Android 子仓库使用 NDK r28c 运行 `ANDROID_NDK_HOME=/path/to/ndk/28.2.13676358 ./scripts/build-decision` 重建动态库。
- 训练子仓库的 `runs/d1-social/merged.json` 和 `jni.json` 分别保存独立服务与桌面 JNI 回放结果。更新模型时，在 `DecisionRelease.kt` 同步固定提交、文件大小和 SHA-256，再复验下载和本地导入。
