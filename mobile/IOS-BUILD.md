# 在 Mac 上打包 iOS（本机出包，不用云构建）

你的 MacBook Pro 完全够用：**iOS 的编译、签名、上传 TestFlight 都只能在 macOS 上做**，所以这是最直接的路径。

## 0. 一次性准备（约 20 分钟）

```bash
# 1) 装 Xcode（App Store 搜 Xcode，或 developer.apple.com 下载，至少 16.0）
#    装完必须执行一次，否则命令行找不到工具链：
sudo xcode-select --switch /Applications/Xcode.app
xcodebuild -version          # 应该输出 Xcode 16.x

# 2) 装 Node 22（推荐 nvm）
brew install nvm && nvm install 22 && nvm use 22
node -v                      # v22.x

# 3) 登录 Apple 账号（Xcode → Settings → Accounts → + → Apple ID）
```

## 1. 把代码拿到 Mac 上

```bash
# 方式一：仓库推到 GitHub 后直接 clone（推荐）
git clone https://github.com/<你的账号>/astra-pm.git
cd astra-pm/mobile

# 方式二：从 Windows 直接拷（跳过 node_modules 和 android/ios 的构建产物）
#   rsync -av --exclude node_modules --exclude 'android/app/build' --exclude 'android/.gradle' \
#     /path/to/PM/mobile/ user@mac:/Users/you/astra-pm/mobile/
```

> 千万不要拷贝 `node_modules`（Windows 版原生依赖在 macOS 上不能用），到 Mac 上重新 `npm ci`。

## 2. 构建并打开 Xcode

```bash
cd mobile
chmod +x scripts/build-ios.sh
./scripts/build-ios.sh http://117.73.22.90:8080/api
```

这个脚本做四件事：`npm ci` → 用指定后端地址构建 Web 产物 → `npx cap sync ios` → 打开 Xcode。

如果不想用脚本，等价命令：

```bash
VITE_API_BASE_URL=http://117.73.22.90:8080/api npm run build
npx cap sync ios
npx cap open ios
```

## 3. Xcode 里签名（第一次必做）

1. 左侧选项目 → **TARGETS → App** → **Signing & Capabilities**；
2. **Team** 选你的 Apple ID；
3. **Bundle Identifier** 若提示冲突，改成唯一的，例如 `com.inspur.astrapm` → `com.你的名字.astrapm`（改完要同步改 `capacitor.config.ts` 的 `appId` 和 Android 的 `applicationId`）；
4. 勾上 **Automatically manage signing**。

## 4. 装到 iPhone 上跑

```bash
# 手机用数据线连 Mac，解锁并「信任此电脑」
# Xcode 顶部设备选择器选中你的 iPhone，然后 ⌘R
```

首次运行会提示「不受信任的开发者」：iPhone → 设置 → 通用 → VPN 与设备管理 → 信任你的开发者证书。

| 账号类型 | 能做什么 | 限制 |
| --- | --- | --- |
| 免费 Apple ID | 真机调试 | **7 天过期**，不能 TestFlight，最多 3 台设备 |
| 付费开发者（$99/年） | TestFlight、上架 | 证书 1 年，可 100 台设备 |

## 5. 打测试包（TestFlight，需要付费账号）

1. Xcode 顶部设备选 **Any iOS Device (arm64)**；
2. **Product → Archive**（约 2~5 分钟）；
3. Organizer 弹出 → **Distribute App** → **App Store Connect** → **Upload**；
4. 到 [App Store Connect](https://appstoreconnect.apple.com) → 你的 App → TestFlight，等 5~30 分钟处理完即可邀请测试人员；
5. 第一次需要在 App Store Connect 里先「新建 App」（Bundle ID + 名称 + SKU）。

命令行版本（等价于上面的 Archive + Upload）：

```bash
cd mobile/ios/App
xcodebuild -project App.xcodeproj -scheme App \
  -configuration Release -destination 'generic/platform=iOS' \
  -archivePath build/App.xcarchive archive

xcodebuild -exportArchive -archivePath build/App.xcarchive \
  -exportOptionsPlist ExportOptions.plist -exportPath build/ipa
```

`ExportOptions.plist` 最小内容（method 用 `app-store-connect`）：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>method</key><string>app-store-connect</string>
  <key>teamID</key><string>你的TeamID</string>
  <key>uploadSymbols</key><true/>
</dict>
</plist>
```

## 6. 版本号怎么改

| 位置 | 含义 | 现在 |
| --- | --- | --- |
| `ios/App/App.xcodeproj` 的 `MARKETING_VERSION` | 用户看到的版本（1.0.1） | `0.1.0` |
| 同文件 `CURRENT_PROJECT_VERSION` | 内部构建号，每次上传必须递增 | `1` |
| `mobile/package.json` 的 `version` | 与上面对齐 | `0.1.0` |
| Android `app/build.gradle` 的 `versionName` / `versionCode` | 同一套语义 | `0.1.0` / `1` |

Xcode 里也能改：TARGETS → General → Version / Build。上传 App Store Connect 时 **Build 号不能重复**。

## 7. 常见报错

| 现象 | 原因与处理 |
| --- | --- |
| `xcodebuild: error: ... requires Xcode` | 没执行 `sudo xcode-select --switch /Applications/Xcode.app` |
| `Signing for "App" requires a development team` | 第 3 步没选 Team |
| `Failed to register bundle identifier` | Bundle ID 被占用，改成唯一的 |
| `Could not resolve packages`（SPM 卡住） | 网络问题；必要时挂代理，或 Xcode → File → Packages → Reset Package Caches |
| 装到手机后白屏 | `VITE_API_BASE_URL` 没设，页面打到 `capacitor://localhost/api`；重新用脚本构建 |
| 接口报「无法连接后端服务」 | 手机连不上你电脑/服务器的地址；确认是同一网络、地址可达 |
| `NSAllowsArbitraryLoads` 警告 | 测试期允许 http，上架前换 HTTPS 并删掉该键（见 `Info.plist` 注释） |

## 8. 顺便：在 Mac 上打 Android 也行

```bash
brew install --cask temurin@21          # Capacitor 8 需要 JDK 21+
brew install --cask android-commandlinetools
sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"
cd mobile && VITE_API_BASE_URL=https://pm.example.com/api npm run build && npx cap sync android
cd android && ./gradlew assembleRelease
```

## 9. 本机（Windows）已经准备好的东西

- `mobile/ios/App/App.xcodeproj` 里有共享 scheme `App`（`xcshareddata/xcschemes/App.xcscheme`），
  这样 `xcodebuild -scheme App` 和 Codemagic 都能直接用，不需要先在 Xcode 里点开生成；
- `IPHONEOS_DEPLOYMENT_TARGET = 15.0`、`PRODUCT_BUNDLE_IDENTIFIER = com.inspur.astrapm`、`MARKETING_VERSION = 0.1.0`；
- 一键脚本 `mobile/scripts/build-ios.sh`；
- `.gitattributes` 已保证 `*.sh` 用 LF，拷到 macOS 不会出现 `bad interpreter`。
