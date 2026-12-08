# AI 百事通与 `mcp-mobile` 端内统一查询模块设计计划

当前产品名称为「小石子」（原「AI 百事通」）；下方阶段一设计历史保留当时名称，内部插件和路由标识不变。

**preview.5 当前实现覆盖说明：** 下方阶段一、二的核验、仅本机读取及禁止自动认证描述为历史设计，不再作为当前行为。用户主动查询时，课表尝试实时刷新并可回退同账号完整缓存（包括旧无代次周）；校园卡余额使用当前绑定账号直接刷新，不要求流水本人核验；电量优先复用本机保存表计；图书馆可恢复会话或进行单次受控认证，需交互时停止。模型不接收身份参数，账号及业务代次门闩、只读与个人数据隐私模式仍保留。真实 CAS、校园网/VPN 和真机表现尚待验证。

日期：2026-12-07。状态：**方案定稿，已确认交由工程实施**。

依据：[架构](../../ARCHITECTURE.md)、[内部契约](../../API.md)、[开发规范](../../AGENTS.md)、[ADR 001](../adr/001-module-and-plugin-boundaries.md)、[ADR 002](../adr/002-account-generation-and-business-sessions.md)、[ADR 003](../adr/003-data-ownership-and-schema-compatibility.md)、[隐私与数据说明](../PRIVACY.md)、[官方入口](../upc/官方入口.md)、[2.2.1 正式发布记录](../releases/2.2.1.md) 与 [校内后端建设计划书](campus-backend-pilot-plan.md)。

## 实施状态（2026-12-07）

阶段一 MVP 已落地；阶段二开发代码增加按日课表缓存、唐岛湾寝室表或空调表选择与古镇口选表、图书馆馆区选择、来源安全外链、结构化结果卡、第二家模型预设及规划错误细分。阶段二时小石子要求旧版未标记或代次不匹配的周重新同步；该历史限制已由上方 preview.5 覆盖说明更新。各阶段记录不代表全部验证或验收通过。

真实模型 API、真实 CAS、校内网/VPN 与真机界面尚未验证；构建、定向测试和 Release R8 的实测结果以本轮交付报告为准。现有 2.2.1 已发布工件不受本开发改动影响。

### 连续对话变更（2.2.2-preview.2 开发中）

`2.2.2-preview.4` 调整结果折叠、思考过程、流式刷新和模型选择；用户主动刷新模型目录时向所选服务商的 HTTPS `/models` 发送 API Key。用量来自服务商返回，并与会话一起加密存储；未返回用量或窗口未知时不推算。服务商拒绝用量扩展时会重试；自定义服务拒绝思考扩展时可降级，所选档位可能不生效。DeepSeek 新配置默认 `deepseek-flash`，旧配置保留；模型可用性随服务商变化。真实模型 API、校园网络和本轮设备界面仍待验证。

`2.2.2-preview.3` 对话界面参考固定提交的 Lody Android 原生交互，采用悬浮顶栏与输入栏、分组历史、可折叠思考与工具过程、回底操作和轻量 Compose Markdown；保留原有工具、1A 隐私模式与账号清理门闩。适配来源和许可证见 [第三方声明](../../app/src/main/assets/third-party/lody-android/NOTICE.md)。真实模型 API、真实 CAS、校园网/VPN 以及新界面在设备、四种外观和键盘场景下的表现仍待验证。

用户后续确认以 **1A 双模式**取代原先的 1B 出站限制：对话请求可携带有限历史和注册工具 schema；公开查询结果以及默认模式下经过字段筛选的个人业务摘要可发往用户所选模型服务商。开启「仅本机个人数据」后，个人工具结果留在本机、模型收到状态占位，标记含个人数据的历史不会带入后续模型请求。切换模式不撤回已发送数据。学校账密、CAS Cookie、业务 Token、内部账号标识不作为工具上下文提供；用户仍须避免在自由文本中输入凭据，格式检测不能保证发现所有敏感内容。

开发实现采用流式对话与只读函数调用，端内工具继续由调度器进行参数、权限和超时校验；空闲教室增加楼栋筛选。会话文本、推理内容及支持的已完成工具卡加密保存在独立的 no-backup 目录，进行中的加载状态不保存；账号身份、凭据代次变化或进入阻断时清理标记个人的会话，公开会话保留。此段描述开发代码，不代表真实模型 API、真实 CAS、校园网/VPN 或新界面已完成设备验收。

**以下保留阶段一设计历史。** 其中 1B、单轮规划及个人结果绝不回传的条款是当时方案，已由本节所述的 1A 双模式替代；其他仅适用于原阶段范围的验证要求也不能视为新方案验收结果。

---

## 一、目标定位与已拍板核心决策

针对第 17 题「校园百事通统一查询服务」，结合当前 **UPC Pocket `2.2.1 / 67`** Android 单端架构，本方案在应用内新增独立只读页面 **「AI 百事通」**，通过**提示词限定 + 进程内 `mcp-mobile` 工具引擎**复用现有校园业务只读能力与本机加密学校账号，先接入大模型官方 API 完成自然语言多意图拆解，并在后续校内模型/网关上线后通过切换配置平滑迁入。

以下 **5 项关键决策**已由项目维护者拍板定稿：

1. **公有云出站策略（方案 1B：问句拆解可出站，个人查询结果绝不回传）**
   - 使用外部公有云大模型 API 时，仅将**用户当轮提问文本 + 固定工具菜单（不含用户个人参数） + 上海当前日期时间基准**发送给模型做多意图拆解；界面显著提醒勿在提问中输入密码、学号、验证码、身份证号或个人隐私明细。
   - **禁止向公有云发送**：本机加密学校账号/密码、CAS/业务 Cookie、token、过往对话历史、房号草稿，以及**通过 `mcp-mobile` 查得的任何个人敏感结果**（校园卡余额、本人预约、宿舍电量、个人课表等）。
   - 每轮公有云交互**严格只有一次规划请求（Tool Planning）**；查到的数据直接由本机确定性 Compose 卡片渲染，不二次回传公有云生成总结。仅当用户切换至校方正式批准的私有可信端点后，才按批准字段范围开放用户主动触发的「总结」能力。
2. **首发模型预设与凭证方式（DeepSeek 首发 + BYOK 通用 OpenAI 兼容层）**
   - 首发默认内置 **DeepSeek 官方 API**（`https://api.deepseek.com/chat/completions`，OpenAI 兼容 Chat Completions + Tool Calling，单函数 `plan_queries` 非流式一次吐出有序多意图数组），同时支持**自定义 OpenAI 兼容 HTTPS 端点**，并为后续**校方官方模型**预留可信配置结构。
   - 采用用户自带 API Key（**BYOK**）本地加密存储，严禁在仓库、资源或公开 APK 中硬编码任何个人/开发者 API Key。
3. **个人数据核验门槛**
   - 本人校园卡余额工具不接收任何学号参数，除要求统一账号可用且未处于清理/切换阻断中外，还**强制要求当前绑定账号已通过一次既有校园卡官方本人核验**（验证绑定 `accountId`、`credentialGeneration`、卡业务会话版本与有效期，不把本机 `SAVED_UNVERIFIED` 当作校方已认证）；未核验时卡片返回引导按钮，由用户跳转既有卡模块页面完成核验。
   - 宿舍电量在学校提供权威住宿归属绑定前，采用**用户页内明确选定并确认的表计**执行查询，界面明确标注「所选宿舍」，不覆盖主电量页输入草稿或快照历史。
4. **API Key 与学校账号同页管理**
   - 在现有「首页 → 设置 → 学校账号」页面下半区同页装配「AI 模型与 API Key」配置区块，继承全页 `FLAG_SECURE` 防截屏/防录屏与防自动填充泄漏保护，同时在底层存储、Keystore Alias、删除/清理范围上与学校账号完全独立。
5. **校园网 / 校外 VPN 边界与优雅降级**
   - 部分校园业务接口（例如校园卡历史/核验、部分教务或校内限网段服务，以及未来的校内模型端点）依赖**校内网或学校 VPN**，校外普通网络访问时会超时或连接失败。
   - **不采用不可靠的 Wi-Fi SSID 猜测做硬拦截**（避免误伤蜂窝热点上的 VPN 或隧道场景）；改为在每个工具定义中声明 `ToolNetworkScope`，对校园网敏感工具配置独立的短超时与失败归因（`ToolError.CAMPUS_NETWORK_REQUIRED`），搭配「网页版 VPN 说明」与同主体合法旧缓存降级，保证校外环境下离线/公网服务（校历、通讯录、空闲教室等）照常秒出、不被校园网请求拖垮。

---

## 二、模块划分、依赖边界与同页凭据槽位设计

### 1. 模块布局与 `checkModuleBoundaries` 约束

遵循 [模块与边界规范](../../build.gradle.kts#L97-L171) 与 [架构说明](../../ARCHITECTURE.md#模块与依赖)：

| 模块 | 类型与位置 | 职责 | 允许的内部依赖 | 严格禁止 |
| --- | --- | --- | --- | --- |
| **`:core:mcp-mobile`** | 新建纯 Kotlin/JVM 模块 | `ToolDefinition`、静态只读工具注册表、`ToolAccess`/`ToolNetworkScope` 契约、入参 Schema 严格校验、`supervisorScope` 并行容错调度器、统一 `ToolResult` 与来源时间信封 | 仅协程、标准库与 `kotlinx-serialization-json`（如需要），零 Android/UI 依赖 | 禁止依赖 `:app`、任何 `:feature:*`、`:core:account`、`:core:upc-auth` |
| **`:feature:campus-assistant`** | 新建 Android Library feature 模块 | 承载「AI 百事通」插件、Compose 对话/多卡片 UI（`ui/`）、`LlmProvider` 与 OpenAI 兼容适配（`llm/`）、BYOK `KeystoreAesGcmCrypto` 存储（`security/`）、结构化校历只读资产（`calendar/`） | `:core:mcp-mobile`、`:core:plugin-api`、`:core:plugin-ui`、`:core:designsystem`、`:core:platform`、`:core:account-api`（只读受控身份/清理门闩状态） | 禁止依赖 `:app`、`:core:account`、`:core:upc-auth` 或任何兄弟 `:feature:*` |
| **`:app`** | 既有宿主装配 | 注册百事通插件，延迟从最终 `activePlugins` 解析各业务只读窄接口注入 `mcp-mobile` 执行器；在 `AppRoutes.ACCOUNT` 注入同页 API Key 配置卡片 | 既有全部 core 与新/旧 feature | 仅 `:app` 允许引用多个 feature 具体实现，并确保未激活/被隔离插件降级可用 |

- [settings.gradle.kts](../../settings.gradle.kts#L51-L78) 新增 `include(":core:mcp-mobile")` 与 `include(":feature:campus-assistant")`；[build.gradle.kts](../../build.gradle.kts#L97-L171) 的 `checkModuleBoundaries` 已有规则将自动拦截这两个模块对 `:app`、`:core:account` 及兄弟 feature 的依赖，实施时并补充对 `:core:mcp-mobile` 无 `:core:upc-auth` / `:core:account` 依赖、`:feature:campus-assistant` 无 `:core:upc-auth` 依赖的显式校验与说明。
- 业务模块间装配沿用 [AppGraph.kt](../../app/src/main/java/com/upcpocket/app/core/AppGraph.kt#L548) 与 `DirectoryCampusMap` 的延迟解析模式：执行工具时才从已激活的 `ActivePlugins` 取出对应 capability；若某插件在启动期因故障被 `HostPluginCoordinator` 隔离，对应工具立即返回 `ToolError.PLUGIN_UNAVAILABLE`，其余工具不受影响。

### 2. 入口路由与四套 UI 风格兼容

- 插件标识：`PluginId.parse("baitong")`，版本 `"1.0.0"`，声明可选/动态入口与页面。
- 页面路由：`PluginRouteId.parse("baitong.home")`，入口 `UiEntryId.parse("baitong.home")`，注册到 `UiSurface.SERVICE_DIRECTORY`、分类 `UiCategory.GENERAL`（「常用工具」）、关键词含 `"ai,百事通,助手,mcp,校历,查询"`，同时接入服务页搜索与首页固定（用户可自行图钉固定到首页「常用服务」，不破坏现有 4 个底部一级 Tab 导航）。
- 前台与离开生命周期：页面使用 `LocalPluginPageActive` 控制活动态；离页、后台或账号状态切换/清理时立即取消正在运行的规划/工具协程。
- 四套风格与大屏适配：沿用宿主 `UpcPocketTheme` 与 `LodyGlassScaffold`、`CampusTopAppBar`、`GlassCard`、`GlassOutlinedTextField`、`CampusButton`，外围悬浮控件兼容「石油大学 / Material 3 / 液态玻璃 / 晶透玻璃」及 Android 12/12L 静态玻璃回退，正文列表与结果卡片保持平实可读并处理 IME 与导航栏安全区域 inset。

### 3. 学校账号与 API Key 同页管理槽位设计

当前「首页 → 设置 → 学校账号」页面位于 [SchoolAccountScreen.kt](../../core/account/src/main/kotlin/com/upcpocket/app/account/SchoolAccountScreen.kt#L81)，宿主路由位于 [AppNav.kt](../../app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt#L1170-L1178)。为在不违反 `:core:account` 零上游业务依赖的前提下实现「API Key 填写与学校账号填写在同一页」：

1. **在 `SchoolAccountScreen` 增加无业务耦合尾部插槽**：
   - 签名新增默认参数 `additionalSections: (@Composable ColumnScope.() -> Unit)? = null`，放在页面现有主内容滚动容器底部（删除账号按钮或说明区块之后），保持所有现有调用方与单元测试零破坏。
2. **宿主按激活状态装配百事通配置区**：
   - 在 `AppNav.kt` 的 `composable(AppRoutes.ACCOUNT)` 中，当 `:feature:campus-assistant` 处于激活状态时，注入百事通提供的独立可组合卡片「AI 百事通模型与 API Key」；若插件被隔离或不可用，则平滑省略该区。
3. **安全收益与独立边界（关键）**：
   - **共享防泄漏保护**：复用 `SchoolAccountScreen` 既有的 `WindowManager.LayoutParams.FLAG_SECURE`（禁止截屏/录屏出现在最近任务缩略图）和防非预期自动填充状态，API Key 输入仅存于当前 Compose `remember`（禁用 `rememberSaveable` / `SavedStateHandle`，保存后或 `onDispose` 立即清空）。
   - **存储与生命周期彻底分离**：API Key 与服务商配置独立保存在 `noBackupFilesDir/campus-assistant/`（独立 Keystore alias `upcpocket.campus-assistant-llm.v1`），页面提供独立「保存模型配置」「移除 API Key」动作及状态提示。**更换或删除学校账号不会清除用户的 API Key；删除 API Key 也不会触动学校账号密文或校园业务会话。**
   - **双向引导闭环**：在「AI 百事通」页面若未配置 API Key，点击「去设置 API Key」直接调用 `PluginPageHost.openSchoolAccountSettings()` 跳转至 `AppRoutes.ACCOUNT`，滚动即可填写并保存。

---

## 三、`mcp-mobile` 进程内工具契约与业务接入清单

### 1. 工具契约草案（纯 Kotlin 静态注册，无反射）

```kotlin
enum class ToolAccess {
    PUBLIC,           // 无需学校账号
    CURRENT_ACCOUNT,  // 绑定当前受控账号（严禁传学号等外部目标）
    CONFIRMED_METER,  // 用户在页内显式选定并确认的宿舍表计
}

enum class ToolNetworkScope {
    OFFLINE_LOCAL,             // 仅读本地随包资产或已缓存快照，无联网
    PUBLIC_INTERNET,           // 公网可达官方服务（如空闲教室等）
    CAMPUS_NETWORK_SENSITIVE,  // 依赖校园网/校外 VPN 或存在校内网段限制的服务
}

enum class CacheState { LIVE, VERSIONED_ASSET, CACHED, STALE }

enum class ToolError {
    INVALID_ARGUMENT,
    OUT_OF_COVERAGE,
    NOT_INTEGRATED,
    PLUGIN_UNAVAILABLE,
    AUTH_REQUIRED,
    INTERACTION_REQUIRED,
    ACCESS_DENIED,
    CONTEXT_CHANGED,
    NOT_SYNCED,
    OFFLINE,
    CAMPUS_NETWORK_REQUIRED,
    TIMEOUT,
    RATE_LIMITED,
    UPSTREAM_UNAVAILABLE,
    RESPONSE_INVALID,
}

enum class InputField { CAMPUS, DATE, PERIOD, OFFICE, LIBRARY, METER }

enum class RecoveryAction {
    RETRY,
    OPEN_SCHOOL_ACCOUNT,
    VERIFY_CARD,
    SIGN_IN_LIBSEAT,
    SIGN_IN_CHAOXING,
    PICK_METER,
    OPEN_TIMETABLE,
    OPEN_OFFICIAL_SOURCE,
    OPEN_CAMPUS_VPN_HELP,
}

data class ToolDefinition(
    val id: String,
    val inputSchema: JsonObject,
    val access: ToolAccess,
    val networkScope: ToolNetworkScope,
    val timeoutMs: Long,
)

sealed interface SourceTime {
    data class At(val value: Instant) : SourceTime
    data class On(val value: LocalDate) : SourceTime
}

data class ToolSource(
    val sourceId: String,
    val officialLink: URI?,
    val coverage: String,
    val queriedAt: Instant,
    val fetchedAt: Instant?,
    val publishedAt: SourceTime?,
    val measuredAt: SourceTime?,
    val cacheState: CacheState,
)

sealed interface ToolResult<out T> {
    data class Value<T>(
        val data: T,
        val source: ToolSource,
        val degradedBy: ToolError? = null,
    ) : ToolResult<T>

    data class Empty(val source: ToolSource) : ToolResult<Nothing>
    data class NeedInput(val fields: Set<InputField>) : ToolResult<Nothing>
    data class Unavailable(
        val error: ToolError,
        val source: ToolSource? = null,
        val recovery: RecoveryAction? = null,
    ) : ToolResult<Nothing>
}
```

### 2. 7 项核心业务 + 扩展课表的逐项接入规范

| 业务与工具 ID | `ToolAccess` & `NetworkScope` | 现有基础与源码发现 | 新增无副作用只读窄接口与返回约束 |
| --- | --- | --- | --- |
| **1. 结构化校历**<br>`calendar.query` | `PUBLIC`<br>`OFFLINE_LOCAL` | 当前仅通过 [OfficialWebLinks.kt](../../app/src/main/java/com/upcpocket/app/ui/official/OfficialWebLinks.kt#L72) 跳教务处校历栏目（[official-entrypoints.json](../../docs/upc/official-entrypoints.json)）。 | 在 `:feature:campus-assistant` 新增 `AcademicCalendarReader` 及按学年版本化的精简结构化 JSON 资产（含官方发布日期、学期起止、关键节假/考试周/寒暑假、本科/研究生适用人群、教务处原文 URL）；超范围时如实提示并附原文外链。 |
| **2. 公开通讯录**<br>`directory.search` | `PUBLIC`<br>`OFFLINE_LOCAL` | `:feature:directory` 已有 `DirectoryData.search()`（[DirectoryPlugin.kt](../../feature/directory/src/main/kotlin/com/upcpocket/app/directory/DirectoryPlugin.kt#L32)），但尚未对外注册查询 Capability。 | 在 `:feature:directory` 新增并注册只读能力 `PublicDirectoryReader`，仅复用公开办公电话/地址与经过隐私规则核对的学院公开教师官方主页（零个人手机号/私人邮箱），返回来源及核对日期与同名消歧提示。 |
| **3. 两校区空闲教室**<br>`classroom.free` | `PUBLIC`<br>`PUBLIC_INTERNET` | `ClassroomCapabilities.free` 已暴露窄接口 `FreeClassroomRepository.query()`（[ClassroomPlugin.kt](../../feature/classroom/src/main/kotlin/com/upcpocket/app/classroom/ClassroomPlugin.kt#L18-L20)）。 | **可直接由 `:app` 装配注入**。入参仅限校区枚举、日期、连续节次（取各节空闲交集）；卡片显式标注口径为**「教务排课显示空闲」**，不冒充现场人数；如需单教室当日详情，可扩展只读 `FreeClassroomDetailRepository`。 |
| **4. 图书馆只读查询**<br>`library.availability` / `library.my_reservations` | 馆区时段：`PUBLIC`<br>本人预约：`CURRENT_ACCOUNT`<br>`CAMPUS_NETWORK_SENSITIVE`（含部分超星/校内链路） | 现有 `LibraryCapabilities.seat` / `chaoxing` 直接暴露带 token 与预约/取消写方法的完整 Service（[LibraryPlugin.kt](../../feature/library/src/main/kotlin/com/upcpocket/app/library/LibraryPlugin.kt#L23-L26)）。 | 在 `:feature:library` 新增纯只读 `LibraryQueryReader`，彻底屏蔽预约与取消写方法：仅暴露唐岛湾可约时段/本人预约（`myReservations()`）及超星房间与时段只读；仅检查当前绑定有效会话（不从 AI 页静默发起全网重连），缺会话时引导至 `library.login` / `library.chaoxing.login`。 |
| **5. 洗衣房状态**<br>`laundry.status` | `PUBLIC`<br>`OFFLINE_LOCAL`（静态导览） | 地图资产含唐岛湾洗衣房位置，仓库无任何设备实时状态接口。 | 注册意图识别但不虚构数据：固定返回 `ToolError.NOT_INTEGRATED` + `CacheState.VERSIONED_ASSET` 静态点位引导与后勤使用说明入口；待后勤或运营方提供实时接口后再挂适配器。 |
| **6. 本人校园卡余额**<br>`card.balance` | `CURRENT_ACCOUNT`<br>`CAMPUS_NETWORK_SENSITIVE` | 现有 `CardHostAccess.refreshCurrent()`（[CardBalanceService.kt](../../feature/card/src/main/kotlin/com/upcpocket/app/card/CardBalanceService.kt#L91-L100)）会更新主页快照、采样曲线并触发组件刷新。 | 在 `:feature:card` 新增无学号入参且不污染采样曲线/首页动作状态的只读 `CurrentCardBalanceReader`，并绑定**近期官方本人核验状态证明**（校验 `accountId`、`credentialGeneration`、卡业务会话版本与有效期）。未过本人核验时返回 `ToolError.AUTH_REQUIRED` + `RecoveryAction.VERIFY_CARD` 跳转卡业务页核验；明文 HTTP 边界按 [PRIVACY.md](../PRIVACY.md#网络边界) 如实提示，正式推广前按校方条件升级 HTTPS。 |
| **7. 两校区宿舍电量**<br>`power.dorm` | `CONFIRMED_METER`<br>`CAMPUS_NETWORK_SENSITIVE` | 现有 `PowerHostAccess.refreshCurrent()`（[PowerService.kt](../../feature/power/src/main/kotlin/com/upcpocket/app/power/PowerService.kt#L38-L42)）会沿用上次房间并改写电量页草稿/快照历史。 | 在 `:feature:power` 新增不覆盖主页面草稿/历史的 `DormMeterReader`（唐岛湾寝室+空调、古镇口西区本科生），并在 `:app` 包装 `cachedRead()` 仅在同表计且合法时供超时降级兜底；保留古镇口 `collectTime` 作为 `measuredAt`，唐岛湾缺抄表时间时明确展示「来源未提供」；页面标注「所选宿舍」，未选表计返回 `NeedInput(setOf(InputField.METER))` + `RecoveryAction.PICK_METER`。 |
| **8. 可选扩展：本机课表缓存**<br>`timetable.day` | `CURRENT_ACCOUNT`<br>`OFFLINE_LOCAL` | 现有 `TimetableService` 按账号+凭据代次隔离已缓存教学周。 | 可按需从 `TimetableService` 拆出按日期读取已成功周缓存的只读窄接口；仅读本机已同步周，未同步返回 `ToolError.NOT_SYNCED` + `RecoveryAction.OPEN_TIMETABLE`。 |

---

## 四、LLM Provider 抽象、BYOK 加密存储与 1B 隐私边界

### 1. 模型适配器与厂商切换

- 接口抽象：`LlmProvider` 定义 `suspend fun plan(request: PlannerRequest): PlanOutcome`（并在未来扩展 `TrustedSummaryProvider` 专用于校方批准的私有总结）。
- **请求协议**：采用 OpenAI 兼容 `POST /chat/completions`，非流式请求，`tools` 仅定义唯一函数 `plan_queries(intents: Array<PlannedIntent>, clarification: String?)`，并使用 `tool_choice` 约束。成功响应也可在消息内容中返回纯 JSON 或完整 JSON 代码块；不支持工具调用的端点不会自动重发无工具请求，所有字段仍需本机白名单复核。
- **内置预设与扩展性**：
  1. `deepseek_official`（首发默认）：Origin `https://api.deepseek.com`，Path `/chat/completions`，默认推荐对话/工具模型（可在设置中修改模型 ID，如 `deepseek-chat`）。
  2. `custom_openai_compatible`（高级可选）：允许用户填写校方或其它 OpenAI 兼容 HTTPS 完整 Origin、路径与模型名。
  3. `aliyun_bailian`：阿里云百炼官方 OpenAI 兼容端点，默认模型 `qwen-plus`。
  4. 未来「校方官方模型」上线后，只需将其预置为固定可信配置并启用可选 `TrustedSummaryProvider`，`mcp-mobile` 与业务卡片层零改动。

### 2. BYOK 凭据安全与专用网络客户端

- **独立 Keystore 加密存储**：在 `:feature:campus-assistant` 使用 `:core:platform` 的 [KeystoreAesGcmCrypto](../../core/platform/src/main/kotlin/com/upcpocket/app/platform/crypto/ByteCrypto.kt#L30)，采用独立 Keystore alias **`upcpocket.campus-assistant-llm.v1`**（绝不与学校账号 `upcpocket.school-account.v1` 或业务会话共用）。
- **密文绑定内容**：将格式版本号、服务商 ID、规范化 HTTPS origin、模型名称与 API Key 一起加密，原子写入 `noBackupFilesDir/campus-assistant/llm-config-v1.enc`（已由应用安全配置排除在系统云备份/迁移外）。发送请求、读取配置页元数据或沿用已有 Key 保存设置时在本机按需解密；配置页不回显 Key，发送前校验存储绑定的 origin 与当前目标一致，禁止跨域名发送 Key。
- **专用 OkHttp 客户端**：
  - 严格强制 `https`（`cleartextAllowed = false`）；
  - 关闭 `followRedirects` 与 `followSslRedirects`（防止 `Authorization` 头随 30x 跳转到非预期域名）；
  - 独立连接超时、读写超时与整次调用超时（例如 15s–20s），协程取消时同步调用 `Call.cancel()`；
  - 绝不使用或仅在脱敏后保留极简阶段诊断，禁止日志记录 API Key、Prompt 原文、响应体或 `Authorization` 请求头。

### 3. 1B 隐私与合规边界对齐

- 对照 [PRIVACY.md](../PRIVACY.md) 需在实施时新增「AI 百事通（可选功能）」一节，明确告知用户：
  - 公有云模式下，**当轮输入提问文本**与工具菜单会发送至用户选定的模型服务商 API，受该服务商隐私条款约束；页面输入栏提示「勿在提问中输入学号、密码、验证码等敏感信息」。
  - 学校账号密码、业务会话、Cookie、本机待办/历史及工具查询出的**一切个人结果均留在本机，绝不回传公有云模型**。
- 与 [校内后端建设计划书](campus-backend-pilot-plan.md#本期范围与边界) 一致：校园系统接口与学生凭据仍遵守既有隔离边界；待校方审批私有大模型后，按校方批准的脱敏字段开启 `TrustedSummaryProvider`。

---

## 五、五大赛点与校园网容错的端内落地机制

1. **一句话多意图拆解与局部追问**
   - 提问前由本机附带精确 `Asia/Shanghai` 当前日期、星期与默认校区上下文；模型返回最多 `MAX_INTENTS_PER_TURN = 4` 个候选意图。
   - 本机按固定顺序去重、校验与补全参数：能直接查的分支立刻并发执行；缺必要参数（如未选宿舍表计）的分支**仅在自身结果槽位返回 `ToolResult.NeedInput`**，卡片内提供快速选择器补充后单卡重查，其余支路照常展示。
2. **实时工具精准调用与反越权校验**
   - `mcp-mobile` 静态注册全部允许的工具 ID 与 JSON Schema；校验拒绝未知字段、非法日期窗口、越界节次/数量，枚举值与楼栋/馆区严格匹配随包或本机权威目录。
   - 个人工具（余额/本人预约/课表）入参 Schema 彻底移除学号、账号、URL、Cookie 等目标字段。若模型在非预期字段输出或文本里附带他人学号，本机校验直接丢弃或拦截。
3. **来源与时间统一信封**
   - 每张结果卡片底部稳定展示：`来源名称 + 官方入口跳转`、`本次查询时间`、`数据采集/发布/抄表时间`（按字段分别展示；例如古镇口电量分别展示「表计抄表时间」与「本次查询时间」，唐岛湾未返回抄表时间则展示「抄表时间：来源未提供」）以及「实时 / 离线资产 / 缓存 / 过期兜底」徽标。
   - `ToolResult.Empty` 仅代表上游明确返回合法空集合；查询失败、超时、未授权一律落入 `ToolResult.Unavailable`（或带 `degradedBy` 的合法旧缓存降级），绝不伪造“余额 0 元”或“无空教室”。
4. **严格权限防越权与 CAS 验证码回退**
   - 调用前捕获 `turnId`、`SchoolAccountReference`、凭据代次、`blocksPersonalSessions`（[SchoolAccount.kt](../../core/account-api/src/main/kotlin/com/upcpocket/app/account/api/SchoolAccount.kt)）以及卡核验/会话代次；在**请求发起前**与**卡片写回 UI 状态前**两次核对，任意切换账号、改密、删除账号或清理门闩激活时立即取消全部个人分支并清空内存个人卡片，绝不允许迟到响应复活旧账号数据。
   - 工具清单彻底零写操作（无下单/充值/预约/取消/报名）。遇 `AUTH_REQUIRED` 或 `INTERACTION_REQUIRED`（含 CAS 验证码/二次验证）时，卡片展示明确说明和恢复按钮（如跳转卡核验页、`library.login`、`library.chaoxing.login` 或统一账号设置页），由既有受控流程在页内完成后回到百事通点击「重试该项」。
5. **单接口超时容错、并行聚合与校园网/VPN 降级**
   - 使用 `supervisorScope` + 有界并发（如并发度上限 `3`，单工具独立预算如校内/公网 `5_000L–8_000L ms`，总查询截止时间 `15_000L ms`），每完成一个工具立即增量更新对应卡片 UI。
   - 为原有阻塞式网络适配器（尤其是校园网敏感路径）逐步核查并保证协程可取消（参考 [CardHistoryClient.kt](../../feature/card/src/main/kotlin/com/upcpocket/app/data/cardhistory/CardHistoryClient.kt) 的 `awaitCardReadResponse`），避免超时后后台线程长期占用连接。
   - **校园网降级专案**：对于 `ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE` 工具，当出现连接超时、DNS 解析/不可达、网关拦截或校园网段错误时，若存在同主体且合法的本地快照则返回 `ToolResult.Value(..., cacheState = CacheState.STALE, degradedBy = ToolError.CAMPUS_NETWORK_REQUIRED)`，否则返回 `ToolResult.Unavailable(error = ToolError.CAMPUS_NETWORK_REQUIRED, recovery = RecoveryAction.OPEN_CAMPUS_VPN_HELP)`；卡片同时提供「查看校园网 VPN 说明」（打开校方公开网页 `https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp`）与「重试」。若未来接入校内私有模型而用户处于校外，提示「无法连接校内模型，请接入校园网/VPN 或切回官方 API」。

---

## 六、APK 体积、R8、网络安全与最小必要验证

- **包体与 R8 控制**：不引入外部 LLM/MCP 胖 SDK 或反射库，直接复用现有 `OkHttp 4.12.0`、`kotlinx.coroutines 1.9.0` 与 `kotlinx.serialization-json 1.7.3`（[libs.versions.toml](../../gradle/libs.versions.toml#L60-L65)）。新增静态 `@Serializable` DTO 与少量小型校历 JSON，R8 consumer rules 随序列化库已生效；交付前对比基线 universal Release APK 增量体积，确认 `checkModuleBoundaries` 通过且无多余 keep 膨胀。
- **网络安全边界**：保持 [AndroidManifest.xml](../../app/src/main/AndroidManifest.xml) 与 [network_security_config.xml](../../app/src/main/res/xml/network_security_config.xml) 的默认禁明文策略，**严禁为任何大模型服务商新增 `<domain-config cleartextTrafficPermitted="true">` 例外**。
- **最小必要单元测试清单（排除极端压测/重复全量回归）**：
  1. **`:core:mcp-mobile`**：`runTest` 下验证多意图拆解调度并发、单支路超时/校园网异常不影响其它卡片按时返回、局部缺参返 `NeedInput`、外部取消与并发限制、Schema 严格拦截未知字段与隐藏身份参数、换号/清理门闩 `blocksPersonalSessions` 及卡核验失效阻断。
  2. **`:feature:campus-assistant`**：使用本地 HTTP 测试桩（`ServerSocket` 或测试依赖 `mockwebserver`）抓包验证：DeepSeek/OpenAI 请求结构、`Authorization` 头只发往配置绑定的 HTTPS origin（禁止明文 URL 与重定向泄密）、**1B 隐私硬断言（个人查询结果字面量绝不出现在二次出站请求中，整轮仅一次模型 HTTP 请求）**，以及 `KeystoreAesGcmCrypto` 信封版本校验与加密存储逻辑（Robolectric/平台抽象测试）。
  3. **`:core:account` + 宿主装配**：验证 `SchoolAccountScreen` 的 `additionalSections` 槽位展示、输入秘密清理及**删除学校账号不删除 API Key 配置**隔离语义；验证 `checkModuleBoundaries`、`HostPluginUi` 服务页入口/首页固定与插件隔离降级；验证 `:app:assembleDebug` 编译与涉及模块定向单测全部通过。
  4. **诚实边界**：离线单测不能代替真实大模型 API 与校园网/校外 VPN 实测；校园卡核验、图书馆会话与两校区电量在真机联调前均明确列为待实机/真实 CAS 验收项。

---

## 七、分阶段实施里程碑（MVP → 完善 → 切校方模型）

| 阶段 | 范围与核心交付 | 验收要点 |
| --- | --- | --- |
| **阶段一：MVP（端内可用闭环）** | 新增 `:core:mcp-mobile` 与 `:feature:campus-assistant`；更新 `checkModuleBoundaries`、`AppGraph` 与 `SchoolAccountScreen` 同页 API Key 槽位；接入 DeepSeek 预设与自定义 OpenAI 兼容 HTTPS、BYOK Keystore 加密、1B 隐私策略、校园网 `CAMPUS_NETWORK_REQUIRED` 降级与 VPN 引导；接通**结构化校历、公开通讯录、两校区空闲教室、本人校园卡余额（带官方核验证明门槛）、两校区宿舍电量（页内选表 `DormMeterReader`）、洗衣房未接入诚实占位**（以及可选已对接的图书馆只读或课表缓存）；同步 `ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md` 与 `docs/CHANGELOG.md`。 | 离线单测全过、`checkModuleBoundaries` 与 `:app:assembleDebug` 通过；可真机输入 DeepSeek Key 完成一句多查、缺表计局部追问、断网/校园网降级与本人核验跳转。 |
| **阶段二：完善全业务与实机打磨** | 补全图书馆三馆区全部经验证只读能力、课表按日缓存工具与四套 UI 风格全屏/平板实机调优；对接后勤洗衣房真接口（如有）；校外/校内真机实网实测与卡片延迟调优；Release R8 构建与体积增量审计。 | 7 项业务覆盖边界与实机 UI/CAS 核对有实证记录，发布对应预览/正式包。 |
| **阶段三：切入校方模型与后端扩展** | 学校提供获准的校内模型端点及/或 `backend/` 业务网关后，在模型设置新增校方配置；按校方批准字段开启 `TrustedSummaryProvider` 可选总结，并与 [校内后端建设计划书](campus-backend-pilot-plan.md) 协同升级。 | 核验模型出站、校外切换提示与停用机制。 |
