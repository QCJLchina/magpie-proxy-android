# Magpie Proxy for Android 17

[English](README.md) | **简体中文**

面向 [Magpie](https://github.com/yetone/magpie) 本地 AI 反向代理的原生 Android 客户端。
不使用 WebView 套壳：所有页面均为 Material 3 原生实现，直接调用 Magpie 的本地 HTTP API
（`127.0.0.1:3430/api/...`）。

## 功能

- **总览** — 守护进程生命周期（启动 / 临时暂停 / 重启）、实时运行时长、今日调用数 / Token / 模型数 / 失败数、端点一键复制、最近转发记录。
- **模型与服务商** — 服务商列表、路由分组、模型目录、启用 / 停用、连通测试、拉取模型、新增或删除服务商。
- **插件系统** — 内置 Bun 1.4.2 Android arm64 运行时，Android 17 免 Root 运行 JS/TS 插件；已装插件管理、插件市场、内置模块、插件选项、账号登录（表单 / API Key / OAuth），并支持从本地 `plugins.json` 离线读取插件列表。
- **网关与密钥** — 局域网共享，客户端访问密钥的新建 / 改名 / 复制 / 轮换 / 删除 / 每月 Token 限额。
- **用量与日志** — 今日 / 近 7 天 / 近 30 天用量、模型占比、请求明细与守护进程日志。
- **设置** — 配置加密导出/导入、忽略电池优化申请，以及液态玻璃主题切换。

## 液态玻璃界面

界面采用浅色 / 深色双套 Android 17 液态玻璃（Liquid Glass）视觉：

- 悬浮半透明胶囊形顶部栏与底部导航坞
- 多层高光折射玻璃卡片，带边缘高光
- 带硬件 `RenderEffect` 模糊（API 31+）的动态流光背景
- `DayNight` 主题：`res/values/` 为浅色冰晶玻璃，`res/values-night/` 为深色极光玻璃
- 默认跟随系统暗色模式自动切换；也可在 **设置 → 外观与主题** 中手动锁定浅色或深色

## 架构

```
app/src/main/java/com/magpie/proxy/
  api/       Magpie 本地 HTTP 客户端、JSON 解析器、离线插件存储
  network/   通过 Android 运行时解析 DNS 的本机转发代理
  service/   前台守护服务、进程监管、用量轮询、配置与备份
  ui/        Material 3 页面、液态玻璃组件、主题
```

解析与协议逻辑均为普通 Java 类，并由 JVM 单元测试覆盖，无需真机即可验证应用逻辑。

## 构建

环境要求：

- JDK 17
- Android SDK：platform 35、build-tools 35.0.0
- `arm64-v8a` 设备（内置原生库仅支持 arm64）

```bash
./gradlew assembleRelease
```

签名信息从 `release-signing.properties` 读取，该文件**不纳入版本库**：

```properties
storeFile=/absolute/path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

缺少该文件时，release 构建产物为未签名包。

### 使用 GitHub Actions 打包

推送到 `master` 会自动运行 `.github/workflows/android-build.yml`：

1. 从 `v1.5.0` Release 下载 `libmagpie.so` 与 `libmagpie_bun.so`，并校验 SHA-256。
2. 运行 `testDebugUnitTest` 单元测试。
3. 自动构建 Debug APK；如果配置了签名密钥，同时构建已签名 Release APK。
4. 产物在 **Actions → Android Build → Artifacts** 中下载。

推送形如 `v1.6.0` 的 tag 时，还会额外创建 GitHub Release 并附带签名 APK。

如需签名 Release，请在 **Settings → Secrets and variables → Actions** 添加以下仓库密钥：

| Secret | 内容 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | `.jks` 文件的 Base64：`base64 -w0 release.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 密钥别名 |
| `ANDROID_KEY_PASSWORD` | 密钥密码 |

未配置这些密钥时，工作流仍会构建并上传 Debug APK。

本地构建可先运行一次 `scripts/fetch-native-libs.ps1` 下载两个原生库。

## 原生二进制文件

两个 arm64 原生库**不在 Git 历史中**：请从仓库的 **Releases** 页面下载，放入
`app/src/main/jniLibs/arm64-v8a/` 后再构建：

- `libmagpie.so` — 以 JNI 库形式打包的 Magpie CLI，使 Android 允许执行
  （SHA-256 `6efeb797667faaf485328e7e67a5c0559e3fb00d8da419662bc183bcae13e4a8`）
- `libmagpie_bun.so` — Bun 1.4.2 `bun-linux-aarch64-android`，通过环境变量 `MAGPIE_BUN` 注入给 Magpie
  （SHA-256 `f2970336bfccf36e4e8a408b25c627122f210e941672f184198c31f4dbd377a0`）

Android 10 及以上禁止从应用可写目录执行二进制文件，因此 Bun 必须放在 `nativeLibraryDir` 中。

## 测试

```bash
./gradlew testDebugUnitTest
```

测试覆盖：配置命令行构建、迁移归档安全性、守护进程状态、用量快照解析、Magpie API 解析以及离线插件存储。

## 许可证与上游

本项目原创的 Android 客户端代码和界面采用 [MIT + No Capture（MITNC-1.1）](LICENSE) 许可证。第三方组件沿用各自的许可证。

Magpie 本身是独立的上游项目：<https://github.com/yetone/magpie>。
许可证、发布二进制与文档请见该仓库。

本仓库只包含 Android 客户端封装及其界面，与 Magpie 上游项目无隶属或背书关系。
