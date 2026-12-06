# 祺语通 0.3.0 · 优化验证报告

日期：2026-11-10。**模型顺序、中文优先 2:1、墨水屏模式、模型连接测试及互动 HTML 已实现并离线验证。尚未完成真实 Key 联调或 X3 Pro / X5 真机验收。**

## Android 构建与回归

```bash
bash scripts/build-local.sh
# testDebugUnitTest lintDebug assembleDebug
```

结果：**141 项测试通过，0 失败 / 错误 / 跳过，BUILD SUCCESSFUL**。

| 测试组 | 数量 | 范围 |
|---|---:|---|
| ActivityTest | 24 | 固定模型顺序、中文置顶 2:1、小屏与极短横屏、停止按钮可见、长字幕、两种假设密度的 1920×2560、墨水屏模式、测试前同意/无 Key/离开取消、原有 UI 回归 |
| ConnectionProbeTest | 40 | 四家会话握手、不是 HTTP101 即成功、无音频、错误/超时/取消/旧回调、发送及关闭失败、资源释放、消息限额 |
| CaptionBufferTest | 4 | 字幕拼接、上限、UTF-16 安全裁剪、清空 |
| DoubaoProtocolTest | 20 | Protobuf 字段、字幕、取消与完成、清空抑制旧句 |
| EngineConfigTest | 12 | 官方端点与认证、平台、音频参数、非法配置拒绝 |
| PcmConverterTest | 8 | 小端 PCM、重采样、流式相位、静音与时长 |
| QwenProtocolTest | 14 | 3.8 配置、分桶、delta/final、去重、清空、错误 |
| RealtimeStateTest | 5 | 取消不误报收尾、正常完成、incomplete、旧会话、豆包二进制分派 |
| TranslationProtocolTest | 14 | OpenAI / Google 原有协议回归 |

连接测试单元测试使用 FakeWebSocket，不打开真实服务商连接，不产生模型费用；UI 测试没有触发真实麦克风或系统卸载。

### 新布局的验证边界

- 字幕面板的布局权重为中文 2、外文 1。比例是**扣除顶部/底部控件后的字幕面板**，不是声称所有屏幕像素都用于字幕。
- 中文先于外文，面板高度约 2:1；在 320×408、480×248 的模拟窗口中验证，保留原来的两条字幕视口至少 60px 断言，没有降低阈值。
- 极短窗口只滚动字幕容器，头部和停止按钮不随长字幕滚走；测试断言停止按钮位于窗口内。
- 加入 1920×2560 像素、240 / 320 两种假设逻辑密度的模拟布局。它们不是实测 X3 Pro densityDpi。
- API 28/35 使用 Native Graphics；API 23 仅验证模拟启动。
- 默认白底黑字，墨水屏模式将字幕重绘合并到约 350ms、关闭音量动画、计时降为 5 秒一次。未调用厂商私有刷新 SDK，未验证物理残影。

## 真实连接测试的实现范围

APK 需用户明确点击“开始测试”才发送凭据。输入框非空时测未保存输入，留空时读取当前平台保存的 Key；测试不会自动保存凭据。

- OpenAI / 千问：等待 created 后发 setup，等待 updated。
- Google：onOpen 发 setup，等待 setupComplete。
- 豆包：二进制 StartSession，等待二进制 SessionStarted。
- 只有收到对应 ready 才报告配置受理，HTTP 101 不算通过。
- 不调用 Microphone / AudioRecord，不发送 audio 消息。
- 25 秒超时；成功发送 finish/close，2 秒仍未关闭强制 cancel。完成只代表会话就绪，不代表翻译效果。
- 修改凭据、引擎、地域、源语言，或离开前台均取消旧测试；generation 阻止旧回调污染新状态。未确认弹窗也在离开时关闭。
- 不回显原始 URL / 服务端内容 / Throwable。超过 64K 字符的文本、64KiB 二进制或过深 JSON 会拒绝；限制发生在 OkHttp 回调后，不能阻止其自身组装超大消息。

## HTML 浏览器验证

**16 项 Playwright 测试通过**，Chrome 桌面与移动端布局均检查。覆盖模型顺序、中文置顶及 2:1、墨水屏切换、示例凭据隔离、测试结果模拟和切平台取消、字号、字幕、卸载、图像和重置。未观察到页面 HTTP / WebSocket 外部请求，无未捕获 JS 错误。

HTML 的测试按钮明确标为演示，不能用其结果判断真实模型可用。所有资源内嵌，不依赖 CDN，也未部署到外部站点。

## X3 / X3 Pro / X5 资料与真机状态

- 型号定位已纠正为**智能办公本**，不是双屏翻译机。
- X3 / X3 Pro 的公开发布报道与参数库交叉支持 **10.65 英寸 E Ink、1920×2560、300 PPI**；X5 实机评测给出同样屏幕参数。
- X3 Pro 的 Android 系统版本没有获得官方一手或用户真机确认；逻辑密度、窗口 dp、固件/沙箱麦克风权限仍未知。
- 本轮执行 `adb devices -l` 返回空设备列表。**未连接真机，也没有测得用户设备参数**。
- 设置新增运行时参数和复制按钮，以设备报告的窗口、密度为准；物理 PPI 不当作 Android densityDpi。
- 证据等级、官方类别来源、发布报道、参数库矛盾和采集清单详见 [设备研究](<notes/x3-pro-device.md>)。

## APK、签名和 Lint

- 名称：祺语通；包名 `com.babeltower.app` 不变；`versionCode=3 / versionName=0.3.0`。
- `minSdk=23`、`targetSdk=35`。权限仍为 `INTERNET`、`RECORD_AUDIO`、`REQUEST_DELETE_PACKAGES`，本次没有增加权限。
- APK ZIP 完整性通过，无自带 `.so`。
- v1 / v2 签名验证通过，证书与之前版本一致。具备正常覆盖升级的包名、版本递增和签名前提；实际固件允许与否仍待测试。
- Lint：**0 errors、7 warnings**，均为 `SetTextI18n`，没有关闭错误检查或用 baseline 掩盖失败。
- 保留 AGP META-INF 元数据的 v1 签名覆盖警告；Debug 可调试构建不作为正式生产签名版本。

APK 大小：1,869,909 字节（约 1.78 MiB）。

APK SHA-256：

```text
feae6247c2bbb744bc4001e092f6c7c87923ce154f28dced7e2a50b157af6201
```

签名证书 SHA-256：

```text
4ef4576733d08838be7268191e8aeaaad0ccd3a543754979d0e7d07bc86af80e
```

## 视觉证据

下列均为**离线渲染，不是真机截图或真实翻译结果**：

- [1920×2560 模拟布局](<docs/previews/main-tablet-1920x2560.png>)
- [小窗口中文优先主界面](<docs/previews/main-demo.png>)
- [模型顺序](<docs/previews/settings-empty.png>)
- [真实测试按钮与墨水屏设置](<docs/previews/settings-test.png>)
- [互动 HTML 桌面截图](<docs/previews/interactive-preview-desktop.png>)

## 仍待实际验证

四家真实 Key 与账号权限、Google 配置层级差异、豆包临时字幕语义、实际收音和翻译质量、X3 Pro / X5 固件与 APK 沙箱、覆盖安装、墨水残影、网络故障、长时间温度/耗电、真实卸载，均不能由本地测试代替。

建议覆盖安装后先“复制设备参数”，再分别运行“测试连接”和短段英语翻译。不要先卸载旧版，也不要把 Key 发给开发者。详见 [使用说明](<README.md>)。
