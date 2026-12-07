# 赤兔轻控 0.2.0

面向已绑定台铃账号的轻量 Android 控车工具。支持管理账号车辆、选择当前车辆，并分别保存车辆蓝牙授权、地址、备注与设置快照。包名 `com.chitu.lite`，需要 Android 12 或以上版本。

## 安装与升级

- 正式签名 APK 在 [GitHub Releases](https://github.com/Tediang/chitu-lite/releases) 发布。Android 覆盖升级要求包名和签名证书一致，且版本号符合系统升级要求。
- Windows 本地开发构建使用当前机器的 `build/local-debug.jks`。GitHub Actions 每次生成临时开发签名，适合全新安装验证。
- 旧版使用本地开发签名，切换到新的正式签名需要先卸载。卸载会删除本机账号与车辆数据。可在卸载前按需逐车导出可分享的授权，重新安装后再导入或重新登录、同步。

## 使用

底部有三个页面：

- **控车**：查看当前车、连接与认证后手动解锁/锁车；设置感应、距离和提示音。
- **车辆**：登录并同步账号已绑定车辆，选择当前车；可改本机备注、分享钥匙或仅从本机移除。
- **我的**：登录账号、同步车辆、导入分享钥匙、查看脱敏连接记录或清除本机数据。

首次添加账号车辆时，输入手机号并完成台铃人机验证及短信登录，然后同步车辆列表。选择车辆后下载其蓝牙授权；云端授权下载可能更新台铃服务端的“当前使用车辆”。本地切换不请求云端。离线控制使用本机保存的车辆授权。

从旧版导入钥匙文件时，选取分享文件并输入分享密码。新版导出仅包含当前选中车辆的赤兔 ECUV2 蓝牙授权，不含账号会话、手机号或其他车辆。导入后仍须靠近车辆完成蓝牙认证。

## 多车与感应说明

每辆车的授权、蓝牙地址、备注、连接身份及感应/距离/声音回读分别保存。设置页面显示最近一次从车辆读到的值；切换车辆不会自动修改其他车的控制器设置，也不会解除手机系统配对。

系统 HID/配对由 Android 与车辆共同维持。已配对车辆即使不是 App 当前选择项，仍可能被手机系统感应；各车开关独立保存，但不能保证切换页面会暂停其他车辆的系统感应。

识别为赤兔的车型可以进入授权核对；无法确认车型时需用户确认，最终仍要求控制器协议为 ECUV2（`modelType=8`）。已知不兼容协议会禁止控制。还没有在第二辆实车上验证，因此以实际授权与协议校验为准，不保证所有叫“赤兔”的车辆均兼容。

## 安全边界

本地授权由 Android Keystore 加密。钥匙分享是可导入的凭据副本，不是台铃服务器创建的独立子钥匙：没有单独撤销、限时有效或远程失效功能。请只分享给可信的人，并使用独立强分享密码，通过安全渠道分别传文件和密码。

App 仅提供手动解锁/锁车及已实现设置，不提供绑定、解绑、行驶电源或龙头锁操作。日志不包含车辆密码或云端令牌。账号登录和真实车辆操作尚须在用户手机/车辆上验证；开发机模拟器测试不能替代实车测试。

## 本地构建

在 Windows 安装 PowerShell 7、JDK 17 或 21、Android SDK Platform 35 和 Build Tools 36.0.0。脚本优先从 `JAVA_HOME` 和 `ANDROID_HOME` 找工具，也支持通过 `-Jdk` 和 `-Sdk` 传入路径。以下命令从仓库根目录运行。

```powershell
pwsh -NoProfile -File ./chitu-lite/build.ps1
```

脚本先运行 JVM 检查，再构建并验证开发 APK，输出为 `chitu-lite/build/chitu-lite-0.2.0.apk`。设备与模拟器验证见 [TESTING.md](TESTING.md)，第三方依赖见 [依赖声明](libs/THIRD_PARTY_NOTICES.txt)。

## 正式签名和 GitHub Actions

将现有发布密钥放入 `chitu-lite/signing/`，复制 [keystore.properties.example](keystore.properties.example) 为 `chitu-lite/keystore.properties` 并填写实际配置。相对密钥路径以 `chitu-lite/` 为基准。保留密钥和密码的安全备份，后续正式版本需要同一签名才能覆盖升级。

```powershell
pwsh -NoProfile -File ./chitu-lite/build.ps1 -Release
```

输出为 `chitu-lite/build/chitu-lite-0.2.0-release.apk`。`-Release` 也支持使用环境变量 `ANDROID_KEYSTORE_PATH`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD`，设置其中任一个时，四项均需提供。

GitHub Actions 使用仓库的以下 Secrets。密钥文件和本地属性文件由 Git 忽略。

| Secret | 值 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 发布密钥文件的 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 签名别名 |
| `ANDROID_KEY_PASSWORD` | 签名私钥密码 |

`main` 和拉取请求运行开发构建。需要预检签名时，可在 Actions 的 **Android build** 中选择 `main` 并勾选 `build_release`，下载签名 APK 和 SHA-256 校验文件。推送与应用版本一致的 `v*` 标签会发布 GitHub Release。
