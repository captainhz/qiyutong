# OpenAI gpt-realtime-translate 专用协议核验

核验日期：2026-11-10（仅抓取公开官方文档与官方 Cookbook 源码；未读取 Key、未连接模型、未调用付费 API、未编写应用）。

## 1. 结论与连接

必须使用专用 translation endpoint；**不是** `/v1/realtime`，也不是 `/v1/audio/translations`。

```text
wss://api.openai.com/v1/realtime/translations?model=gpt-realtime-translate
```

WebSocket opening handshake 认证：

```http
Authorization: Bearer <OPENAI_API_KEY>
```

官方指南另示例 `OpenAI-Safety-Identifier: hashed-user-id`。connect reference 仅声明 Bearer Auth 和必需的 `model` query；没有声明必须携带 `OpenAI-Beta: realtime=v1`，不要照搬旧版 Realtime beta header。服务端可直接持有 API key；不得把标准 key 放进浏览器。

浏览器官方推荐 WebRTC：服务端 `POST https://api.openai.com/v1/realtime/translations/client_secrets` 创建短期 secret，客户端用 `Authorization: Bearer <clientSecret>`、`Content-Type: application/sdp` 向 `POST https://api.openai.com/v1/realtime/translations/calls` 提交 SDP。音频走 media track，事件走 `oai-events` data channel。这里只列作对照，未执行。

来源：[连接参考](https://developers.openai.com/api/reference/resources/realtime/subresources/translations/methods/connect.md)、[官方指南](https://developers.openai.com/api/docs/guides/realtime-translation.md)、[模型卡](https://developers.openai.com/api/docs/models/gpt-realtime-translate.md)。

## 2. 原文 + 中文译文的 session.update

```json
{
  "type": "session.update",
  "session": {
    "audio": {
      "input": {
        "transcription": { "model": "gpt-realtime-whisper" },
        "noise_reduction": null
      },
      "output": { "language": "zh" }
    }
  }
}
```

- `zh` 是官方 Cookbook demo 明列的中文输出代码；不是自行推测的 `zh-CN`。未找到指定简体/繁体或方言的正式能力保证。
- 原语言自动检测；translation 本体直接从输入音频翻译，不依赖文本先转写再翻译。
- **必须配置 `audio.input.transcription` 才有原文字幕事件。**官方示例使用 `gpt-realtime-whisper`；其模型卡不支持 translation endpoint 指它不能作为 translation 主模型，并不否定这里作为嵌套转写模型的官方配置。
- `session.update` 允许修改的范围：`audio.output.language`、`audio.input.transcription`、`audio.input.noise_reduction`。`type`、`model` 创建后不可更改；update 中不需要 `session.type`。
- 降噪可为 `null`（关闭），或 `{ "type": "near_field", "strength": 1 }` / `far_field`；strength 范围 0–1，首次启用默认 1，更新时省略保留当前值。干净的媒体音频不必假设近场麦克风降噪合适。
- 参考 schema 的 transcription 仅声明 `model`。server event 示例虽然出现 `transcription.language`，但 client schema 没有该字段；不要仅据示例向 update 添加该字段。
- 没有可配置 `instructions`、`prompt`、`voice`、`modalities`、`turn_detection`、`input_audio_format` 或 `output_audio_format` 的 translation update schema。不要搬用普通 Realtime 配置。

来源：[客户端事件参考](https://developers.openai.com/api/reference/resources/realtime/translation-client-events.md)、[官方 demo 配置源码](https://raw.githubusercontent.com/openai/openai-cookbook/main/examples/voice_solutions/realtime_translation_guide/browser-translation-demo/src/session.js)、[Cookbook](https://developers.openai.com/cookbook/examples/voice_solutions/realtime_translation_guide.md)。

## 3. 输入音频消息与采样率

```json
{
  "type": "session.input_audio_buffer.append",
  "audio": "<base64 encoded raw PCM bytes>"
}
```

注意 `session.` 前缀不可省略。

- **24,000 Hz / PCM16 / mono / little-endian / raw bytes**，再 base64 编码。不是 WAV 文件容器、WebM/Opus、Float32 或 16 kHz PCM。
- 不支持的 WebSocket 音频格式会 validation error。
- 引擎消费 200 ms frames，客户端参考建议 **200 ms chunks**。对应 4,800 samples × 2 bytes = **9,600 原始字节**（base64 12,800 字符）。官方指南某些示例切 4,800 **bytes**，那是 100 ms，仍合法但不等于推荐 200 ms。
- 小于 200 ms 会缓存至一帧；大于 200 ms 会分拆为多帧排队。
- 活跃期间持续发送音频，**包括语句之间的静音**。若停发再恢复，模型把恢复音频视为紧接前段，不会理解网络等待为真实世界停顿。不要用客户端 VAD 删除静音。
- 无需/不应自行发普通 Realtime 的 `input_audio_buffer.commit` 或 `response.create`；专用 client reference 只列 update、append、close 三类事件。

来源：[客户端事件参考](https://developers.openai.com/api/reference/resources/realtime/translation-client-events.md)。

## 4. 双语字幕与音频事件

| 事件 type | 用途 | 关键字段 |
|---|---|---|
| `session.input_transcript.delta` | 原语言字幕，需启用 input transcription | `delta`、`event_id`、可选 `elapsed_ms` |
| `session.output_transcript.delta` | 中文译文（output.language=zh） | `delta`、`event_id`、可选 `elapsed_ms` |
| `session.output_audio.delta` | 翻译后的音频 | base64 `delta`、`event_id`、可选 `sample_rate`（默认24000）、`channels`（默认1）、`format`（pcm16）、`elapsed_ms` |

- 字幕 delta 为 **append-only fragments**；按收到内容原样连接，**不要无条件加空格**。中文和单词片段尤其不能加。
- `elapsed_ms` 是流对齐元数据，字幕时间按 200 ms 增量推进，但多个 delta 可有相同值；不能把它当事件唯一键，也不是词级精确字幕起止时间。
- 两条字幕流没有共同句子 ID 或一对一对齐保证；用独立流累积，必要时用 elapsed_ms 作近似时间对齐。
- server reference 明确输出音频 chunk 长度可变，完整 decode/queue，**不要假设固定200 ms /固定字节数**。Cookbook 的简化说明“输出200ms chunks”与此存在精度差异，以更明确的事件参考为准。
- 仅需要字幕时可以不播放/不处理输出音频，但没有确认可配置 text-only translation 模式，也不能承诺因此减价。
- 当前 server reference **没有** `session.input_transcript.done`、`session.output_transcript.done`、`response.done`、utterance-final 或 segment-completed 事件。不要等一个未记载的句子完成事件；全会话收尾以 `session.closed` 为准。

来源：[服务端事件参考](https://developers.openai.com/api/reference/resources/realtime/translation-server-events.md)。

## 5. 生命周期、优雅关闭、错误

1. WebSocket 握手连接；第一条服务器事件是 `session.created`，带默认 session（id、type=`translation`、model、audio、`expires_at` epoch seconds）。
2. 发送 `session.update` 配置中文与原文转写；成功收到 `session.updated`（有效配置），失败收到 `error`。实现时等待 updated 后开始供音可避免初始目标语言竞态。
3. 连续 append 并同时读字幕/音频事件；没有 assistant turn、conversation state 或 response lifecycle。
4. 源结束：停止追加音频，发送 `{"type":"session.close"}`。服务器 flush pending input，继续输出剩余翻译与字幕。
5. 持续收事件直到 **`session.closed`**，再关闭 WebSocket；立刻关 socket 会丢尾部输出。输出音频已排队的本地播放可继续排空。
6. 官方指南示例用 15 秒 drain deadline，但明确由应用按需调整，**不是服务端保证/SLA/固定限制**。若 socket 在 `session.closed` 前断开，应视作异常/结果可能不完整。

`error` 包含 `error.message`、`error.type`，可选 code/param/对应客户端 event_id；大多数错误可恢复且会话保持打开（server reference），不能把每个 error 都视为会话已结束。指南为了示例简单选择 error 后断开。客户端各事件可携带最长512字符的 event_id。

当前文档未声明可无损恢复已断开会话或重放去重协议；不要承诺重连不丢字/不重复。读取 `session.expires_at` 安排生命周期；已查专用文档没有给出固定会话最长60分钟的保证，**不要套用普通Realtime的时长限制**。

来源：[官方指南关闭章节](https://developers.openai.com/api/docs/guides/realtime-translation.md#close-a-websocket-session)、[客户端事件](https://developers.openai.com/api/reference/resources/realtime/translation-client-events.md)、[服务端事件](https://developers.openai.com/api/reference/resources/realtime/translation-server-events.md)。

## 6. 限制与成本边界

- 13 个目标语言：`es, pt, fr, ja, ru, zh, de, ko, hi, id, vi, it, en`；70+ 输入语言自动检测。
- 不支持自定义 prompt、glossary、pronunciation guide、固定 voice selection；动态音色适应源说话人风格。专名、数字、领域词可能出错，需人工双语评测。
- 已是目标语言的语音可能不输出翻译，混语场景会出现静默；保留原音或 source captions，不要承诺中文源也会自动重述为中文字幕译文。
- 一会话一个目标语言；多方向通话按方向开会话，多说话人尽量分离 track。混音和重叠语音不保证说话人归属。
- 模型卡：16k context window，2k max output tokens；专用流式协议未解释该上限如何折算连续时长，不据此计算会话持续时间。
- 模型卡价格 **$0.034/音频分钟**；分钟音频/分钟速率限制：Build 200、Launch 650、Grow 850。应以账号实际限制和当期 pricing 为准。
- gpt-realtime-whisper 模型卡单独标价 $0.017/音频分钟；已查 translation 文档没有明确说明嵌套 source transcription 是否另计费，**不要武断承诺双字幕总价就是$0.034或$0.051/分钟**。
- 客户端 secret TTL 默认600秒，可设置10–7200秒；这是建立连接凭证有效期，不是已建立会话时长。有效期内一个 secret 可以建多个session；已建立会话可持续超过 secret 过期时间。
- 专用参考没有列出单条 append 最大字节、固定最大会话时长、语言切换缓冲边界、简繁控制或字幕最终分段协议：这些是未确认项，而非可沿用旧 Realtime 假设的空白。

来源：[模型卡](https://developers.openai.com/api/docs/models/gpt-realtime-translate.md)、[Whisper模型卡](https://developers.openai.com/api/docs/models/gpt-realtime-whisper.md)、[Cookbook](https://developers.openai.com/cookbook/examples/voice_solutions/realtime_translation_guide.md)、[client secrets参考](https://developers.openai.com/api/reference/resources/realtime/subresources/translations/subresources/client_secrets/methods/create.md)。
