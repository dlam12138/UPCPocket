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
- 需要用户补充确认：点右上角「网页登录」后是否弹出了「学校验证」网页并完成了学校页面验证；还是页面始终停在石光列表、直接显示「身份未核实」。

### 4.1 用户补充截图（状态栏时间 17:15）后的进一步定位

用户补充的出错截图显示：石光页「我的」标签被选中，红色提示卡文案为「身份未核实，暂不能查看我的」，右上角按钮文案为「网页登录」（不是「前往验证」），列表区只有「参与记录」标题。逐项对应源码（`ShiguangModels.kt`、`ShiguangScreen.kt`、`ShiguangService.kt`）：

1. **「身份未核实，暂不能查看我的」= `ShiguangFailure.IDENTITY_UNVERIFIED`**；右上角显示「网页登录」说明此时 `state.interactionRequired == false`。
2. **到达该状态的代码路径**：点「我的」触发 `selectTab(MINE)` → `mine()` → `run()`（每次 `run` 进入前都会写一条 `module=SHIGUANG, action=QUERY_START, detail=SHIGUANG_MINE_QUERY`）。随后 `ShiguangService` 复用内存里已有的 `session`（即 `session != null && session.identityVerified == false`），在 `execute(PendingRead.Mine)` 第一步直接抛出 `IDENTITY_UNVERIFIED`，**不会重新调用 `authenticator.authenticate()` 自动认证，也不会把 `interactionRequired` 置为 true**，因此按钮一直是「网页登录」，点「我的」只会反复失败而不会自动重登。
3. **内存里的 `session.identityVerified=false` 从哪里来**：产生截图文案的路径是私有 overlay 的 `UpcShiguangAuthenticator.finishLogin`：CAS 登录与业务会话建立成功、请求个人接口后调用 `verifyShiguangIdentity(report.text(), expectedLogin)`；该函数只要响应不是含非空 `gridModel` 且每行 `stuNo` 非空的 JSON（最常见是 `gridModel` 缺失或为空数组，例如当前学期无成绩/无学时记录、分页为空，或接口字段结构变化），就返回 `false` 而不抛错；`finishLogin` 仍返回 `Success(cookies, verified=false)`，诊断记为 `AUTH_STAGE / PERSONAL_VERIFY / PERSONAL_IDENTITY_UNVERIFIED / result=PARTIAL` 和 `AUTH_COMPLETE / SESSION_ADOPTED / OK`（如果返回的 JSON 里明确出现别人的学号则抛 `IDENTITY_MISMATCH`；非 JSON 抛 `PROTOCOL`，这两种的界面文案都不是截图这一句）。随后 `ShiguangService.acceptResult` 接受会话并置 `identityVerified=false`、`interactionRequired=false`。因「活动」列表不要求 `identityVerified` 即可加载，所以活动列表能正常显示，只有「我的」报身份未核实。
4. **为什么导出包里没有那条 17:15 前后的 `SHIGUANG QUERY_START`**：截图状态栏只显示到分钟（17:15），而诊断窗口第一条事件是 `17:15:44.981` 的 `SERVICE_PORTAL SESSION_CLEARED (credentialState=CLEANUP_COMPLETE)`，紧接着 `17:15:45.005` 有 `JWXT SESSION_CLEARED + CLEAR`，`17:16:02.669` 又有一次 `SERVICE_PORTAL SESSION_CLEARED`。对照 `AppGraph.invalidateSchoolAccountData`，这套序列来自 `SchoolAccountRepository` 的账号数据失效清理（`AccountInvalidator`）。**该方法第一件事就是调用 `diagnostics.clearForAccountChange()`，把诊断历史文件清空并递增 epoch**；清理完成后新写入的事件从 `17:15:44.981` 才开始累积。也就是说，17:15 早些时候的 `SHIGUANG` 登录与 `PERSONAL_IDENTITY_UNVERIFIED` 事件很可能已被这次账号清理清掉了，且清理本身没有把 `ShiguangService` 之外所有内存态都重置为「需重新登录」（例如 `interactionRequired=false` 与 `session.identityVerified=false` 组合残留）。

## 五、已登记的改进项（待排期，本轮仅登记不改代码）

- [ ] **P1 石光 `IDENTITY_UNVERIFIED` 卡死循环**：当会话已有 `identityVerified=false` 时，用户切到「我的」`run()` 复用旧会话直接抛错且不置 `interactionRequired`，导致按钮只显示「网页登录」、不引导验证，自动认证也不再触发。应在 `execute` 检出 `!active.identityVerified` 时清理失效 `session` 并触发一次重新认证或明确引导「重新登录/网页登录」，并在 UI 文案中区分「学校会话未核实本人身份」与普通网络/密码错误。
- [ ] **P1 石光本人核验 `verifyShiguangIdentity` 假阴性核对**：当前只要个人接口返回空 `gridModel`（如无学时/无成绩单记录的账号、学期切换、分页返回空）或字段缺失即判 `identityVerified=false`，但 CAS 与业务 Cookie 已建立。需用本人真实只读响应核对 `REPORT_URL` 返回结构（是否存在非成绩单型的本人学号字段、空成绩账号的正常形态），避免把「无学时记录」误判成「身份未核实」。
- [ ] **P1 账号清理清空全部诊断导致现场丢失**：`AppGraph.invalidateSchoolAccountData` 第一步 `diagnostics.clearForAccountChange()` 清空文件，紧接着清理动作本身的 `SESSION_CLEARED` 成为文件首批事件，导致用户看到错误 → 触发账号/会话恢复清理 → 导出诊断时，**原始石光错误事件已被擦掉**。建议账号清理仅隔离旧代次/旧账号个人数据而不抹掉不含 PII 的诊断事件（或为清理前后各保留一条带固定枚举 `reason` 的审计锚点，并保证清理前的 `AUTH_*`/`QUERY_*` 终态先落盘再清理敏感缓存）。
- [ ] **P1 校园卡 WebView 回调收口与原生对齐**：审查 `wislearn` 回调页是否应在 WebView 直接放行渲染。优先在受控 `wislearn` 回调响应/页面跳转阶段识别结果（含原生已有的 `pageRedirect` 字面跳转目标、已核对的 `plat`/`plat-pc`/hash 结果形态），避免让回调页在窄白名单 WebView 里自由跳转后再被 `MAIN Block` 打断；保留票据不重复兑换、不信任外部域、不放宽 `synjones-auth` 直接暴露在非预期路径的约束。
- [ ] **P1 补齐校园卡回调白名单形态核对**：核对 `plat-pc`、hash 查询串结果、回调页跳 `i.upc.edu.cn` 的真实业务含义（统一身份中转或二次会话），明确哪些可安全识别为结果或允许跳转、哪些应保持拦截并给出可操作文案。变更仅落私有 overlay 与其 `testPrivateFull`，公开仓库保持闭源骨架。
- [ ] **P2 增加不泄露 URL 的落点类别枚举**：当前诊断只记 `MAIN/SUB` 与 `serviceParameter`，非 `/cas/login` 页面全为 `NOT_APPLICABLE`，无法区分 `MAIN Block` 卡在哪个域/路径类别。建议在 `Diagnostics` 增加固定枚举（如学校 CAS 域、校园卡回调路径、校园卡已登记结果路径、统一身份域、其他校内域、校外域），不含主机自由文本、完整路径、query 或票据，并同步 `DiagnosticStoreTest` 与隐私说明。
- [ ] **P2 `Upgrade` 重入保护排查**：`CardHistoryLoginDialog` 中 `upgradeScheduled` 一旦置位，后续任何 `Upgrade` 分支都不会再 `loadUrl` 却仍返回 `true` 拦截；需确认一次会话是否可能出现多次 HTTP→HTTPS 升级，避免静默吞掉后续升级导航。

## 六、验证边界

- 本轮仅做离线日志解析、源码对照与公开文档登记；未构建 APK、未触发学校 CAS、未使用真实凭据做在线复现，也未修改私有叠加层代码。
- 石光自身的在线认证与校园卡修复后的真机验收均记为**未验证**。
