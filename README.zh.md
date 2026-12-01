# APK 安装器

一个小巧、无额外依赖的 Android 应用，可安装任意 APK，并在安装失败时生成详细的错误日志。

**语言：** [English](README.md) · [中文](README.zh.md) · [فارسی](README.fa.md) · [Русский](README.ru.md) · [Español](README.es.md)

## 功能

- 使用系统文件选择器选择任意 `.apk` 文件，或通过此应用打开/分享 APK。
- 通过 Android 官方 `PackageInstaller` API 安装。
- 显示最终的 `PackageInstaller` 状态码和系统消息。
- 记录 APK 信息：包名、版本、min/target SDK、大小、ABI 和 SHA-256 签名证书。
- 将所选 APK 与已安装包进行比较，提前发现签名变更、降级和包缺失。
- 记录设备信息和未知来源安装权限状态。
- 支持复制、分享或清除安装日志。
- 内置语言选择器：英语、波斯语、俄语、简体中文和西班牙语。
- 默认语言为英语。所选语言会被保存，并在下次启动时恢复。
- 支持 Android 8.0（API 26）及更高版本。

## 要求

- Android 8.0（API 26）或更高版本。
- 为此安装器授予“安装未知应用”权限。
- 从源码构建需要 Java 17+ 和 Android SDK 35。

## 构建

```bash
cd /home/me/Music/2

JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 \
  ./gradlew :app:assembleRelease
```

通用 release APK 输出到：

```text
app/build/outputs/apk/release/app-release.apk
```

方便使用的副本保存在：

```text
dist/ApkInstaller-1.0-universal.apk
```

release 构建使用本地 debug 密钥签名，因此可以直接安装。发布前请替换签名配置。

## 安装

使用 adb：

```bash
adb install -r dist/ApkInstaller-1.0-universal.apk
```

或者将 APK 复制到手机，然后用文件管理器打开。Android 首次会要求允许从此来源安装。

## 使用

1. 打开 **APK 安装器**。
2. 点击 **选择 APK 文件**，选择要安装的 APK。
3. 如果应用显示 **允许从未知来源安装**，点击它并启用权限。
4. 点击 **安装**，并确认系统安装对话框。
5. 查看屏幕底部的安装日志：
   - 成功时，日志显示最终状态和已安装包。
   - 失败时，日志显示状态码、系统消息、APK 签名、包版本、设备信息以及获取完整系统日志的提示。

### 更改语言

点击屏幕右上角的语言按钮，选择 English、فارسی、Русский、中文或 Español。更改会立即生效，并保存以供以后启动使用。如果尚未选择语言，则使用英语。

## 阅读日志

日志保存在应用缓存中，也会显示在应用内。使用 **复制日志** 或 **分享日志** 保存或发送。

要获取完整的系统日志，请通过 adb 连接手机并运行：

```bash
adb logcat -d -s PackageManager PackageInstaller installd > install-log.txt
```

常见状态码：

| 代码 | 含义 |
| --- | --- |
| `STATUS_SUCCESS (0)` | 安装成功。 |
| `STATUS_FAILURE_BLOCKED (2)` | 被系统、设备策略或用户阻止。 |
| `STATUS_FAILURE_ABORTED (3)` | 被取消或异常结束。 |
| `STATUS_FAILURE_INVALID (4)` | APK 无效或不兼容。 |
| `STATUS_FAILURE_CONFLICT (5)` | 与已安装包冲突（通常是签名不同或降级）。 |
| `STATUS_FAILURE_STORAGE (6)` | 存储空间不足或存储有问题。 |
| `STATUS_FAILURE_INCOMPATIBLE (7)` | 与此设备或 Android 版本不兼容。 |

## 限制

- 只安装单个 APK。不支持拆分 APK、`.apks` 和 `.xapk` 包。
- 无法绕过 Android 签名检查。使用不同签名密钥更新应用需要先卸载旧应用。
- 无法绕过已安装的更高版本代码；Android 通常会拒绝降级。
- 某些厂商 ROM 会增加额外确认步骤或限制后台安装。
- 日志涵盖安装器和 `PackageInstaller` 的结果。完整的系统级详细信息仍需要 adb/logcat。

## 项目结构

```text
app/src/main/java/com/niloofar/apkinstaller/
  MainActivity.java          界面、APK 选择、安装流程、语言选择
  LocaleHelper.java          保存的应用语言和 locale 配置
  InstallLog.java            内存/文件日志和分享
  ApkInspector.java          APK 信息和已安装包比较
  InstallResultReceiver.java 接收 PackageInstaller 结果
app/src/main/res/
  values/strings.xml         英语（默认）
  values-zh/strings.xml      简体中文
  values-fa/strings.xml      波斯语
  values-ru/strings.xml      俄语
  values-es/strings.xml      西班牙语
  layout/activity_main.xml   主界面
```
