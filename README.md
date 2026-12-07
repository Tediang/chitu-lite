# 赤兔轻控

赤兔轻控是台铃赤兔电动车的 Android 蓝牙控车工具，定位于官方「台铃智能」App 的下下下位轻量替代。

App 非常小巧，启动快，无广告，不连接互联网（当然也没有地图功能）。仅支持赤兔 ECUV2 车辆，可通过蓝牙手动或自动感应解锁和锁车。

## 快速开始

使用前，请确认账号已通过官方 App 绑定车辆。

1. 在「我的」页面填写手机号并登录（短信验证仅用于登录）。登录成功后可查看账号已绑定的车辆。
2. 选定车辆，到电动车附近，点击「连接车辆」。
3. 连接成功后，可点击「解锁」或「锁车」，也可设置蓝牙自动感应、距离和提示音。

需要 Android 12 或以上版本，应用包名为 `com.chitu.lite`。车型限制、安装升级和钥匙分享见 [Android 工程说明](chitu-lite/README.md)。

## 界面预览

<table>
  <tr>
    <td align="center"><img src="chitu-lite/docs/images/control.png" alt="控车页面显示当前车辆、连接状态和解锁锁车按钮" width="240"><br>控车</td>
    <td align="center"><img src="chitu-lite/docs/images/account-and-keys.png" alt="我的页面提供账号同步与车辆蓝牙钥匙管理" width="240"><br>账号与钥匙</td>
    <td align="center"><img src="chitu-lite/docs/images/dark-mode.png" alt="深色模式下的控车页面" width="240"><br>深色模式</td>
  </tr>
</table>

截图来自 Android 模拟器，使用示例账号和车辆数据。

## 本地构建

在 Windows 准备 PowerShell 7、JDK 17 或 21，以及 Android SDK Platform 35 和 Build Tools 36.0.0。要把 APK 安装到设备，再安装 Android SDK Platform Tools。依赖 JAR 已随仓库提供。

### 开发 APK

从仓库根目录运行：

```powershell
pwsh -NoProfile -File ./chitu-lite/build.ps1
```

脚本优先使用 `JAVA_HOME` 和 `ANDROID_HOME`，也可用 `-Jdk` 和 `-Sdk` 指定安装目录。构建会运行 JVM 检查，签名并验证 APK。首次构建会在 `chitu-lite/build/` 生成本机开发签名。

当前开发包输出为 `chitu-lite/build/chitu-lite-0.2.0.apk`。在设备上开启 USB 调试并连接后，可以安装：

```powershell
adb install -r ./chitu-lite/build/chitu-lite-0.2.0.apk
```

### 正式签名 APK

将 [keystore.properties.example](chitu-lite/keystore.properties.example) 复制为 `chitu-lite/keystore.properties`，填入正式密钥路径、别名和密码，再从仓库根目录运行：

```powershell
pwsh -NoProfile -File ./chitu-lite/build.ps1 -Release
```

当前正式包输出为 `chitu-lite/build/chitu-lite-0.2.0-release.apk`。正式发布应沿用相同的签名证书以支持覆盖升级。环境变量和仓库 Secrets 的配置见 [正式签名和 GitHub Actions](chitu-lite/README.md#正式签名和-github-actions)。

### Android Studio 或 Gradle

在 Android Studio 中打开 `chitu-lite/`，用 JDK 17 同步项目。也可使用本机安装的 Gradle 8.10.2 从仓库根目录构建。首次解析 Gradle 插件及其依赖需要联网。

```powershell
gradle -p chitu-lite :app:assembleDebug
```

输出为 `chitu-lite/app/build/outputs/apk/debug/app-debug.apk`，使用 Gradle 默认的开发签名。运行项目的 JVM 检查或生成正式签名 APK 时，使用上面的 PowerShell 脚本。

## CI 构建

`main` 和拉取请求自动构建开发 APK。正式签名预检可在 `main` 手动运行 **Android build**，勾选 `build_release`。完工后从运行页面的 **Artifacts** 下载 APK，正式签名构建还会提供 SHA-256 校验文件。推送与应用版本一致的 `v*` 标签（如 `v0.2.0`）会发布 GitHub Release。 [GitHub Actions](https://github.com/Tediang/chitu-lite/actions) · [GitHub Releases](https://github.com/Tediang/chitu-lite/releases)

## 项目文件

| 路径 | 内容 |
| --- | --- |
| `chitu-lite/app/` | Android 源码与 JVM 检查 |
| `chitu-lite/build.ps1` | 构建、签名和 APK 校验 |
| `chitu-lite/qa-sources/` | 设备与模拟器测试源码 |
| `.github/workflows/android.yml` | GitHub Actions 构建与发布 |

## 许可证

项目源码和文档采用 MIT 许可证。仓库附带的 OkHttp、Okio 和 Kotlin 标准库采用 Apache License 2.0。 [MIT 许可证](LICENSE) · [第三方依赖声明](chitu-lite/libs/THIRD_PARTY_NOTICES.txt) · [Apache License 2.0](chitu-lite/libs/LICENSE-APACHE-2.0.txt)
