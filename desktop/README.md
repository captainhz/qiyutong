# 祺语通 0.4.0 · 从 Mac 配置 Key

1. 给 X3 Pro 安装最新版祺语通，USB 连接电脑并在办公本上打开「设置 → 从电脑配置 Key」。
2. 在项目的 `dist` 目录双击「在Mac上配置Key.command」。填入办公本显示的 8 位配对码，按需粘贴千问百炼北京和豆包同声传译 2.0 的 API Key。
3. 点「加密发送」。核对办公本上列出的引擎，点「加密保存」。留空的引擎保留原值。Mac 显示保存回执后，可在办公本上单独运行「测试连接（不录音）」。

启动器可使用项目自带的 Java 和 ADB。脱离项目使用时，把启动器与 JAR 放在同一目录，准备 Java 11+ 和 Android Platform Tools，并保证 `adb` 在启动器的 PATH 内。USB 同时连接多台安卓设备时，请先只保留目标设备。

配对仅在办公本打开配对弹窗时有效。8 位配对码两分钟后失效，连续三次失败后关闭。双方通过 Bouncy Castle J-PAKE（RFC 8236）确认会话密钥，HKDF-SHA256 派生双向密钥，凭据和保存回执经 AES-GCM 认证加密。办公本端沿用 Android Keystore 加密存储。配置工具不落盘保存输入值，取消、过期或断连会关闭会话。办公本确认且电脑回传提交指令后才会写入。

本次 X3 Pro 升级包关闭了应用调试，并沿用本机 0.3.0 测试证书以支持覆盖安装。

## 本机重新构建

```bash
bash scripts/build-local.sh testDebugUnitTest lintDebug assembleRelease -PlocalUpgradeSigning macSetupJar
python3 scripts/package.py
```

APK 在 `app/build/outputs/apk/release/`，Mac JAR 在 `app/build/mac-setup/`。本机升级签名依赖已有测试证书，换机重新生成的测试证书不能用于覆盖旧包。
