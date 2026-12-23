# 石光登录反馈与诊断包排查登记（2026-12-23）

- 状态：已定位日志归属与校园卡 Web 登录中断原因；石光本体失败未在本包取证；修复待实施与真机复验
- 样本：用户提供的 `upc-pocket-diagnostics-1798017570026-55ee.zip`（仅本地分析，未入库、未复制凭据或 URL）
- 应用环境：`2.2.3-preview.2`（versionCode 82，`privateFull` Release），Android 16（SDK 36），OnePlus PLQ110，System WebView 138
- 诊断窗口：2026-12-23 17:15:44.981–17:18:00.172（北京时间），共 50 条事件（窗口内全部记录，非条数截断）
- 关联源码基线：公开仓库 `main@572690d9`；在线认证实现来自私有叠加层 `E:\UPCPocket-Android-Private`（`privateFull` overlay）。按 [ADR 011](../adr/011-public-source-closed-interfaces.md) 与公开边界要求，本文只记录公开诊断枚举和源码符号，不写校内业务接口地址或参数细节。

## 一、结论摘要

1. **诊断包里没有任何石光（`module=SHIGUANG`）认证事件。** 50 条记录中 `CARD` 46 条、`JWXT` 2 条、`SERVICE_PORTAL` 2 条。用户感知的「石光没登上」如果发生在该窗口内，本包没有记录到石光发起 `AUTH_START`、WebView 导航或票据回调；石光自身的失败原因属于**未取证**，不能把校园卡的拦截直接写成石光协议失败。
2. **窗口内唯一成串的失败登录属于校园卡流水 WebView 手动验证（`operationId=9cb086e4`，42 条，`module=CARD`）。** 石光与校园卡的验证弹窗标题同为「学校验证」，用户容易把学校 CAS/校园卡验证统称为「石光登录不上」；另一种可能是石光失败发生在导出窗口之外。需要用复现步骤向用户确认实际进入的是哪个页面。
3. **校园卡手动验证的明确失败点：CAS 回调经 HTTP→HTTPS 升级后被 `Allow` 放行给 WebView 渲染，随后页面主框架（`MAIN`）跳转被策略 `Block`，触发弹窗 `stopLoading()` 并显示「学校页面跳转未通过安全检查，请关闭后重试。」**
4. 窗口内两次校园卡余额查询（`CARD_BALANCE_QUERY`）均在约 160–205 ms 内 `OK`，说明本机/原生余额链路可用，问题出在交互式网页验证链路而非全面断网。

## 二、窗口时间线（北京时间）

| 时间 | 模块 / 事件 | 结果与关键字段 | 解读 |
| --- | --- | --- | --- |
| 17:15:44.981、17:15:45.005、17:16:02.669 | `SERVICE_PORTAL`（2 次）、`JWXT`（1 次）`SESSION_ADOPT / SESSION_CLEARED` | `OK`、`CLEANUP_COMPLETE` | 窗口开始前后发生业务会话清理；本包不含更早原因 |
| 17:16:07.509 → 07.714 | `CARD_BALANCE_QUERY`（`14cfafe8`） | `PENDING` → `OK`，205 ms | 余额读取正常 |
| 17:16:11.080 | `CARD` `AUTH_START`（`9cb086e4`） | `PENDING`、`VERIFIED_WEB` | 打开校园卡流水手动验证弹窗 |
| 17:16:11.081–17:16:11.786 | 同一 `operationId` 首次导航序列 | 多次 `MAIN` `ALLOWED`（其中 `/cas/login` 的 `serviceParameter=PRESENT`），随后大量 `SUB` `ALLOWED`，末尾 1 条 `SUB` `WEBVIEW_NAVIGATION_BLOCKED`（`POLICY`） | 进入 CAS 登录页并加载子资源；末尾子资源被拦，不直接终止主页面 |
| 17:16:26.731–17:16:26.855 | 第一次明显交互/重提交 | 3 次 `MAIN` `serviceParameter=PRESENT` 放行，`SUB` 放行后 1 条 `SUB` 拦截 | 用户在 CAS 表单交互，未进入成功回调消费 |
| 17:16:46.721–17:16:46.818 | CAS 回调第一次尝试 | `46.721` `MAIN` `PRESENT` 放行 → `46.758` `MAIN` `WEBVIEW_NAVIGATION_UPGRADED` → `46.762` `MAIN` 放行 → `46.764` `SUB` 拦截 → `46.818` **`MAIN` `BLOCKED`（`POLICY`）** | HTTP 回调升级为 HTTPS 并放行后 56 ms，主框架下一跳被策略拦截 |
| 17:16:50.771–17:16:51.223 | 重载后再试（同 `operationId`） | 两次 `MAIN` 放行（无 `service`）→ `51.124` `MAIN` `PRESENT` 放行 → `51.175` `UPGRADED` → `51.180` `MAIN` 放行 → `51.223` **`MAIN` `BLOCKED`（`POLICY`）** | 重载后重复同一模式：升级回调放行后 48 ms 主框架被拦，弹窗报错 |
| 17:18:00.013 → 18:00.172 | `CARD_BALANCE_QUERY`（`4c4542c7`） | `OK`，158 ms | 弹窗失败后余额查询仍正常 |

`summary.txt` 的 `recentErrors` 列出的 5 条全部为上述 `operationId=9cb086e4` 的 `CARD / AUTH_STOP / BLOCKED / POLICY / WEBVIEW_NAVIGATION_BLOCKED`。

## 三、代码对照与失败机理

对照私有叠加层与宿主装配（公开符号名一致）：

1. `AppGraph.createCardPlugin()` 将 `UpcCardWebLoginPolicy.inspect` 注入校园卡 `interactiveHistoryAuthenticator`，因此所有判定事件固定记为 `module=CARD`。
2. `UpcCardWebLoginPolicy.inspectRequest`（私有 overlay `core/upc-auth`）中：
   - HTTP 且为主框架 `GET`、路径等于 `CALLBACK_PATH`（校园卡 `wislearn` 回调）时返回 `Upgrade(https...)`；诊断记为 `WEBVIEW_NAVIGATION_UPGRADED`。
   - 结果截获（`Complete`）要求路径满足 `isKnownResultPath`（仅已登记的业务结果根路径白名单）且 URL 含登录结果标记；**回调路径本身带结果参数不会命中 `Complete`**，而是落到后面的 `path == CALLBACK_PATH` 分支返回 `Allow`。
3. `CardHistoryLoginDialog.handle`（私有 overlay `ui/ecard/CardHistoryLoginDialog.kt`）：
   - 收到 `Upgrade` 时调用 `view.loadUrl(decision.url)`，同时对当前回调返回 `true` 拦截原请求。
   - 收到 `Block` 时若 `mainFrame=true`，执行 `view.stopLoading()` 并置错误态「学校页面跳转未通过安全检查，请关闭后重试。」；子框架（`SUB`）拦截只返回空响应，不改错误态。
4. 组合结果：CAS 认证其实已走到发放回调这一步（`UPGRADED`），但策略把回调页 `Allow` 给 WebView 实际加载。回调页在 2 ms–48 ms 内继续发起页面跳转或 JS/页面内跳转，其目标不在窄白名单内（候选包括非白名单路径、`i.upc.edu.cn` 统一身份跳转、`plat-pc` 等未登记路径或带非预期参数的地址），命中 `MAIN` `Block` 后页面被立即停载，用户看到验证失败。
5. 对照原生 OkHttp 流程（`UpcCardLoginFlow.kt`）：原生链路有 `CardCasProtocol.pageRedirect` 解析回调 HTML 内联脚本跳转、并跟随 301/302/303 后用 `loginResult` 判断结果；**WebView 链路没有对应的回调页脚本跳转预解析/截获机制**，而是让回调页真实在 WebView 中跑跳转，再把后续跳转交给窄白名单拦截，因此原生与网页两条链路的回调落点覆盖不一致。历史上 `2ab5675e` 已发现平台存在 `plat-pc`、`#/loginTransit` hash 查询串等落点形态，当前 WebView 白名单同样未覆盖这些形态。

## 四、石光本身的核对（为什么本包不能判石光根因）

- 石光交互登录走独立的 `UpcShiguangWebLoginPolicy` 与 `ShiguangService.beginInteractiveLogin`，诊断模块为 `SHIGUANG`，回调路径是石光业务自己的票据回调而非校园卡 `wislearn`，策略也没有 `Upgrade` 分支。
- 若用户确实在石光页点过验证：石光只要进入 `beginInteractiveLogin` 就会先记一条 `module=SHIGUANG, action=AUTH_START, detail=AUTH_REQUIRED`。本包 0 条 `SHIGUANG`，说明在 `17:15:44–17:18:00` 内未发生该方法调用（或调用发生在更早/更晚且未导出）。
- 需要用户补充两点信息再定向取证：
  1. 当时点的是石光页内的「学校验证/网页登录」，还是校园卡流水（或从服务页统一账号入口）弹出的「学校验证」；
  2. 现场重现石光登录并**立即**导出诊断包，核对是否出现 `module=SHIGUANG` 的 `AUTH_START` / `WEBVIEW_NAVIGATION_*` / `WEBVIEW_CALLBACK_*` / `BUSINESS_CALLBACK_*`。

## 五、已登记的改进项（待排期，本轮仅登记不改代码）

- [ ] **P1 校园卡 WebView 回调收口与原生对齐**：审查 `wislearn` 回调页是否应在 WebView 直接放行渲染。优先在受控 `wislearn` 回调响应/页面跳转阶段识别结果（含原生已有的 `pageRedirect` 字面跳转目标、已核对的 `plat`/`plat-pc`/hash 结果形态），避免让回调页在窄白名单 WebView 里自由跳转后再被 `MAIN Block` 打断；保留票据不重复兑换、不信任外部域、不放宽 `synjones-auth` 直接暴露在非预期路径的约束。
- [ ] **P1 补齐校园卡回调白名单形态核对**：核对 `plat-pc`、hash 查询串结果、回调页跳 `i.upc.edu.cn` 的真实业务含义（统一身份中转或二次会话），明确哪些可安全识别为结果或允许跳转、哪些应保持拦截并给出可操作文案。变更仅落私有 overlay 与其 `testPrivateFull`，公开仓库保持闭源骨架。
- [ ] **P2 增加不泄露 URL 的落点类别枚举**：当前诊断只记 `MAIN/SUB` 与 `serviceParameter`，非 `/cas/login` 页面全为 `NOT_APPLICABLE`，无法区分 `MAIN Block` 卡在哪个域/路径类别。建议在 `Diagnostics` 增加固定枚举（如学校 CAS 域、校园卡回调路径、校园卡已登记结果路径、统一身份域、其他校内域、校外域），不含主机自由文本、完整路径、query 或票据，并同步 `DiagnosticStoreTest` 与隐私说明。
- [ ] **P2 `Upgrade` 重入保护排查**：`CardHistoryLoginDialog` 中 `upgradeScheduled` 一旦置位，后续任何 `Upgrade` 分支都不会再 `loadUrl` 却仍返回 `true` 拦截；需确认一次会话是否可能出现多次 HTTP→HTTPS 升级，避免静默吞掉后续升级导航。

## 六、验证边界

- 本轮仅做离线日志解析、源码对照与公开文档登记；未构建 APK、未触发学校 CAS、未使用真实凭据做在线复现，也未修改私有叠加层代码。
- 石光自身的在线认证与校园卡修复后的真机验收均记为**未验证**。
