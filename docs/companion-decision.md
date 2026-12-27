# 伙伴本地模型

单聊和群聊共用 [Docklet Social](https://huggingface.co/DDGRCF/Docklet-Social-LiteRT-LM) 的 `social.litertlm`，约 5.1 MB。应用不自动下载或启用。

1. 在「设置 → 外观 → 伙伴本地模型」点击「后台下载」。底部面板默认使用 Hugging Face，可切换到 HF-Mirror，或选「自定义」编辑 HTTPS 直链。确认后由 WorkManager 后台下载，可取消和续传。已有同一文件时可用「本地导入」。
2. 等待校验完成，点击「本机测速」测试合成消息。计时包括特征编码与会话推理，排除引擎加载。打开「根据对话做动作」，为会话设置像素伙伴。
3. 在「管理详情」可查看摘要、释放内存或删除文件。安装只接受 [DecisionRelease.kt](../app/src/main/kotlin/dev/ddgrcf/sidekick/decision/DecisionRelease.kt) 固定的字节数和 SHA-256，通过后清理旧文件和旧断点。

所有伙伴共用 LiteRT-LM 0.20.0 引擎。默认「自动」先试 GPU。初始化或推理失败会释放 GPU，用 CPU 重试同一请求，后续继续使用 CPU。重新选择「自动」可以重试 GPU。手选 CPU 或 GPU 时只用指定后端。设置页显示加载的后端，切换时释放旧引擎并清除旧测速。加载、推理和卸载在后台串行执行。每次决策新建独立 Session，防止串用其他会话的上下文。关闭或空闲 60 秒后卸载。

### 安装与升级

已发布的 7aac198 包在部分 GPU 运行时会出现缓存输入输出类型不匹配。下载或导入时，以及已安装版本首次加载时，应用检查源文件 SHA-256，再用 APK 内的 `social.graph` 更新执行图。保留原权重和分词器，目标文件通过 [DecisionGraph](../app/src/main/kotlin/dev/ddgrcf/sidekick/decision/DecisionGraph.kt) 中的固定摘要校验后原子替换。已更新的文件可直接加载。CPU 和 GPU 使用同一个文件，设置页展示下载包的 SHA-256。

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

应用按成员视角将发言人、点名对象、场景、自身性格和工作状态以及字符片段编码为最多 1,018 个特征，另加边界和输出标记，预算共 1,024 token。按新到旧取最多 8 条消息，每条最多取末尾 128 个基本多文种平面字符。非 BMP 字符（含不少 emoji）不会进入分类器。两个分类头在模型内部选择意图与表现，返回一个决策码。

| 输出 | 语义 | 播放 |
| --- | --- | --- |
| intent | 24 个意图 | quiet 立即静默，其他 23 个意图各自对应一个已有动作 |
| expression | 4 种目标与 3 档幅度的组合 | user、self、peer1、peer2，幅度为 0.35、0.60 或 1.00 |

`peer1` 和 `peer2` 按本次输入的 peers 顺序绑定实际成员。目标无效或意图为 quiet 时不播放，不改派给别人。朝向按席位表示，幅度控制视线偏移和循环片段时长。最终由各身体自己的动作能力适配片段。不会依据关键词修改模型意图。

## 复验

在训练仓库按 [训练手机模型](../../training/README.md) 的步骤回放合成留出集。更新版本时同步固定文件提交、大小和 SHA-256。Android 的 DecisionPromptTest 对照 Python 输入摘要和标签顺序，DecisionSettingsTest 检查下载来源、地址和取消行为。
