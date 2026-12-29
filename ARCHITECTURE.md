# UPC Pocket 当前架构

> **当前公开源码边界（2026-12-08）**：校内认证及业务网络实现、签名、学校登录网页注入、校园地图与卓越楼平面图数据已闭源移除；原模块和路由保留可编译契约，在线操作固定返回闭源失败，不建立学校网络请求。本文后续在线流程为历史实现背景，不能作为当前可用性说明。已同步课表/成绩/余额/电量的本机缓存、组件渲染、本地账号清理、公开培养方案、通讯录、学习平台、待办与专注继续保留。小石子提供离线公开培养方案、校历、洗衣说明与公开通讯录；关闭的工具固定拒绝，不解析身份或业务能力。历史 Release、标签与验收 APK 原字节保持不变。

> **构建变体**：`publicOss` 是不依赖叠加层的默认公开变体；`privateFull` 从可选外部叠加层装配不同实现。共同 UI、本地缓存、模型与系统入口保留在共享源码中，变体间的接口实现和测试分别编译。上述公开边界专指 `publicOss`，后续历史在线描述不代表任一构建已经完成真实校园验收。构建配置和选择方式见 [BUILD](docs/BUILD.md#检查与构建)。

本文于 2026-12-28 核对 `2.2.3` 正式版与 `2.2.4-preview.12` 开发代码。M0–M5 和 v0.1 方案保留当时的决策与验证；相关资料参见[正式版及下载](README.md)、[版本与工具链](docs/BUILD.md)、[2.0.8 开发记录](docs/releases/2.0.8-development.md)与 [ADR](docs/adr/README.md)。

## 系统轮廓

这是直接访问学校服务的 Android 客户端，没有本项目自建的学校账号或校内业务中转服务器（`2.2.4` 开发中新增的「失物招领」「食堂评价」与「课程评价」均为独立于校内服务的自建 Go 社区服务，分别位于 `services/lost-found/`、`services/dining/` 与 `services/course-eval/`，仅在对应页面激活时访问 `https://lostfound.upcpocket.cn`、`https://dining.upcpocket.cn` 与 `https://eval.upcpocket.cn`；公网入口由独立 Go `1.27` 边缘代理 [services/pqc-edge](services/pqc-edge/README.md) 终止混合抗量子 TLS 1.3（优先 `X25519MLKEM768`），统一后台管理中台 `services/admin-hub/` 与公共契约 `services/common/` 详见 [ADR 014](docs/adr/014-unified-admin-hub-and-rbac.md) 与 [ADR 015](docs/adr/015-course-eval-and-unified-community-auth.md)）。原仓内独立的 iOS 静态网页版（`web/`）已于 2026-12-02 移除，iOS 端已由独立仓库 [UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS) 承接。Compose / Material 3 负责展示；手动 AppGraph 负责装配；feature 纵向拥有业务、数据和 UI；Room、DataStore 与私有文件承担各自持久化。OkHttp 处理网络，受控 WebView 只承担已有学校网页流程。版本目录中的 Hilt 条目不表示已迁移到 Hilt。

```mermaid
flowchart TD
    A[app：Application / AppGraph / 导航] --> F[feature：业务与 UI]
    A --> R[plugin-runtime]
    A --> C[account：本机账号]
    A --> U[upc-auth：认证适配]
    A --> UI[plugin-ui / designsystem]
    F --> API[plugin-api / account-api]
    F --> UI
    F --> P[platform]
    TF[timetable / grades / library / shiguang / service-portal / jwxt] --> U
    U --> C
    U --> P
    U --> AA[account-api]
    R --> PA[plugin-api]
    UI --> PA
```

图展示主要方向；各模块准确直接依赖以下表和 Gradle 为准。并非每个 feature 都依赖图中所有公共模块。

## 模块与依赖

[settings.gradle.kts](settings.gradle.kts) 包含 app、10 个 core 和 21 个 feature；其中小石子、失物招领、食堂评价与课程评价为开发代码（`2.2.4` 未发布）。表中依赖只列仓库内部直接 project 依赖。

| 模块 | 职责 | 内部直接依赖 |
| --- | --- | --- |
| `app` | Application、装配、导航/首页/设置、系统入口、更新、诊断存储导出 | 下列全部 core 与 feature |
| `core:plugin-api` | 纯 JVM 插件标识、描述符、能力和生命周期契约 | 无 |
| `core:plugin-runtime` | 纯 JVM 注册、拓扑排序、校验、激活和能力解析 | `plugin-api` |
| `core:plugin-ui` | Compose 页面、入口、设置区和底栏贡献契约/registry | `plugin-api` |
| `core:account-api` | 纯 JVM 账号状态、受控身份/引用、代次和失效契约 | 无 |
| `core:account` | 本机加密凭据、事务恢复、清理协调、账号设置 UI | `account-api`、`platform`、`designsystem` |
| `core:upc-auth` | UPC CAS 与各业务认证适配，短期使用凭据 | `account`、`account-api`、`platform` |
| `core:platform` | 基础加密、账号脱敏、固定诊断模型 | 无 |
| `core:mcp-mobile` | 进程内只读工具定义、输入校验和有界调度 | 无 |
| `core:designsystem` | Compose 主题、通用 UI、RemoteViews 支持 | 无 |
| `feature:card` | 余额/流水/充值协议与状态、页面、余额组件渲染 | `account-api`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:power` | 唐岛湾与古镇口西区本科生电量原生只读查询、输入、快照与组件渲染；古镇口缴费页仍交外部浏览器 | Core campus、`account-api`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:classroom` | 两校区公开空教室查询、缓存、条件与页面；表单字段和结果解析委托 Core classroom | Core classroom、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:library` | libseat 与超星座位、会话/本人校验、查询与预约 UI、个人隐藏；公开浏览器地址使用 Core campus | Core campus、`account-api`、`upc-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:focus` | 本机计时、专注数据库、统计、通知与前台服务 | `designsystem`、`plugin-api`、`plugin-ui` |
| `feature:timetable` | 学期/周查询、账号绑定只读缓存、周网格/今日课程、组件渲染；日期词法与周对齐、教学周展开、连续节次分组及官方作息委托 Core schedule，日历验证和协议诊断留在宿主 | Core schedule、`account-api`、`upc-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:grades` | 成绩只读同步、账号绑定的加密学期快照、总览及可筛选课程明细 | `account-api`、`upc-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:todo` | 本机任务、截止和排序，独立 Room、一次性提醒、通知动作与组件渲染 | `designsystem`、`plugin-api`、`plugin-ui` |
| `feature:shiguang` | 活动、详情、五模块学分学时与本人记录，只读 | `account-api`、`upc-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:service-portal` | 事项指南、待处理与在办，只读 | `account-api`、`upc-auth`、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:campusmap` | 两校区地图、地点搜索、步骑算路与前台引导；地点检索键与距离运算委托 Core campus | Core campus、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:floorplan` | 古镇口教学楼（卓越 A/B、惟实楼 C2）的原生离线平面图与房号搜索；规范化后房号识别委托 Core campus；惟实楼 C2 矢量线稿使用 `contourMode: "stroke"` 描边绘制（不覆盖房块），卓越 A/B 保持原 EvenOdd 墙厚轮廓 | Core campus、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:directory` | 校园通讯录（办公单位、校区筛选）与延迟加载的学院教师官方名录（零私人联系方式）；多词匹配委托 Core campus | Core campus、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:curriculum` | 免登录离线「公开培养方案」v2（2023–2026 级课程明细、通识选修目录快照、正文说明、`BigDecimal` 学分校验与来源核对） | `designsystem`、`plugin-api`、`plugin-ui` |
| `feature:jwxt` | 强智本科教务只读工作台骨架（校内在线接口已闭源），纯内存会话契约与学号核验 | `account-api`、`upc-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:weizhen` | 惟真学堂课程进度、专用 WebView 与账号归属的本地待办 | `account-api`、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:learning-platforms` | 课堂派、学习通和标准雨课堂的本机作业存储能力、编辑弹窗与平台跳转（不再单独展示列表页） | Core campus、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:campus-assistant` | 小石子页面、模型配置与意图规划、只读工具协议、本地校历和洗衣房导览 | `mcp-mobile`、`platform`、`designsystem`、`plugin-api`、`plugin-ui` |
| `feature:lost-found` | 免登录失物招领（寻物/招领、图片压缩与有界加载、PoW 防刷、本机发布管理凭证与举报折叠；对接独立 Go 服务 `services/lost-found/`，零学校账号耦合） | `designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `core:community-auth` | 食堂评价与课程评价共用的校园邮箱轻账号客户端、PoW、加密会话存储（含旧 `dining/session-v1.enc` 一次性迁移）、共享 `StateFlow` 与认证/注销弹窗；零学校账号耦合 | `designsystem`、`platform` |
| `feature:dining` | 食堂评价（珠山 2F/3F 地形/列表双视图、后端托管封面图、三维评分与带图评价、云端收藏；复用 `:core:community-auth`，对接独立 Go 服务 `services/dining/`，零学校账号耦合） | `community-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |
| `feature:course-eval` | 课程评价（教师/课程检索、原生 `Canvas` 六维雷达图与 5 人门槛、开课统计、匿名周分桶反馈与点赞、举报与资料纠错工单、默认关闭可热开关的文字评论；复用 `:core:community-auth`，对接独立 Go 服务 `services/course-eval/`，目录不打入 APK） | `community-auth`、`designsystem`、`platform`、`plugin-api`、`plugin-ui` |

feature 之间不相互依赖，core 不依赖 app/feature，业务 feature 不依赖账号实现。card 的认证适配由宿主注入，表中的五个 feature 通过 `upc-auth` 使用相应认证契约。`platform` 不承载课程、余额或图书馆业务实体。[checkModuleBoundaries](build.gradle.kts) 检查 Gradle 依赖方向和指定核心白名单。模块表中的在线职责描述接口及历史功能范围；公开变体的实际可用范围以上方声明及 [ADR 011](docs/adr/011-public-source-closed-interfaces.md) 为准。

## 启动、扩展与导航

真实入口是 [UpcPocketApp](app/src/main/java/com/upcpocket/app/UpcPocketApp.kt) 与 [AppGraph](app/src/main/java/com/upcpocket/app/core/AppGraph.kt)。

1. 安装固定诊断 sink，使用静态 `PluginDescriptor` 与延迟 `PluginFactory` 显式注册内置插件（注册阶段不提前构造插件实例），由 [HostPluginCoordinator](app/src/main/java/com/upcpocket/app/core/HostPluginCoordinator.kt) 调度装配。
2. [PluginRuntime](core/plugin-runtime/src/main/kotlin/com/upcpocket/app/plugin/runtime/PluginRuntime.kt) 隔离工厂构造失败后激活健康插件；[HostUiAssembly](app/src/main/java/com/upcpocket/app/core/HostUiAssembly.kt) 对各贡献 fork 校验后合并，失败插件及必需依赖者从最终集合移除。
3. debug 对装配/生命周期失败快速报错；release 记录脱敏诊断后继续降级保留健康插件，并同步收敛 UI 快照与能力可用面。生命周期和系统能力都从最终活动集合解析，不能绕过缺插件状态。
4. 轻量 Application 初始化与本机状态恢复均通过 `PluginRuntime.isolateLifecycle` 按插件隔离执行（先恢复本机账号及未完成清理，再恢复健康插件）。必需依赖在某阶段失败时，依赖它的插件跳过同阶段回调。宿主按逆依赖顺序通知被停用的实例撤销进程内入口和后台资源。插件构造不联网或写业务数据；恢复不等于自动登录全部业务。
5. 宿主首页、页面与桌面组件通过窄能力接口（`CardOverviewReader`/`CardHostAccess`、`PowerHomeReader`/`PowerHostAccess`、`TimetableHostAccess`、`GradesCreditReader`/`GradesHostAccess`、`TodoTaskReader`/`TodoStore`）读取所需数据，不直接依赖具体业务 Service 的全量写接口。

扩展一个 feature 需同步 Gradle、PluginDescriptor/能力、宿主工厂与依赖注入、UI 贡献和缺插件行为；稳定 ID/路由/能力键是兼容契约。[API](API.md) 说明内部调用面。插件在同一 APK/进程中，不构成安全沙箱。

未发布的小石子以 `baitong` 插件贡献服务目录 `baitong.home`。校历与洗衣房导览是随包资料，洗衣机实时状态未接入；账号页通过尾部槽位装配模型配置。公开培养方案由宿主经活动插件只读能力装配。公开变体的校内工具及个人成绩固定拒绝。完整版按最终活动插件集合解析只读能力，成绩只读绑定账号的已同步缓存，图书馆交互要求出现时停止，不暴露预约或取消写操作，详见[公开装配](app/src/publicOss/java/com/upcpocket/app/core/CampusAssistantAssembly.kt)与[设计方案](docs/design/2026-12-07-campus-assistant-mcp-mobile-plan.md)。

对话将有限历史、工具 schema 与上海时间发送给用户选定的模型。只读工具由端内调度，公开结果可回传；具备个人业务工具的构建默认还可回传经筛选的个人摘要。开启「仅本机个人数据」后，个人结果只在本机展示，模型收到状态占位，已标记的个人历史保留在本机。账号身份或凭据代次变化及进入阻断时清理标记为个人的会话并拒绝迟到写入，公开会话保留。会话文本与模型配置用不同的 Keystore 密钥加密，保存在 `noBackupFilesDir/campus-assistant/`。学校账号清理保留模型配置，配置页只回显非敏感元数据，详情见[隐私说明](docs/PRIVACY.md#小石子)。

小石子按用户操作查询模型目录，API Key 和对话历史均绑定所配置的 HTTPS 源。来源未知的历史可在本机查看，继续发送需新建会话。模型回答在整段通过敏感信息检查后交给 UI。完整轮次用量、最近调用用量和模型标识与对话同属加密存储及账号清理门闩。

2.1.0 的宿主导航使用 HorizontalPager 承载首页、课表、服务和专注，浮动胶囊跟随 Pager。`2.2.4` 开发版默认增加「食堂」一级 Tab（共 5 项：「首页 / 课表 / 服务 / 食堂 / 专注」），可通过「设置 → 应用 → 底栏显示食堂评价」（`dining_bottom_tab_enabled`）切回 4 项并将 `dining.home` 保持为二级页。首页与服务由宿主提供，业务入口来自最终激活的插件，导航按稳定 route 解析。二级页使用 Navigation Compose。`LocalPluginPageActive` 防止预加载页查询或申请权限，`LocalDockClearance` 给内容末尾、FAB 和 Snackbar 留余量。首页右上角统一设置。服务页按插件元数据分类与搜索，首页固定偏好缺键采用四默认项，显式空集合保持为空。服务、首页固定及官方网页目录共用 `OfficialWebCatalog`，参见 [AppNav](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt) 与 [M5 入口映射](docs/m5/README.md)。

首页由宿主装配校园卡余额、宿舍电量、本月支出和待办概览，分别更新缓存状态并核对身份和表计。公开版只重读本机缓存；完整变体在页面可见、已有授权和确定目标且缓存超过 30 分钟时可静默刷新余额和电量，失败保留上次结果。月支出仍使用本机聚合。校园卡桌面组件通过固定 `CARD_BALANCE` 目标打开 `card.balance`，该路由不可用时回到首页，参见[改版入口](docs/m5/README.md#首页与校园卡余额详情改版)。

2.2.0 开发版将首页头图、座右铭（随机诗句/自定义）、纪念日、长按排序与模块显隐收进「首页设置」。首页由宿主按偏好与已激活能力筛选模块，排序只回填可见槽位，服务图钉独立保存。`core:designsystem` 的 `CampusMotion`、`CampusBackTransition` 与 `CampusTabMotion` 统一提供按压、带完整圆角边框轨道的胶囊分段切换、二级页侧滑推入（配合系统 Predictive Back，移除整树 `SharedTransitionLayout` / `ResizeMode.scaleToBounds` 形变拉伸与首页头图下滑收敛动画）及弹窗/底部面板对称转场（减弱动态效果统一 150 ms 纯淡化）；一级 Pager 保持相邻页预加载（`beyondViewportPageCount = 1`）与原有手势，后台线程池承担离线 JSON 解析，相关实现见[首页偏好](app/src/main/java/com/upcpocket/app/data/prefs/UiPrefsStore.kt)与[动效令牌](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/CampusMotion.kt)。

2.1.0 的日程待办默认装配在 `timetable.week` 上方，也可由「设置 → 应用 → 日程待办位置」改到 `focus` 页，位于计时控制与标签之间。宿主按最终 bottomNav、已注册页面和待办能力解析唯一可见槽位，两处复用同一 `TodoScheduleSection`；待办按设备本地日期从现有 `TodoStore.tasks` 派生，课程仍由课表模块按原学期和教学周提供。位置偏好只存在于宿主 `UiPrefsStore`。两个宿主都可用时一级入口始终四项；所选宿主缺失时保留已注册的 `todo.list` Tab，不改写偏好；只剩一个宿主且偏好尚未读到时，宿主推迟挂载 NavHost/Pager 与导航 effects，避免按临时层级消费通知或组件入口后重建丢失。`todo.list` 承载完整待办及任务、新建面板的系统入口。专注计时与标签不读取待办状态。

学习平台是宿主提供的二级页。服务页搜索、服务页入口与首页固定共用同一页面。固定公开网页由系统浏览器打开。2.2.1 起根据活动插件提供「惟真学堂待办」；独立「作业清单」入口与列表页已撤下，改由「新建 → 作业」录入，并通过宿主窄适配融入「日程待办」、「全部待办」与首页七日时间轴。课表中的本机自定义条目文案统一为「自定义日程」，底层存储与 `sectionsSource = "custom:<id>"` 保持不变。参见[官方公开入口](docs/upc/官方入口.md)与[入口映射](docs/m5/README.md#221-学习平台入口待发布)。

`core:designsystem` 提供 Material 3 主题及通用控件，配色、动态取色与深色模式偏好归宿主。2.0.8 候选中的应用内液态玻璃实验已撤下，取舍见 [ADR 006](docs/adr/006-2.0.8-material-theme-and-glass-widgets.md) 与[性能记录](docs/releases/2.0.8-development.md)。

2.0.9 开发版由宿主提供常用校区，教室、图书馆与电费在页面进入时以保存的偏好初始化。服务页的官方网页按条目校区展示，完整目录覆盖两校区。电量组件继续直达唐岛湾原生页，详见[开发入口映射](docs/m5/README.md#209-开发入口映射2026-11-19)。

宿主默认使用「石油大学」风格（`UiStyle.UPC`），以 `#133F62` 校色体系、深浅中性底色和校园卡余额页校徽样式呈现。应用内字体支持在「设置 → 外观」切换衬线字体（`AppFontFamily.SERIF`，默认，使用 `:core:designsystem` 内置的 Noto Serif SC 子集可变字体 `upc_serif_sc.ttf`，SIL OFL 1.1）与系统字体（`AppFontFamily.SYSTEM`），通过 `UpcPocketTheme` 统一作用于全部 15 个 Material 3 排印层级，保留代码块等显式等宽字族；外观与字体选择均独立于桌面组件偏好及学校账号。各风格共用首页两校区日夜实景头图，关闭时段头图或使用自定义背景时显示紧凑页头。

`GlassEnvironment` 为液态玻璃提供同窗口的背景。2.2.1 读取旧轻量玻璃偏好时会使用液态玻璃。液态玻璃使用中性的深浅色表面，卡片与按钮使用中性底色和轮廓光照。输入框使用中性容器并保留原生轮廓，原生底部弹层在内部绘制柔光。卡片可取样实际主题背景，浮动底栏叠加同窗口的主页面底部内容。按住底栏时，抬起的镜片还取样底栏材质与图标。设备支持时运行光学着色，其他设备使用静态玻璃材质。底栏的点按与拖动通过同一个 Pager 选择流程，详见 [GlassEnvironment](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/GlassSurfaces.kt)、[材质契约](API.md#界面材质)与[历史取舍](docs/adr/006-2.0.8-material-theme-and-glass-widgets.md)。

晶透玻璃（`UiStyle.LODY_GLASS`）作为第四套独立外观，沿用 [Lody](https://github.com/LodyAI/lody-android)（MIT）的克制光学设计：仅对悬浮外围交互控件使用实时 AGSL 光学玻璃（`LodyBottomDock` 胶囊及拖起色散镜片、`AdaptiveNavigationRail`、`GlassTopAppBar` 独立圆形/胶囊操作按钮与顶部渐隐、`GlassFloatingActionButton`、`LodyGlassDropdownMenu`、`DefaultGlassSnackbar`、首页右上角设置按钮、服务页悬浮搜索胶囊与校园地图浮层控件），页内卡片与常规按钮保持干净平实的 0.5 dp 细线描边表面。页面通过 `LodyGlassScaffold` 录制主体滚动内容供浮层采样，`GlassEnvironment` 同步捕获自定义背景供跨页玻璃透过；硬件加速的 API 33 及以上运行 AGSL 着色，其余设备回退到静态半透明浮层，详见 [Lody 引擎](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/lody/LodyGlass.kt) 与[第三方致谢](app/src/main/assets/third-party/lody-android/NOTICE.md)。

「石油大学」和 Material 3 底栏共用 `CampusTabMotion`。选中胶囊随 Pager 连续滚动，点击时以所选标签为目标。系统动画倍率为零时，选中状态在固定槽位间以 150 ms 淡化交接，详见[标签动效](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/CampusTabMotion.kt)。

待办浮层提示使用独立的列表采样层，提示本体、浮动按钮和导航位于采样范围之外。仅在提示存在时录制列表，模糊和边缘折光限制在提示外形内。提示与操作按钮透出同一采样层，边缘高光在透明面上绘制。

透明底部表单打开期间，宿主收起浮动导航，待办页收起浮动添加按钮，避免下方的操作控件与表单内容视觉重叠。

官方网页和场馆引导使用 Core campus 的固定公开字符串，打开、分类及验证仍由宿主和业务模块负责。

2.1.0 开发版的校园地图是二级插件页，通过服务目录及首页固定进入。AppGraph 注入常用校区和课表到地图的地点选择动作。课表详情通过宿主查找已激活的地图能力，仅把选中的地点文字交给地图内存中的一次请求。地图插件独立读取随应用分发的 OSM 数据与地点清单，在本机算路并消费前台定位，具体数据与验收边界见 [ADR 007](docs/adr/007-offline-campus-navigation.md)。

2.1.1 引入的楼层图由独立插件提供，现名「古镇口教学楼平面图」，「服务 → 学习与空间」和服务搜索共用 `floorplan.home`。历史实现按需读取随包结构化图形，并在本机完成楼层切换、图面变换与房号查找；私仓预览另收录惟实楼（C2/2号实验楼）一至七层。公开变体保留该路由并显示停用页，见[公开平面图插件](feature/floorplan/src/publicOss/kotlin/com/upcpocket/app/floorplan/FloorPlanPlugin.kt)。

校园通讯录从随应用分发的资料加载单位和办事信息。宿主注入常用校区及可用的地图能力。对于关联了可信地图地点的办公地址，宿主将校区和地点 ID 交给地图选中对应楼栋。切换至「教师名录」或发起检索时，再按需在后台读取随包的学院公开师资名录与官方主页链接（零个人电话或邮箱）。

独立的「公开培养方案」模块（`feature:curriculum`，`schemaVersion = 2`）与 `feature:jwxt` 及 `core:account` 完全解耦：外层跨年级搜索与院系列表仅读取 `index.json` 与学院汇总分片，进入具体专业后才按需延迟加载共享课程字典 `course_catalog.json`、学院明细分片 `details/<cohort>/<collegeId>.json`（容量 4 的 LRU 缓存）及各年级通识选修参考目录快照 `general_electives/<cohort>.json`，展示「课程 / 学期 / 学分 / 说明」四子视图与经 `BigDecimal` 守恒核对的学分构成。源文件有同版本官网 PDF 时，「核对原文」链接使用该版本的物理页码。2023 级普通本科收录官网公开的 754 页版，页码与官网 PDF 一致，「核对原文」直接打开对应物理页。

`AppGraph` 连接已激活的成绩与培养方案能力。目标的公开方案 ID 由用户选定并保存在界面偏好中；用户对待核对课程的「手动归类」按目标（年级、学院、专业、方向）与课程代码/规范化名称键保存到 `UiPrefsStore.curriculum_manual_assignments`（持久 DataStore，学校账号清理保留），通过 `CurriculumProgressLinks.manualAssignments` / `saveManualAssignment` 注入培养方案模块。宿主按当前账号引用、凭据代次及清理状态过滤成绩快照，培养方案模块在内存中计算各类别进度；手动归类只覆盖仍未自动归类的待核对课程，不抢占已可靠自动归类的课程，可「恢复自动」清除。缺少任一插件时，仍可单独使用已启用的功能。

## 本机账号与业务会话

[SchoolAccountRepository](core/account/src/main/kotlin/com/upcpocket/app/account/SchoolAccountRepository.kt) 保存当前一个账号；保存状态只表示本机密文可靠提交。UI 显示「已保存」，内部仍为 `SAVED_UNVERIFIED`，不代表学校认证或业务登录。

```mermaid
sequenceDiagram
    participant UI as 账号设置
    participant AC as account
    participant H as 宿主失效协调
    participant B as 个人业务
    UI->>AC: 保存/改密/换号/删除
    AC->>AC: 加密 pending + 持久化 journal/过渡状态
    AC->>H: 带清理范围与新旧代次的请求
    H->>B: 失效会话/按范围清个人缓存
    B-->>H: 固定结果，允许幂等重试
    H-->>AC: 清理结果
    AC->>AC: 成功 tombstone，提升/删除密文并收尾
    AC-->>UI: 成功或固定失败；失败保留真实阻断
```

凭据以独立 Keystore AES-GCM 加密保存在 noBackupFilesDir，pending/journal/state 支持中断恢复；已完成失效的 tombstone 不能重放破坏新状态。普通业务只拿 gate、内部 accountId、凭据代次及必要的受控学号。只有 `upc-auth` 可 opt-in 使用 [SchoolCredentialAccess](core/account/src/main/kotlin/com/upcpocket/app/account/SchoolCredentialAccess.kt) 的短期明文，释放时清零。

同号改密通常清会话、可保留该账号历史缓存；换号/删号/凭据不可读清个人会话与不能确认归属的数据。业务捕获账号/凭据/业务/查询代次，发布和写入本地前再核对，清理失败保持阻断。宿主协调也覆盖插件未激活时的静态清理。专注、待办、个人隐藏座位、主题与寝室设置不随学校账号清除。

业务认证按核对过的学校入口完成正常 CAS，再建立各业务会话；账号保存、CAS 会话、各业务已有的本人核验和读取成功是不同阶段。课表索引没有学校本人字段，其本机账号/代次绑定不能表述为学校返回身份比对。密码和一次性票据不使用通用自动重试；验证码/二次验证交已有官方网页流程。真实 CAS 验收使用已授权本人真实账密，Mock 与合成夹具只证明其覆盖的本机逻辑。细节见 [PRIVACY](docs/PRIVACY.md)、[ADR 002](docs/adr/002-account-generation-and-business-sessions.md)。

## 核心业务数据流

- **校园卡余额**：统一账号受控学号 → CardBalanceService → 当前绑定 Repository/快照 → 页面或组件；不接受外部目标。余额不发送密码。迁移只接收同一学号的旧快照，失败/清理时不展示旧身份数值。2.0.7 第二部分主值在展示层取卡内余额与过渡余额之和，小字保留过渡明细；原始分字段及缓存格式不变。2.2.0 开发版余额详情在前台就绪、绑定有效时自动尝试一次直连查询，响应按凭据和业务代次核对后提交。
- **本人流水与月度消费**使用同一受控认证和本人核验。用户主动加载全部才继续分页，流水列表留在内存。用户在余额详情主动同步时，校园卡模块按月读取收支汇总，保留各月成功结果；缺失月份单独显示。首页本月支出直接读该缓存。
- **微信充值**：进入页认证并只读准备 → 用户点击带金额充值按钮 → 可靠加密待查标记 → 单次订单/支付准备 → 微信分发 → 回到 App 只读查单。学校要求交互时，可在充值页使用与流水共用的网页登录，验证通过后恢复只读准备或查单。未知结果保留防重，不重下单；微信接受分发、用户付款、学校订单成功与余额更新分别判断。
- **图书馆**：libseat、超星 seat、seatengine 按各自协议登录/核验 → 房间/座位/时段读取 → 当前上下文预检 → 用户确认后单次写。提交后超时/畸形响应保持未知，不自动回官方页重复写。列表/地图由同一房间布局派生，共用原座位 ID 和时段；展示状态与坐标变换归 feature/library UI，不合并学校协议。个人隐藏进入房间后异步恢复，未完成或失败时阻止选择与确认，仅影响本机展示。唐岛湾同一 ViewModel 内的隐藏读写串行，切房再返回时等候旧写入完成，并按房间和代次校验后发布名单。真实预约/取消/签到尚未完成开发侧验收。
- **空教室查询**随预设、划选节次和切换楼栋按查询键自动发起。连续点选节次经防抖合并。未选节次时浏览分校区保留的教室目录，点击教室按需读取所选日期的全天安排。查询或详情数据失败、不完整时不能显示成空闲。
- **唐岛湾与古镇口西区本科生电量**均通过学校公开只读 HTTP 接口直接查询，无需学号或登录。用户打开古镇口学校缴费页面时输入本人学号，应用将其交给外部浏览器，不保存该输入。
- **石光/e站通**：业务独立认证/本人数据读取，正常网页登录是已有回退；活动报名、签到、事项提交等写操作不在范围。
- **惟真学堂**：从课程进度页发起同步，在隔离的 WebView 打开官方页面，学生自行登录并确认当前学员身份后读取可见课程进度。旧快照保留给同一学校账号。宿主在学校账号失效时触发课程读取消与专用浏览资料清理。
- **作业清单**：按平台记录手动作业、课程、截止时间与可选的官方地址，可返回原平台处理。列表读取本机文件，三个平台的自动作业和通知读取待核对授权渠道及学生端样本。
- 打开**成绩与学分**时读取所属账号的本机快照。主动同步通过独立学校成绩会话取得学期索引及逐学期明细。学期索引查询成功后，即使本轮所有学期查询失败，也会保留已有结果和原成功时间。快照保存成功后，重开应用仍提示失败范围。点击学期或分布可在本机筛选明细，公开门户说明见[官方公开入口](docs/upc/官方入口.md)。
- **教务系统（JWXT）**（校内在线接口自 2026-12-08 起闭源停用）：独立于移动课表、移动成绩与空闲教室。公开仓库保留模块骨架与 `UpcJwxtAuthenticator` / `SchoolAccountIdentityVerifier` 契约，在线查询显式失败关闭。

## 只读课表与组件

[TimetableService](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt) 在课表页首入 `open()` 时只读本机缓存（有缓存优先按上海今天定位已缓存教学周并标为「本机缓存」，无缓存展示同步引导而不抢跑联网）；仅当用户手动点击刷新触发 `refresh()` 时才联网核对学校真实学期与当前周并同步首页缓存与桌面组件。切换周/学期命中缓存零联网，未缓存周仅提示「第 N 周尚未缓存」并提供显式 `fetchSelectedWeek()` 按需单周拉取；历史缓存的 currentWeek 不作为学校现状，用户查看周与实际今日状态分开，上海时区实际日期驱动首页日期窗口和桌面组件。周网格连续周日至周六，官方 1–12 节作息与 13–14 节「时间待确认」规则见[设计](docs/m5/2026-11-05-课表与组件设计.md)。

`app` 将待办插件持有的个人日程订阅和编辑入口注入课表 UI。新版首页用连续七天的本机课程覆盖状态和个人日程组合时间轴，切日不改变课表页的教学周选择。未同步或学校账号不可用时，个人日程仍可独立显示。课表和首页使用上海时区，日程待办使用设备本地时区，详见[内部契约](API.md#业务能力与系统消费者)。

桌面课表由宿主按实例的上海日期窗口汇总本机个人日程和有日期的未完成待办，并向课表渲染器传递只读摘要。读取状态独立于课程状态；数据变化和日期边界触发本地重读，窗口和代次用于防止旧结果覆盖。桌面显示会向 Launcher 暴露摘要内容。

2.1.1 开发版的课表页在可拖模块之外提供「全部 / 仅看课程」切换。宿主将选择保存在 `UiPrefsStore` 并注入课表页。切至仅看课程时，移除该页的日程待办、个人日程和日期日程入口，停止关联的窗口订阅及计时。两种展示共用同一 `TimetableService` 和当前学期、教学周。

周课表按容器的实际像素宽度分配七天列宽，表头、网格和课程卡共用列宽与起点。节次栏、网格线和课程卡共用按整像素计算的行高。空间不足时先收窄节次栏，达到可读宽度下限后提示横滑，详见[周课表布局](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableScreen.kt)。

周缓存只保存完整成功且归属当前账号的结果。失败时保留历史缓存并标记状态，完整空周、未查询、无缓存与协议失败不混同。会话单独加密；本机周缓存本身未单独加密，依赖应用沙箱与 noBackup 范围。新课表不读 focus 的停用兼容表。

本机自定义课程独立存于 `noBackupFilesDir/timetable/timetable-custom-courses-v1.json`，不绑定学校账号，换号/删号/改密及 `TimetableFiles.clearAll` 均保留。`app` 将随包校历教学学期（含 2026-2027 内置兜底）和本地重绘回调注入 `TimetablePlugin`；无账号或未同步时也可直接添加，并在内存中投影合并到周网格、首页七日时间轴及今日/今明/本周三类桌面小组件（不写入 `timetable-cache-v1.json`）。官方课程同步后若与自建课程存在同名重复或时段重叠，界面给出温和提示并支持删除自建课、仅移除冲突周或保留两者，绝不静默删除。

四类 RemoteViews 的渲染器分别归 card/power/timetable/todo，Provider、点击 Intent 和 Worker 归 app。课表和校园卡使用整卡导航，电量另有手动刷新。2.0.8 为每类组件增加一个固定使用静态磨砂背景的 Launcher Provider，复用业务布局和动作。原组件继续使用原 Provider 身份与宿主 `UiPrefsStore` 中的全局外观偏好，保存只本地重绘。玻璃版与原组件共享数据、校园卡发布屏障和同类调度，最后一个同类实例移除时取消调度。

2.1.0 增加「本周课表」，2.1.1 开发版增加「今明课表」。课表模块从当前账号的缓存按上海日期查找每一天的课程，供周日至周六和今明两种视图使用。渲染器接收日期、节次、课名与覆盖状态，两种组件使用全局桌面外观。宿主负责整卡导航与发布校验。只放置今明、本周或两者时，课表组件的时刻边界为上海午夜，详见[桌面入口](docs/m5/README.md#210-后开发改动2026-11-24未发布)。

待办组件经最终 `TodoStore` 能力异步读取 Room 的有限摘要与全部未完成数，区分尚未恢复、读取失败、缺插件和有效空。存储/revision 变化经宿主注入的窄回调刷新所有实例，不依赖 Activity 收集 Flow。完成 Receiver 非导出，仅框架勾选值需要可变 PendingIntent；实例、完整 UUID、revision 与目标 true 绑定 Intent 身份，旧动作不能重绑新版本。新建与导航保持 immutable，冷/暖 Activity 经同一契约解析并仅在活动待办页消费；桌面不承载编辑输入。[TodoWidgetTicker](app/src/main/java/com/upcpocket/app/widget/TodoWidgetTicker.kt) 在截止和设备本地午夜安排本地重绘，最后实例移除取消，不使用校园网络或常驻服务。

[TimetableWidgetTicker](app/src/main/java/com/upcpocket/app/widget/TimetableWidgetTicker.kt) 安排上海午夜的一次性本地重绘。放置「今日课表」标准版或玻璃版时，同时考虑课程开始、结束和上课期间的下一个整分钟边界。各课表组件共用该调度，[WidgetAutoRefresh](app/src/main/java/com/upcpocket/app/widget/WidgetAutoRefresh.kt) 维护 30 分钟本地周期刷新。重绘与续排分开，防止同名任务替换正在运行的自身或每次渲染重置等待；自动课表路径不调用会联网的 `open()`，不登录 CAS，也不遍历未缓存周。校园卡另有独立的 30 分钟联网条件任务，仅存在组件时保留，首轮在联网条件满足后执行，不额外叠加一次性查询；执行时有界恢复本机账号并由 `CardBalanceService` 读取当前受控本人余额。周期不因重绘而重置，最后组件删除取消；无账号、清理中或插件不可用时不查询。

[WidgetTimeReceiver](app/src/main/java/com/upcpocket/app/widget/WidgetTimeReceiver.kt) 只接收固定的时间/时区、开机和应用包更新系统动作，保持非导出，只处理本地重绘及调度恢复。沿用 WorkManager，不新增精确闹钟权限或常驻服务。省电等系统限制可能延迟分钟更新或下课切换。校园卡发布前复核绑定、业务和快照版本，失败保留所属账号历史数据。视觉与尺寸见[组件修订](docs/m5/2026-11-05-组件视觉修订.md)，本轮验证见 [2.0.9 开发计划](docs/design/2.0.9-update-plan.md#今日课表组件显示剩余上课时间)。

## 数据所有权与兼容

| 数据 | 所有者/方式 | 清理与兼容要求 |
| --- | --- | --- |
| 学校账密 | core/account；Keystore 密文、事务私有文件 | 不进系统备份；清理门闩/代次与 journal 协议兼容 |
| 余额快照 | card；带账号/学号/代次/查询时间的私有 JSON，未单独加密 | 同目标迁移；换号/清缓存拒绝旧值与迟到写回 |
| 余额采样与月度收支 | card；账号绑定的有界私有文件，分别保存余额采集记录和按月汇总 | 与余额缓存共用清理门闩。换号与删号时一并清理，宿主在插件缺失时也会清理 |
| 校园卡流水 | card；运行期内存 | 离页/进程退出后不持久化列表；换号/改密失效 |
| 充值待查 | card；独立 Keystore 密文 | 可靠同步/读回后才请求；未知防重；同号改密保留用于查单 |
| 课表会话/周缓存 | timetable；会话密文、账号绑定私有 JSON | 会话与缓存分离；同号可保留历史，换号清理 |
| 成绩会话与学期快照 | grades 的内存会话与独立 Keystore 加密文件 | 同账号改密保留快照，换号或删号清理，包括插件未激活时 |
| 教务（JWXT）会话与查询 | jwxt；运行期内存 Cookie 与页面状态 | 仅驻留内存，不写文件不进备份；先过 `#xjkpTable` 学号核验；换号、删号与改密立即递增代次并清空 |
| 古镇口教学楼平面图 | floorplan 的随包矢量数据、单层及第 5 页共用原图线稿、图面房号和来源页 | 有来源依据时显示楼栋楼层，否则明确显示原图图注。搜索用图层与房间下标定位；单层细图与共享联图分别保存视口，图形随应用升级更新 |
| 图书馆会话/隐藏偏好 | library；会话密文/内存、独立 DataStore 偏好 | 会话绑定账号；个人隐藏按系统/馆区/房间/座位隔离且换号保留 |
| 专注数据 | focus；Room `upcpocket.db` v1 | 保留停用课表表结构及实体兼容，不清库、不擅自删表 |
| 待办、截止、排序与提醒 revision | todo 的 Room `upcpocket-todo.db` | 2.1.0 使用 v2，v1 → v2 添加可空截止。2.1.1 开发版 v3 新增任务排序和模式记录，保留原任务表及提醒状态。Alarm 和通知可从任务重建，旧动作按 taskId 与 revision 拒绝。 |
| 个人日程与起止时点 | todo 的 Room `upcpocket-todo.db` v4，独立 `personal_schedules` 表 | `3 → 4` 追加日程表与时间索引。个人日程和其 `revision` 独立于待办与学校账号。 |
| 惟真学堂课程进度与手动待办 | weizhen 的账号归属私有文件 | 换号或删号清理课程进度。手动待办按本机账号归属显示并保留；失败或不完整读取保留上次成功进度 |
| 学习平台手动作业 | learning-platforms 的独立本机文件 | 学校账号修改或删除后保留。编辑与删除均在作业清单内完成 |
| 失物招领本机凭证与图片缓存（2.2.4 开发中） | lost-found 私有 `noBackupFilesDir/lost-found/my-posts-v2.enc`（内存短时图片缓存） | 使用独立 Keystore alias `upcpocket.lost-found.v1`（AES-256-GCM）加密保存匿名 `manageToken`（首次读取自动从旧 `my-posts-v1.json` 迁移并删除明文）；暂时解密/读取失败或密文异常时保留原文件并显式展示恢复/重置入口，写盘失败时保留内存凭证并提示重试；不随学校账号清理，满 7 天自动剔除且空记录时删文件；UGC 图片不落盘（自动清理旧 `cacheDir/lost-found-images/`），仅保留 `5` 分钟内存 LRU，并在刷新/删帖/标记完成/折叠时递增代次剔除、拒绝在途异步回写 |
| 社区共用账号会话、食堂与课程评价缓存（2.2.4 开发中） | `:core:community-auth` 私有 `noBackupFilesDir/community/`；dining 私有 `noBackupFilesDir/dining/` 与 `cacheDir/dining-images/catalog/`；course-eval 私有 `noBackupFilesDir/course-eval/` | `community/session-v1.enc` 使用独立 Keystore alias `upcpocket.community-auth.v1` 加密保存可吊销 Bearer 会话（首次读取自动从旧 `dining/session-v1.enc` / `upcpocket.dining-auth.v1` 无感迁移并删除旧文件）；退出/全部退出先核验服务端撤销并确认本机删文件；食堂退出/全端退出/密码重置/状态变更与封禁后经回环 HMAC `POST /internal/auth/v1/revoke` 同步失效课程评价认证缓存（带代次防并发回填）；共享认证仓库串行提交会话，切换时同步通知食堂与课程评价清理个人状态。写入个人状态前检查原会话快照；`dining` 将游客收藏与账号收藏隔离，保留目录缓存（含 ETag）与公开封面图 `32 MiB` LRU 磁盘缓存（评价图仅短时内存缓存且递增代次防在途回写，自动清理旧根残留文件）；`course-eval/meta-cache-v1.json` 仅缓存公开字典、`ETag` 与默认首页最多 20 条摘要 |
| 唐岛湾双表输入、读数与历史 | power 的私有 `noBackupFilesDir/tangdaowan-power-history-v1.json` | 旧输入与最近成功快照各自导入。寝室和空调表分开存输入和读数，按楼号与房间保存有界历史。首页和桌面组件读取 `power-reading-v1.json` 的最近一次成功快照 |
| 配色与深色模式、桌面外观、首页固定、寝室与公开查询缓存 | 所属宿主/feature 的 DataStore 或缓存 | 学校账号清理保留这些本机选项；普通组件外观归 UiPrefsStore，固定玻璃版由 Provider 身份决定，首页固定项缺键与显式空集分别处理 |
| 自定义配色与自定义背景 | app 的 `UiPrefsStore`（`custom_theme_seed_argb`、`custom_background_opacity`）与私有 `noBackupFilesDir/appearance/custom_background.jpg` | 背景 JPEG 是唯一事实来源，导入/清除经存储层互斥串行并在成功后由 `CustomBackgroundStore.revision` 通知重新读盘；配色与可见度缺键分别回退默认种子色和默认可见度，可见度限制在 0.15–0.90；通过系统照片选择器无权限读取并下采样保存在本机，不随学校账号清理 |
| 常用校区 | app 的 `UiPrefsStore` | 缺有效偏好默认全部校区。教室在全部校区模式下沿用原有上次校区记录 |
| 日程待办位置 | app 的 `UiPrefsStore`（`todo_host_placement`） | 缺键或未知值回退课表页；只决定槽位页面，不改待办数据、提醒或系统入口；不随学校账号清理 |
| 首页纪念日 | app 的 `UiPrefsStore`（`home_anniversary_*`） | 标题、以 epoch day 表示的日历日期、计时方式与显示开关在一次编辑中保存。未配置时隐藏，关闭显示及学校账号清理时保留配置 |
| 首页头图、座右铭、模块显隐与校园账户遮罩 | app 的 `UiPrefsStore`（`home_hero_banner_enabled`、`home_poem_enabled`、`home_motto_mode`、`home_custom_motto`、`home_hidden_modules`、`home_overview_masked`） | 缺键时显示头图、随机诗句、可用模块与概览数值；关闭座右铭或切换模式时保留已保存自定义内容。使用自定义背景时改为紧凑页头。学校账号清理保留偏好 |
| 首页与课表页模块排序与拖动开关 | app 的 `UiPrefsStore`（`home_module_order`、`timetable_module_order`、`module_reorder_enabled`） | 逗号分隔稳定枚举名；缺键或未知项归一化回退默认顺序，重排可见子集时保留隐藏模块相对位置；开关缺键默认关闭，关闭时仍渲染已保存顺序并锁定，排序写回在同一 edit 内复核开关；不随学校账号清理 |
| 课表页展示范围 | app 的 `UiPrefsStore`（`timetable_display_mode`） | 以枚举名保存，缺键或未知值使用「全部」。控制课表页本机日程内容显隐，学校账号清理后保留 |
| 应用内界面风格 | app 的 `UiPrefsStore`（`app_ui_style`） | 缺键或未知值使用「石油大学」，以枚举名保存（`UPC` / `MATERIAL3` / `COMMA_GLASS` / `LODY_GLASS`）。旧值 `LIQUID_GLASS` 映射为液态玻璃。界面风格与学校账号及桌面组件偏好独立 |
| 诊断/更新缓存 | app；有界专用目录 | 诊断主动导出；更新仅校验后安装，provider 互相独立 |

数据模型归业务模块，不能把所有表或凭据移到公共模块。Room schema/file name、Keystore alias、DataStore 文件/键、私有文件格式和稳定 PendingIntent 都属于兼容面；变更需给出迁移与恢复依据。见 [ADR 003](docs/adr/003-data-ownership-and-schema-compatibility.md)。

## iOS 端

原仓内静态 PWA（`web/`）已于 2026-12-02 从本仓库移除，本仓库不再包含网页版代码或静态资源；历史决策留存于 [ADR 008](docs/adr/008-ios-pwa-local-data-and-school-links.md)、[ADR 009](docs/adr/009-web-semester-timetable-import.md) 与 [ADR 010](docs/adr/010-safari-static-campus.md)。iOS 端已有独立仓库维护，详见 [UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS)。

## 更新、诊断与验证边界

更新信任链为固定仓库/线路 → 内置 P-256 公钥验原始清单（自 `versionCode >= 101` 起并行强制校验 **FIPS 204 ML-DSA-65** 抗量子旁路签名 `update-next.mldsa.sig`）→ 解析固定字段 → 大小/SHA/包名/内部版本/minSdk/当前证书校验 → PackageInstaller 系统确认。源码 namespace 不决定安装包身份；新旧包独立，latest 同批保留两套清单，旧线路仍指 2.0.3。发布脚本只准备附件，不上传。详见 [更新机制](docs/updates/README.md)与 [ADR 004](docs/adr/004-release-identity-and-update-trust.md)。

2.2.0 开发版在自动检查开启时于应用前台触发签名清单检查。宿主统一承载自动提醒及关于页手动查看。更新状态记录用户跳过的最高版本码，下载与安装继续使用用户选定并已验签的清单。

2.2.1 的浏览器下载和复制入口使用已验签版本的 GitHub Release 固定链接。应用内安装状态取自对应的私有 PackageInstaller 会话回调，应用恢复前台时读取实际已装版本确认结果，参见[更新选项](docs/updates/README.md#221-的更新选项)。

诊断固定词汇归 platform，存储、摘要和分享归 app，业务只发固定事件。启动后先暂停采集，直到成功恢复本机开关偏好。关闭开关会暂停采集、作废旧代次并清理文件，失败时用户可在关于页重试。schema 5 只记录固定网络阶段、耗时和计数，诊断失败与业务状态独立。导出由用户主动触发。

PR 工作流执行 Gradle 模块边界、培养方案资产校验、发布脚本自测、单测、Android Lint 和 Debug 构建。有范围的 Release 安装和真实校园验收独立记录，详见[贡献流程](CONTRIBUTING.md)与 [PR 验证工作流](.github/workflows/pr-verify.yml)。
