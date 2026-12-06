# 巴别塔 · Babel Tower

面向可侧载 APK 的讯飞 X3 Pro / X5 的原生 Android **前台实时双语字幕首版**。上方外语原文，下方中文译文。优先等待 X3 Pro 真机验收，**尚未在 X3 Pro 或 X5 上实测，不能仅凭可安装 APK 就保证固件兼容**。

## 本版功能

- 麦克风实时采集，外语自动识别；原文与中文独立上下分屏，自动滚动，可暂停跟随、手动回看、清空。
- 引擎二选一：OpenAI `gpt-realtime-translate` / Google `gemini-3.5-live-translate-preview`。不同时请求两家，不偷偷切换模型。
- “更多 → 设置 · API Key”分别配置 Key、切换服务商、调节 18–36 sp 字号、查看设备系统/屏幕信息。
- AES-GCM + Android Keystore 加密存储 Key；设置页防截图；禁用应用备份与明文网络。密钥库不可用时不降级成明文。
- 不落盘录音、不保存字幕、不接入遥测。字幕仅保留每条流最近约 8,000 个 UTF-16 字符，退出进程即丢失。
- 收音中亮屏；离开主界面、进入设置或锁屏时立即终止收音和会话。**不支持后台/锁屏翻译。**
- 正常停止先排空本地已采集音频，再等待服务端尾部字幕；断网、积压、鉴权、额度错误会停止并提示，不自动重复扣费重连。
- “更多 → 界面演示”仅展示明确标记的示例，不调用 API、不录音，不冒充真实翻译。

## 安装与第一次使用

1. 确认设备 Android **6.0 / API 23 或以上**，允许安装第三方 APK，具备麦克风权限管理且网络能访问所选官方 API。
2. 将交付的 **巴别塔-0.1.0-debug.apk** 复制到设备，用文件管理器打开安装。本版为测试签名版本，不是正式商店发行版。
3. 打开巴别塔，点右上角“更多 → 设置 · API Key”。选择一个引擎，粘贴对应 Key，点“保存 Key”，返回。
4. 点“开始聆听”，阅读并确认音频外发/费用告知，允许麦克风权限，再播放或说一段英语。
5. 上方显示识别原文，下方显示中文。点击“停止聆听”收尾；如急需结束，可再点“立即结束”，尾句可能不完整。

**不要把 Key 发给开发者或写入源码。** 用户自带 Key、账户额度、模型权限和网络访问能力；普通聊天产品订阅不等于 API 额度。仅填一家即可。OpenAI 和 Google 的账号/地区/访问政策应自行遵守；本项目不提供网络代理、破解或设备刷机。

### 可选：通过 USB 安装

先在设备上开启允许的 USB 调试并授权电脑；如果无需 ADB，也可直接侧载。

```bash
adb devices -l
adb install -r "dist/巴别塔-0.1.0-debug.apk"
```

只读诊断脚本：

```bash
bash scripts/device-check.sh
# 多设备时：
ANDROID_SERIAL=设备序列号 bash scripts/device-check.sh
```

脚本只读取系统版本、型号、ABI、屏幕信息，不读取密钥、不安装、不刷机。若厂商对第三方麦克风、联网、后台或安装签名设有额外限制，需使用厂商支持的方式解决；APK 不能绕过固件权限。

## 界面与交互

- 顶部：巴别塔名称、当前引擎、连接/收音/错误状态；点状态文字可查看完整提示。
- 中间：外语原文 / 中文两个字幕区。没有凭空生成逐句对应关系，译文相对原文可能有延迟。
- 底部：“跟随”与“开始/停止聆听”。触摸任意字幕区会暂停自动跟随，便于回看；重新勾选即可恢复。
- 为小屏减少固定控件占高；极短横屏使用整页滚动兜底，避免字幕区域变成零高度。主要阅读方式仍建议竖屏。
- 默认只显示文字，不播放译音。但两家模型的服务端仍生成音频，不承诺节约音频模型费用。

## 协议要点（2026-11-10 官方文档核验）

| 项目 | OpenAI | Google Gemini |
|---|---|---|
| 模型 | `gpt-realtime-translate` | `gemini-3.5-live-translate-preview` |
| 连接 | 专用 `/v1/realtime/translations` WebSocket | `v1beta.GenerativeService.BidiGenerateContent` WebSocket |
| 输入 | PCM16 LE / 单声道 / 24 kHz，200 ms | PCM16 LE / 单声道 / 16 kHz，100 ms |
| 中文 | `audio.output.language = zh`；未保证简繁控制 | `translationConfig.targetLanguageCode = zh-Hans` |
| 原文 | 显式启用 `gpt-realtime-whisper` 转写 | 启用 `inputAudioTranscription` |
| 译文 | `session.output_transcript.delta` | `serverContent.outputTranscription.text` |
| 正常收尾 | `session.close` → 等 `session.closed`，最多 15 秒 | `audioStreamEnd`，等待 5 秒；专页未保证最终完成握手 |

注意：Google **翻译专页原生 WebSocket 示例**把 `inputAudioTranscription` / `outputAudioTranscription` 放在 `setup.generationConfig` 内，通用 Live schema 的层级描述有所不同。本版按指定翻译模型专页实现，尚未用真实 Key 验证该差异。若真实 API 报字段错误，应依据当时专页/实际响应调整，不能宣称已经完成线上联调。

两家都采用连续音频处理，不能套用普通对话模型的 `response.create`、文本提示词或旧模型 turn 逻辑。静音也连续发送，不用客户端 VAD 偷删停顿。网络积压超过 128 KiB 会中止，避免不断增加延迟。

详见 [OpenAI 协议核验](<notes/openai-protocol.md>) 与 [Gemini 协议核验](<notes/gemini-protocol.md>)。官方来源：

- [OpenAI realtime translation 指南](https://developers.openai.com/api/docs/guides/realtime-translation.md)
- [OpenAI 客户端事件](https://developers.openai.com/api/reference/resources/realtime/translation-client-events.md)
- [OpenAI 服务端事件](https://developers.openai.com/api/reference/resources/realtime/translation-server-events.md)
- [Google Live Translate 指南](https://aistudio.google.com/docs/live-api/live-translate.md)
- [Google Live API 参考](https://aistudio.google.com/api-reference/live.md)

## 构建

标准环境：JDK 17、Android SDK Platform 35、Build Tools 34.0.0、Gradle 8.9 / Android Gradle Plugin 8.7.3。项目提供 Gradle Wrapper，Android Studio 也可打开。

```bash
export JAVA_HOME=/你的/JDK17/路径
export ANDROID_HOME=/你的/Android/sdk
./gradlew testDebugUnitTest lintDebug assembleDebug
```

本工作区已准备的隔离工具仅保存在 `.tools`，不修改系统 Java/SDK、不随源码包分发。在此工作区可运行：

```bash
bash scripts/build-local.sh
```

标准构建产物：`app/build/outputs/apk/debug/app-debug.apk`。`minSdk=23`，`targetSdk=35`，保留老设备兼容并处理 Android 15 的系统栏边距。**本次仅交付侧载测试版，未做商店上架认证**；商业发行需核对届时商店政策、适配新系统限制并用正式签名重新验收。

本应用仅 Java 字节码，无自带本机 `.so`，同一 APK 可适用支持的 ARM32/ARM64 等 Android 平台；这不等于已通过 X3 Pro/X5 真机认证。

## 测试与边界

本地测试覆盖协议 JSON、字幕分流/拼接、流式采样率转换、字节序、静音保留、分块一致性、有限字幕缓存，以及 Robolectric 模拟 Android 6/9/15 的界面启动与小屏布局。Android 9/15 使用 Native Graphics 真实字体度量，另测长字幕不会撑大面板或挤走停止按钮；Android 6 仅模拟启动兼容性。交付截图为 Robolectric 渲染的无网络界面演示，不是真机截图或真实翻译结果。详见 [验证报告](<VALIDATION.md>)。

未进行：真实服务商 Key 调用、实际翻译质量/端到端延迟测量、X3 Pro 或 X5 真机安装、长时间连续收音、不同固件密钥库可靠性验证。不能将离线测试视为这些测试已通过。

### 真机验收清单

- [ ] X3 Pro 正常安装启动；设置页记录 Android/API/分辨率；之后单独测 X5。
- [ ] 每家引擎分别用自己的有效 Key 测英语→中文；原文和中文都到达。
- [ ] 无效 Key、无额度、离线/切网、断流时有可理解的提示，麦克风确实停止。
- [ ] Key 保存后重启仍可使用；删除后重启不再存在；APK/源码不包含 Key。
- [ ] 最后一个词说完立即点停止，确认尾句收齐或明确提示不完整。
- [ ] 进入设置、切后台、锁屏后没有继续采集或上传；返回后不自动开启麦克风。
- [ ] 小屏大字、横竖屏、暂停跟随与回看、运行 30 分钟后的内存/温度/耗电可接受。
- [ ] 不同英语口音、数字、专名、噪声、多人重叠、其他外语均人工检查。

## 安全与后续发行

测试 APK 使用本工作区的调试签名。请保留工作区的签名文件，源码包不会包含签名私钥；若更换电脑后用不同签名重建，系统会拒绝覆盖安装。卸载重装会清除本机 Key 和设置，先确认能重新取得自己的 Key，再决定是否卸载。正式发行需另行管理发布签名。

这是个人设备、自带 Key 的首版。Android Keystore 可以保护落盘密钥，但不能保证在 root、调试、恶意固件、运行时注入或已解锁设备中绝对不可取出。Google API Key 必须遵循官方 WebSocket URL 参数认证，本项目不记录 URL、原始异常或请求日志。

公开分发/多人产品建议改成自有后端签发短期令牌、配额管理、正式发布签名和完整隐私政策；不要将开发者主 Key 内嵌到 APK。首次截图/录屏应避免包含真实对话内容。本版主字幕页未禁止截图，设置页禁止截图。
