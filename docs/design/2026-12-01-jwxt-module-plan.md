# 独立「教务系统（JWXT）」只读插件模块设计计划

日期：2026-12-01。状态：**计划定稿，待确认后实施**。

依据：[UPC 本科教务系统只读协议研究](../research/2026-12-01-upc-jwxt-protocol-research.md)（`253ba84`）、[架构](../../ARCHITECTURE.md)、[内部契约](../../API.md)、[ADR 001](../adr/001-module-and-plugin-boundaries.md)、[ADR 002](../adr/002-account-generation-and-business-sessions.md) 与 [隐私与数据说明](../PRIVACY.md)。

---

## 一、定位与范围边界

### 1. 模块定位
- 新增独立纵向插件模块 **`:feature:jwxt`**（`PluginId = "jwxt"`），承载中国石油大学（华东）强智本科教务系统（`https://jwxt.upc.edu.cn`）的全部**已实测只读能力**。
- 与现有移动端来源保持完全解耦、互不替代：
  - 既有 `:feature:timetable`（`app.upc.edu.cn` 移动课表）继续作为首页 7 天时间轴与桌面课表组件的默认只读源；
  - 既有 `:feature:grades`（`app.upc.edu.cn` 移动成绩）继续独立保留；
  - 既有 `:feature:classroom`（`app.upc.edu.cn` 两校区空闲教室）继续作为空闲教室唯一权威来源；教务模块内的「教室排课表」明确标示为**排课网格**，不冒充空闲教室。
- 入口形态：注册到 `UiSurface.SERVICE_DIRECTORY`（分类 `UiCategory.STUDY`「学习与空间」，路由 `jwxt.home`），支持服务页搜索与固定到首页；不新增第 5 个底部 Tab，不改变现有 4 Tab 悬浮胶囊导航。

### 2. 严格只读红线（绝不接入的写操作）
基于协议报告记录的 52 个学生菜单叶节点，以下写操作与表单提交**一律不接入原生请求**，仅在教务模块提供「打开学校教务网页（系统浏览器）」兜底入口：
- 选课中心 / 学生预选提交 / 异动选课 / 免听选课 / 选课学分确认；
- 教学评价提交 / 满意度调查提交；
- 修改个人信息 / 修改密码 / 在线问答 / 文档上传；
- 补考报名 / 缓考申请提交 / 成绩转换与学分冲抵申请 / 提前或延后毕业申请 / 可信证明申请 / 辅修与微专业报名 / 交流项目报名与材料上传。

---

## 二、全模块功能规划（8 大只读子视图）

进入 `jwxt.home` 后，顶栏提供返回、刷新/登录状态与「学校教务网页」外链；主视图采用**教务工作台（概览 + 8 个清晰功能入口卡片 / 顶部快速切换）**，**按需点击加载**（绝不在进入页面时一口气遍历并发请求全部接口，避免对老教务系统造成压力）。

| 序号 | 子视图 | 对应实测协议路径 | 核心能力与真实状态要求 |
| --- | --- | --- | --- |
| 1 | **成绩与平时明细** | `GET /jsxsd/kscj/cjcx_frm`<br>`POST /jsxsd/kscj/cjcx_list`<br>`GET /jsxsd/kscj/pscj_list.do` | 学期筛选、全部成绩 / 最好成绩切换（`xsfs`）；突出展示学校官方返回的「平均学分绩点」「学分绩」（标注为当前筛选口径）；点击单门课程弹出 BottomSheet 展示**平时 / 期中 / 期末成绩与比例明细**（按 `xs0101id/jx0404id/cj0708id/zcj` 按需拉取，无明细/非百分制如实表达）；保留课程属性、课程性质、补重学期与通选课类别标签 |
| 2 | **考试与等级考试** | `xsksap_query` → `xsksap_list`<br>`xsstk_query` → `xsstk_list`<br>`djkscj_list`<br>`hksq_query` → `hksq_list`<br>`bkbm_query` | 4 个子标签：**考试安排**（学期 + 期初/期中/期末筛选，展示时间/考场/座号/准考证号）、**随堂考试**、**等级考试成绩**（四六级/计算机等分数与等级）、**缓考记录**（附补考报名当前时段只读状态提示）；明确区分「未查询到数据」空表与请求失败 |
| 3 | **培养方案与学业进度** | `GET /jsxsd/pyfa/pyfa_query`<br>`GET /jsxsd/xxwcqk/xxwcqk_idxOnkcz_10425.do`<br>`POST /jsxsd/xxwcqk/xxwcqkOnkcz_10425.do` | 2 个子标签：**学业完成与通识学分**（按课程属性/类别/通识教育模块并列展示「要求学分 vs 已修学分」与课程明细，独立在修/未修未核实字段不臆造）；**执行计划**（按学期/性质筛选培养方案课程列表） |
| 4 | **教务课表与教学周历** | `GET/POST /jsxsd/xskb/xskb_list.do`<br>`GET/POST /jsxsd/jxzl/jxzl_query` | 2 个子标签：**学期理论课表**（学期 + 整学期/单周筛选，解析 `#timetable` 周日至周六网格，兼容实验课标识，附「无课表课程」与「有课表课程」明细列表）；**教学周历**（学期切换，按周展示周日至周六日期边界与高亮当前教学周） |
| 5 | **选课与教学进度** | `xsxkjgcx` → `loadXsxkjgList`<br>`xsyxcx` → `loadYxxkList`<br>`skjhQuery.do` → `skjhxx` | 3 个子标签：**选课结果**（按学期查看已选课程、班级、教师、学时学分，明示学分以成绩与培养方案口径为准）、**学生预选查询**、**教学进度查询** |
| 6 | **教室排课表** | `kbxx_classroom`<br>`POST /jsxsd/kbcx/getJxlByAjax`<br>`GET /jsxsd/kbxx/initJc`<br>`POST /jsxsd/kbcx/kbxx_classroom_ifr` | 校区选择 → AJAX 联动楼栋列表 → 节次初始化 → 周次/星期/节次筛选 → 展示 `#timetable`（周一至周日）排课网格；顶部明确提示「仅展示教务排课情况，查找实时空闲教室请使用『空闲教室』功能」 |
| 7 | **学籍与毕业** | `GET /jsxsd/grxx/xsxx`<br>`GET /jsxsd/bygl/bygl_ckxsList`<br>`GET /jsxsd/xsxj/xsyjxx.do`<br>`GET /jsxsd/xsxj/xsydxx.do` | 展示学籍卡片核心只读信息（支持防窥遮罩）、毕业结论课程列表、学籍预警查询、学籍异动信息 |
| 8 | **教务通知** | `GET /jsxsd/ggly/ysgg_query`<br>`GET /jsxsd/ggly/xxtz_query`<br>`GET /jsxsd/ggly/ysly_query` | 3 个子标签：**已收公告**、**消息通知**、**已收留言**（含明确空表与分页支持） |

---

## 三、认证、身份核验与模块边界设计

### 1. 模块依赖与 `checkModuleBoundaries`
- `settings.gradle.kts` 新增 `include(":feature:jwxt")`，`app/build.gradle.kts` 新增 `implementation(project(":feature:jwxt"))`。
- `:feature:jwxt` 直接内部依赖仅限：
  - `:core:account-api`、`:core:upc-auth`、`:core:designsystem`、`:core:platform`、`:core:plugin-api`、`:core:plugin-ui`
  - 绝不依赖 `:core:account`、`:app` 或任何其他 `:feature:*` 模块；不引入新第三方 HTML 解析库（复用纯 Kotlin 轻量 HTML 表格/表单解析器 `JwxtHtmlLite`，零包体膨胀）。

### 2. `:core:upc-auth` 新增 `UpcJwxtAuthenticator`
基于实测认证链路的严格实现（不改动既有课表/成绩 `UpcAuthCookie` 固定 `app.upc.edu.cn` 约束）：
- 新增 `UpcJwxtCookie`（强制 `domain == "jwxt.upc.edu.cn"`，允许 `/` 与 `/jsxsd` 路径，`toString()` 固定脱敏）与 `JwxtAuthenticator` 接口。
- 认证步骤（单次密码提交、禁止自动重定向、逐跳白名单校验）：
  1. `GET https://jwxt.upc.edu.cn/sso.jsp`：校验 HTTPS 响应包含 `Strict-Transport-Security`（`max-age > 0`），并从页面脚本提取校方下发的 CAS URL 与原始 `service` 参数（解码目标必须精确等于 `http(s)://jwxt.upc.edu.cn/sso.jsp`）。
  2. `GET https://cas.upc.edu.cn/cas/login?service=...`：复用 `UpcCasLogin` 表单解析；遇验证码/二次验证立即返回 `INTERACTION_REQUIRED`（`interactionUrl = "https://jwxt.upc.edu.cn/sso.jsp"`），绝不提交密码或绕过。
  3. `POST https://cas.upc.edu.cn/cas/login?...`：单次提交账密，仅接受 `Location` 为 `http(s)://jwxt.upc.edu.cn/sso.jsp?ticket=ST-...`；仅在步骤 1 已观测到有效 HSTS 时才允许将 HTTP 回调**强制升级为 HTTPS**，再发出携票请求（绝不发送明文 HTTP 票据）。
  4. 按实测逐跳完成 HTTPS 交接：`/sso.jsp?ticket=...` → `/sso.jsp` → `/jsxsd/xk/LoginToXk?method=...&ticket1=...` → `/jsxsd/framework/xsMainV.htmlx`（校验非 CAS 跳板页）。
  5. 仅导出 `jwxt.upc.edu.cn` 域的内存 Cookie，绝不泄漏 `cas.upc.edu.cn` Cookie 或凭据。
- `:core:platform` 的 `DiagnosticModule` 新增 `JWXT`（只记录固定枚举阶段/结果，绝不记录学号、HTML、票据或课程成绩原文）。

### 3. 本人身份核验与会话/数据隔离（ADR 002）
- **强制本人核验**：每次建立新 JWXT 内存会话后，**必须先执行 `GET /jsxsd/grxx/xsxx`**，从 `table#xjkpTable` 提取完整学号，交由宿主注入的 `SchoolAccountIdentityVerifier.verifyLoginName(expectedAccountId, expectedCredentialGeneration, candidateStudentId)` 比对：
  - 仅 `MATCH` 允许采纳会话并继续业务查询；
  - `MISMATCH` / `CHANGED` / `UNAVAILABLE` 或学号字段缺失立即销毁会话并阻断发布，杜绝串号。
- **首版纯内存策略（零新增落盘风险）**：
  - 首版 JWXT 会话 Cookie 与各子模块查询结果**仅驻留运行期内存**，不写文件、不进系统备份，离开账号或进程退出后重新按需建立会话（待后续真机验收稳定后，再按需评估是否增加独立 Keystore 加密离线快照）。
  - 所有查询操作捕获 `(accountId, credentialGeneration, businessEpoch)`，在返回与发布 UI 状态前双重复核。
  - **无会话/失效自动识别**：业务请求收到 HTTP 200 但正文命中 CAS 跳转脚本或缺少业务表格标记时，判定为会话失效；单次操作内最多尝试重新认证恢复一次，不循环提交密码。
- **账号清理联动（`AppGraph.invalidateSchoolAccountData`）**：
  - 换号、删号、同号改密或清理失败时，宿主调用 `activePlugins.capability(JwxtCapabilities.read)?.invalidateForAccount(request.scope)`，立即递增 `businessEpoch`、清空内存会话与全部子模块缓存状态并拒绝迟到响应。

---

## 四、目录结构设计

```text
core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/
├── UpcJwxtAuthModels.kt          # UpcJwxtCookie / UpcJwxtAuthResult / JwxtAuthenticator
└── UpcJwxtAuthenticator.kt       # CAS -> HSTS 升级回调 -> LoginToXk -> xsMainV 认证实现

feature/jwxt/
├── build.gradle.kts              # Android library，遵守 checkModuleBoundaries
├── AGENTS.md                     # 教务模块局部规则（仅在需要长期约束时精简编写）
└── src/
    ├── main/kotlin/com/upcpocket/app/jwxt/
    │   ├── JwxtPlugin.kt         # PluginId("jwxt") / JwxtCapabilities.read / 路由与服务目录贡献
    │   ├── JwxtService.kt        # 账号代次管理、本人学号核验、按需子模块查询与失效清理
    │   ├── data/
    │   │   ├── JwxtModels.kt     # 8 大模块强类型只读领域模型
    │   │   ├── JwxtHtmlLite.kt   # 零依赖轻量 HTML 表格/表单/下拉项/空表/CAS 跳板检测
    │   │   ├── JwxtProtocol.kt   # 各页面严格解析器（成绩/明细/考试/学业/课表/周历/选课/教室/学籍/通知）
    │   │   └── JwxtHttpClient.kt # 仅 HTTPS jwxt.upc.edu.cn、禁自动跳转、4 MiB 上限、协程取消
    │   └── ui/
    │       ├── JwxtScreen.kt     # 教务工作台主页 + 统一顶栏/账号门闩/会话状态/子模块导航
    │       ├── JwxtGradesTab.kt  # 成绩列表、公式口径卡片、平时/期中/期末明细 BottomSheet
    │       ├── JwxtExamsTab.kt   # 考试安排、随堂考、等级考、缓考记录
    │       ├── JwxtPlanTab.kt    # 学业完成度（要求/已修/通识）与执行计划
    │       ├── JwxtScheduleTab.kt# 学期理论课表与教学周历
    │       ├── JwxtSelectionTab.kt # 选课结果、学生预选、教学进度
    │       ├── JwxtClassroomTab.kt # 校区/楼栋/节次联动与教室排课表
    │       └── JwxtProfileNoticeTab.kt # 学籍卡片、毕业结论、学籍预警异动与公告消息
    └── test/kotlin/com/upcpocket/app/jwxt/
        ├── JwxtProtocolTest.kt   # 合成脱敏夹具覆盖全部 8 类解析器、明确空表、CAS 失效页与畸形输入
        └── JwxtServiceTest.kt    # 本人学号核验、换号/改密清理、迟到响应丢弃、单次失效恢复
```

---

## 五、分阶段实施与验证计划

### 阶段一：认证与核心框架
1. `core:platform` 新增 `DiagnosticModule.JWXT`；`core:upc-auth` 实现 `UpcJwxtAuthenticator` 与单元测试（覆盖 HSTS 正常升级、缺 HSTS 拒接 HTTP 回调、验证码挑战、错密、账号代次变化、不泄漏 CAS Cookie）。
2. 新建 `:feature:jwxt` 模块、`JwxtHtmlLite`、`JwxtHttpClient`、`JwxtService`（含 `#xjkpTable` 本人学号强制校验与账号失效清理）及 `JwxtPlugin` 宿主装配（`settings.gradle.kts`、`app/build.gradle.kts`、`AppGraph.kt`）。
3. 验证：`checkModuleBoundaries`、`:core:upc-auth:testDebugUnitTest`、`:feature:jwxt:testDebugUnitTest`、`:app:testDebugUnitTest`。

### 阶段二：8 大只读协议解析器与 UI 落地
1. 按优先级分批落地 `JwxtProtocol` 解析器与对应 Compose 子视图（统一复用 `GlassCard`、`CampusMotion`、`appScaffoldContainerColor()`，兼容浅色 / 深色 / UPC 蓝白 / 轻量玻璃与自定义背景）：
   - **Batch A（高频刚需）**：成绩与平时明细、考试/随堂/等级考/缓考、学业进度与培养方案；
   - **Batch B（查询补全）**：教务理论课表与教学周历、选课结果/预选/教学进度、教室排课表（校区-楼栋-节次 AJAX 联动）、学籍/毕业/预警异动与教务通知。
2. 补齐全部解析器与服务单测（严格使用脱敏合成夹具，禁止真实学生数据进仓库）。

### 阶段三：真实核验与文档同步
1. **自动化验证**：`checkModuleBoundaries`、`:core:upc-auth:testDebugUnitTest`、`:feature:jwxt:testDebugUnitTest`、`:app:testDebugUnitTest`、`:app:assembleDebug`（及按需 Release R8 签名包检查）。
2. **真机/真实 CAS 验收边界**：使用已授权本人真实账密走查一次正常登录、学号比对及代表性学期成绩/明细/考试/学业进度/课表/周历读取，随后清除测试账号；未触发验证码挑战、校外网络或空记录类型的子页如实标为待后续实测。
3. **文档同步**：更新 [ARCHITECTURE.md](../../ARCHITECTURE.md)、[API.md](../../API.md)、[docs/PRIVACY.md](../PRIVACY.md)、[docs/upc/官方入口.md](../upc/官方入口.md)、[docs/m5/README.md](../m5/README.md) 与 [README.md](../../README.md)。
