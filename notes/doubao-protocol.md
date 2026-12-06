# 豆包同声传译 2.0 / AST v2 接口核验

核验日期：2026-11-10（Asia/Shanghai）。研究阶段仅查阅公开文档、下载官方附件；没有获取任何 Key、登录控制台、连接推理 WebSocket 或调用收费 API。研究完成后，父代理另行委派了独立 protobuf 消息/字幕缓存实现与离线测试；该后续实现不代表已验证云端服务。

## 结论

**可以依据官方公开 schema 实现 Android 接入，但不能声称已完成真实服务验证。** 使用独立 AST 同传服务的 `s2t` 模式即可同时获取原文/译文，不需要普通豆包对话模型、提示词翻译或 TTS。协议是 **WebSocket binary message 中直接序列化的 protobuf**，不是 JSON WebSocket，不是从普通 realtime/旧 ASR 猜来的四字节自定义封包。

最新鉴权已同时支持新旧两套。**“必须 AppID/AccessToken，不能单 Key”已不准确**：新版推荐 API Key + 固定 ResourceID；旧版才是 AppID + AccessToken + ResourceID。

公开材料对部分字幕流语义未明确：`*SubtitleResponse.text` 是累计句子还是增量、`*SubtitleEnd.text` 是否严格保证全句、同一字幕流多段是否交错，均没有找到足够明确的保证。实现时须保留此不确定性，不能靠简单前缀猜测宣称协议正确。

## 1. 官方一手来源与全文核验

- [官方同声传译全文 Markdown](https://docs.volcengine.com/docs/zh/doubao-voice/simultaneous-interpretation2-0-api-access-documentation.md)：已通过 `web_fetch` 取得完整正文（含简介、鉴权、全部事件、参数、错误码、官方附件链接）。
- [同页浏览器页面](https://docs.volcengine.com/docs/doubao-voice/simultaneous-interpretation2-0-api-access-documentation?lang=zh)。原数字文档为 `6561/1756902`，会重定向此页。HTML 页面在抓取工具中被导航和内联 SVG 截断，应使用上述官方 Markdown，而非把截断页面当全文。
- [官方文档库索引](https://docs.volcengine.com/docs/zh/doubao-voice/llms.txt)：官方提供的 Markdown 入口。
- [旧版控制台鉴权参考全文](https://docs.volcengine.com/docs/zh/doubao-voice/old-version-console-authentication-reference-example.md)：明确把 `volc.service_type.10053` 标为“同声传译2.0”。
- [模型列表全文](https://docs.volcengine.com/docs/zh/doubao-voice/model-list.md)：用于区分通用实时对话模型；不能拿其中实时语音 O2.0/SC2.0/全双工版本替代 AST。

## 2. Product / model / ResourceID / endpoint

| 项目 | 核验结果 |
|---|---|
| 产品 | 豆包语音 → 语音同传大模型 → 同声传译；旧版鉴权参考明确称“同声传译2.0” |
| 服务名称 | AST（同传大模型） |
| ResourceID | `volc.service_type.10053` |
| WebSocket | `wss://openspeech.bytedance.com/api/v4/ast/v2/translate` |
| 字幕模式 | `request.mode = "s2t"`；`s2s` 另生成译文语音 |
| 单独 model ID / product ID 参数 | 此公开 AST 请求 schema **没有**普通对话的 `model`、`model_id` 或 `product_id` 选型参数；不要编造 `doubao-...-2.0` 模型字符串。用固定 ResourceID 和 v2 endpoint 选择服务 |
| 不应混用 | 普通端到端实时语音的 `volc.speech.dialog`，TTS 的 `seed-tts-2.0`，机器翻译的 `volc.speech.mt` |

## 3. 鉴权（WebSocket HTTP 握手头）

### 新版（官方推荐）

```http
X-Api-Key: <语音新版控制台 API Key>
X-Api-Resource-Id: volc.service_type.10053
```

两者必填。仅一个用户秘密（API Key），ResourceID 是公开固定配置；不是普通方舟 OpenAI-compatible `Authorization: Bearer` 接口。不要要求用户提供旧版 AppID 才能使用新版路径。

### 旧版

```http
X-Api-App-Id: <App ID>
X-Api-Access-Key: <Access Token>
X-Api-Resource-Id: volc.service_type.10053
```

注意字段名 `Access-Key` 的值是 **Access Token**，不是云账号 AK/SK 签名。成功握手返回 `X-Tt-Logid`，建议记录但不得记录凭证。

**官方附件存在历史差异**：Java/Python 示例仍用 `X-Api-App-Key`（不是主文档的 `X-Api-App-Id`）和 `X-Api-Connect-Id`；通用旧版鉴权页另列 `X-Api-Request-Id` 必选。新实现优先使用当前 AST 主文档的新鉴权，不能机械复制旧附件认证代码。

## 4. 官方 schema 来源、依赖与版本差异

官方正文直接附带（URL 后缀虽然是 `.image`，实际内容为归档）：

- [protos.tar.gz](https://p9-arcosite.byteimg.com/tos-cn-i-goo7wpa0wc/6493ecf3887246e3a99968961f716499~tplv-goo7wpa0wc-image.image)
- [Java demo ZIP](https://p9-arcosite.byteimg.com/tos-cn-i-goo7wpa0wc/f410af9b69254dd5827e442a38d038ca~tplv-goo7wpa0wc-image.image)
- [Python demo ZIP](https://p9-arcosite.byteimg.com/tos-cn-i-goo7wpa0wc/f5a5a20f3ae441a49195c2b192c2cf93~tplv-goo7wpa0wc-image.image)
- [Go demo ZIP](https://p9-arcosite.byteimg.com/tos-cn-i-goo7wpa0wc/fc0621afc7a34c7e83739e9cbff21360~tplv-goo7wpa0wc-image.image)（仅找到官方链接，本次未下载 Go demo）

前三个附件已下载核验，保留原始归档和相关原始文本，不执行其中代码：

| 本地归档 | 字节数 | SHA-256 |
|---|---:|---|
| [protos.tar.gz](reference/doubao/protos.tar.gz) | 7780 | `1e30c61ef9c91d139afd3000f96beeb6ee02f27944f957227ab44c9e986ef576` |
| [ast_java_client.zip](reference/doubao/ast_java_client.zip) | 3433737 | `1e610751471861aa2134afe445c8c632d3ec60db41a6ed936483cdb0f381c24c` |
| [ast_python_client.zip](reference/doubao/ast_python_client.zip) | 457721 | `b8184a650c4bc7599ea9a1ae3fbba40fdc0d88c14ac9f386c10ca83192033f09` |

主 schema：[ast_service.proto](reference/doubao/protos/products/understanding/ast/ast_service.proto)，package `data.speech.ast`，消息 `TranslateRequest` / `TranslateResponse`。

其完整直接依赖为：

- [events.proto](reference/doubao/protos/common/events.proto)，package `data.speech.event`。
- [rpcmeta.proto](reference/doubao/protos/common/rpcmeta.proto)，package `data.speech.common`。
- [au_base.proto](reference/doubao/protos/products/understanding/base/au_base.proto)，package `data.speech.understanding`，含 `User` / `Audio` / `Corpus`。

保留原始版权声明：`Copyright 2025 ByteDance Inc. All rights reserved.`。官方公开下载不等于宣称拥有某种开源许可证。

Java demo 的 [pom.xml](reference/doubao/ast_java/pom.xml) 使用 `com.google.protobuf:protobuf-java:4.29.3`、`protoc:4.29.3`、`protobuf-maven-plugin:0.6.1`、OkHttp `4.12.0`；这是官方示例选型，不表示 Android 必须引入其所有 Apache/JAVE 等无关依赖。Android 可用匹配版本的 protoc + protobuf Java/lite 生成消息并复用 OkHttp；WebSocket 接入不需要运行 gRPC stub，尽管 proto 内含 service 声明。

**优先用独立 protos 归档**：其中响应还有 `speaker_id=9`、`detected_language=10`、`language_confidence=11`，请求参数有 `extra=80`；Java/Python demo 自带响应 schema 只到 field 8。不能把旧 demo 缺字段误认为新主文档无此能力。

### 关键 wire 字段（来自源码，不是参数表猜测）

```text
TranslateRequest:
  request_meta=1, event=2, user=3, source_audio=4,
  target_audio=5, request=6, optional denoise=7

RequestMeta:
  Endpoint=1, AppKey=2, AppID=3, ResourceID=4,
  ConnectionID=5, SessionID=6, Sequence=7

AST ReqParams:
  mode=1, source_language=2, target_language=3,
  speaker_id=4, speech_rate=5, enable_source_language_detect=6,
  is_custom_speaker=7, tts_resource_id=8, extra=80, corpus=100

Audio:
  string data=1; string format=4; string codec=5;
  int32 rate=7; int32 bits=8; int32 channel=9;
  bytes binary_data=14

TranslateResponse:
  response_meta=1; event=2; bytes data=3; string text=4;
  int32 start_time=5; int32 end_time=6; bool spk_chg=7;
  int32 muted_duration_ms=8; string speaker_id=9;
  optional string detected_language=10;
  optional double language_confidence=11

ResponseMeta:
  SessionID=1; Sequence=2; StatusCode=3; Message=4; Billing=5
```

**最易出错的官方正文/源码不一致：音频上传必须使用 `source_audio.binary_data`（field 14）。** 主文档参数表和示意 JSON 写成 `source_audio.data` / bytes，但三个官方 schema 的 `data` field 1 实际为 string。Java 示例使用 `setBinaryData(ByteString.copyFrom(...))`；Python 使用 `request_data.source_audio.binary_data = ...`，两者完全一致，不能把原始 PCM 强塞到 string field 1。

## 5. 音频、语种与会话

### 输入音频

- StartSession 配置：`format="wav"`, `codec="raw"`, `rate=16000`, `bits=16`, `channel=1`。
- 主文档 `format` 表写“仅 wav”；TaskRequest 说明同时明确支持 16kHz/16bit/mono `wav/pcm` 音频流。两份 demo 都将 WAV 文件按字节切片发送（包含文件头），无每包重新加 WAV 头。
- Android 实时 PCM 输入可按主文档所述 PCM 流路径处理，但未进行服务实测，不把 WAV 容器配置与每包都加头混为一谈。PCM16 常见小端，应保持 Android 采集输出一致；主文档并未另列 endianness 参数。
- 官方建议 80ms 一包；16kHz × 16bit × mono 即每包 **2560 bytes**。Java/Python demo 用 3200 bytes + 100ms，也是同样速率。
- 每个 TaskRequest 是 protobuf，原始音频在 `source_audio.binary_data`，不是独立裸 PCM WS 帧，不需要 base64。

### 语种

S2T 的 `source_language` 和 `target_language` 都应明确设置；源或目标至少一个为中文 `zh` 或英语 `en`。支持 20 语种：`zh,en,de,fr,es,id,ja,pt,ko,tr,ms,nl,ro,pl,cs,ar,th,vi,ru,it`；粤语 `yue-CN` 与上海话 `sh-CN` 仅作源语种。

**未公布 `auto` 值。** 中英免切换/反转互译要两字段都填 `zhen`，不是任意多语种自动识别。`enable_source_language_detect=true` 仅使 SourceSubtitleEnd 额外返回检测语种，不能视为不传源语言的替代。

### 生命周期

1. 带对应鉴权头打开 WS。
2. 第一条 binary protobuf 为 `StartSession=100`，含 `request_meta.SessionID`（UUID）、`request.mode="s2t"`、源/目标语种和源音频配置。字幕模式无需配置 target_audio/TTS 音色。
3. **等待 `SessionStarted=150` 后**发送音频或更新配置。服务端失败则读取 response_meta 状态和消息。
4. 连续发 `TaskRequest=200`，携带该会话 ID 和 `source_audio.binary_data`。
5. `UpdateConfig=201` 可更新热词/术语；当前不支持会话中切换语言/mode，切换要重建。
6. 停止输入、排空待发送音频后，发单独 `FinishSession=102`（不附音频）。继续接收尾部字幕。
7. 收到 `SessionFinished=152` 后再正常关闭 WS（Java demo 1000）。失败事件 `SessionFailed=153`；真实实现另需停止超时兜底，不能永远等待尾包。

共享 events.proto 中虽有 StartConnection/FinishConnection 等其他枚举，AST 主协议及 demo **没有要求**在 StartSession 前另发 StartConnection 或在 FinishSession 后另发 FinishConnection，不要移植普通实时对话握手。

## 6. 原文/译文字幕事件及尚未证实事项

| 流 | Start | Response | End |
|---|---:|---:|---:|
| 原文 | SourceSubtitleStart=650 | SourceSubtitleResponse=651 | SourceSubtitleEnd=652 |
| 译文 | TranslationSubtitleStart=653 | TranslationSubtitleResponse=654 | TranslationSubtitleEnd=655 |

- Start 给出 start_time，可能有 spk_chg。
- Response 给出 text。
- End 示例给出 start_time、end_time、text；源文 End 在开启检测时有 detected_language。
- 时间单位毫秒。
- protobuf **没有 segment_id / utterance_id / is_final 字段**；类型 End 表示段落生命周期结束。Sequence 是 response_meta 的消息序号，并未被定义为原译文配对 ID。
- 原译文是两套事件，客户端须分流；不能把所有 text 追加成同一个最终字幕。
- 主文档没有明确同一流多段能否重叠交错，也没有给原译文配对的正式算法；不能声称同序号或相同时间戳必然一一对应。
- **不能确认 Response.text 是 delta 还是当前句累计完整文本；不能确认 End.text 与此前 text 的严格覆盖/追加契约。** 文档笼统说 text 是“整个音频的识别结果文本”，但逐事件章节仅给 `xxx` 示例，证据不足。

### 官方 demo 的实际处理，而非推测

- [Java Main.java](reference/doubao/ast_java/src/main/java/demo/Main.java)：反序列化所有 binary 为 TranslateResponse，除会话控制及 UsageResponse 外，统一 `recvText.append(resp.getText())`；没有按 source/translation/start/response/end 分流、没有段落队列、没有覆盖逻辑。
- [Python ast_demo.py](reference/doubao/ast_python/ast_demo.py)：同样对非 UsageResponse 的普通消息 `recv_text.append(resp.text)`，最后 `' '.join(recv_text)`；没有维护双语字幕段。
- 因为这两份示例只是收集/打印所有文本，甚至原文与译文混在一起，**不构成“服务端一定是增量”或“End 必须追加”的可靠契约**。

稳妥工程边界：把 End 中 text 作为可提交的终态候选，将 Response 作为临时显示（原译文分开），切勿将临时串盲目拼接进历史；保证原始事件可在脱敏日志/离线 fixture 中复现。最终采用累计还是增量模式及配对策略，需要官方确认或用户另行授权真实调用采样。本轮未进行任何收费请求。

## 7. 其他事件和错误

- UsageResponse=154；成功状态 `20000000`；billing.items 单位有 input_audio_tokens / output_text_tokens / output_audio_tokens。
- AudioMuted=250；静音约2秒后首次返回，之后约每秒返回，muted_duration_ms 非精确值。
- 语音模式另有 TTSSentenceStart=350、TTSResponse=352、TTSSentenceEnd=351，字幕模式不必播放音频。
- 错误：45000001 参数无效；45000002 空音频；45000081 等包超时；45000151 音频格式错误；55000031 服务繁忙。
- TTS target_audio 表与示例有矛盾：表写 PCM 支持16000/24000（分别16bit整型/32bit浮点），示例写 PCM48000；本次 s2t 不受影响，不据此实现未经核验的 PCM48k 输出。

## 8. 实现前验收建议（无需付费调用即可做）

1. 从独立官方 schema 生成消息，构造/解析 fixture 测试，特别断言 binary_data field14 与 SessionID field6。
2. 使用 fake WebSocket 事件测试等待150、尾包排空、102后继续收字幕直到152、失败/断连/超时。
3. 分别覆盖650—652和653—655，不凭接收时间把上一句译文覆盖到下一句原文。
4. UI只需要新版Key，可高级选项兼容旧版凭证；固定resource和endpoint，不伪装成用户可任填普通模型ID。
5. 在没有真实响应样本前，不把字幕Response增量性、跨流配对和云端PCM兼容性写成“已验证”。
