# 赤兔轻控

赤兔轻控是一款面向已绑定台铃账号和兼容赤兔 ECUV2 车辆的 Android 控车工具。支持切换车辆、在附近通过蓝牙手动解锁和锁车，以及保存各车的设置。

需要 Android 12 或以上版本，应用包名为 `com.chitu.lite`。安装、车型限制、钥匙分享和本地构建见 [Android 工程说明](chitu-lite/README.md)。

## 项目文件

| 路径 | 内容 |
| --- | --- |
| `chitu-lite/app/` | Android 源码与 JVM 检查 |
| `chitu-lite/build.ps1` | 构建、签名和 APK 校验 |
| `chitu-lite/qa-sources/` | 设备与模拟器测试源码 |
| `.github/workflows/android.yml` | GitHub Actions 构建与发布 |

使用 [GitHub Actions](https://github.com/Tediang/chitu-lite/actions) 下载有访问权限的开发构建。正式版本在打版本标签并完成签名构建后出现在 [GitHub Releases](https://github.com/Tediang/chitu-lite/releases)。
