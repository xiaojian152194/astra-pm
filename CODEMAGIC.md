# 用 Codemagic 云构建（iOS + Android）

仓库根目录的 `codemagic.yaml` 已经写好 4 个 workflow，接上仓库就能点构建：

| workflow | 运行环境 | 需要什么 | 产出 |
| --- | --- | --- | --- |
| `android-debug` | Linux | **不需要任何密钥** | debug APK |
| `android-release` | Linux | 一个 keystore（已生成，见下） | 签名 APK + AAB |
| `ios-testflight` | macOS（M2） | Apple 开发者账号 + App Store Connect API Key | ipa（自动上传 TestFlight） |
| `web-dist` | Linux | 无 | 前端 dist（丢服务器 `/mobile/` 用） |

## 一、你必须要提供的（按优先级）

### 1. Codemagic 账号 + 一个远程 Git 仓库 ⭐️ 必需

Codemagic 只能从**远程仓库**拉代码，本地仓库它看不到。所以：

```bash
# 在 GitHub / GitLab / Bitbucket 建一个空仓库（私有即可），然后
cd D:\develop\PM
git remote add origin https://github.com/<你的账号>/astra-pm.git
git push -u origin master
```

仓库不含 node_modules / 构建产物（只有 1.4MB 源码），推上去很快。

### 2. Android 正式签名 keystore ⭐️ 只 `android-release` 需要

我已经生成好了，**你只需要把它和密码填进 Codemagic**：

| 项 | 值 |
| --- | --- |
| 文件 | `releases/astra-release.jks`（2.7KB） |
| base64 | `releases/astra-release.jks.b64` |
| Alias | `astra` |
| 密码（store 与 key 相同） | 见聊天里单独给你的密码，**不要写进仓库** |
| 有效期 | 10000 天 |

> ⚠️ **这个文件必须备份**。上架后如果换了签名密钥，就没法给老用户推送更新（除非用 Play App Signing 重新注册）。
> 想自己重新生成也行：`keytool -genkeypair -keystore astra-release.jks -alias astra -keyalg RSA -keysize 2048 -validity 10000`

Codemagic 里新建环境变量组 `android_keystore`，填四项：

```
CM_KEYSTORE           = <astra-release.jks.b64 的完整内容>
CM_KEYSTORE_PASSWORD  = <keystore 密码>
CM_KEY_ALIAS          = astra
CM_KEY_PASSWORD       = <keystore 密码>
```

> 密码刻意不写进仓库，避免随代码推送到远端。keystore 与密码请离线备份（丢了就无法给已上架应用推送更新）。

### 3. Apple 开发者账号（只在你要 iOS 真机/TestFlight 时需要）

| 需要的东西 | 说明 |
| --- | --- |
| Apple Developer Program | **$99/年**，个人或公司账号都行；没有它签不出能装到 iPhone 的包 |
| App Store Connect API Key | 在 App Store Connect → 用户和访问 → 密钥 里生成，得到 `.p8` 文件 + **Key ID** + **Issuer ID** |
| Bundle ID | `com.inspur.astrapm`（要在 Apple 后台注册，或在 Xcode 里自动注册） |
| App 记录 | App Store Connect 里新建 App，填名称 + 主语言 + SKU + Bundle ID |

Codemagic 里的配置路径：

1. **Teams → Integrations → App Store Connect** → 上传 `.p8`，填 Key ID / Issuer ID，集成名填 **`AstraPM_ASC`**（要和 `codemagic.yaml` 里一致）；
2. **App settings → Code signing identities**：上传分发证书（或用 Codemagic 自动生成）与 App Store 描述文件，绑定 `com.inspur.astrapm`；
3. iOS workflow 里 `ios_signing.distribution_type: app_store` 就会自动匹配。

### 4. 后端 HTTPS 域名（上架前必须）

`codemagic.yaml` 里有两处占位 `https://pm.example.com/api`，要换成你的真实域名：

- `android-release` 的 `VITE_API_BASE_URL`
- `ios-testflight` 的 `VITE_API_BASE_URL`

同时记得把 `mobile/android/app/src/main/AndroidManifest.xml` 的 `usesCleartextTraffic` 和
`mobile/ios/App/App/Info.plist` 的 `NSAllowsArbitraryLoads` 删掉（上架审核要求）。

> 测试期想省事：可以先只跑 `android-debug` 和 `web-dist`，两个都不需要任何付费账号。

## 二、操作步骤（连上仓库后 5 分钟）

1. 用 GitHub 账号登录 [codemagic.io](https://codemagic.io)；
2. **Add application** → 选你的仓库 → 它会自动识别根目录的 `codemagic.yaml`；
3. 进 **Environment variables**，按需加：
   - `android_keystore` 组（3 项，见上）
   - 如果不想把后端地址写死在 yaml 里，也可以建 `VITE_API_BASE_URL` 变量覆盖；
4. 右上角 **Start new build** → 选 workflow：
   - 先选 `android-debug` 验证整条链路（不花签名成本）；
   - 再选 `android-release` 出正式包；
   - iOS 配置好集成后选 `ios-testflight`；
5. 构建结束在 **Artifacts** 下载 APK / AAB / ipa。

## 三、本机已经验证过的东西

- `codemagic.yaml` 四个 workflow 的 YAML 结构校验通过；
- Android 签名链路本机实测通过：`assembleRelease` 成功，`apksigner verify` 显示
  `CN=Astra PM, OU=IT, O=Inspur, L=Hohhot, ST=Inner Mongolia, C=CN`，产物 3.3MB
  （`releases/astra-pm-0.1.0-release.apk`）；
- debug 与 release 的 Gradle 构建都在 JDK 21+ 下通过（Codemagic 用 `java: 21`，与本地一致）。

## 四、免费额度与耗时参考

| 项 | 说明 |
| --- | --- |
| 免费额度 | 500 分钟/月（Linux 与 macOS 共用额度，macOS 通常按 2 倍计） |
| android-debug | 首次约 8~12 分钟（含 npm + Gradle 依赖下载），之后有缓存约 4~6 分钟 |
| android-release | 与 debug 接近，多一次签名 |
| ios-testflight | 12~20 分钟（含 SPM 解析与 ipa 打包） |

## 五、还需要你回给我的信息

拿到这几项我就能把 `codemagic.yaml` 里的占位全部填好、并帮你把 iOS 那边容易踩的坑（描述文件、Bundle ID、版本号）提前改掉：

1. 远程仓库地址（GitHub/GitLab 均可）；
2. 后端最终要用的 HTTPS 域名（没有的话先留测试地址，我按测试流程配）；
3. 有没有 Apple 开发者账号（有/没有，决定 iOS 是走 TestFlight 还是先只出模拟器包）；
4. 华为/小米/OPPO 等国内应用市场要不要一起发（要的话我加对应的发布步骤）。
