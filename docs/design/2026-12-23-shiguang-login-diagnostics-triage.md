# 石光登录反馈与诊断包排查登记（2026-12-23）

- 状态：已定位日志归属与校园卡 Web 登录中断原因；石光回调误标、CAS 受限回跳恢复与「我的」死循环已实施修复并通过 JVM 单测，待真机复验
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
- 需要用户补充确认：点右上角「网页登录」后是否弹出了「学校验证」网页并完成了学校页面验证；还是页面始终停在石光列表、直接显示「身份未核实」。

### 4.1 用户补充截图（状态栏时间 17:15）后的进一步定位

用户补充的出错截图显示：石光页「我的」标签被选中，红色提示卡文案为「身份未核实，暂不能查看我的」，右上角按钮文案为「网页登录」（不是「前往验证」），列表区只有「参与记录」标题。逐项对应源码（`ShiguangModels.kt`、`ShiguangScreen.kt`、`ShiguangService.kt`）：

1. **「身份未核实，暂不能查看我的」= `ShiguangFailure.IDENTITY_UNVERIFIED`**；右上角显示「网页登录」说明此时 `state.interactionRequired == false`。
2. **到达该状态的代码路径**：点「我的」触发 `selectTab(MINE)` → `mine()` → `run()`（每次 `run` 进入前都会写一条 `module=SHIGUANG, action=QUERY_START, detail=SHIGUANG_MINE_QUERY`）。随后 `ShiguangService` 复用内存里已有的 `session`（即 `session != null && session.identityVerified == false`），在 `execute(PendingRead.Mine)` 第一步直接抛出 `IDENTITY_UNVERIFIED`，**不会重新调用 `authenticator.authenticate()` 自动认证，也不会把 `interactionRequired` 置为 true**，因此按钮一直是「网页登录」，点「我的」只会反复失败而不会自动重登。
3. **内存里的 `session.identityVerified=false` 从哪里来**：产生截图文案的路径是私有 overlay 的 `UpcShiguangAuthenticator.finishLogin`：CAS 登录与业务会话建立成功、请求个人接口后调用 `verifyShiguangIdentity(report.text(), expectedLogin)`；该函数只要响应不是含非空 `gridModel` 且每行 `stuNo` 非空的 JSON（最常见是 `gridModel` 缺失或为空数组，例如当前学期无成绩/无学时记录、分页为空，或接口字段结构变化），就返回 `false` 而不抛错；`finishLogin` 仍返回 `Success(cookies, verified=false)`，诊断记为 `AUTH_STAGE / PERSONAL_VERIFY / PERSONAL_IDENTITY_UNVERIFIED / result=PARTIAL` 和 `AUTH_COMPLETE / SESSION_ADOPTED / OK`（如果返回的 JSON 里明确出现别人的学号则抛 `IDENTITY_MISMATCH`；非 JSON 抛 `PROTOCOL`，这两种的界面文案都不是截图这一句）。随后 `ShiguangService.acceptResult` 接受会话并置 `identityVerified=false`、`interactionRequired=false`。因「活动」列表不要求 `identityVerified` 即可加载，所以活动列表能正常显示，只有「我的」报身份未核实。
4. **为什么导出包里没有那条 17:15 前后的 `SHIGUANG QUERY_START`**：截图状态栏只显示到分钟（17:15），而诊断窗口第一条事件是 `17:15:44.981` 的 `SERVICE_PORTAL SESSION_CLEARED (credentialState=CLEANUP_COMPLETE)`，紧接着 `17:15:45.005` 有 `JWXT SESSION_CLEARED + CLEAR`，`17:16:02.669` 又有一次 `SERVICE_PORTAL SESSION_CLEARED`。对照 `AppGraph.invalidateSchoolAccountData`，这套序列来自 `SchoolAccountRepository` 的账号数据失效清理（`AccountInvalidator`）。**该方法第一件事就是调用 `diagnostics.clearForAccountChange()`，把诊断历史文件清空并递增 epoch**；清理完成后新写入的事件从 `17:15:44.981` 才开始累积。也就是说，17:15 早些时候的 `SHIGUANG` 登录与 `PERSONAL_IDENTITY_UNVERIFIED` 事件很可能已被这次账号清理清掉了，且清理本身没有把 `ShiguangService` 之外所有内存态都重置为「需重新登录」（例如 `interactionRequired=false` 与 `session.identityVerified=false` 组合残留）。

## 五、已登记的改进项（待排期，本轮仅登记不改代码）

- [x] **P1 石光 `IDENTITY_UNVERIFIED` 卡死循环**（2026-12-24 已实施）：当会话已有 `identityVerified=false` 时，用户切到「我的」`run()` 复用旧会话直接抛错且不置 `interactionRequired`，导致按钮只显示「网页登录」、不引导验证，自动认证也不再触发。已在 `run()` 中对 `PendingRead.Mine` 检出缓存会话 `!identityVerified` 时清理旧会话并走既有 `authenticate()` 重新认证一次；若认证后仍未核实，`execute` 抛出 `IDENTITY_UNVERIFIED` 并在发布错误时置 `interactionRequired=true`，右上角与详情内联按钮切换为「前往验证」；单次读取不循环重试，不发送个人数据请求。
- [ ] **P1 石光本人核验 `verifyShiguangIdentity` 假阴性核对**：当前只要个人接口返回空 `gridModel`（如无学时/无成绩单记录的账号、学期切换、分页返回空）或字段缺失即判 `identityVerified=false`，但 CAS 与业务 Cookie 已建立。需用本人真实只读响应核对 `REPORT_URL` 返回结构（是否存在非成绩单型的本人学号字段、空成绩账号的正常形态），避免把「无学时记录」误判成「身份未核实」。
- [ ] **P1 账号清理清空全部诊断导致现场丢失**：`AppGraph.invalidateSchoolAccountData` 第一步 `diagnostics.clearForAccountChange()` 清空文件，紧接着清理动作本身的 `SESSION_CLEARED` 成为文件首批事件，导致用户看到错误 → 触发账号/会话恢复清理 → 导出诊断时，**原始石光错误事件已被擦掉**。建议账号清理仅隔离旧代次/旧账号个人数据而不抹掉不含 PII 的诊断事件（或为清理前后各保留一条带固定枚举 `reason` 的审计锚点，并保证清理前的 `AUTH_*`/`QUERY_*` 终态先落盘再清理敏感缓存）。
- [ ] **P1 校园卡 WebView 回调收口与原生对齐**：审查 `wislearn` 回调页是否应在 WebView 直接放行渲染。优先在受控 `wislearn` 回调响应/页面跳转阶段识别结果（含原生已有的 `pageRedirect` 字面跳转目标、已核对的 `plat`/`plat-pc`/hash 结果形态），避免让回调页在窄白名单 WebView 里自由跳转后再被 `MAIN Block` 打断；保留票据不重复兑换、不信任外部域、不放宽 `synjones-auth` 直接暴露在非预期路径的约束。
- [ ] **P1 补齐校园卡回调白名单形态核对**：核对 `plat-pc`、hash 查询串结果、回调页跳 `i.upc.edu.cn` 的真实业务含义（统一身份中转或二次会话），明确哪些可安全识别为结果或允许跳转、哪些应保持拦截并给出可操作文案。变更仅落私有 overlay 与其 `testPrivateFull`，公开仓库保持闭源骨架。
- [ ] **P2 增加不泄露 URL 的落点类别枚举**：当前诊断只记 `MAIN/SUB` 与 `serviceParameter`，非 `/cas/login` 页面全为 `NOT_APPLICABLE`，无法区分 `MAIN Block` 卡在哪个域/路径类别。建议在 `Diagnostics` 增加固定枚举（如学校 CAS 域、校园卡回调路径、校园卡已登记结果路径、统一身份域、其他校内域、校外域），不含主机自由文本、完整路径、query 或票据，并同步 `DiagnosticStoreTest` 与隐私说明。
- [ ] **P2 `Upgrade` 重入保护排查**：`CardHistoryLoginDialog` 中 `upgradeScheduled` 一旦置位，后续任何 `Upgrade` 分支都不会再 `loadUrl` 却仍返回 `true` 拦截；需确认一次会话是否可能出现多次 HTTP→HTTPS 升级，避免静默吞掉后续升级导航。

## 六、验证边界（截至首轮登记）

- 本轮仅做离线日志解析、源码对照与公开文档登记；未构建 APK、未触发学校 CAS、未使用真实凭据做在线复现，也未修改私有叠加层代码。
- 石光自身的在线认证与校园卡修复后的真机验收均记为**未验证**。
- 后续经用户授权的本地只读复测及第二份诊断包分析见第七节（第二节至第五节结论保留首轮时间线现场）。

## 七、2026-12-23 复测补充（第二份诊断包 + 本地账密生产代码实测）

### 7.1 新诊断包（小米 `25113PN0EC`，Android 17，App `2.2.3-preview.2 / 82`）定位

第二份诊断包包含 120 条事件（`SHIGUANG` 22 条），两次连续复现的报错链完全一致（18:33:28 活动页、18:33:34「我的」）：

`ENTRY_GET` → `CAS_GET 200` → `CAS_FORM_ACCEPTED` → `CAS_POST`（提交密码 1 次）→ `CAS_RETURN 302 CAS_CALLBACK_ACCEPTED`（已拿到有效 CAS 票据，账号密码确认无误）→ `BUSINESS_CALLBACK` 发出请求 → **约 4.5–5.0 s 后**记录 `AUTH_STOP FAIL phase=CAS_FORM detail=CAS_FORM_REJECTED reason=SCHEMA` → `QUERY_FAIL`。

代码核对（私有 overlay `UpcShiguangAuthenticator.kt`）：

- `establishBusinessSession()` 在 `BUSINESS_CALLBACK` 阶段循环请求回调，遇到 HTTP 3xx 或 HTML 中的 `var pcRedirectUrl = "..."` 时调用 `resolveShiguangBusinessTarget()` 校验下一跳。
- `resolveShiguangBusinessTarget()` 内有 8 处直接调用**无参** `protocolError()`；而 `protocolError()` 的默认参数写死为 `phase = DiagnosticPhase.CAS_FORM, detail = DiagnosticDetail.CAS_FORM_REJECTED`。因此界面显示的「学校页面发生变化，暂无法读取」（`PROTOCOL_ERROR`）和诊断中的 `CAS_FORM_REJECTED` 都是误标，**真实失败点在业务回调下一跳地址校验**，不在 CAS 表单解析。
- 该校验的固定约束（满足其一不满足即抛 `PROTOCOL_ERROR`）：
  - 拒绝控制字符、反斜杠、路径含 `%`、含 `//`、含 `.`/`..` 段；
  - 只允许 `http`/`https`、主机严格等于石光主机、无端口、无 userinfo、无 `#fragment`；
  - `encodedPath` 只能是二阶段登录路径、`LIST_PATH`、`/`、`/index.jsp`、`/web/index.html` 这五个固定值；
  - 二阶段路径的查询参数**必须恰好只有 1 个且名为 `userName`**；其余路径**禁止携带任何查询参数**（`url.querySize != 0` 即拒绝）。
- 对照成功样本：请求 `https://dekt.upc.edu.cn/caslogin.jsp?ticket=...`（不带 ticket 未登录访问会 302 到 `http://cas.upc.edu.cn/...`）正常时返回 200 中间页（约 1483 B），其中 `pcRedirectUrl` 指向二阶段登录地址，再 302 到 `/web/index.html`。
- 手机端在 `BUSINESS_CALLBACK` 耗时约 4.5–5 s（正常仅约 150 ms–1 s）后进入下一跳校验失败，说明回调页响应耗时异常，且返回的 `Location` 或 `pcRedirectUrl` 落到了上述白名单之外——**最可能形态**：回调被服务端当成未登录/票据未兑换成功，跳回了 `http://cas.upc.edu.cn/cas/login?service=...`（非石光业务主机，且为 `http`），或跳到了带额外查询参数的地址。由于 `resolveShiguangBusinessTarget` 无参抛错，当前诊断没有记录被拒绝目标的具体类别，无法仅凭日志区分这两种。

### 7.2 本机复用本地加密账密 + 私仓生产类实测（同版本生产类）

- 方法：经用户授权，用 `E:\UPC-MCP-private\auto-auth\credential.dpapi`（DPAPI CurrentUser + `UPC-AutoAuth-v1` 熵在内存解密）通过临时 ACL 文件传给一次性本地 JVM 测试，调用私有 overlay 生产 `UpcShiguangAuthenticator` 与 `ShiguangApi`/`ShiguangProtocol`。**仅提交一次 CAS 密码**（共执行两次独立只读验证），未做任何写操作，测试文件与临时凭据均已删除，仓库源码无残留改动。
- 结果：两次均 `identityVerified=true`、3 个业务 Cookie；活动首页 10 条、五模块学分学时、本人参与记录 10 条全部读取解析成功。本地完整请求时序：`CAS_POST` 302（返回 `http://dekt.upc.edu.cn/caslogin.jsp?ticket=...`，客户端升级为 HTTPS）→ 回调页 200（156 ms）→ 二阶段 `SECOND_STAGE` 302（29 ms，跳 `/web/index.html`）→ 首页 200 → 活动列表 200 → 个人核验接口 200。
- 结论：账密本身、石光 CAS 与私仓解析器当前均可用；手机端差异指向**当时石光回调票据兑换失败/会话未建立导致回跳 CAS 或异常跳转地址**（例如同一账号短时间在两处频繁登录导致 CAS 会话/票据状态互相顶掉，或手机当前网络到 `dekt.upc.edu.cn` 回调较慢/超时返回了非预期中间页）。

### 7.3 官网入口变 HTTP 的实测影响

- 直连实测：访问 `https://dekt.upc.edu.cn/web/index.html`（或官网入口）未登录时跳转链为 `302 /caslogin.jsp`（HTTPS）→ **`302 http://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fdekt.upc.edu.cn%2Fcaslogin.jsp`（CAS 被降级为明文 HTTP）**；HTTP 版 CAS 登录页表单 `<form method="post" id="loginForm">` 无 `action`，在该页面提交密码会明文 POST 到 `http://cas.upc.edu.cn`。
- 影响边界：App 原生自动登录强制 `https://cas.upc.edu.cn` 并升级票据回调，不受此影响；浏览器从官网 HTTP 入口登录有明文提交风险；WebView 若遇到 `http://cas...` 跳转会被 `UpcShiguangWebLoginPolicy` 拦截。

## 八、2026-12-24 修复实施与验证登记

### 8.1 私有叠加层（`UpcShiguangAuthenticator`，仅 `privateFull`）

1. **业务回调诊断归因修正**：`establishBusinessSession` 链路中的下一跳地址解析（含路径歧义检查、scheme/host/port/userinfo/fragment 限制、固定路径与查询参数白名单）不再落入无参 `protocolError()` 的默认 `CAS_FORM / CAS_FORM_REJECTED`，统一抛出 `PROTOCOL_ERROR` + `DiagnosticPhase.BUSINESS_CALLBACK` + `DiagnosticDetail.BUSINESS_CALLBACK_REJECTED`。后续手机端若仍失败，`AUTH_STOP` 与界面诊断可准确区分是业务回调下一跳被拒，而非 CAS 表单解析失败。
2. **受限 CAS 登录回跳的免密恢复**：业务回调 3xx 若指向严格校验的 CAS 登录地址（仅 CAS 主机、`http`/`https` 均升级为 `https:443`、固定登录路径、无端口/userinfo/fragment、仅 1 个 `service` 参数且精确等于登记的 `SERVICE` 值），不再立即按白名单拒绝，而是利用当前 `session` 已持有的 CAS Cookie 对该 `https` 地址执行 **1 次 GET**（不重新提交密码，不访问明文 HTTP），期望返回 3xx 且 `Location` 通过 `upgradeShiguangTicketCallback` 严格票据校验，随后携带新票据回调回到 `establishBusinessSession` 主循环继续兑换。
3. **硬边界**：每次登录最多恢复 **1 次**；CAS 回跳返回 200 表单、非 3xx、非 `ST-` 票据回调、不可信主机/多余参数，或恢复后再次回跳 CAS，均立即终止并记 `BUSINESS_CALLBACK / BUSINESS_CALLBACK_REJECTED`；总请求跳数仍受 `repeat(6)` 上界约束。二阶段地址与业务落点白名单本身未放宽。

### 8.2 公开模块（`feature/shiguang` `ShiguangService`）

- `run()` 复用缓存会话前检查：当读取类型为 `PendingRead.Mine` 且缓存 `session != null && !session.identityVerified` 时，清理并置空该缓存会话，进入一次 `authenticate()`；仍沿用原有 `AUTH_REQUIRED` 一次性重认证与账号/代次 `ensure(token)` 校验。
- 最终失败原因为 `IDENTITY_UNVERIFIED` 时，`interactionRequired` 置为 `true`（与 `INTERACTION_REQUIRED` 一致），按钮显示「前往验证」，点击打开学校网页验证；活动列表读取行为不变。

### 8.3 已执行验证与未验证边界

- 通过：`:core:upc-auth:testPrivateFullDebugUnitTest`（221 项全过，含新增业务回调错误归因、CAS 受限回跳恢复成功且密码提交恰好 1 次、重复回跳/200 表单/非票据目标不循环不二次提交密码用例）。
- 通过：`:feature:shiguang:testPrivateFullDebugUnitTest`（56 项全过，含更新后的缓存未核实会话重认证一次、未核实置 `interactionRequired`、恢复后可正常读取用例）与 `:feature:shiguang:testPublicOssDebugUnitTest`。
- 通过：`checkModuleBoundaries`。
- **未验证**：尚未在用户小米手机（Android 17）实装验收；真实 CAS 在线验收本轮未重跑（沿用第 7 节本机两次成功基线，避免不必要重复提交密码）。换网络「还是那样」与用户手机端实际被拒绝的 `Location`/`pcRedirectUrl` 原值仍需在装机后通过修正后的 `BUSINESS_CALLBACK` 阶段诊断或成功进入来确认。

## 九、2026-12-24 第二台设备（一加 PLQ110，preview.3）诊断与二次修复

- **现象**：preview.3 (83) 在一加 PLQ110（Android 16）上「活动」可读取，「我的」持续提示 `身份未核实` 或页面变化。诊断显示：
  - 多次业务回调跑完（HTTP 200）并拿到 `SESSION` Cookie、通过活动列表容器检查，但 `PERSONAL_VERIFY` 为 `PARTIAL / PERSONAL_IDENTITY_UNVERIFIED`，导致后续 `QUERY_FAIL reason=ACCOUNT`；网页登录换票路径也同样卡在该核验。
  - 另有多笔请求很快或数秒后 `BUSINESS_CALLBACK / BUSINESS_CALLBACK_REJECTED reason=SCHEMA`；偶发 `ENTRY_GET / TRANSPORT_NETWORK`。
- **本机受控复现结论**：
  - 学校回调中转页存在两种形态，其中一种二阶段跳转参数与第 8 节白名单（仅接受单一 `userName` 参数）不匹配，被直接拒绝为 `BUSINESS_CALLBACK_REJECTED`。
  - 后端实例间会话存在不同步：二阶段登录间歇性 302 回无票据的中间页；旧逻辑若遇到不产生产生预期页面结构的响应，会把异常提示页误判为回调消费完成（Cookie `CONSUMED`），随后在个人核验接口拿到 `sessionOutFlag` 或空记录。
  - 个人核验所用的学时记录接口只统计「已选学时记录」，记录为空时 `gridModel` 为空，不能单独作为身份未核实的依据；学校回调中转页本身带有脚本变量 `stuNo` 可供交叉核对。
- **本轮修复（私仓 `UpcShiguangAuthenticator`）**：
  1. 二阶段目标白名单在保持单参数与严格路径/主机约束下同时接受两种已知参数名；中间页仍只允许跳向二阶段，非中间页 `pcRedirectUrl` 只允许跳向主站落地页。
  2. 遇到无票据中间页自循环、二阶段异常提醒页或 CAS 回跳时，利用已有 CAS SSO Cookie 免密重取新票据回调（最多 3 次恢复、总跳数有界，CAS 密码提交次数严格保持 1 次）；二阶段返回非预期 HTML 不再误判为回调消费成功。
  3. 个人核验遇到会话失效标志时不判 `verified`；当学时记录接口返回合法空 `gridModel`（非会话失效）时，结合已认证中转页回显的 `stuNo` 与当前登录账号一致再判定为已核实；账号不一致仍走 `IDENTITY_MISMATCH` 拒绝。
- **验证**：`:core:upc-auth:testPrivateFullDebugUnitTest` 223 项全部通过（新增 `ticket` 参数二阶段恢复成功、`sessionOutFlag` 下无学号不误判核实、持续回跳有界终止且不二次提交密码用例）；待真机覆盖安装 preview.5 验收。

## 十、2026-12-24 教务系统（JWXT）连接失败诊断与预览修复

- **样本**：OPPO PKJ110（Android 17），`2.2.3-preview.2`（versionCode 82）。界面提示「网络连接失败，请检查网络或校园网连接」；用户反馈连接校园 Wi-Fi 无效，且问题在选课前已存在。
- **诊断事实**：9 次教务会话建立全部在 `ENTRY_GET` 失败，报 `AUTH_STOP FAIL NETWORK phase=ENTRY_GET detail=TRANSPORT_NETWORK passwordSubmitted=0`，随后 `QUERY_FAIL`；耗时几乎全部精确落在约 10,000 ms（OkHttp 默认 connectTimeout）。账密恢复成功，**密码从未提交**，也不是学校页面解析变化。同一时间段校园卡查询在 172 ms 内成功。
- **网络核对**：教务主机 DNS 同时返回 IPv4 与 IPv6（AAAA）记录。实测其 IPv4 `443` 端口可连通、`https` 入口返回 200，而 **IPv6 `443` 端口 TCP 连接失败（丢包超时）**；对照 CAS 主机的 IPv4 与 IPv6 `443` 均可连通。
- **原因判断**：原生认证客户端 `retryOnConnectionFailure(false)` 且初始入口未开启多地址连接回退。设备或网络优先选用不可达的 IPv6 地址时，首次 TCP 连接卡满约 10 s 后直接失败，不会回退到可用的 IPv4；因此切校园 Wi-Fi 也不保证恢复（取决于当时 DNS/地址选择）。
- **修复（仅私仓 `privateFull`）**：
  1. 复用校园卡已验收的公开入口连接恢复机制，仅对精确的初始只读入口 GET（教务 SSO 入口，无 body、无 query）启用 `retryOnConnectionFailure(true)` 和 20 s 单次调用总预算（保留调用方更短的预算）。CAS 密码 POST、票据回调、带参数请求及其他地址一律保持单次调用不重放。
  2. 教务初始入口请求开启 `collectTransportDiagnostics`，`transportFailure` 把脱敏的 `transport` 阶段快照（DNS/CONNECT/TLS 阶段、IPv4/IPv6 数量与连接尝试次数，不含 IP/URL/异常文本）写入 `AUTH_STOP` 诊断，便于后续直接确认失败阶段。
- **预览版本**：`2.2.3-preview.6`（versionCode 86）。真机验收以覆盖安装后能否进入教务会话为准（用户手机验证前不视为已闭环）。

## 十一、2026-12-24 15:23 反馈核对：石光真机通过、教务选课季入口页拦截与惟实楼制图修正

- **新样本与截图**：OPPO PKJ110（`preview.2 / 82`）导出的诊断 `upc-pocket-diagnostics-1798095997731-9627(1).zip` 记录 15:03–15:06 的 9 次 `ENTRY_GET` IPv6 超时；另一台小米 `25113PN0EC`（Android 17，`2.2.3-preview.6 / 86`）在 15:23 左右导出诊断（文件 `upc-pocket-diagnostics-1798097069706-21d6.zip`），并提供 15:23:27 教务页「核验失败 / 教务页面结构异常，无法解析本次响应」截图。
- **石光真机结论（已验证）**：上述小米 `preview.6` 诊断包中，石光在 15:23:35 及 15:23:44 两次完整认证链路均走到 `PERSONAL_VERIFY / PERSONAL_IDENTITY_VERIFIED` → `SESSION_ADOPTED / OK`，随后「活动」与「我的」两个查询均 `QUERY_COMPLETE / OK`（含一次业务回调 302 后免密恢复成功）。说明第 8、9 节的石光修复在该设备上已实际生效；早期 `CAS_FORM / CAS_FORM_REJECTED` 记录来自旧版本 `preview.2` 时段。
- **教务 preview.6 失败根因（本机复现并闭环验证）**：
  - 诊断中教务不再卡 `ENTRY_GET`，`ENTRY_GET 200` → `CAS_FORM_ACCEPTED` → `CAS_POST 302 CAS_CALLBACK_ACCEPTED`（密码只提交 1 次）全部通过，失败落在 `BUSINESS_CALLBACK / BUSINESS_CALLBACK_REJECTED / SCHEMA / httpStatus=302`（如 `operationId=e56dac13`、`b4ff0a79`），所以界面显示「页面结构异常」。
  - 经授权用本机 DPAPI 凭据在电脑直连复现出完全相同链路：票据回调 → `/sso.jsp` → `LoginToXk?method=jwxt&ticket1=...` 返回 **302 到 `/jsxsd/framework/xsrkxz.htmlx`**（页面标题「入口选择」，正文注明「本页面为选课期间的临时启动页面……方便大家减少进入选课的操作步骤」，页内链接含「进入选课」与「进入首页」）。第 10 节 IPv6 回退修复使请求到达了交接末跳，但 `validateAndNormalizeJwxtHandoffTarget` 只放行 `SSO_PATH` / `LoginToXk` / `xsMainV.htmlx`，把这个新的 302 目标判为白名单外而拒绝。
  - 实测交接链到达该「入口选择」页（200，约 5.8 KB）时教务业务 Cookie 已建立：直接只读请求 `xsMainV.htmlx` 返回 200（标题「首页」，无 CAS 登录跳转桩），`/jsxsd/grxx/xsxx` 学籍卡片返回 200 且含 `#xjkpTable` 与本人学号，**不需要点击或跟随任何选课链接**。
  - 修复（仅私仓 `privateFull`）：白名单精确放行无 query 的 `XK_ENTRY_SELECT_PATH`（`/jsxsd/framework/xsrkxz.htmlx`）；当 `sawLoginToXk` 后 200 落在该页时校验非空且非 CAS 导航桩，随后仅转向固定只读主界面 `MAIN_URL`（`xsMainV.htmlx`）并按原有主界面规则核验 Cookie 与会话，**不读取页面内跳转链接、不进入 `/jsxsd/xsxk/` 选课流程**；`MAX_HANDOFF_HOPS` 调整为 8 以容纳该额外只读落地跳。密码仍严格只提交 1 次，CAS 票据回调与其他请求重试策略不变。
- **惟实楼（C2）平面图问题与修正**：
  - 原 C2 数据来自独立 HTML 查看器（该查看器对 `contours` 使用 `ctx.stroke()` 描边），而 App 画布对所有 `contours` 一律套用卓越楼教务处 PDF 校准图的 **EvenOdd 轮廓填充覆盖**画法（不画房块描边），导致 C2 的外轮廓/大块闭合路径在房块之上涂出深灰色实心块（如一层右上角 `154A–154B` 等房块被盖住、顶部与走廊出现大面积色块），违背了 C2 数据的线稿语义。
  - 同时固定 `9.sp` 标签只按最小宽高阈值显示，在竖长窄房块上出现省略号截断（如 `124A–124…`），多段合并房号（` / ` 分隔）未像原查看器那样分行，重叠压字；选中态在线稿模式下也没有额外描边强调。
  - 修正：为 `contourMode` 增加显式 `"stroke"` 模式并仅用于 `c2.json`（卓越 A/B 不传该字段、继续走既有 EvenOdd 画法不变）：房块与楼梯/电梯填色后，线稿按 `Stroke` 描边绘制，不覆盖房块；C2 房号按房块屏幕宽高自适应字号（6.5–11 sp 范围内收缩匹配，多段 ` / ` 换行绘制、不省略号截断），选中房号额外绘制主色高亮描边与底部标签；页内「来源第 X 页」沿用页码编号。
- **验证（本轮）**：
  - `:core:upc-auth:testPrivateFullDebugUnitTest`、`:feature:floorplan:testPrivateFullDebugUnitTest`、`:feature:floorplan:testPublicOssDebugUnitTest` 全部通过（含新增「入口选择页 302 后转主界面且不请求选课地址」「入口选择页携带 query 或含 CAS 跳转桩时拒绝」单测）。
  - 用本机 DPAPI 授权凭据对修改后的正式 `UpcJwxtAuthenticator.authenticate()` 执行 1 次只读在线实测：返回 `Success`，导出 Cookie 请求学籍卡片 `/jsxsd/grxx/xsxx` 返回 `200`，含 `xjkpTable` 且学号与当前登录账号一致（测试用临时凭据副本与临时测试文件均已删除）。
  - 私仓预览版本升级为 `2.2.3-preview.7`（versionCode 87）。手机端最终显示效果与教务 App 内完整查询仍以覆盖安装验收为准。
  - 预览包 `UPC-Pocket-2.2.3-preview.7.apk`：6,775,710 字节，SHA-256 `0A7E007E661677B382D0AC33515DEE4A7F3F786395BE2BF93A2BB27EDD37C469`，包名 `com.upcpocket.next`，长期 Release V2 签名证书指纹 `c8e46169…a23c`，`zipalign` 通过，universal 覆盖 4 个 ABI，已归档于 `.local/artifacts/2.2.3-preview.7/`。

## 十二、2026-12-24 15:49 反馈核对：preview.7 卓越 B 缩略截字与惟实楼二层错位观感修正

- **用户反馈**：preview.7 下卓越 B「图注地下二层」与惟实楼二层打开时均停在下部放大区域（缩放按钮压在右侧墙线上），卓越 B 出现 `B218–B2…` / `B206–B…` 省略号截断；惟实楼二层 `210A–210B` / `212A–212B` / `211A–211B` 周围灰白走廊边呈斜楔形切入黑房块、局部像“缺块/歪扭”，上方有似“悛怖”的残字。
- **根因（按截图像素反推图面坐标并用本地 1:1 复现核实）**：
  1. **视口状态沿用**：C2 在 preview.6（EvenOdd 画法）与 preview.7（stroke 画法）共用同一个 `viewportKey`（`linework-v1:c2-2:...`），切换/升级后 `rememberSaveable` 恢复了先前放大平移的中心与倍率，而不是整图居中适配。卓越 B 地下二层此前留存的放大平移视口同理导致一开页只看到右下角局部。
  2. **省略号截断**：非 stroke 分支固定 `9.sp` + `TextOverflow.Ellipsis`，`B206–B208` 房块图面宽仅 114，文字宽度略超可用宽即被省略。
  3. **C2 斜楔形与黑房块**：对照原 `floorplan_viewer.html` 的 `draw()` 与用 App 逻辑 1:1 复现图比对，`c2.json` 的 `areas.floor` 是多顶点近似外框（边如 `[84,2181]→[1205,2210]` 本身略斜），而 `rooms` 为四点外接矩形。原查看器按「走廊填充+边线 → 楼梯/电梯填充+边线 → 房块填充+`room-stroke` 细边线 → 线稿描边 → 标签」绘制，房块细描边把矩形边界收干净；App 的 stroke 分支漏画了走廊边线、楼梯/电梯边线和房块 `roomOutline` 描边，只画线稿，导致斜走廊底边直接裸露在房间黑块之间、走廊灰带伸到房块下方形成斜楔形/黑凸角。
  4. **“悛怖”残字**：实为 `STAIRS` 标记「楼梯」二字（位于图面楼梯区中心 `(1126,1942)`），默认视野下被左上角 `惟实楼 · 二层` 卡片下沿裁掉上半截，加上标记未按小区域自适应，只剩两字的下半截看起来像乱码字。
- **修正（私仓 `privateFull` 代码 + 公仓版本号）**：
  - `viewportKey` 对 `usesStrokedContours` 改为 `linework-stroke-v1:<id>:<w>x<h>`，与 preview.6/7 的 `linework-v1` 隔离；普通切换楼层/楼区未触发搜索定位时仍是 `zoom=1` 整图居中（搜索命中定位到具体房号才放大到 `FOCUS_ZOOM`）。
  - C2 `stroke` 分支补全原查看器各层细边线（走廊 `floorOutline`、楼梯/电梯与房块 `roomOutline`，选中房块用 `highlightOutline`），保持 `contours` 仅 `Stroke` 描边不做 EvenOdd 填充，线稿置于最上；楼梯/电梯标记改为按区域自适应字号，避免被卡片裁切后误认乱码。
  - 房号标签统一使用 `drawFittedRoomLabel` 自适应收缩字号（C2 `6.5–11 sp` 分行；卓越非 stroke `6–9.5 sp`），正常房号不再省略号截断；搜索候选详情对 C2 统一写「惟实楼矢量图」。
- **验证**：
  - Python/PIL 按修正后规则对 7 个 C2 楼层及二层局部区域出图核对，楼梯/电梯色块完整、线稿无 EvenOdd 大色块、走廊与房块边界规整，与原 HTML 查看器图层效果一致（真机显示仍以覆盖安装验收为准）。
  - `:feature:floorplan:testPrivateFullDebugUnitTest` 通过（含新增 stroke 视口键与旧键隔离断言）。`publicOss` 不含 `privateFull` 源码与资产，不受影响。
  - 私仓预览版本升级为 `2.2.3-preview.8`（versionCode 88），使用长期 Release 签名，可直接覆盖安装（不卸载、不清数据）。`checkModuleBoundaries` 与 `:app:assemblePrivateFullRelease` 通过。
  - 预览包 `UPC-Pocket-2.2.3-preview.8.apk`：6,775,710 字节，SHA-256 `A43A2AD43E12DDD344D61818B5C7842B00023CBE07172843D4E7D60A73510BDD`，包名 `com.upcpocket.next`，长期 Release V2 签名证书指纹 `c8e46169…a23c`，`zipalign` 通过，universal 覆盖 4 个 ABI，已归档于 `.local/artifacts/2.2.3-preview.8/`，R8 mapping 归档于 `.local/r8/2.2.3-preview.8/`。
