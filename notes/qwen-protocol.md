# 千问 3.8 LiveTranslate：官方协议核查与 Android 双语字幕接入契约

核查日期：2026-11-10（北京时间）。仅研究公开官方文档；没有获取或读取任何 Key，没有连接推理 WebSocket，没有调用收费 API，没有修改应用代码。文中 JSON 均为协议示意，非实际调用结果。

## 1. 名称已确认，不需要也不允许静默替换

官方完整名称为 **Qwen3.8-LiveTranslate-Flash-Realtime**，精确 API model ID：

```text
qwen3.8-livetranslate-flash-realtime
```

[阿里云模型页](https://help.aliyun.com/zh/model-studio/qwen3-8-livetranslate-flash-realtime)明确列出该 ID、输入 Audio/Image、输出 Text/Audio，并明确强调 3.8 与 3.5 配置及事件不同。因此 UI 可展示“千问 3.8 LiveTranslate”，详细设置展示完整 model ID。

旧 `qwen3-livetranslate-flash` / `qwen3-livetranslate-flash-2025-12-01` 是另一组非实时音视频文件翻译模型，走 OpenAI compatible HTTP chat completions；**不是 3.8**。`qwen3.5-livetranslate-flash-realtime` 也是不同型号，不能只换名字伪装 3.8。[旧 HTTP API](https://help.aliyun.com/zh/model-studio/qwen3-livetranslate-flash-api)

## 2. 端点、认证与平台差异

### 推荐：百炼 WebSocket

```text
北京：wss://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=qwen3.8-livetranslate-flash-realtime
新加坡：wss://{WorkspaceId}.ap-southeast-1.maas.aliyuncs.com/api-ws/v1/realtime?model=qwen3.8-livetranslate-flash-realtime
```

握手请求头：

```http
Authorization: Bearer <API_KEY_OR_TEMPORARY_KEY>
```

`WorkspaceId` 必须是实际业务空间 ID。凭证、地域、业务空间、模型权限必须匹配。官方该模型接入页未要求 `OpenAI-Beta: realtime=v1`，不要把别家的鉴权协议作为必需项。`user-agent` 可选；`X-DashScope-WorkSpace`、`X-DashScope-DataInspection` 在通用资料中提及，按模型/业务需要使用，不是此处已证明的必选项。

[百炼 WS 接入全文](https://help.aliyun.com/zh/model-studio/livetranslate-realtime-websocket-access)；[Python SDK 域名迁移说明](https://help.aliyun.com/zh/model-studio/qwen-livetranslate-python-sdk)明确旧域名仍可使用。因此已有 DashScope 用户可采用旧地址：

```text
wss://dashscope.aliyuncs.com/api-ws/v1/realtime?model=qwen3.8-livetranslate-flash-realtime
wss://dashscope-intl.aliyuncs.com/api-ws/v1/realtime?model=qwen3.8-livetranslate-flash-realtime
```

但新接入优先官方推荐业务空间专属域名。

### 千问 AI 平台另有官方域名

[千问平台 WS 文档全文](https://platform.qianwenai.com/docs/api-reference/speech-translation/livetranslate-realtime/websocket-access.md)及[使用指南全文](https://platform.qianwenai.com/docs/developer-guides/speech/realtime-translation.md)列出：

```text
wss://maas.qianwenaiapi.com/api-ws/v1/realtime?model=qwen3.8-livetranslate-flash-realtime
```

同样使用 `Authorization: Bearer <API_KEY>`，指南称为在千问 AI 平台申请的 API Key。不要推定任意平台/地域 Key 可跨域通用，也不要混合两套端点拼接规则。

个人自行在同平台创建的**按量付费 API Key**可作为该协议凭证，但实际模型权限/开通状态仍需账号确认。[官方 API Key 全文](https://platform.qianwenai.com/docs/api-reference/preparation/api-key.md)明确：按量 Key 为 `sk-ws-` 开头（历史为 `sk-`），Token Plan 专用 Key 为 `sk-sp-` 开头，必须使用对应套餐专属端点；两种 Key 与端点不可混用。“个人 API Key”不能含糊理解为“Token Plan 个人版 Key”，也不能保证套餐会抵扣普通按量端点的用量。

百炼 `WorkspaceId` 已确认是控制台业务空间详情中的真实 ID；本研究没有从官方证明其长度/字符规则，因此不建议臆造正则校验。千问上述统一域名不包含 WorkspaceId 占位符。

### HTTP 的准确含义

未在所核查官方文档中发现 3.8 的普通 HTTP 文件翻译 `/chat/completions` 接口。不能把旧 qwen3 的 HTTP 接口套给 3.8。百炼确有 **WebRTC SDP 建连 HTTP**：

```text
POST https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/webrtc/realtime?model=qwen3.8-livetranslate-flash-realtime
POST https://{WorkspaceId}.ap-southeast-1.maas.aliyuncs.com/api/v1/webrtc/realtime?model=qwen3.8-livetranslate-flash-realtime
Authorization: Bearer <API_KEY>
Content-Type: application/sdp
Body: Offer SDP 字符串
Response: HTTP 200，Answer SDP 字符串
```

它只是建立 WebRTC 连接，后续音频走 RTP media track、JSON 事件走 DataChannel，不是 HTTP 流式音频上传接口。无需 AOQ Token；不要向 DataChannel 塞 WS 的 `input_audio_buffer.append` 音频。[百炼 WebRTC 全文](https://help.aliyun.com/zh/model-studio/livetranslate-realtime-webrtc-access)

**官方页面差异应保留：**百炼模型页/协议概述/WebRTC 页面明确展示 3.8 支持 AOQ/WebRTC/WS；千问平台使用指南当前正文称 3.8 用 WS，并把 AOQ/WebRTC 写在 3.5 注释中。不要跨平台保证非 WS 协议可用。本 Android 双语字幕集成建议先按双方一致的 WS 协议实现。

### 密钥安全

官方明确：长期 API Key 保留在服务端，不放入浏览器或移动端。产品应由业务后端中继 WS，或由后端签发临时 Key。临时 Key 继承母 Key 全部权限，后端母 Key 应最小权限；默认 60 秒，TTL 范围 1–1800 秒，不能提前吊销。

公开文档中的临时 Key 接口（**本研究没有执行**）：

```text
POST https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/tokens?expire_in_seconds=1800
Authorization: Bearer <SERVER_SIDE_PERMANENT_KEY>
Response: {"token":"st-****","expires_at":1744080369}
```

[临时 API Key 全文](https://help.aliyun.com/zh/model-studio/generate-temporary-api-key)

若暂不实现业务后端，可由用户**自行在可信电脑**用自己持有的永久 Key 签发临时 Key，再将返回的 `token` 手动粘贴到 Android 的仅内存凭证栏；本研究不执行、不获取任何 Key。千问平台对应接口为：

```text
POST https://maas.qianwenaiapi.com/api/v1/tokens?expire_in_seconds=1800
Authorization: Bearer <USER_OWNED_PERMANENT_KEY_ON_TRUSTED_COMPUTER>
Response: {"token":"st-****","expires_at":1744080369}
```

[千问临时 Key 官方全文](https://platform.qianwenai.com/docs/api-reference/more/generate-a-temporary-api-key.md)。临时 token 在手机 WS 握手仍作为 Bearer；建议粘贴后立即使用、不要持久化或记录。官方未在所核查页面说明 Key 过期后已经建立的 WS 是否继续工作，因此不能承诺超过 TTL 的连续会话；重连前需确保 token 尚有效。这是手动配置方案，不是自动刷新后端。生产分发仍宜安全后端签发/中继。

## 3. 3.8 的 setup：仅文本字幕模式

协议没有名为 `setup` 的消息。初始化序列：建立 WS → 接收 `session.created` → 发送 `session.update` → 等待 `session.updated` → 才开始上传音频。

建议会话配置（以目标中文为例）：

```json
{
  "type": "session.update",
  "session": {
    "output_modalities": ["text"],
    "audio": {
      "input": {
        "format": {"type": "pcm", "sample_rate": 16000},
        "turn_detection": {"type": "speaker_detection", "threshold": 0.5}
      }
    },
    "translation": {"language": "zh"}
  }
}
```

准确字段约束：

- `session.output_modalities`：3.8 专属，可为 `["text"]` 或 `["text","audio"]`（后者默认）。字幕 App 显式仅文本，避免不必要的译音输出。
- `session.audio.input.format.type`：`pcm` 默认，也可 `opus`。本实现选 PCM。
- `session.audio.input.format.sample_rate`：默认 16000 Hz；以 16000 对接，不把 3.5 的 8000 选项无条件套来。
- `session.audio.input.turn_detection.type`：`speaker_detection` 默认，或 `server_vad`；speaker detection 的 `threshold` 固定 0.5。服务器回显可能包含 `silence_duration_ms:1000`，但本次客户端 3.8 参数表未给出其可调范围，勿挪用 3.5 的范围作为保证。
- `session.translation.language`：目标语言代码，例如 `zh`、`en`、`ja`、`ko`；默认 `en`。
- 3.8 **自动识别源语种，原文识别始终启用且不可关闭，识别结果免费**。不发送 3.5 的 `input_audio_transcription`，不另指定 `qwen3-asr-flash-realtime`。
- 可选 `session.translation.corpus.phrases`：源词→目标译法对象，如 `{"人工智能":"Artificial Intelligence"}`。
- 不发送 3.5 专属 `session.modalities`、`session.sample_rate`、`session.input_audio_format`、顶层 `session.turn_detection`。
- 3.8 不支持 `session.translation.same_language_skip_options`。
- 纯字幕无需 voice/声音复刻；不要无意照搬官方译音示例启用 voice clone。

[客户端事件全文](https://help.aliyun.com/zh/model-studio/live-translator-client-events)；[实时翻译指南](https://help.aliyun.com/zh/model-studio/qwen3-5-livetranslate-flash-realtime)（URL 虽含 3-5，正文明确包含并区分 3.8）。

## 4. 输入音频

官方 3.8 示例输入：**16 kHz、单声道、16 位、无文件头 PCM**。Android 可用 AudioRecord PCM_16BIT，发送原始 PCM 字节；不发 WAV 文件头，不把 Float32/44.1k/stereo 字节谎称 16k mono。PCM 通常以小端 16 位对接；所核查 3.8 示例文字未单独写 endian，应用应固定端序并在后续授权联调时验证。

```json
{"type":"input_audio_buffer.append","audio":"<BASE64_RAW_PCM_BYTES>"}
```

- `audio` 是纯 Base64 字符串，不加 `data:audio/...;base64,` 前缀。
- JSON 文本帧，不是 Gummy 的二进制帧。
- 官方 3.8 示例每次读 3200 字节并以 0.1 秒节奏发送，即 100 ms 音频。它是示例分片，不是文档声明的唯一允许值。
- 服务端自动断句、自动生成译文，不要套 Omni 的 `response.create`。
- 3.5 Manual 模式才明确说明 `turn_detection:null` + `input_audio_buffer.commit`。3.8 按默认 speaker detection 持续流，不依赖未经证明的手动模式。
- 图片是可选功能，字幕需求无需摄像头。若未来启用：JPEG/JPG，编码前 ≤500KB，≤2fps，且先发送至少一次 audio append。

[3.8 快速开始与 PCM 示例全文](https://platform.qianwenai.com/docs/developer-guides/speech/realtime-translation.md)；[客户端事件](https://help.aliyun.com/zh/model-studio/live-translator-client-events)

## 5. 双语字幕的准确事件与合并语义

以下均以 3.8 为准。

| 场景 | type | 读取字段 | 客户端处理 |
|---|---|---|---|
| 原文增量 | `conversation.item.input_audio_transcription.delta` | `item_id`, `content_index`, `delta` | 按原文 item 分桶，顺序追加 delta |
| 原文最终 | `conversation.item.input_audio_transcription.completed` | `item_id`, `content_index`, `transcript` | 用完整 transcript 替换该 item 的原文，不再次追加 |
| 译文增量（text-only） | `response.text.delta` | `response_id`, `item_id`, `output_index`, `content_index`, `delta` | 按译文 item 分桶，顺序追加 delta |
| 译文最终（text-only） | `response.text.done` | 同上 ID/index，`text` | 用完整 text 替换该 item 的译文，不重复追加 |
| 译文增量（text+audio） | `response.audio_transcript.delta` | 同上 ID/index，`delta` | 顺序追加 |
| 译文最终（text+audio） | `response.audio_transcript.done` | 同上 ID/index，`transcript` | 完整文本替换 |
| 可选译音分片 | `response.audio.delta` | 同上 ID/index，`delta` | Base64 解码；默认输出 24kHz PCM |
| 一次响应结束 | `response.done` | `response.id`, `response.status`, `response.output`, `response.usage` | 检查 completed/failed/incomplete；并非整个会话结束 |
| 会话全部完成 | `session.finished` | `type` | 收尾后关闭连接 |
| 错误 | `error` | `error.type`, `error.code`, `error.message`, `error.param`, `event_id` | 显示可诊断错误，勿记录密钥 |

原文 completed 的 `language`、`emotion` 在通用文档示例中出现，但 3.8 增量 schema 不承诺它们；实现应作为可选字段处理。`response.text.done` 在中断或不完整响应时也可能出现，不能仅以 done 事件认定成功，应检查 `response.done.response.status`。

独立上下字幕流不必强制逐句配对：原文可按 `(item_id, content_index)` 分桶；译文按 `(response_id, item_id, output_index, content_index)` 分桶。保存各 item 的最终/未最终状态，delta 追加、done 完整替换。`event_id` 去重；同一个完整结果从 done 与 response.done 到达时也必须按 item 替换，不能重复追加。若 UI 只展示当前一项，须定义清晰的切换/保留规则，避免旧 item 晚到的 done 覆盖新 item。

**需要逐句配对时：原文 item_id 与译文 item_id 不是同一个 ID，必须显式关联，不能按先后顺序盲配。**

```json
{
  "type": "conversation.item.created",
  "previous_item_id": "source-item-1",
  "item": {
    "id": "translation-item-1",
    "role": "assistant",
    "type": "message",
    "status": "in_progress",
    "content": []
  }
}
```

维护 `sourceByTranslation["translation-item-1"] = "source-item-1"`。原文和译文事件到达顺序不保证一致，应分别缓存，然后按映射更新同一条上下字幕。原文完成不代表译文完成，译文完成也不能丢弃可能后到的原文。对没有映射的结果先缓存，不按“最新一句”盲配。

说话人可选：`input_audio_buffer.speech_started` 带 `item_id`（原文 ID）、`audio_start_ms`、3.8 的 `speaker_id`（integer）；`speech_stopped` 带 `audio_end_ms`。按原文 ID 保存说话人，再通过上述映射赋给译文。

3.8 **不使用** 3.5 的 `response.text.text` / `response.audio_transcript.text` / `conversation.item.input_audio_transcription.text` 以及其 `text + stash` 覆盖逻辑。3.8 的 delta 是新增片段，不能整行覆盖。

服务端 `event_id` 可用于诊断/去重；UI 内容以 item/content index 隔离。可在 `response.done.response.output[]` 内容中读取 text/transcript 做完整性补救，但不能重复追加已处理的完整文本。文档表格有些把 output 标为 object，JSON 示例实际是数组，应按数组解析并做健壮性检查。

[服务端事件全文 Markdown](https://platform.qianwenai.com/docs/api-reference/speech-translation/livetranslate-realtime/server-events.md)；[阿里云服务端事件](https://help.aliyun.com/zh/model-studio/live-translator-server-events)；[关联与说话人示例](https://platform.qianwenai.com/docs/developer-guides/speech/realtime-translation.md)

## 6. 收尾、状态机、错误边界

```text
IDLE → CONNECTING → SESSION_CREATED → CONFIGURING → READY/STREAMING
→ STOP_CAPTURE → DRAIN_LOCAL_AUDIO → SEND_SESSION_FINISH
→ WAIT_SESSION_FINISHED → CLOSE_SOCKET → IDLE
```

结束输入时：停止采集 → 发完本地排队音频 → 发送如下 JSON → 继续接收最后原文和译文 → 收到 `session.finished` 后再 close。

```json
{"type":"session.finish"}
```

不要 stop 一按就断 WS。官方明确指出否则最后一段识别/翻译会丢失。`response.done` 只结束一次响应，不代替 `session.finished`。没有检测到语音时服务端可直接返回 session.finished。

工程建议（不是官方强制超时值）：为建连、配置和最终 drain 设置有界超时；超时/断网展示“未完整收尾”，而不是标注成功。取消/强制关闭可以立即断线，但应接受尾句丢失。网络异常新建会话后必须重新 setup，不沿用旧 ready 状态；重连用指数退避，避免重复提交已翻译片段。

`response.done.response.usage` 是截至该响应的**会话累计**用量，统计整段会话取最后一次值，不把多次相加。官方“低至 2.3 秒”是模型能力宣传/特定条件下指标，不是 Android 上可保证的端到端 SLA。

## 7. 实现验收建议（离线即可先做，不调用收费 API）

1. 测试 model ID 固定为 3.8，setup 使用嵌套 audio 与 output_modalities。
2. Mock WS：session.created 到达后才 setup；session.updated 前不发送音频。
3. 多 delta 按 item 累加；done 替换且不重复。
4. 译文先到、原文后到、映射晚到均能配对。
5. 多说话人/多 item 不串行；原文和译文不同 ID。
6. Stop 后最后 append 先于 session.finish；session.finished 前不 close。
7. error、异常 close、超时展示错误，不伪造成功或静默回落旧模型。
8. 长期 Key 不硬编码、不提交仓库、不写日志；后端临时凭证方案需产品明确落地。

## 8. 官方来源与核查方式

本次通过 web_search 发现页面，并实际 **web_fetch 官方正文**（不是仅引用搜索摘要）。千问普通 HTML 页会截断到导航，因此补取其官方 `.md` 正文；服务端长 Markdown 的溢出内容也按章节读取验证。主要来源：

1. [3.8 模型信息](https://help.aliyun.com/zh/model-studio/qwen3-8-livetranslate-flash-realtime)
2. [百炼 WebSocket 接入](https://help.aliyun.com/zh/model-studio/livetranslate-realtime-websocket-access)
3. [百炼客户端事件](https://help.aliyun.com/zh/model-studio/live-translator-client-events)
4. [千问服务端事件完整 Markdown](https://platform.qianwenai.com/docs/api-reference/speech-translation/livetranslate-realtime/server-events.md)
5. [百炼服务端事件](https://help.aliyun.com/zh/model-studio/live-translator-server-events)
6. [百炼实时翻译指南](https://help.aliyun.com/zh/model-studio/qwen3-5-livetranslate-flash-realtime)
7. [千问实时翻译指南完整 Markdown](https://platform.qianwenai.com/docs/developer-guides/speech/realtime-translation.md)
8. [千问 WS 完整 Markdown](https://platform.qianwenai.com/docs/api-reference/speech-translation/livetranslate-realtime/websocket-access.md)
9. [百炼 WebRTC 接入](https://help.aliyun.com/zh/model-studio/livetranslate-realtime-webrtc-access)
10. [临时 Key 文档](https://help.aliyun.com/zh/model-studio/generate-temporary-api-key)
11. [SDK / 旧域名继续可用说明](https://help.aliyun.com/zh/model-studio/qwen-livetranslate-python-sdk)
12. [旧 qwen3 HTTP 文件翻译 API，仅用于辨别差异](https://help.aliyun.com/zh/model-studio/qwen3-livetranslate-flash-api)

文档已证实协议存在，不代表当前用户账号已开通、当前网络可达、凭证可用或 Android 真机端到端通过。本研究未做任何在线推理验证。
