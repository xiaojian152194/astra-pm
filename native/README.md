# Astra PM 原生双端（Kotlin Multiplatform + Compose Multiplatform）

一套 Kotlin 代码，同时产出 **原生 Android**（标准 Jetpack Compose）和 **原生 iOS**（Compose 渲染到 UIViewController）。
后端完全不变，仍是 `http://117.73.22.90:8080/api`。

## 为什么是这个方案

| 维度 | 说明 |
| --- | --- |
| 复用 | UI + 业务逻辑都写在 `shared/commonMain`，两端各一份壳 |
| Android | 编译出来就是 Jetpack Compose 原生界面，不是 WebView |
| iOS | Compose for iOS 自 1.8.0（2025-05）转 Stable，可上架 |
| 团队 | Kotlin ≈ Java，后端 Spring 团队可直接接手 |
| 维护 | 改一个需求只写一遍 |

对比另两条路：双原生（Kotlin + Swift 各写一套）工期约 2 倍；Capacitor（现在的 `mobile/`）是 WebView 方案，性能与原生能力受限。

## 目录

```
native/
├── shared/                       # 核心：模型 + 网络 + 全部 UI
│   └── src/
│       ├── commonMain/kotlin/com/astra/pm/shared/
│       │   ├── model/Models.kt   # 与后端 DTO 一一对应（kotlinx.serialization）
│       │   ├── net/ApiClient.kt  # Ktor 客户端：JWT、X-Workspace-Id、统一拆包
│       │   └── ui/App.kt         # 登录 / 首页（Compose，双端共用）
│       └── iosMain/kotlin/…/MainViewController.kt  # iOS 入口
├── androidApp/                   # 只有 1 个 MainActivity + 清单 + 图标
├── iosApp/                       # SwiftUI 壳（XcodeGen 生成工程）
│   ├── project.yml
│   └── iosApp/{iOSApp.swift, ContentView.swift, Info.plist}
└── gradle/libs.versions.toml     # 版本集中管理
```

## 跑 Android（本机 Windows 已验证）

```powershell
$env:JAVA_HOME="D:\develop\tools\Java\jdk-24.0.1"
$env:ANDROID_HOME="D:\develop\tools\android-sdk"
cd native
.\gradlew.bat :androidApp:assembleDebug
# 产物：androidApp\build\outputs\apk\debug\androidApp-debug.apk
adb install -r androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

换后端地址（不用改代码）：

```powershell
.\gradlew.bat :androidApp:assembleDebug -Pastra.apiBaseUrl=https://pm.example.com/api
```

## 跑 iOS（需要 macOS + Xcode 16）

```bash
brew install xcodegen
cd native/iosApp
xcodegen generate            # 生成 AstraPM.xcodeproj
open AstraPM.xcodeproj
```

Xcode 里：

1. TARGETS → AstraPM → **Signing & Capabilities** → Team 选你的 Apple ID（免费账号即可，7 天有效）；
2. Bundle Identifier 冲突就改成唯一的（现在是 `com.inspur.astrapm.native`）；
3. 选模拟器或真机 → **⌘R**。

首次构建会自动执行 `./gradlew :shared:embedAndSignAppleFrameworkForXcode` 编译 Kotlin 框架（需要 JDK 17+，首次约 3~5 分钟）。

> 没装 xcodegen 也能做：Xcode 新建 iOS App 工程 → 把 `iosApp/iosApp/*.swift`、`Info.plist`、`Assets.xcassets` 拖进去 →
> Build Phases 加一个 Run Script：`cd "$SRCROOT/.." && ./gradlew :shared:embedAndSignAppleFrameworkForXcode`。

## 排错：`Command PhaseScriptExecution failed with a nonzero exit code`

这句是 Xcode 的**通用**报错，真正的原因被折叠起来了。先拿到真实原因：

**Xcode → 左侧 Report 导航器（最后一个图标）→ 点最新的 Build → 展开失败的 `Compile Kotlin Framework` 步骤**，
或者看 `~/Library/Developer/Xcode/DerivedData/.../Logs/Build/*.xcactivitylog`。

脚本本身已做三件事：自动找 JDK 17+、`chmod +x gradlew`、打印 `JAVA_HOME`。
重新 `xcodegen generate` 后再构建，日志里会先打印 `=== AstraPM: 编译 Kotlin 共享框架 ===` 和 `JAVA_HOME=...`。

### 按概率排的五个原因

| # | 现象（日志里的关键字） | 处理 |
| --- | --- | --- |
| 1 | `JAVA_HOME is not set` / `找不到 JDK` | Xcode 的 shell 不带 JAVA_HOME。`brew install --cask temurin@21`，脚本会自动用 `/usr/libexec/java_home -v 17` |
| 2 | `Sandbox: bash(...) deny(1) file-read-data` | Xcode 15+ 默认开脚本沙箱。Build Settings 里把 **User Script Sandboxing = NO**（`project.yml` 已设，手建工程要自己改） |
| 3 | `Permission denied: ./gradlew` | 仓库从 Windows 传来的丢了可执行位。`chmod +x native/gradlew`（已在 git 里记录 +1x，脚本里也会兜底） |
| 4 | `Could not download kotlin-native-prebuilt` / 超时 | 首次要拉 Kotlin/Native 编译器（约 500MB）。配代理写进 `~/.gradle/gradle.properties`；**但本机实测配了代理反而解析不到 AGP，先试直连** |
| 5 | `Unknown host` / `Could not resolve` 依赖 | 网络问题，同上；或 `./gradlew --refresh-dependencies` |

### 不依赖 Xcode 的验证方式

在 Mac 终端里先单独验证 Kotlin/Native 能编译（这一步不过，Xcode 里肯定也过不了）：

```bash
cd native
chmod +x gradlew
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 --no-daemon
```

成功后会生成 `shared/build/bin/iosSimulatorArm64/debugFramework/Shared.framework`。
再用下面这条验证带签名的嵌入任务（**必须从 Xcode 里跑**，因为它依赖 Xcode 注入的环境变量）：

```bash
# 在 Xcode 的 Build Phase 里就是这条
./gradlew :shared:embedAndSignAppleFrameworkForXcode
```

### 其它容易忽略的点

- **模拟器架构**：Apple Silicon 用 `iosSimulatorArm64`，Intel Mac 用 `iosX64`；两种都已声明，但 Intel Mac 上首次编译慢。
- **签名**：`embedAndSignAppleFrameworkForXcode` 需要有效签名身份。免费 Apple ID（Personal Team）可以；
  "Sign to Run Locally" 一般也能过。若报签名相关错误，先在 Signing & Capabilities 里选好 Team。
- **首次构建 3~5 分钟**是正常的（Kotlin/Native 要编译整个 Compose 运行时）。
- 改完 `project.yml` 一定要重新 `xcodegen generate`，否则 Xcode 里还是旧脚本。

## 当前完成度

| 能力 | 状态 |
| --- | --- |
| 登录（JWT + 工作区自动选中） | ✅ |
| 首页（4 项统计 + 项目列表） | ✅ |
| Android 打包 | ✅ 已出 APK |
| iOS 骨架（SwiftUI 壳 + XcodeGen） | ✅ 待你在 Mac 上跑一次 |
| 项目详情（看板/列表）、任务详情、评论 | ⬜ 下一步 |
| AI 对话（SSE 流式）、知识库问答 | ⬜ |
| 工作区切换、通知、我的 | ⬜ |
| 本地缓存 / 离线 / 推送 | ⬜ |

## 约定（前后端与两端一致）

- 后端响应统一 `{ code, message, data }`，`ApiClient` 里统一拆包，`code != 0` 抛 `ApiException`；
- 每个请求带 `Authorization: Bearer <token>` 与 `X-Workspace-Id`；切换工作区必须重建页面数据（与 Web 端规则一致）；
- DTO 字段名与 `backend` 的 DTO 保持同名，新增字段先在 `Models.kt` 加（`ignoreUnknownKeys = true`，后端加字段不会崩）。

## 版本

| 组件 | 版本 |
| --- | --- |
| Kotlin | 2.1.21 |
| Compose Multiplatform | 1.8.2 |
| AGP | 8.9.2 |
| Gradle | 8.14.3 |
| Ktor | 3.1.3 |
| compileSdk / minSdk | 36 / 24 |
| iOS 最低版本 | 15.0 |
