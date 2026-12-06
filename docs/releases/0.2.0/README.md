# 祺语通 · Qiyutong 0.2.0

原“巴别塔”的升级版，面向可侧载 APK 的讯飞 X3 Pro / X5。原生 Android **前台双语字幕**：上方外语原文，下方中文译文。**尚未在 X3 Pro / X5 上实测，四家服务商也尚未使用真实 Key 联调。** 本地测试通过不等于固件兼容、网络连接或翻译质量已验收。

## 0.2.0 更新

1. 桌面、主界面与设置中文名改为 **祺语通**。
2. 新增 **千问 3.8 LiveTranslate** 和 **豆包同声传译 2.0**；保留 OpenAI、Google，四选一，不同时请求多家或偷偷替换模型。
3. 设置新增 **“卸载祺语通”**，由 Android 系统最终确认；不静默卸载其他应用。
4. 保留原应用 ID `com.babeltower.app`、密钥库别名和签名，版本号升为 `0.2.0 / versionCode 2`。**直接覆盖安装，不需要先卸载旧版**；原 OpenAI / Google Key 和字号等设置继续使用。
5. 各平台音频外发确认分开；千问北京、新加坡、千问平台的凭据和同意记录独立保存，不向另一平台发送已有 Key。

## 安装与开始

要求 Android **6.0 / API 23 或以上**，可安装第三方 APK、允许麦克风权限，并能访问所选官方服务。使用交付的祺语通 0.2.0 Debug APK，通过设备文件管理器侧载；也可 USB 安装：

```bash
adb devices -l
adb install -r "dist/祺语通-0.2.0-debug.apk"
```

操作：**更多 → 设置 · API Key → 选择引擎 → 配置凭据 → 保存凭据 → 返回 → 开始聆听**。只配一家即可。首次使用某个服务商会提示音频外发及费用，然后申请麦克风权限。不要把真实 Key 发给开发者、写进源码或包含在问题截图里。

如果设备系统拒绝覆盖安装，先检查签名/包名与厂商限制，不要直接卸载以免丢失本机凭据。普通聊天订阅并不等于 API 额度，用户需自行开通对应模型并遵守服务商地区/使用规则。

## 四家引擎如何配置

| 界面选项 | 实际模型 / 服务 | 凭据与注意事项 |
|---|---|---|
| OpenAI · Realtime Translate | `gpt-realtime-translate` | OpenAI API Key；使用专用 realtime translations 端点，非普通 Realtime |
| Google · Gemini Live Translate | `gemini-3.5-live-translate-preview` | Gemini Developer API Key；非 Vertex 服务账户文件 |
| 千问 3.8 LiveTranslate | `qwen3.8-livetranslate-flash-realtime` | 选择百炼北京、新加坡或千问平台，与对应地域/平台 Key 匹配；不可用 Token Plan `sk-sp-` Key |
| 豆包同声传译 2.0 | AST v2，`volc.service_type.10053` | 火山引擎**新版语音控制台** API Key，并开通同传 2.0；不是方舟聊天模型 Key |

### 千问

- 百炼北京/新加坡使用官方仍支持的 DashScope 兼容域名，无需额外输入 WorkspaceId；未实现新的 WorkspaceId 专属域名配置。
- 千问平台使用 `maas.qianwenaiapi.com` 的按量付费接口，不能拿 Token Plan 专用 Key 混用。
- 三个平台单独保存凭据，切换后需配置对应 Key；尚未点保存的输入不会跨面板保留。
- 使用 3.8 原生文本输出与自动源语言识别，**没有冒用 3.5 或旧版 qwen3 翻译模型**。
- 官方生产安全建议使用后端签发的临时凭据，而非分发长期主 Key。本个人自带凭据测试版会在本机加密保存用户输入，不提供凭据签发后端、不自动续期；临时凭据到期后应重新配置。公开发布前应改为安全后端方案。

### 豆包

- 使用 [火山引擎新版语音控制台](https://console.volcengine.com/speech/new) 的 `X-Api-Key` 认证。**本版不支持旧版 AppID + Access Token 组合**，不要把 Access Token 当成新版 Key 输入。
- 文字同传使用 `s2t`，目标固定中文；官方要求指定源语言。默认英语，可在设置选择日语、韩语、法语等，不宣称任意外语自动识别。
- 官方接口使用 **Protobuf 二进制帧**，不是 JSON 包装，也不是普通豆包聊天模型。
- 官方对 `SubtitleResponse.text` 是否为增量/累计文本未给出足够明确保证。本版把 Response 作为**最近的临时片段**展示，只把 End 的完整文本提交到字幕历史；临时字幕可能跳变。该策略需真实服务联调确认，不能据离线测试宣称逐字同传效果已验收。

## 卸载

进入 **更多 → 设置 · API Key → 向下滚动至“应用管理” → 卸载祺语通**。先显示应用内说明，再打开系统卸载确认；取消不会发起卸载。

- 卸载会删除本机保存的凭据与设置。
- 卸载不会注销云服务商账户、撤销 API Key 或自动关闭云服务计费。
- 若专用设备固件不提供卸载入口，会提示去系统应用管理处理；不能绕过厂商策略。
- 新增 `REQUEST_DELETE_PACKAGES` 权限仅用于请求系统卸载当前应用，不获取静默删除能力。

## 字幕、隐私与生命周期

- 上下两条独立字幕流，不凭空假设原文和译文逐句严格对应。默认只显示文字、不播放译音。
- OpenAI/Google 仍可能在云端生成音频，不承诺因客户端不播放而减免音频费用；千问使用 text-only，豆包使用 s2t。
- 自动跟随可暂停；触摸字幕区会暂停跟随，底部重新勾选可恢复。字号 18–36 sp。
- 清空会同步清除协议显示缓存；千问与豆包已识别的当前句后续最终事件不会把刚清掉的内容重新显示。
- 每条可见字幕流最多约 8,000 个 UTF-16 字符，内存缓存有界。字幕、音频不落盘，无遥测，不经过开发者服务器。
- AES-GCM + Android Keystore 保存凭据；设置页防截图；禁用备份、设备迁移与明文网络。密钥库不可用时不降级为明文。
- 收音时亮屏；进入设置、切后台或锁屏立即停止收音与连接。**没有后台/锁屏翻译功能。**
- 正常停止先排空已采集的最后音频，再请求服务端收尾。立即结束、断网、取消或超时时明确提示可能不完整。不自动重试扣费。
- 网络发送积压超过 128 KiB 会中止，避免字幕延迟无限累积。

## 协议摘要

| 引擎 | 音频输入 | 初始化与关闭 |
|---|---|---|
| OpenAI | PCM16 LE / mono / 24 kHz，200 ms | `session.created → session.update → session.updated`；`session.close → session.closed` |
| Google | PCM16 LE / mono / 16 kHz，100 ms | `setup → setupComplete`；`audioStreamEnd` 后等待 5 秒，未承诺最终完成握手 |
| 千问 3.8 | PCM16 / mono / 16 kHz，100 ms | `session.created → session.update → session.updated`；`session.finish → session.finished` |
| 豆包 AST 2.0 | PCM16 LE / mono / 16 kHz，80 ms | Protobuf `100 → 150`，音频 `200`；`102 → 152`，取消 `151` 与完成严格区分 |

千问按 item / response ID 分桶：delta 累加，最终文本替换，避免 final 重复显示；event_id 与已清空 item 均采用有界缓存。豆包音频实际字段是官方 schema 的 `source_audio.binary_data`（field 14），不能把示例表格里的 `data` 当成相同的 wire 字段。

Google 翻译专页把 transcription 配置放在 `setup.generationConfig` 内，通用 Live schema 的描述有所不同。本版跟随指定模型专页，尚未通过真实 Key 验证该差异。

官方协议研究及出处：[OpenAI](<notes/openai-protocol.md>)、[Google](<notes/gemini-protocol.md>)、[千问 3.8](<notes/qwen-protocol.md>)、[豆包 AST 2.0](<notes/doubao-protocol.md>)。

主要官方来源：

- [OpenAI realtime translation](https://developers.openai.com/api/docs/guides/realtime-translation.md)
- [Google Live Translate](https://aistudio.google.com/docs/live-api/live-translate.md)
- [千问 3.8 模型页](https://help.aliyun.com/zh/model-studio/qwen3-8-livetranslate-flash-realtime)
- [千问平台 WebSocket 协议](https://platform.qianwenai.com/docs/api-reference/speech-translation/livetranslate-realtime/websocket-access.md)
- [豆包同声传译 2.0 API](https://docs.volcengine.com/docs/zh/doubao-voice/simultaneous-interpretation2-0-api-access-documentation.md)

## 构建与测试

环境：JDK 17、Android SDK 35、Build Tools 34.0.0、Gradle 8.9、AGP 8.7.3。豆包 schema 使用 Protobuf 插件 0.9.4 / protoc 3.25.5 / Android lite runtime 3.25.5 生成代码。

```bash
export JAVA_HOME=/你的/JDK17/路径
export ANDROID_HOME=/你的/Android/sdk
./gradlew testDebugUnitTest lintDebug assembleDebug
# 本工作区已有隔离工具时：
bash scripts/build-local.sh
```

构建产物为 [app-debug.apk](<app/build/outputs/apk/debug/app-debug.apk>)。`minSdk=23`，`targetSdk=35`；应用本身不带本机 `.so`，不按 ARM32/ARM64 分包。内部包名保留旧名是为了覆盖升级，不是桌面显示错误。

测试含四家 wire 配置、Protobuf 字段、字幕最终覆盖/去重/清空、音频采样率转换、取消与完成区分、凭据平台隔离、卸载确认、API 23/28/35 模拟启动和小屏布局。详情见 [验证报告](<VALIDATION.md>)。

源包包含必要官方 schema 及来源说明，不包含 API Key、调试签名私钥、构建缓存、工具链或下载的原始参考归档。请保留本工作区调试签名用于后续覆盖更新；换签名重建会被系统拒绝覆盖。

## 真机验收清单

- [ ] X3 Pro 从 0.1.0 覆盖升级，桌面名为祺语通，旧 Key / 字号仍保留。
- [ ] 四家分别用有效凭据实测英语原文及中文；千问平台/地区匹配，豆包源语种设置正确。
- [ ] 豆包临时片段与最终字幕表现、千问 final 去重及两家清空后不复活旧句。
- [ ] 网络中断、无效/过期 Key、无额度时停止收音并正确提示。
- [ ] 正常停止尾句、立即结束、锁屏/后台、30 分钟运行的耗电/温度。
- [ ] 取消卸载保留应用；确认后系统正确卸载，只删除祺语通。
- [ ] X5 单独验收，不用 X3 Pro 的结果代替。

**未进行：真实 Key 或付费 API 调用、X3 Pro/X5 安装或卸载、翻译质量与延迟测量、长时间真机运行、厂商密钥库/麦克风驱动测试。** 界面预览是 Robolectric 渲染的离线演示，不是真机截图或真实翻译。
