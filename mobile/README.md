# Astra PM Mobile

iOS / Android 客户端，与 PC 端共用同一套后端 API。

## 技术选型

| 层 | 选择 | 说明 |
| --- | --- | --- |
| UI | **@antdv-next/mobile 0.2.0** | 与 PC 的 antdv-next 同源，89 个组件，API 对齐（`v-model:open`、`items`、`options`、`message.success`），前缀 `a-` → `am-` |
| 框架 | Vue 3.5 + TypeScript + Vite 6 | 与 PC 同栈，`api/`、`types`、Markdown 渲染可直接复用 |
| 原生壳 | **Capacitor 8.6** | 一个 Web 工程产出 iOS + Android；相机/文件/推送/生物识别走官方插件 |
| 路由 | vue-router（hash 模式） | 原生壳用 `file://` / 自定义 scheme 加载，hash 模式最稳 |
| 状态 | Pinia | auth / workspace 两个 store |

**为什么不用 Flutter**：Flutter 用 Dart 自绘，不渲染 DOM，`@antdv-next/mobile` 一行都用不上，等于 UI 全部重写。只有在"放弃 antdv-next、接受两套 UI 长期维护"时才值得选 Flutter。

## 目录

```
mobile/
├── android/            # npx cap add android 生成（Android Studio 打开）
├── ios/                # npx cap add ios 生成（Xcode 打开，需 macOS）
├── src/
│   ├── api/            # http.ts（token/租户头）、sse.ts（AI 流式）、index.ts（全部接口）
│   ├── layouts/        # TabLayout：首页 / 项目 / AI / 我的
│   ├── stores/         # auth、workspace
│   ├── utils/markdown.ts  # 与 PC 共用的轻量 Markdown 渲染
│   └── views/          # Login / Home / Projects / ProjectDetail / TaskDetail / AiChat / Profile / Notifications
├── capacitor.config.ts
└── vite.config.ts
```

## 本地开发（浏览器）

```bash
cd mobile
npm install
npm run dev          # http://127.0.0.1:5174
```

`/api` 由 Vite 代理到后端，目标地址由 `.env.local` 的 `VITE_PROXY_TARGET` 决定（默认 `http://127.0.0.1:8080`）：

```bash
# 连本地后端
VITE_PROXY_TARGET=http://127.0.0.1:8080
# 连线上后端
VITE_PROXY_TARGET=http://117.73.22.90:8080
```

`npm run dev` 改完要重启才生效。`.env.local` 已在 `.gitignore` 里，不会提交。

> 如果接口返回 500 且提示「后端连不上」，就是代理目标没起或地址不对 —— 不是接口坏了。
> 浏览器开发者工具切到手机尺寸即可调试。

## 真机调试（同一局域网）

1. 电脑上 `npm run dev`，记下电脑内网 IP（如 `192.168.1.20`）；
2. 手机浏览器直接访问 `http://192.168.1.20:5174` 就能用（最快，先验证功能）；
3. 要调试原生壳：在 `capacitor.config.ts` 里加

   ```ts
   server: { url: 'http://192.168.1.20:5174', cleartext: true }
   ```

   然后 `npm run cap:android`（或 `cap:ios`），App 内就是热更新的 Vite 页面。

## 连线上后端（已在 117.73.22.90 验证）

```powershell
$env:VITE_API_BASE_URL="http://117.73.22.90:8080/api"
npm run build
npx cap sync
```

构建产物里会写死这个地址（在 `dist/assets/index-*.js` 里能搜到），所以：

- 换后端地址要重新 build；
- 生产换 HTTPS 后记得同步改这里，并删掉 Android 的 `usesCleartextTraffic` 与 iOS 的 ATS 例外。

### 用手机浏览器验证（不需要 Android Studio）

```bash
# 本地
scp -r mobile/dist root@117.73.22.90:/tmp/mobile-dist
# 服务器
sudo mkdir -p /usr/share/nginx/html/mobile
sudo cp -r /tmp/mobile-dist/* /usr/share/nginx/html/mobile/
```

手机浏览器打开 `http://117.73.22.90:8080/mobile/` 即可：hash 路由 + 相对资源路径，放在子目录下也能正常跑。

### 装成 App

- Android：`npm run cap:android` → Android Studio 里 Run；或 `cd android && ./gradlew assembleDebug`（需 JDK 17 + SDK 35）。
- iOS：`npm run cap:ios`，需要 macOS + Xcode。

## 打包

### 生产构建

```bash
# 关键：原生壳没有同源 /api，必须指定后端绝对地址
VITE_API_BASE_URL=https://pm.example.com/api npm run build
npx cap sync
```

Windows PowerShell：

```powershell
$env:VITE_API_BASE_URL="https://pm.example.com/api"
npm run build
npx cap sync
```

### Android

```bash
npm run cap:android     # build + sync + 打开 Android Studio
# 或命令行
cd android && ./gradlew assembleDebug
```

需要 Android Studio（含 SDK 35+ / JDK 17）。**代理**要配在 `%USERPROFILE%\.gradle\gradle.properties`：

```properties
systemProp.http.proxyHost=127.0.0.1
systemProp.http.proxyPort=7897
systemProp.https.proxyHost=127.0.0.1
systemProp.https.proxyPort=7897
```

### iOS（需要 macOS）

```bash
npm run cap:ios         # build + sync + 打开 Xcode
```

- 需要 macOS + Xcode 15+，Windows 上无法编译 iOS；
- 没有 Mac 就用云构建（Codemagic / GitHub Actions 的 `macos-latest`）；
- `pod install` 也要走代理：终端里 `export HTTP_PROXY=... HTTPS_PROXY=...`。

## Android 打包（已验证）

本项目已在 Windows 上用命令行工具链打出 debug APK，产物：`releases/astra-pm-0.1.0-debug.apk`（约 4.3 MB，包名 `com.inspur.astrapm`）。

### 环境要求

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | **21 及以上** | Capacitor 8 的 `sourceCompatibility = 21`，JDK 17 会报“无效的源发行版：21”（实测踩过） |
| Android SDK | platform 36 / build-tools 36.0.0 | `compileSdk 36`，`minSdk 24` |
| Gradle | 8.14.3 | 由 `gradlew` 自动下载；下载慢可预置到 `~/.gradle/wrapper/dists` |

```powershell
# 一次性的 SDK 安装（已在本机做过，换机器照抄）
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0"
```

`mobile/android/local.properties` 里指定 SDK 路径（该文件不入库）：

```properties
sdk.dir=D\:\\develop\\tools\\android-sdk
```

### 构建

```powershell
$env:JAVA_HOME="D:\develop\tools\Java\jdk-24.0.1"   # 21+
$env:ANDROID_HOME="D:\develop\tools\android-sdk"
cd mobile\android
.\gradlew.bat assembleDebug
# 产物：app\build\outputs\apk\debug\app-debug.apk
```

下载依赖需要代理时，写进 `~/.gradle/gradle.properties`（`HTTP_PROXY` 环境变量对 Gradle 无效）：

```properties
systemProp.http.proxyHost=127.0.0.1
systemProp.http.proxyPort=7897
systemProp.https.proxyHost=127.0.0.1
systemProp.https.proxyPort=7897
```

### 安装到手机

```bash
# USB 连手机（开启开发者模式 + USB 调试）
adb install -r releases/astra-pm-0.1.0-debug.apk

# 或者把 apk 传到手机，用文件管理器点击安装（需允许“安装未知来源应用”）
```

App 内已允许明文 HTTP（`usesCleartextTraffic="true"`），可直接连 `http://117.73.22.90:8080/api`。

### 发正式版

```powershell
# 1) 生成签名密钥（只做一次，keystore 千万别入库）
keytool -genkeypair -v -keystore astra-release.jks -alias astra -keyalg RSA -keysize 2048 -validity 10000

# 2) android/key.properties
storeFile=../../astra-release.jks
storePassword=***
keyAlias=astra
keyPassword=***

# 3) 在 app/build.gradle 里配置 signingConfigs 后
.\gradlew.bat assembleRelease
```

正式包上架前记得：把 `VITE_API_BASE_URL` 换成 HTTPS 域名，并删掉 `usesCleartextTraffic` 与 iOS 的 ATS 例外。

## 上架注意

- **App Store 4.2 条款**：纯 WebView 壳容易被拒。本项目已具备可用原生能力（安全区、状态栏、键盘、原生滚动），后续建议补 **推送（@capacitor/push-notifications）**、**相机/文件上传（@capacitor/camera）**、**生物识别登录**，让"原生价值"站得住。
- Android 侧建议接入 **FCM 推送**与 **应用签名**（`android/app/build.gradle` 里配置 keystore，keystore 不要入库）。
- 后端必须 HTTPS：iOS ATS 默认禁止明文 HTTP；开发期用 `cleartext` 只对调试包生效。

## 已知限制（骨架阶段）

- 页面覆盖：登录、首页（统计 + 我的待办）、项目列表、项目详情（列表/看板）、任务详情（状态流转 + 评论）、AI 对话（SSE 流式 + Markdown）、通知、我的（工作区切换）。
- 暂未做：知识库文档管理、附件上传、甘特图（小屏价值低）、工时登记、离线缓存、推送。
- 看板未做拖拽（移动端用"任务详情里改状态"更稳）；如需拖拽可接 `@antdv-next/mobile` 的 Draggable / SwipeAction。
- `@antdv-next/mobile` 目前 0.2.0，版本很新，升级前先跑一遍 `npm run build` 与冒烟脚本。
