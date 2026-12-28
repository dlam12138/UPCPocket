# 应用内更新

更新器自 **2.0.2 正式版** 提供；当前正式旧版 **2.0.3（versionCode 24）** 同批发布 APK、签名清单与校验文件。2.0 不含更新器，需手动覆盖安装一次；2.0.1（22）复测包已包含更新器，可检查升级。以下 22→23 受控测试记录为开发时证据，当前发布状态以 [2.0.3 发布记录](../releases/2.0.3.md) 为准。

**2.2.3 / versionCode 89** 已于 2026-12-24 正式公开并设为 latest。新版 `com.upcpocket.next` 与旧包独立安装，更新线路分别为 `update-next.json` / `update-next.sig` 与旧版 `update.json` / `update.sig`，旧版两件附件的原字节继续指向 2.0.3。以下信任链和发布步骤以新版为准，2.0.4 为格式示例，正式记录见 [2.2.3 正式记录](../releases/2.2.3.md)与 [2.2.2 正式记录](../releases/2.2.2.md)。

## 用户可见行为

以下行为适用于 **2.2.0 及以上正式版**。

- 手动入口仍在「设置 → 关于 UPC Pocket → 更新」，显示当前版本；不增加首页卡或顶级导航。
- 应用冷启动或回到前台时，在开启「前台自动检查」后获取一次已签元数据。重复前台回调在 1 秒内合并；无后台周期检查，不自动下载。用户可在关于页关闭自动检查，手动检查仍可用。
- 自动检查发现高于已安装版本且高于已跳过版本的可用更新后，请求宿主弹窗；宿主只在允许自动提示的安全首页场景展示，并让位于账号清理和其它关键弹窗。弹窗提供「下载」和「直到下一个版本更新再提醒」。
- 系统返回、点击弹窗外部或其它普通关闭只关闭本次提示，不记录跳过版本。只有明确点「直到下一个版本更新再提醒」才记录该版本；后续不自动提示 `versionCode` 小于或等于已跳过值的更新，更高版本会重新提示。
- 关于页手动检查可查看已跳过的版本，并可下载。手动检查与自动检查并发时合并为一次元数据请求，结果仍按手动请求展示。
- 下载显示进度、线路和切换/取消操作；下载与待安装状态始终绑定开始处理的已验签版本，即使同时检查到其它版本，也不会替换该目标。取消或关闭当前版本流程后，最新候选仍保留，可在关于页查看。先写 `.part`，完整校验后才显示「安装」。
- 安装由 Android 系统确认；不静默安装、不强制更新、不卸载旧包、不清除数据。未知来源设置只在用户点「安装」后打开，返回后复核；拒绝/取消不会自动循环。实现用 `PackageInstaller` 会话提交已校验 APK，系统显示最终更新确认，不使用静默安装权限。

## 2.2.1 的更新选项

- 发现新版后，可在更新弹窗选择应用内下载、浏览器下载 APK、复制下载链接或打开同版本 SHA-256 校验文件。安装失败后仍可使用浏览器下载或重新尝试安装。
- 手动链接使用已验签版本对应的 GitHub Release 固定 tag 和资产名。通过浏览器下载后，可用同版本的 `SHA256SUMS.txt` 核对文件，再按设备系统的提示安装。HarmonyOS 5.0 及以上可用华为浏览器下载 APK，下载完成后点「打开」，由卓易通尝试安装，参见[华为浏览器安装说明](https://consumer.huawei.com/cn/support/content/zh-cn16010239/)。
- 应用内下载安装继续核对 APK，并由 Android 系统显示安装确认。更新界面显示等待确认、确认页无法打开、安装取消、被阻止或失败等状态。等待确认时，可在弹窗或关于页取消对应版本的安装，再重试。应用回到前台或重新启动时读取实际已安装版本，确认更新是否完成。

## 信任链

1. 固定仓库 `dlam12138/UPCPocket`，固定候选线路：主加速 `gh-proxy.org`、备用 `ghproxy.net`、GitHub 官方。线路只改变传输，不提升信任。
2. 从同一候选源取 `releases/latest/download/update-next.json`、`update-next.sig` 与 `update-next.mldsa.sig`；对 `update-next.json` 的**原始 UTF-8 字节**同时做 `SHA256withECDSA` / ECDSA P-256 与 **FIPS 204 ML-DSA-65**（上下文 `upcpocket-update-manifest-v1`）混合双验签。自 `versionCode >= 101` 起缺失或无效 ML-DSA-65 签名一律视为验签失败，防抗量子降级；过渡期仅在 `versionCode < 101 && <= installedVersionCode` 且返回 404 时视作当前已是最新。
3. 验签通过后才解析固定字段；拒绝未知字段、非整数 `versionCode`、错误包名、非 `v<versionName>` tag、非 `UPC-Pocket-<versionName>.apk`、越界大小、非小写 SHA-256、3–5 条以外的 notes。
4. 用清单内的精确 tag/assetName 下载 APK；所有线路必须对应同一大小和哈希。不使用可变化 `latest` APK 链接。
5. 下载后校验大小、SHA-256、包名、内部 versionCode/versionName、minSdk 与当前安装证书兼容，再交给系统安装器。APK 证书不更换；镜像的 SHA 文本不能替代清单签名。
6. 开发分支在检查的总时限内比较各线路，选取验签通过、字段合法、兼容本机且达到防回滚版本的最高整数 `versionCode`。同码沿用线路顺序。线路失败或超时时可使用预算内已有的可安装候选。`highestVerifiedVersionCode` 以兼容本机的可信清单单调提升，已保存的版本下限继续生效。
7. APK 只位于应用私有 `cache/updates/`。最终安装通过 `PackageInstaller` 会话把已校验字节交给系统，由系统显示「更新此应用？」确认；不依赖跨进程 FileProvider URI 授权。仍保留独立 `${applicationId}.updates` provider 只暴露该子目录作为窄边界，但安装数据通道不是 content URI；没有广泛存储权限，也不复用诊断 provider。

公钥：[`upcpocket-update-public-key.b64`](upcpocket-update-public-key.b64)（DER SubjectPublicKeyInfo 的 Base64），公钥 SHA-256 为 `cc1b2fbb26e8ae5fba879ac907804edc524a7227ec825daa83e6cffb8ebff774`。

抗量子旁路公钥：[`upcpocket-update-pq-public-key.b64`](upcpocket-update-pq-public-key.b64)（FIPS 204 ML-DSA-65 原始 1952 字节 Base64），公钥 SHA-256 为 `9e9aa11443e095c00ad4da055c82c33789b3262ff600d3b8ccab60b66bb6444f`。对应私钥种子仅存于仓库外（`UPCPOCKET_UPDATE_PQ_PRIVATE_KEY`）。

私钥**不在仓库**。发布脚本只从环境变量 `UPCPOCKET_UPDATE_PRIVATE_KEY` 读取本机仓库外路径，不打印私钥内容。该密钥只签更新清单，不是 APK 签名证书；新版 APK 使用独立长期 Release 证书 `c8e461698efe19ee6ad5fb635dd28eaf860596caea2b2756efa5ce6b2051a23c`，不与旧包互相覆盖。

## 清单字段

```json
{
  "schemaVersion": 1,
  "packageName": "com.upcpocket.next",
  "versionName": "2.0.4",
  "versionCode": 25,
  "minSdk": 31,
  "tag": "v2.0.4",
  "assetName": "UPC-Pocket-2.0.4.apk",
  "sizeBytes": 0,
  "sha256": "<64 lowercase hex>",
  "publishedAt": "2026-11-07T00:00:00Z",
  "notes": ["...", "...", "..."]
}
```

清单上限 64 KiB，签名上限 1 KiB，APK 上限 50 MiB。实际 `sizeBytes`/`sha256` 由脚本从 APK 读取，不由人工填写。

## 发布流程（准备，不自动上传）

1. 构建并验收 R8 Release APK，确认版本、签名和 R8 行为。
2. 准备 3–5 行纯文本更新说明（无 HTML、无控制字符）。
3. 在仓库外设置私钥路径并运行（`versionCode >= 101` 需同时提供 `UPCPOCKET_UPDATE_PQ_PRIVATE_KEY` 并安装 Go `1.27+`）：

```powershell
$env:UPCPOCKET_UPDATE_PRIVATE_KEY = '<仓库外 ECDSA 私钥路径>'
$env:UPCPOCKET_UPDATE_PQ_PRIVATE_KEY = '<仓库外 ML-DSA-65 私钥种子路径>' # versionCode >= 101 必填
.\tools\release_update.ps1 `
  -Apk '<构建产物路径>\UPC-Pocket-2.2.4.apk' `
  -VersionName '2.2.4' -VersionCode 101 `
  -NotesPath '<更新说明路径>' `
  -OutputDirectory '<空输出目录>'
```

   脚本调用 build-tools 的 `aapt2`/`apksigner` 核对包名、versionCode/versionName、minSdk、大小、签名证书，生成 `UPC-Pocket-<versionName>.apk`、`update-next.json`、`update-next.sig`、`SHA256SUMS.txt`；自 `versionCode >= 101` 起同时调用 `tools/pqc-update-sign/` 生成并校验 `update-next.mldsa.sig`（五件套）。脚本用内置公钥自校验，存在 `openssl` 时再用独立工具交叉验签。

4. 只有人工确认后才把上述附件上传到同一个 GitHub Release；**不得先公开再原地替换资产**。修复必须提升 versionCode 后重发。不上传私钥、GitHub token 或 R8 mapping。

5. 同仓库新版 Release 若设为 latest，除新版附件（`101+` 为五件套），还必须原字节附带已发布 2.0.3 的 `update.json` / `update.sig`（共七件套），继续指向 `v2.0.3` 的原 APK 资产。使用 `-Latest` 准备及复检时，脚本同时验证原附件 SHA-256 和清单签名。旧客户端固定请求 latest 下这两个旧文件名，缺失会返回 404。首次新版也可先不设为 latest，此时新版 latest 检查尚不可用。2.0.4 已按保留旧元数据的方案公开发布，两条更新线路均已通过官方与主加速下载验签，见[发布记录](../releases/2.0.4.md)。

## Debug 受控更新验收

常规 Debug 使用 `com.upcpocket.next.debug` 和开发签名。通过本机回环测试源和测试公钥启用更新检查（`e2eVersionCode >= 101` 时需同时传入 `-PupdateTestPqPublicKey`）。例如构建较高版本的测试包：

```powershell
.\gradlew.bat :app:assemblePublicOssDebug '-Pupcpocket.privateOverlayDir=' `
  -PupdateTestBase=http://10.0.2.2:8765 `
  -PupdateTestPublicKey='<测试 ECDSA 公钥 Base64>' `
  -PupdateTestPqPublicKey='<测试 ML-DSA-65 公钥 Base64>' `
  -Pe2eVersionCode=102 -Pe2eVersionName=2.2.4 -Pe2eShrink=true
```

断开外网的专用 AVD 可通过 `adb reverse tcp:8765 tcp:8765` 将模拟器回环端口转发到开发机，然后将上例构建参数改为 `-PupdateTestBase=http://127.0.0.1:8765`；本地测试服务需监听开发机的对应端口。

低版本和高版本均以同一开发证书签名，先验收实际 APK 的包名、版本和证书，再在独立模拟器安装低版本。`e2eShrink` 启用 Debug 的 R8 和资源收缩，用于将高版本 APK 控制在清单的 50 MiB 大小上限内。用本地测试公钥对应的私钥签发清单，`packageName` 为 `com.upcpocket.next.debug`，APK 路径按实际版本的 tag 和 assetName 放置。应用对本地清单与 APK 执行验签、哈希、包身份和证书校验，系统负责安装确认。

回环测试配置由 Debug 的构建参数和网络安全资源提供。Release 访问内置公开更新源，使用生产公钥、正式包名和正式签名证书。

## 当前发布状态

- 2.2.3（89）于 2026-12-24 20:34:00（上海时间）公开并设为 latest。GitHub 原站与国内主加速的 APK、校验表和两组更新附件都匹配冻结工件与准备目录。新旧清单均通过验签，分别指向 2.2.3（89）与 2.0.3（24），详见[正式记录](../releases/2.2.3.md)。
- 2.2.2（80）于 2026-12-10 20:25:17（上海时间）公开并曾设为 latest。GitHub 原站与国内主加速的 APK、校验表和两组更新附件都匹配冻结工件与准备目录。新旧清单均通过验签，分别指向 2.2.2（80）与 2.0.3（24），详见[正式记录](../releases/2.2.2.md)。
- 2.2.1（67）于 2026-12-07 14:52:36（上海时间）公开并曾设为 latest。GitHub 原站与国内主加速的 APK、校验表和两组更新附件都匹配冻结工件与准备目录。新旧清单均通过验签，分别指向 2.2.1（67）与 2.0.3（24），详见[正式记录](../releases/2.2.1.md)。
- 2.2.0（56）于 2026-12-04 10:14:12（上海时间）公开并曾设为 latest。GitHub 原站与国内主加速的 APK、校验表和两组更新附件都匹配冻结工件。新旧清单均通过验签，分别指向 2.2.0（56）与 2.0.3（24），详见[正式记录](../releases/2.2.0.md)。
- 2.1.1（45）于 2026-11-29 12:00:51（上海时间）公开并曾设为 latest。六件附件与冻结工件一致。GitHub 原站与国内主加速线路的新版清单、旧版清单均已下载验签，分别指向 2.1.1（45）与 2.0.3（24），详见[正式记录](../releases/2.1.1.md)。
- 2.1.0（41）于 2026-11-23 12:25:47（上海时间）公开并设为 latest。正式 APK 沿用验收包原字节，旧线路继续指向 2.0.3（24）。新版 2.0.4–2.0.9 及同包名、同签名的预览版可覆盖升级，详见[正式记录](../releases/2.1.0.md)。
- 2.0.9（34）于 2026-11-19 23:34:23（上海时间）公开并曾设为 latest。正式 APK 沿用 2.0.9 / 34 送审包原字节，当时的旧线路指向 2.0.3（24）。新版 2.0.4–2.0.8 和同包名、同长期签名的 rc4（33）可覆盖升级，详见[正式记录](../releases/2.0.9.md)。
- 2.0.8（29）于 2026-11-18 16:16:30（上海时间）公开并曾设为 latest。正式 APK 沿用固定磨砂候选原字节，旧线路仍指向 2.0.3（24），详见[正式记录](../releases/2.0.8.md)。
- 2.0.7（28）公告经用户审核，上海时间 2026-11-16 17:37:08 正式公开并设为 latest。六附件来自已验收 APK 和既有旧更新文件原字节，新版清单使用固定生产公钥对应私钥签名；草稿六附件下载、哈希及新旧清单原字节验签通过，正式版与草稿资产一致。旧线路继续 2.0.3（24），此前 2.0.6 的六附件不变。公开下载和两条线路的最终检查见[正式记录](../releases/2.0.7.md)。2.0.4–2.0.6 可检查更新；同为 code 28 的 2.0.7 测试版需手动覆盖。
- 2.0.6（27）用户验收后于 2026-11-15 正式公开，GitHub latest 已确认 `v2.0.6`。六附件沿用已验收 APK 和旧更新文件原字节；官方与 gh-proxy 原始 latest 地址的新旧文件公开下载、哈希及原字节验签通过，新线为 2.0.6（27），旧线仍为 2.0.3（24），旧 Release 附件不变。实际证据见 [发布记录](../releases/2.0.6.md)。2.0.4/2.0.5 新版可检查更新；同为 code 27 的 2.0.6 旧候选不会提示更高版本，需手动下载正式包覆盖。下载提供 GitHub 与 gh-proxy，更新器线路不变。
- 2.0.5（26）曾作为「重大更新」正式发布并设为 latest；新版四件套与旧版 `update.json` / `update.sig` 六附件同批公开，沿用已验收安装包，不重签旧线路。当时官方与主加速原始 latest 地址的新旧四个更新文件公开下载、哈希和验签通过，旧线仍为 2.0.3（24）。详见 [2.0.5 发布记录](../releases/2.0.5.md)。
- 2.0.3（24）正式发布，与 APK 同批提供 `update.json`、`update.sig` 和 `SHA256SUMS.txt`；更新签名密钥与 2.0.1 复测包一致。
- 公共加速源可能存在同步/缓存延迟，失败会尝试其他固定线路；无法获取可信清单时显示检查失败，不伪造最新版本。
- 2.0.1 本地候选记录保留在 `docs/releases/2.0.1.md`，其中未发布描述属于当时现场。
