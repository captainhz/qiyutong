# 巴别塔 0.1.0 · 本地验证报告

验证日期：2026-11-10。结论：**源码、测试和可侧载 Debug APK 已交付准备完成；尚未完成模型真实 Key 联调或讯飞真机验收。**

## 最终构建

执行：

```bash
bash scripts/build-local.sh
# 对应 testDebugUnitTest lintDebug assembleDebug
```

结果：`BUILD SUCCESSFUL`，34 个自动化测试全部通过，0 失败、0 错误、0 跳过。

| 测试组 | 数量 | 内容 |
|---|---:|---|
| TranslationProtocolTest | 14 | 两家配置/音频/字幕/关闭事件；无普通 Realtime 协议混用；不呈现原始错误密钥内容 |
| PcmConverterTest | 8 | PCM16 小端、不同采样率、流式分块相位、静音保留、时长、无效参数 |
| CaptionBufferTest | 4 | 中英文增量原样拼接、缓存上限、UTF-16 代理对安全裁剪、清空 |
| ActivityTest | 8 | Android API 23/28/35 启动、小屏/横屏兜底、长字幕不撑大视口、启动不自动收音、无密钥预览 |

### 布局验证的具体范围

- 320×408 px 可用窗口：上下字幕滚动视口各至少 60 px。
- 480×248 px 极短窗口：整页滚动兜底，字幕视口不坍缩。
- 输入数千字符后：两字幕视口高度不变，不把停止按钮挤到无限远处。
- API 28 / 35 使用 Robolectric **Native Graphics**，以原生字体度量测量与绘制。此前 Legacy Graphics 的固定字体度量导致两个小屏断言失败；切换真实度量后通过，并未降低断言阈值。
- API 23 使用 Legacy Graphics，只验证启动兼容，不把其测量值当作视觉验收。

界面演示图由 Android View 在 Robolectric 下渲染，**非 X3 Pro/X5 真机截图，文字是明确标注的离线示例，不是真实模型翻译**：

- [主界面演示](<docs/previews/main-demo.png>)
- [Key 设置页](<docs/previews/settings-empty.png>)

## Lint 和签名

- Android Lint：**0 errors、6 warnings**。六项均为 `SetTextI18n`，即当前中文界面部分文字尚未迁移到可国际化资源；未禁用错误检查、未使用 baseline 掩盖失败。
- `apksigner verify --verbose --print-certs`：验证通过；v1 / v2 签名均有效，可兼顾 Android 6 和更新版本。
- `apksigner` 保留一条标准构建元数据的 v1 签名覆盖警告，位置为 META-INF 下的 AGP app metadata；本版不是无警告或正式发布签名包。
- `aapt dump badging`：应用名“巴别塔”，包名 `com.babeltower.app`，版本 `0.1.0`，`minSdk 23`，`targetSdk 35`。
- 声明权限仅 `INTERNET`、`RECORD_AUDIO`；无外部存储权限。
- APK 为可调试测试构建，签名证书为 Android Debug；不能用作正式商店发行版本。
- APK ZIP 完整性检查通过，无自带 `.so`，不按 ARM32/ARM64 分包；厂商固件兼容性仍需实测。

APK 大小：1,404,517 字节（约 1.34 MiB）。

APK SHA-256：

```text
7db11d7dbe25d051d3f29711f9d7ffe1620343cfce4578212c00473c93b3d6d4
```

调试签名证书 SHA-256：

```text
4ef4576733d08838be7268191e8aeaaad0ccd3a543754979d0e7d07bc86af80e
```

## 独立代码复审与已修复项

- 正常停止时，保留最后一次有效 AudioRecord 部分读取；音频回调按 FIFO 排空后，再发送服务端关闭/停流消息，避免先关流再丢掉本地尾音。
- 退出前台立即中止，不排空上传；旧会话回调以代次隔离，不进入新会话。
- 小屏减少固定控件；字幕容器采用固定可用高度，避免外层 ScrollView 把长字幕测量为无限高。
- Key 删除检查持久化提交结果，失败时不宣称已成功删除。
- 新 Android 数据备份和设备迁移规则显式排除应用数据；设置页启用防截图。

这些是代码级和本地测试结论，不构成真实麦克风驱动、网络或服务商行为保证。

## 必须在设备上完成的下一步

1. X3 Pro 安装 APK、授予麦克风权限，记录设置页中的系统版本和屏幕参数。
2. 分别配置用户自己的 OpenAI / Google Key，验证英文原文和中文字幕都实际到达。
3. 优先核实 Google 翻译专页和通用 Live schema 的 transcription 配置层级差异；本版跟随指定模型专页，不能把协议单元测试当作线上已接受该配置的证据。
4. 验证停止尾句、断网/切网、锁屏/后台、Key 重启保存/删除、持续运行温度和耗电。
5. 之后再用 X5 单独验证；不以 X3 Pro 的结果代替 X5。

**未做、也未声称做过：真实 Key/付费 API 调用、端到端延迟或译文质量测量、任一讯飞设备的真机安装、固件专有权限测试、长时间稳定性测试。**

完整安装和验收说明见 [README](<README.md>)。
