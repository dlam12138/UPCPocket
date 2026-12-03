# 构建指南

## 环境

| 项 | 版本 |
| --- | --- |
| Android | minSdk 31 / compileSdk 与 targetSdk 36 |
| JDK | 17+（本机 Android Studio JBR 21） |
| Android Gradle Plugin | 9.5.3 |
| Gradle wrapper | 9.9.2 |
| Kotlin | 2.3.10 |
| KSP | 2.3.6 |
| Compose BOM | 2026.02.01 |
| Room | 2.8.5（2.0.8 开发基线见开发记录；当前工具链以根目录配置为准） |
| Kyant | Backdrop 1.0.6 / Shapes 1.2.0 |

安装 Android SDK 36 与项目所需 Build Tools。通过环境变量配置本机 JDK，SDK 路径写入根目录 `local.properties`，例如 `sdk.dir=/your/android-sdk`。不提交本机路径或签名文件。

版本依据为 [libs.versions.toml](../gradle/libs.versions.toml)、[wrapper](../gradle/wrapper/gradle-wrapper.properties)、[根 Gradle](../build.gradle.kts) 与 [app Gradle](../app/build.gradle.kts)；SDK、Java/Kotlin 目标 17、Compose 与 Robolectric 测试资源选项集中配置在根 `build.gradle.kts` 的 `subprojects` 中。本机 JBR 21 是环境实例，不应硬编码进共享配置。开发流程与按模块选择验证见 [CONTRIBUTING](../CONTRIBUTING.md)，Agent 先读[根指令](../AGENTS.md)。

## 检查与构建

Windows PowerShell：

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Linux/macOS（仓库 wrapper 未设可执行位，经 sh 运行）：

```sh
sh ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

调试包输出到 `app/build/outputs/apk/debug/`。测试成功不能替代本人设备上的校园接口验收；不要在测试中放入真实学号、Cookie、Token 或业务记录。

上述为 Android 常规入口，`:app:testDebugUnitTest` 仅宿主测试。按影响选择对应 core/feature 的任务及 `checkModuleBoundaries`；不做非必要极端状态/重复全量测试。纯文档无需构建。确需 CAS 验收时，经已有安全入口使用已授权本人真实账密，不向学校提交合成账号、不将凭据放入测试或命令日志；Mock 只验证其覆盖的逻辑。

## 新版应用身份

当前开发包为 `com.upcpocket.next`，显示名“UPC Pocket”（2.0.4–2.1.1 历史版本曾显示为“UPC Pocket 新版”）；Kotlin/资源 namespace 保持 `com.upcpocket.app`。旧版 `com.upcpocket.app` 保留独立安装与数据，不执行跨包迁移。Provider authority 使用 `${applicationId}`，组件/待办/安装回调使用当前 Context 的显式组件；源码包名与既有 action 字符串不决定接收包。微信注册须使用新包名及证书，只有单独配置 `wechatNextAppId` 才启用 SDK，旧 `wechatAppId` 不会复用。

新版使用仓库外长期 Release key，`keystore.properties` 仅保存在本机并被忽略。公开证书 SHA-256：`c8e461698efe19ee6ad5fb635dd28eaf860596caea2b2756efa5ce6b2051a23c`。此证书不能覆盖旧包；安装新版不需要卸载旧版。后文 2026-11-05 及 2.0.3 的大小、开发证书属于历史记录。

## 精简 Release

对用户交付默认构建 R8 + 资源收缩的 release，而不是 debug 包：

```powershell
.\gradlew.bat :app:assembleRelease
```

当前 `app/build.gradle.kts` 已启用 `isMinifyEnabled=true`、`isShrinkResources=true`。2.0.8 为 Kotlin 2.3 采用 AGP 8.13.2 / R8 8.13.19，理由及边界见 [ADR 005](adr/005-2.0.8-toolchain-and-widget-state.md)；本轮构建结果另见 [开发记录](releases/2.0.8-development.md)。以下为 2026-11-05 历史实测，不是当前产物：

| 产物 | 字节数 | SHA-256 |
| --- | ---: | --- |
| `app-debug.apk` | 67,465,995 | `39F3A5357368940C45B27A700CF7052C597E72CE66C30A96117D2812CD0B90EC` |
| `app-release.apk` | 4,642,177 | `FE61368B88127FE092838F7D3A1601B8E8A60A60A10312DD9703DC57C44D3B3B` |

该 release 为 universal APK（arm64-v8a / armeabi-v7a / x86 / x86_64），不是 ABI 多包。`src/debug` 的合成 provider/预览 Activity 不会进入 release；构建后应检查 merged manifest 与 APK 资源，而不是只看源码目录。细节见 [三组件视觉修订](m5/2026-11-05-组件视觉修订.md)。

## 应用内更新清单与签名

更新清单验签公钥固定在仓库 `docs/updates/upcpocket-update-public-key.b64`，构建时读入 `BuildConfig.UPDATE_PUBLIC_KEY`。私钥只在开发机仓库外，通过 `UPCPOCKET_UPDATE_PRIVATE_KEY` 环境变量交给发布脚本；不要写入 Gradle、源码、日志或 Release 附件。

```powershell
$env:UPCPOCKET_UPDATE_PRIVATE_KEY = '<仓库外私钥路径>'
.\tools\release_update.ps1 `
  -Apk '<空目录>\UPC-Pocket-2.0.4.apk' `
  -VersionName '2.0.4' -VersionCode 25 `
  -NotesPath '<3–5 行纯文本说明>' `
  -OutputDirectory '<空输出目录>'
```

脚本使用 build-tools 的 `aapt2`/`apksigner` 核对新版包名、版本、minSdk、大小和长期 Release 证书，生成 `update-next.json`、`update-next.sig`、`SHA256SUMS.txt`，并在本机自校验；有 `openssl` 时再做一次独立交叉验签。新包固定读取同仓库 latest 下的 `update-next.json` / `update-next.sig`；旧包 `update.json` / `update.sig` 保持原样。它只准备文件，**不上传、不 push、不修改 Release**。每次发布必须把 APK、清单、签名、SHA256SUMS 作为同一次 Release 的附件，公开后不原地替换资产；修复需提升 versionCode 后重发。

同仓库新版 Release 若设为 latest，除新版四件套外，必须原字节附带已发布 2.0.3 的 `update.json` 与 `update.sig`，仍指向 `v2.0.3` 的原 APK 资产；不得重写、重签或提高旧包清单版本。否则旧客户端请求 latest 下的旧文件名会收到 404。首次新版也可先不设为 latest，此时新版 latest 检查尚不可用，不能宣称更新线路已上线。2.0.4 已按保留旧元数据的方案发布并验证，后续发布继续遵守此规则；见 [发布记录](releases/2.0.4.md)。

受控 E2E 只允许在 `BuildConfig.DEBUG` 且显式传入 `-PupdateTestBase`/`-PupdateTestPublicKey` 的 debug 包中使用，测试源不能进入 release；具体边界见 [应用内更新说明](updates/README.md)。release 的 `UPDATE_TEST_*` 字段为空，且 `BuildConfig.DEBUG=false`，不能借此降低 release TLS 策略。

## 签名与发布

新版必须在被忽略的 `keystore.properties` 中配置 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`，私钥存放在仓库外。Release 缺少有效配置或 key 时构建失败，禁止回退 debug 签名；debug 开发构建仍可使用开发签名。构建后核对实际证书指纹，不能仅凭产物名称判断签名性质。

```powershell
.\gradlew.bat :app:assembleRelease
```

2.0.3 正式发布使用 `versionName=2.0.3`、`versionCode=24`，开启 R8 与资源压缩。为兼容已安装预览版，保留原开发证书；未配置生产密钥时必须如实注明开发签名。安装包和校验值以 [2.0.3 发布记录](releases/2.0.3.md) 及 GitHub Release 附件为准，不把 debug 包重新命名冒充精简 Release。

签名证书 SHA-256（公开证书指纹，不是私钥）：

```text
07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281
```

维护时保留既有 Compose / Material 3、手动 AppGraph、Room / DataStore 与 RemoteViews 架构；原始总体计划不改写，后续阶段另行记录。
