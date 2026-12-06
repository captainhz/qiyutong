# Gemini 3.5 Live Translate Preview — 官方协议核查

核查日期：2026-11-10。仅访问公开官方文档及 Google 官方示例；未获取 Key、未建立模型连接、未调用付费 API、未编写应用。

## 证据范围与重要警告

模型明确为 `gemini-3.5-live-translate-preview`，不是 2.5 Flash Live，也不是当前通用文档常用的 3.8 Live。

所有下列核心依据已用 `web_fetch` 获取正文。`ai.google.dev` 当前会重定向到 `aistudio.google.com`；后者普通 HTML 抓取可能只有标题，增加 `.md` 可获取官方完整 Markdown。

- [S1：3.5 Live Translation 专页全文](https://aistudio.google.com/docs/live-api/live-translate.md)
- [S2：3.5 模型详情全文](https://aistudio.google.com/docs/models/gemini-3.5-live-translate-preview.md)
- [S3：原生 WebSocket 指南全文](https://aistudio.google.com/docs/live-api/get-started-websocket.md)
- [S4：Live WebSocket API reference 全文](https://aistudio.google.com/api-reference/live.md)
- [S5：会话管理全文](https://aistudio.google.com/docs/live-api/session-management.md)
- [S6：临时令牌全文](https://aistudio.google.com/docs/live-api/ephemeral-tokens.md)
- [S7：Google 官方 3.5 翻译 Python 示例全文](https://raw.githubusercontent.com/google-gemini/gemini-live-api-examples/main/command-line/python/translate.py)
- [S8：配额说明全文](https://aistudio.google.com/docs/rate-limits.md)
- [S9：通用 Live capabilities](https://aistudio.google.com/docs/live-api/capabilities.md)

**范围区别：** S1/S2/S7 明确针对 3.5 翻译；S3–S6/S9 为通用 Live 协议。通用字段的存在不能证明 3.5 翻译一定支持其全部能力。尤其不要把通用回合完成、VAD、无限压缩续会等承诺直接套在连续翻译模型上。

## 1. WebSocket URL 与认证

### 长期 API Key（服务器端）

```text
wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=YOUR_API_KEY
```

S1 与 S3 均给出此 URL。Key 是查询参数 `key`；不要暴露在浏览器部署代码、持久日志或 URL 日志中。

### 临时令牌（浏览器/客户端直连）

```text
wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained?access_token=SHORT_LIVED_TOKEN
```

注意方法名多了 **Constrained**，参数为 **access_token**，API 版本是 **v1beta**。S3/S4/S6 一致。支持自定义握手 header 的客户端也可使用 `Authorization: Token <token>`（不是推测为 Bearer）；原生浏览器 WebSocket 通常使用查询参数。

临时令牌由受信任后端向 `POST https://generativelanguage.googleapis.com/v1beta/auth_tokens` 创建，认证 header 为 `x-goog-api-key`。此处仅文档描述，未调用。

- 默认 `uses: 1`；恢复已有会话不计入 use。
- 默认 `newSessionExpireTime` 为创建后 60 秒，即开启新会话期限。
- 默认 `expireTime` 为创建后 30 分钟，即消息有效期限；两者自定义值必须小于未来 20 小时（S4）。
- S1 建议在后端令牌约束中锁定 `translationConfig`。若希望客户端选择目标语言，专页说明：令牌请求省略 translationConfig，并将 SDK `lock_additional_fields` 设为 `[]`。
- **文档不一致：** 专页 REST 示例使用 `liveConnectConstraints.config`，API reference 则列出 `bidiGenerateContentSetup` / `fieldMask` 原生结构。不要在没有进一步 SDK/实测确认时把 SDK 配置对象直接视为原生 REST 字段。WebSocket URL 与上面的认证结论不受此影响。

## 2. 原生 setup JSON（严格按 3.5 翻译专页）

首条客户端消息：

```json
{
  "setup": {
    "model": "models/gemini-3.5-live-translate-preview",
    "generationConfig": {
      "responseModalities": ["AUDIO"],
      "inputAudioTranscription": {},
      "outputAudioTranscription": {},
      "translationConfig": {
        "targetLanguageCode": "zh-Hans",
        "echoTargetLanguage": false
      }
    }
  }
}
```

目标语言 `zh-Hans` 在专页支持列表中（繁体 `zh-Hant`；英语 `en`、日语 `ja` 等）。例子仅把官方示例的 `pl` 换为官方支持的 `zh-Hans`，且把 echo 设为其文档默认值 false。

- `inputAudioTranscription: {}` 开启原文字幕。
- `outputAudioTranscription: {}` 开启翻译语音字幕。
- `translationConfig.targetLanguageCode` 为 BCP-47 语言码。专页说默认 en；API reference 把它标为 Required，故**总是显式设置**。
- `echoTargetLanguage: false`：输入已经是目标语言时不产生目标语言音频；true 则复述。不能由此推断 false 时是否仍有输出文字，专页只明确音频行为。
- 配置只在连接第一条 setup 中发送。S4 明确必须等收到 `{"setupComplete": {}}` 再发送音频。
- SDK `LiveConnectConfig` 表面上把上述字段放同一层，与原生 JSON 的包装层级不是一回事。

**必须保留的官方冲突：** S1 的 WebSocket 示例和“Setup message configuration”文字均明确将三个字段放在 `generationConfig` 内；S4 的通用 `BidiGenerateContentSetup` schema 又把 input/outputAudioTranscription 列在 setup 顶层。这里优先复现专门针对 3.5 翻译的 S1，而不是默默改成旧模型结构。没有实际联网调用，因此不能宣称已验证服务端接受哪一种，也不能宣称两者都兼容。

## 3. 音频与输入消息

S1 明确：

| 项目 | 格式 |
|---|---|
| 输入 | Raw PCM signed 16-bit little-endian，16,000 Hz，mono |
| 输出 | Raw PCM signed 16-bit little-endian，24,000 Hz，mono |
| 推荐输入块 | 100 ms，即 1,600 samples / 3,200 bytes，再 Base64 |

音频不能直接用 WAV 文件头、WebM/Opus 或 MP3 字节替代 PCM。官方 S7 使用 ffmpeg 解码为 `s16le`、16 kHz、单声道，并以 1 倍实时速率送入。

```json
{
  "realtimeInput": {
    "audio": {
      "data": "BASE64_ENCODED_RAW_PCM16_LE",
      "mimeType": "audio/pcm;rate=16000"
    }
  }
}
```

`mediaChunks` 在 S4 已标为 deprecated，应使用 `realtimeInput.audio`。

翻译仅接受音频，不接受文本/图像/视频输入。不要发送文字提示、systemInstruction、clientContent 文本来控制翻译；专页明确不支持 tools 或 instructions。翻译在说话时连续进行，不等普通助理回合。

## 4. 原文与译文字幕事件

以下是根据官方字段组织的形状示例，不是本研究实际捕获的数据：

```json
{
  "serverContent": {
    "inputTranscription": {
      "text": "Hello",
      "languageCode": "en"
    },
    "outputTranscription": {
      "text": "你好",
      "languageCode": "zh-Hans"
    },
    "modelTurn": {
      "parts": [
        {
          "inlineData": {
            "mimeType": "audio/pcm;rate=24000",
            "data": "BASE64_TRANSLATED_PCM"
          }
        }
      ]
    }
  }
}
```

- 原文：`serverContent.inputTranscription.text` / `.languageCode`。
- 译文：`serverContent.outputTranscription.text` / `.languageCode`。
- 译声：遍历 `serverContent.modelTurn.parts[*].inlineData.data`，Base64 解码。
- 必须独立检查所有字段，不要用只处理一种内容的 else-if 链。
- S4：输入转写独立发送，与其他服务端消息**无保证顺序**；输出转写与 modelTurn 音频也无严格对齐顺序。不能把每个消息当作严格一对一的原文/译文句对。
- S4 的 `BidiGenerateContentTranscription` 当前列出 `text`、`languageCode`、可选 `startOffset` / `endOffset`（protobuf Duration），**没有 finished 字段**。S1/S7 也没有用 finished。Google 的通用 JS 示例仍读取 finished，形成版本差异；可以兼容性接收但不能依赖它作为 3.5 翻译正式完成协议。
- 专页没有保证 segment ID、稳定分句边界、增量 vs 全量修订规则、每词时间戳或说话人标签。请保留原始事件并把 UI 拼接策略视为客户端策略，不能描述成服务端承诺。

## 5. 完成、停止与重连（区分通用规范和模型保证）

### 通用 Live 事件（S4/S5）

- `setupComplete: {}`：配置就绪，之后发送音频。
- `serverContent.generationComplete: true`：模型已完成生成；不等于客户端音频已播完。
- `serverContent.turnComplete: true`：模型回合完成；不等于 WebSocket/整个翻译任务结束。
- `serverContent.interrupted: true`：当前生成被中断，客户端应清播放缓冲。普通回合中断路径是 interrupted → turnComplete，可能没有 generationComplete。
- 正常回合最后一个 outputTranscription 在 generationComplete/interrupted 之前；输入字幕仍独立、无顺序保证。
- `goAway.timeLeft`：即将关闭的剩余时间（protobuf Duration）。
- 关闭 socket 是客户端会话终止；不能从一般 error/close 推断已完整翻译最后一段。

### 尾音刷新

通用 S4/S9 在自动 activity detection 开启时提供：

```json
{"realtimeInput":{"audioStreamEnd":true}}
```

含义为麦克风/音频流停止，可随后通过 audio 消息重开，不代表关闭 WebSocket；S9 建议停流超过一秒时刷新缓存音频。

**3.5 特别保留：** 翻译专页没有说明最终 flush/EOF 的专用行为，也没有承诺持续翻译必发上述回合完成事件；S7 结束输入后只是等待 4 秒再关，并非严格完成握手。不可把这 4 秒当 SLA。也不可让翻译接收循环在第一次 turnComplete 时永久停止。`audioStreamEnd` 在 3.5 上的具体尾音效果尚未经本研究实测。

### 会话恢复（通用 S4/S5/S6）

首次 setup 可在 setup 顶层加入：

```json
{"sessionResumption":{}}
```

收到：

```json
{
  "sessionResumptionUpdate": {
    "resumable": true,
    "newHandle": "OPAQUE_HANDLE"
  }
}
```

仅保存 `resumable:true` 且非空的最新 newHandle。在新 WebSocket 的 setup 顶层设置：

```json
{"sessionResumption":{"handle":"OPAQUE_HANDLE"}}
```

- S5：物理连接约 10 分钟，关闭前发 GoAway；无压缩音频会话 15 分钟；handle 在上次会话终止后 2 小时有效。
- S4：生成中等状态可能不可恢复，旧 handle 恢复可能损失数据，不承诺 exactly-once 或无丢失。
- S6：有效期内使用同一临时 token 恢复不占 uses；token 到期需重新签发。
- S5：通用 `contextWindowCompression.slidingWindow: {}` 可延长会话。
- **上述是官方通用 Live 规定，3.5 翻译专页/S7 没有单独确认 resumption、compression、10/15 分钟限制的模型特例。不要声称已证明 3.5 可无限且无缝续译。** 可设计处理 goAway/重建连接和有界重试，但支持性仍应在用户未来授权的付费测试中验证。无 Key 阶段只做接口准备，不伪造通过结果。

## 6. 模型限制与配额

S1/S2 明确：

- Preview 模型，支持 70+ 语言；模型页最新更新 June 2026。
- 输入仅 speech audio；输出 translated speech audio 与 transcript。推荐 `responseModalities:["AUDIO"]` 配合字幕，不要猜测 text-only 翻译模式。
- 输入 token limit 131,072；输出 token limit 65,536。
- 不支持 tools/function calling、instructions、thinking、structured outputs、caching、search grounding、code execution、Batch/Flex/Priority。
- 长暂停后声音可能变化；性别判断可能不稳；多人快速轮换可能固定成同一个声音。
- 重口音、近似语言及快速语言切换可影响输入转写语言检测；官方说明 language codes 与最终翻译仍应准确。
- 背景噪声/音乐不保证全部过滤；echoTargetLanguage=true 时已是目标语言的输入可能因噪声/音乐产生音频伪影。
- 官方 S8 不提供可安全硬编码的 3.5 翻译并发/RPM 固定数字；以项目 AI Studio 当前 quota 为准，配额按项目而非单个 Key 计算。未登录、未获取此项目 quota。

## 实施前结论

已核实最小可复现协议：准确模型 ID、v1beta 两种 WebSocket URL、专页 setup、PCM 16k/24k、100ms 输入、input/outputTranscription 事件。已明确记录官方文档冲突与连续翻译完成/恢复的证据边界。此研究不是实际 API 互通测试。
