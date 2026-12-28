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

## UPCPocketCore 依赖

当前课表日期/节次、通讯录及公开网页入口使用 UPCPocketCore 的 `schedule`、`campus` 工件，由版本目录统一固定为 **0.4.1**。公开变体的学校教室协议、地图与平面图已停用；可选叠加层独立提供非公开实现。Maven 来源固定为工件提交 `5eaf49d67d4d463144094b24e5321ea8f69c41f9`，源码为 `d99f85177e849d02fa8b92d3f00f0637e805d3aa`；`settings.gradle.kts` 使用匿名公开的不可变提交 URL，详见 [Core 0.4.1 发布记录](https://github.com/dlam12138/UPCPocketCore/releases/tag/v0.4.1)。

Core 当前源码及新工件使用 AGPL-3.0-only；当前许可、来源与保留的上游 MIT 版权随 APK 的 `assets/third-party/upcpocket-core/` 分发。两个 Core JVM 工件包含字节一致的 `META-INF/LICENSE` 与 `META-INF/UPCPocket-Android-MIT.txt`，宿主仅对这两个精确资源名保留一份完整文本，并额外随 assets 分发。历史 0.4.0 发布和工件保持原字节，当前公开分支不能回退到含已撤学校协议的旧工件。依赖调整后须重新编译宿主以更新内联常量，并核对本机课表日期、通讯录和学习平台链接。

## 检查与构建

> **变体前提**：`publicOss` 为默认公开变体，不需要叠加层，学校接口与地图按 [ADR 011](adr/011-public-source-closed-interfaces.md) 保持停用。执行 `privateFull` 私有任务前须通过忽略的 `local.properties` 或命令行属性 `upcpocket.privateOverlayDir` 指向有效的叠加目录；缺少有效叠加目录时私有任务会失败。

Android 拆分模块使用 `edition` 维度，共享模块没有该维度并继续使用原有 `Debug` 任务。命令行属性优先于 `local.properties`，传入显式空值可覆盖本地设置；不要将本机路径写入版本控制。叠加目录以模块路径组织 `overlay/<模块路径>/src/privateFull` 和 `src/testPrivateFull`。公开和私有任务分两次执行，私有任务使用包含完整 `privateFull` 名称的任务名；私有 Release 另检查完整性标记和必要文件，但标记本身不替代源码、测试或 APK 核验。

Windows PowerShell：

```powershell
.\gradlew.bat checkModuleBoundaries '-Pupcpocket.privateOverlayDir='
.\gradlew.bat :app:assemblePublicOssDebug :app:testPublicOssDebugUnitTest :app:lintPublicOssDebug '-Pupcpocket.privateOverlayDir='
```

Linux/macOS（仓库 wrapper 未设可执行位，经 sh 运行）：

```sh
sh ./gradlew checkModuleBoundaries '-Pupcpocket.privateOverlayDir='
sh ./gradlew :app:assemblePublicOssDebug :app:testPublicOssDebugUnitTest :app:lintPublicOssDebug '-Pupcpocket.privateOverlayDir='
```

公开调试包输出到 `app/build/outputs/apk/publicOss/debug/`。PowerShell 中将整个 `-P` 参数加引号。测试成功不能替代本人设备上的校园接口验收；不要在测试中放入真实学号、Cookie、Token 或业务记录。

上述为 Android 常规入口，`:app:testPublicOssDebugUnitTest` 仅宿主测试。按影响选择对应 core/feature 的变体任务及 `checkModuleBoundaries`；不做非必要极端状态/重复全量测试。纯文档无需构建。确需 CAS 验收时，经已有安全入口使用已授权本人真实账密，不向学校提交合成账号、不将凭据放入测试或命令日志；Mock 只验证其覆盖的逻辑。

## 新版应用身份

正式应用 `com.upcpocket.next` 显示为「UPC Pocket」，使用长期 Release 签名。常规 Debug 的安装包为 `com.upcpocket.next.debug`，使用 Android 开发签名，可与正式版独立安装。两者的 Kotlin/资源 namespace 为 `com.upcpocket.app`。旧版 `com.upcpocket.app` 也可独立安装。各包独立保存本机数据，Provider authority 使用 `${applicationId}`，组件、待办和安装回调使用当前 Context 的显式组件。正式版配置 `wechatNextAppId` 后可使用对应包名和证书注册的微信 SDK。

新版使用仓库外长期 Release key，`keystore.properties` 仅保存在本机并被忽略。公开证书 SHA-256：`c8e461698efe19ee6ad5fb635dd28eaf860596caea2b2756efa5ce6b2051a23c`。此证书不能覆盖旧包；安装新版不需要卸载旧版。后文 2026-11-05 及 2.0.3 的大小、开发证书属于历史记录。

## 精简 Release

对用户交付默认构建 R8 + 资源收缩的 release，而不是 debug 包：

```powershell
.\gradlew.bat :app:assemblePublicOssRelease '-Pupcpocket.privateOverlayDir='
```

当前 `app/build.gradle.kts` 已启用 `isMinifyEnabled=true`、`isShrinkResources=true`。历史演进中，2.0.8 曾为 Kotlin 2.3 采用 AGP 8.13.2 / R8 8.13.19（理由及边界见 [ADR 005](adr/005-2.0.8-toolchain-and-widget-state.md) 与 [2.0.8 开发记录](releases/2.0.8-development.md)），当前工具链以顶部环境表（AGP `9.5.3` / Gradle `9.9.2`）为准。以下为 2026-11-05 历史实测，不是当前产物：

| 产物 | 字节数 | SHA-256 |
| --- | ---: | --- |
| `app-debug.apk` | 67,465,995 | `39F3A5357368940C45B27A700CF7052C597E72CE66C30A96117D2812CD0B90EC` |
| `app-release.apk` | 4,642,177 | `FE61368B88127FE092838F7D3A1601B8E8A60A60A10312DD9703DC57C44D3B3B` |

该 release 为 universal APK（arm64-v8a / armeabi-v7a / x86 / x86_64），不是 ABI 多包。`src/debug` 的合成 provider/预览 Activity 不会进入 release；构建后应检查 merged manifest 与 APK 资源，而不是只看源码目录。细节见 [三组件视觉修订](m5/2026-11-05-组件视觉修订.md)。

## 应用内更新清单与签名

> **私钥保护**：更新清单验签公钥固定在仓库 `docs/updates/upcpocket-update-public-key.b64`（`BuildConfig.UPDATE_PUBLIC_KEY`），抗量子 ML-DSA-65 旁路公钥固定在 `docs/updates/upcpocket-update-pq-public-key.b64`（`BuildConfig.UPDATE_PQ_PUBLIC_KEY`）。两把私钥均只在开发机仓库外，分别通过 `UPCPOCKET_UPDATE_PRIVATE_KEY` 与 `UPCPOCKET_UPDATE_PQ_PRIVATE_KEY` 环境变量交给发布脚本；不要写入 Gradle、源码、日志或 Release 附件。

```powershell
$env:UPCPOCKET_UPDATE_PRIVATE_KEY = '<仓库外 ECDSA 私钥路径>'
$env:UPCPOCKET_UPDATE_PQ_PRIVATE_KEY = '<仓库外 ML-DSA-65 私钥种子路径>' # versionCode >= 101 必填，需 Go 1.27+
.\tools\release_update.ps1 `
  -Apk '<空目录>\UPC-Pocket-2.2.4.apk' `
  -VersionName '2.2.4' -VersionCode 101 `
  -NotesPath '<3–5 行纯文本说明>' `
  -OutputDirectory '<空输出目录>'
```

脚本使用 build-tools 的 `aapt2`/`apksigner` 核对新版包名、版本、minSdk、大小和长期 Release 证书，生成 `update-next.json`、`update-next.sig`、`SHA256SUMS.txt`（自 `versionCode >= 101` 起同时调用 `tools/pqc-update-sign/` 生成并校验 `update-next.mldsa.sig`，需 Go `1.27+`），并在本机自校验；有 `openssl` 时再做一次独立交叉验签。新包固定读取同仓库 latest 下的 `update-next.json` / `update-next.sig`（`101+` 并行校验 `update-next.mldsa.sig`）；旧包 `update.json` / `update.sig` 保持原样。脚本只准备文件，**不上传、不 push、不修改 Release**。每次发布必须把 APK、清单、签名、SHA256SUMS（`101+` 含 `update-next.mldsa.sig`，共五件套；设 `-Latest` 另携冻结 2.0.3 旧线 `update.json`/`update.sig`，共七件套）作为同一次 Release 的附件，公开后不原地替换资产；修复需提升 versionCode 后重发。

同仓库新版 Release 若设为 latest，除新版附件外，必须原字节附带已发布 2.0.3 的 `update.json` 与 `update.sig`，仍指向 `v2.0.3` 的原 APK 资产；不得重写、重签或提高旧包清单版本。否则旧客户端请求 latest 下的旧文件名会收到 404。首次新版也可先不设为 latest，此时新版 latest 检查尚不可用，不能宣称更新线路已上线。2.0.4 已按保留旧元数据的方案发布并验证，后续发布继续遵守此规则，见[发布记录](releases/2.0.4.md)。

受控 E2E 在 Debug 构建中显式传入 `-PupdateTestBase` 与 `-PupdateTestPublicKey`（`e2eVersionCode >= 101` 时另传 `-PupdateTestPqPublicKey`），使用 Debug 专属的 `-Pe2eVersionCode`、`-Pe2eVersionName` 生成递增版本。`-Pe2eShrink=true` 可用于满足更新 APK 的大小上限。Release 使用生产更新配置，操作步骤见[受控 E2E 操作](updates/README.md#debug-受控更新验收)。

## 签名与发布

Release 在被忽略的 `keystore.properties` 中配置 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`，私钥存放在仓库外。缺少有效 Release 配置时构建失败。Debug 使用 AGP 的开发签名。构建后以 APK 实际包名、证书指纹和合并 Manifest 核对安装身份。

```powershell
.\gradlew.bat :app:assemblePublicOssRelease '-Pupcpocket.privateOverlayDir='
```

2.0.3 正式发布使用 `versionName=2.0.3`、`versionCode=24`，开启 R8 与资源压缩。为兼容已安装预览版，保留原开发证书；未配置生产密钥时必须如实注明开发签名。安装包和校验值以 [2.0.3 发布记录](releases/2.0.3.md) 及 GitHub Release 附件为准，不把 debug 包重新命名冒充精简 Release。

签名证书 SHA-256（公开证书指纹，不是私钥）：

```text
07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281
```

## 独立 Go 服务构建与测试

以下工程独立于根 Android Gradle 构建，不会打入 APK：

- 业务与管理中台（Go `1.26.0`）：`services/common`、`services/lost-found`、`services/dining`、`services/course-eval`、`services/admin-hub`。
- 抗量子边缘代理与更新签名工具（Go `1.27`）：`services/pqc-edge`、`tools/pqc-update-sign`。

在对应子目录执行：

```powershell
go test -v ./...
go vet ./...
```

维护时保留既有 Compose / Material 3、手动 AppGraph、Room / DataStore 与 RemoteViews 架构；原始总体计划不改写，后续阶段另行记录。
