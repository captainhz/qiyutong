# 祺语通 0.2.0 · 升级验证报告

日期：2026-11-10。**已完成四引擎接入代码、更名、系统卸载入口、离线验证与签名 APK 构建。未使用真实 Key 调用模型，未连接 X3 Pro / X5 实机。**

## 构建与测试结果

```bash
bash scripts/build-local.sh
# testDebugUnitTest lintDebug assembleDebug
```

最终结果：`BUILD SUCCESSFUL`。**93 项自动化测试全部通过，0 失败、0 错误、0 跳过。**

| 测试组 | 数量 | 核验范围 |
|---|---:|---|
| ActivityTest | 16 | API 23/28/35 模拟启动、小屏和长字幕布局、四选项、平台凭据/同意隔离、卸载确认/取消、应用更名与原包名、预览 |
| CaptionBufferTest | 4 | 原样拼接、8,000 字符上限、代理对安全、清空 |
| DoubaoProtocolTest | 20 | 官方 Protobuf 字段/编号、80 ms 音频、原译字幕、结束与取消区分、清空抑制旧句、错误与有界缓存 |
| EngineConfigTest | 12 | 四家 URL/认证、千问三平台端点、Token Plan 拒绝、音频参数、豆包指定源语言、不静默降级 |
| PcmConverterTest | 8 | PCM 小端、采样率与分块一致性、静音与时长保留、无效参数 |
| QwenProtocolTest | 14 | 3.8 精确 setup、item 分桶、增量与 final 覆盖、event 去重、清空后的旧句屏蔽、响应失败状态 |
| RealtimeStateTest | 5 | 取消不能声称收尾完成、正常完成、千问 incomplete、旧会话回调隔离、二进制豆包字幕分派 |
| TranslationProtocolTest | 14 | OpenAI/Gemini 原有配置、音频、字幕、收尾、错误协议回归 |

测试为离线、模拟及合成事件测试。没有打开真实麦克风/推理 WebSocket，也没有产生模型 API 费用。卸载测试仅验证发出的 Intent 和确认流程，**没有在宿主或设备上执行卸载**。

### UI 验证

- 320×408 px 可用窗口与 480×248 px 极短窗口，两个字幕视口均保留至少 60 px。
- 长字幕不撑大视口、不把停止按钮推至无限远处。
- API 28/35 使用 Robolectric Native Graphics 真实字体度量；API 23 仅做模拟启动兼容性。
- 预览来自应用 View 的离线渲染，不是真机截图；主界面示例字幕有明确演示标注。

预览：[主界面](<docs/previews/main-demo.png>) · [四引擎选项](<docs/previews/settings-empty.png>) · [千问配置](<docs/previews/settings-qwen.png>) · [豆包配置](<docs/previews/settings-doubao.png>) · [卸载入口](<docs/previews/settings-uninstall.png>)。

## APK 身份、签名与完整性

- 应用名：**祺语通**。
- 原包名保持 `com.babeltower.app`；`versionName=0.2.0`、`versionCode=2`。
- `minSdk=23`、`targetSdk=35`，无自带本机 `.so`。
- APK ZIP 完整性通过；`apksigner` v1 / v2 签名验证通过。
- 已与交付的巴别塔 0.1.0 APK 比较签名证书 SHA-256，**一致**。具备正常覆盖升级所需的包名、版本递增和签名前提；实际厂商系统是否允许覆盖尚未实测。
- 权限为 `INTERNET`、`RECORD_AUDIO`、`REQUEST_DELETE_PACKAGES`；新增卸载权限仅请求系统处理本应用，不能静默卸载。
- Lint：**0 errors、6 warnings**，均为中文 UI 的 `SetTextI18n` 国际化资源提示。未关闭检查或用 baseline 掩盖错误。
- `apksigner` 仍有标准 AGP META-INF 构建元数据的 v1 覆盖警告。本版为可调试测试签名，不是正式发行包。

APK：1,846,869 字节（约 1.76 MiB）。

APK SHA-256：

```text
c543496e57ec4f1cf0e0987713785f69e4eec6ce2c3accb914b62150c32a6234
```

新旧 APK 签名证书 SHA-256：

```text
4ef4576733d08838be7268191e8aeaaad0ccd3a543754979d0e7d07bc86af80e
```

## 接入与安全复审

- 千问精确使用 `qwen3.8-livetranslate-flash-realtime`，不换用 3.5/旧 qwen3；初始化、16 kHz 音频及 session.finish 按 3.8 官方文档。
- 千问平台独立凭据槽，避免把百炼 Key 自动发给千问平台；平台变化重新要求音频外发确认。
- 豆包使用 AST v2 官方二进制 Protobuf、资源 ID 10053、field 14 binary_data，新版 X-Api-Key 认证，不混用方舟聊天接口。
- 所有引擎先等配置确认才开麦；正常停止先排空当前采集线程回调再发结束事件；退出前台直接中止，旧会话回调按代次隔离。
- 千问 final 替换而不是追加；清空时屏蔽已见 item 后续事件。屏蔽与去重有容量上限，极古老 ID 超过窗口后会淘汰，这是有界内存取舍。
- 豆包 151 取消与 152 正常完成分离；取消提示可能不完整，不声称字幕已完整收尾。
- 只记录/显示固定安全错误类别，不回显原始服务端异常、认证 URL 或凭据。
- 卸载按钮在应用内说明之后，才发出 `ACTION_DELETE` 指向当前包；取消不发 Intent，最终执行由 Android 控制。

## 明确保留的验证缺口

1. **四家真实 Key 联调均未完成**，账号开通/权限/地区/额度需要用户自行配置后检查。
2. 豆包 Partial/End 文本的增量语义未由官方充分说明：本版临时显示最新片段，以 End 文本提交正式字幕；需要云端实测，不能声称逐字字幕体验已验证。
3. Google 翻译专页与通用 Live schema 的 transcription 配置层级差异沿用原版说明，尚未线上验证。
4. 千问生产环境官方建议后端签发临时凭据；本版为个人自带凭据直连，无自动签发/续期后端。
5. X3 Pro / X5 安装、覆盖升级、实际卸载、麦克风驱动、密钥库、长时间稳定性、耗电与翻译延迟均未实测。

下一步请先在 X3 Pro **覆盖安装**，不要为了升级先卸载，以免清除旧版凭据。安装和各家配置见 [使用说明](<README.md>)。
