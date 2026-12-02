# 仓库内部契约

本文索引宿主、基础模块和 feature 之间使用的 Kotlin 契约，包含 2026-11-22 核对的 2.1.0 日程待办位置（课表/专注），以及 iOS 静态网页版的本机导入契约。项目没有自建 REST 服务或对第三方承诺稳定的远程 API；网页版不请求 `/api/*`，学校业务由固定官方页面处理。学校私有协议细节属于各业务适配，不在此复制带身份的请求或会话。完整签名与默认值见源码。公共契约变更需同步文档和消费者。 [架构](ARCHITECTURE.md)

## 插件、能力与 UI

来源：[PluginDescriptor.kt](core/plugin-api/src/main/kotlin/com/upcpocket/app/plugin/api/PluginDescriptor.kt)、[PluginId.kt](core/plugin-api/src/main/kotlin/com/upcpocket/app/plugin/api/PluginId.kt)、[PluginRuntime.kt](core/plugin-runtime/src/main/kotlin/com/upcpocket/app/plugin/runtime/PluginRuntime.kt)。

| 契约/调用 | 输入与返回 | 约定/错误 |
| --- | --- | --- |
| `PluginDescriptor` | id、version、hostApi 区间、dependencies、capabilities | 当前宿主 API 为 1；描述静态公开信息；稳定 ID 带归属；不含业务数据 |
| `Plugin.descriptor` / `capabilities()` | 描述符；`List<PluginCapability>` | 实际能力 ID 与描述符一致，值类型匹配 `CapabilityKey<T>` |
| `PluginFactory.create(): Plugin` | 无参数，由宿主闭包注入依赖 | 仅内存装配，不联网或写业务文件；不反射发现 |
| `PluginRuntime.register(descriptor, factory): PluginRuntime` | 描述符与工厂 | 重复注册不覆盖；后续 plan/start 检查兼容、依赖与初始化 |
| `PluginRuntime.plan(): PluginPlan` | 有序插件与固定诊断 | `isValid` 表示诊断为空；不是业务可用性证明 |
| `PluginRuntime.start(): PluginStartResult.Started` | 激活集合及诊断 | 失败插件/传递必需依赖被隔离；宿主决定 debug 报错或 release 降级 |
| `ActivePlugins.capability(key: CapabilityKey<T>): T?` | 具体类型的能力键 | 可选插件缺失返回 null；系统入口处理不可用，不绕过停用直接实例化 |

[PluginAppLifecycle](core/plugin-api/src/main/kotlin/com/upcpocket/app/plugin/api/PluginAppLifecycle.kt) 有 `fun onAppCreated()`、`suspend fun onAppStart()` 默认空实现，只对最终激活插件调用。轻量初始化与本机恢复分阶段，异常按插件隔离。

[PluginUi.kt](core/plugin-ui/src/main/kotlin/com/upcpocket/app/plugin/ui/PluginUi.kt) 的 `PluginUiContributor.contribute(registry)` 添加 `PluginEntry`、`PluginPage`、`PluginSection`、`PluginBottomNav`；registry 校验重复 ID/路由和归属后构建 `PluginUiSnapshot`。宿主负责 fork/原子合并及失败隔离。`PluginPageHost.open(route: PluginRouteId)`、`back()`、账号设置入口是窄导航面；feature 不拿任意宿主 NavController。`LocalPluginPageActive` 表示可执行前台动作，`LocalDockClearance` 表示宿主悬浮导航留白。

2.0.8 增加 `UiSurface.SERVICE_DIRECTORY`，`PluginEntry.category: UiCategory = GENERAL` 和 `keywords: String = ""` 作为分类/搜索元数据；分类为学习与空间、校园生活、校务与成长、常用工具。稳定 ID 和路由保持；服务目录与首页固定共用贡献，不复制业务状态。宿主 `official.calendar` 是固定公开外链服务，不塞入课表领域契约，也不要求账号或课表插件。

2.1.1 开发版的成绩使用 `grades.home` 作为服务入口 ID 和应用内路由。宿主为该页注入仅打开固定学校成绩网页的回调，用户主动选择后由系统浏览器处理。 [成绩插件](feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesPlugin.kt) · [官方网页目录](app/src/main/java/com/upcpocket/app/ui/official/OfficialWebLinks.kt)

教务系统独立只读插件使用 `jwxt.home` 作为「学习与空间」服务入口 ID 和应用内路由，与 `timetable.week`、`grades.home` 及空闲教室相互独立。宿主注入 `SchoolAccountReferenceReader`、`UpcJwxtAuthenticator`、`SchoolAccountIdentityVerifier` 与仅打开固定官方教务页（`OfficialWebCatalog.academicSystem`）的回调。 [教务插件](feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/JwxtPlugin.kt)

卓越楼平面图使用 `floorplan.home` 作为「学习与空间」服务入口 ID 和应用内路由。服务搜索和首页固定共用该贡献。楼区、原图图注、有来源依据的楼栋楼层、来源页、房间轮廓和图上房号由插件离线资源提供。单层可选带同一图层来源和宽高坐标系的 `contours` 原图线稿；有单层线稿时使用 EvenOdd 轮廓覆盖房块填色，保留原图门洞，不补画封闭房块描边或浮动房号标签。旧资产缺少 `contours` 时沿用简图渲染。A 栋三层与 B 栋五层仍共用第 5 页线稿，各自的房间由图层及房间下标标识。单层细图视口键包含图层 ID 和宽高；A3/B5 继续使用原共享视口键，旧版简图视口状态不会恢复到新单层细图。没有楼层旁证时显示原图图注。楼层图插件缺失时，宿主省略对应入口和页面。 [平面图插件](feature/floorplan/src/main/kotlin/com/upcpocket/app/floorplan/FloorPlanPlugin.kt)

2.1.0 中，宿主在待办页和待办能力可用时，把同一 `TodoScheduleSection` 装配到所选宿主的 CompositionLocal 槽位：默认注入 `LocalTimetableTodoSlot`，在 `timetable.week` 的滚动区域顶部显示；选择专注页时注入 `LocalFocusTodoSlot`，在计时控制与标签之间显示。上区从 `TodoStore.tasks` 按设备本地日期派生，可在学校账号恢复和课表未同步时使用。选择只保存在宿主 `UiPrefsStore`，缺键回退课表页，不改变待办数据、提醒或系统入口。两个宿主都不可用时两个槽位都不注入；只剩一个宿主且偏好指向缺失页面时，`todo.list` 保留为一级页且不改写偏好。`todo.list` 继续承载完整清单以及通知和组件请求的编辑器。宿主把它作为二级页打开时，通过 `LocalTodoListBack` 提供返回动作。 [课表页](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableScreen.kt) · [专注页](feature/focus/src/main/kotlin/com/upcpocket/app/ui/focus/FocusScreen.kt) · [日程待办](feature/todo/src/main/kotlin/com/upcpocket/app/ui/todo/TodoScheduleSection.kt) · [宿主导航](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt)

2.1.1 开发版通过 `LocalTimetableDisplayPreference` 接收宿主提供的课表展示偏好和写回回调。`ALL` 展示课程及可用的本机日程，`COURSES_ONLY` 隐藏日程待办、个人日程和日期日程入口，并停用该页的日程窗口订阅及计时。两种视图共用课程网格、学期和选周、详情及同步入口。宿主显式传入 `mode = null` 时先展示课程，等偏好恢复后再显示切换控件。控件需要 `onModeChange` 和至少一种日程来源。未注入的调用默认 `ALL`。`UiPrefsStore` 在 `timetable_display_mode` 保存枚举名，缺键或遇到未知值时使用 `ALL`。 [课表页](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableScreen.kt) · [宿主导航](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt)

2.1.0 后开发改动（未发布）：首页与课表页模块支持长按拖动排序。通用容器 `ReorderableModuleColumn` 归 `core:designsystem`，由宿主传入稳定 key、可见项、`scrollState`、`enabled` 与写回回调；课表页通过 `LocalTimetableModuleLayout`（`TimetableModuleLayout`、`TimetableModuleId`）接收宿主顺序、开关与回调，缺省回退 `[TODO_SCHEDULE, PERSONAL_AGENDA, TIMETABLE]`。个人日程与周课表作为独立模块分别排序与渲染，周课表分组托底不包含个人日程卡。顺序只保存在宿主 `UiPrefsStore`，不改变业务数据或触发校园请求；开关关闭时仍按已保存顺序渲染并锁定，写回前在同一 edit 内复核开关。

2.1.2 开发版的 `home-settings` 路由由宿主管理。设备偏好 `home_poem_enabled` 缺键时开启（控制座右铭总开关），`home_motto_mode` 缺键或未知值回退 `RANDOM_POEM`（随机诗句），`home_custom_motto` 保存本机自定义座右铭；`home_hidden_modules` 缺键时显示全部可用模块。隐藏项以稳定的 `HomeModuleId.name` 保存，可见项拖动只填回可见槽位。「常用服务」的显隐独立于固定项，服务页可将其重新开启。

`ReorderableModuleColumn` 的分组重载接收 `itemGrouped: (T) -> Boolean`，为标记的模块在拖动时绘制覆盖整组的托底。原签名沿用单卡轮廓。拖动外观随当前界面材质变化，Material 3 使用实色托底、圆角阴影和主题描边，轻量玻璃使用半透明托底和渐变高光。 [拖动容器](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/ReorderableModuleColumn.kt)

2.1.0 后开发改动（未发布）：外观新增自定义背景与取色卡。`CustomBackgroundStore` 把用户主动选择的图片下采样后保存到私有 `noBackupFilesDir/appearance/custom_background.jpg`，以该 JPEG 为唯一事实来源；导入与清除由存储层互斥串行，成功后 `revision` 变更流通知宿主和设置页重新读盘，`UiPrefsStore` 只保存可见度 `custom_background_opacity` 与取色卡种子色 `custom_theme_seed_argb`。`GlassEnvironment(backgroundImage, backgroundOpacity)` 接收解码后的背景图；`LocalHasCustomBackground` 与 `appScaffoldContainerColor()` 让页面容器在存在背景图时透明，`ThemePreset.CUSTOM` 与 `MaterialYouScheme.extractSeedColors` 提供取色卡配色。

2.1.0 开发版校园地图贡献一个服务目录入口，服务页和首页固定共用 `CampusMapPlugin.ROUTE`。宿主用 `initialCampus: suspend () -> CampusId` 注入常用校区。常用校区为「全部」时，打开地图默认展示唐岛湾，页面内切换仅作用于本次浏览。

校园通讯录的服务入口和首页固定共用 `directory.home`。宿主注入常用校区，「全部」对应空校区筛选。通讯录通过 `DirectoryCampusMap` 向宿主提供选定的校区和地点 ID。宿主将其交给已激活的 `CampusMapPlaceRequests`，由地图在指定校区精确选点。课表继续使用原有的地点文字请求。模块内部的 `FacultyRepository` 仅在用户切换到「教师名录」或搜索时按需读取 `assets/faculty/` 并校验 `https://*.upc.edu.cn` 外链，保持「办公单位」路径零额外 I/O。

公开培养方案插件（[CurriculumPlugin](feature/curriculum/src/main/kotlin/com/upcpocket/app/curriculum/CurriculumPlugin.kt)）贡献免登录离线服务入口与页面路由 `curriculum.home`（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.STUDY`），不依赖账号、网络会话或 `:feature:jwxt`，仅从随包 `assets/curriculum/` 读取结构化培养方案并在用户确认时调用系统浏览器打开 `https://*.upc.edu.cn/...#page=N` 官方 PDF。

## 界面材质

界面风格默认 Material 3，可选轻量玻璃（`UiStyle.LIQUID_GLASS`，opt-in 且真机性能尚未验证）与「石油大学」（`UiStyle.UPC`，以 `#133F62` 校色体系配合深浅中性底色，校园卡余额页使用校徽样式）。首页两校区日夜实景头图在所有界面风格下通用，仅受「首页时段头图」开关与自定义背景退让规则控制。界面风格偏好由宿主 `UiPrefsStore` 的 `app_ui_style` 键保存，旧候选的 `ui_style` 键不读取也不清除。界面风格不改变四类桌面组件的外观，组件样式继续由各自 Provider 身份与组件设置决定。

宿主通过 [GlassEnvironment](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/GlassSurfaces.kt) 提供主题采样源。界面使用 `GlassCard`、`GlassSurface` 和设计系统的玻璃控件，继续向原生 Material 组件传递启用、选中、焦点与点击状态。自绘容器可使用 `Modifier.glassPane`。窗口内容可使用 `GlassNestedSurface`，限制嵌套控件对主题层的光学采样。宿主可通过 `glassThemeBackdrop()` 取得同窗口的主题采样源，用于选中水滴的交互折射。光学底栏用于 API 33 及以上，API 31–32 回退现有 Material 3 底栏。

浮层提示可将 `rememberGlassSnackbarBackdrop()` 的结果传给 `GlassSnackbarHost`，并在同一视图内仅对其下方内容使用 `recordContent`。原生 SnackbarHost 管理队列、超时及进出场，采样在提示退出后停止。

## 账号状态与受控身份

所有公开类型来自 [SchoolAccount.kt](core/account-api/src/main/kotlin/com/upcpocket/app/account/api/SchoolAccount.kt)。账号 API 不返回密码或通用解密器。

| 契约 | 参数/返回 | 调用约定 |
| --- | --- | --- |
| `SchoolAccountGate.state` | `StateFlow<SchoolAccountState>` | 本机状态、代次、脱敏信息、清理标志和固定错误码；非学校认证状态 |
| `SchoolAccountState.captureRequestToken()` | `AccountRequestToken?` | 仅已保存且代次有效时捕获；发布前配合 `isCurrent(token)` 与业务清理门闩检查 |
| `SchoolAccountStudentIdentityReader.studentIdentity` | `StateFlow<SchoolStudentIdentity?>` | 内部 accountId、受控本人学号、凭据代次；无效学号或阻断时 null |
| `SchoolAccountReferenceReader.accountReference` | `StateFlow<SchoolAccountReference?>` | 内部 accountId 与代次；不要求登录名为纯数字，供课表等隔离归属 |
| `SchoolAccountIdentityVerifier.verifyLoginName(expectedAccountId, expectedCredentialGeneration, candidateLoginName)` | suspend；`SchoolAccountIdentityCheck` | 比较学校返回身份；MATCH/MISMATCH/CHANGED/UNAVAILABLE，不暴露已存登录名 |
| `SchoolAccountReader.restore()` | suspend；Unit | 宿主触发本机恢复，不主动登录全部业务 |
| `SchoolAccountAdmin.save(account: String?, password: CharArray)` | suspend；`SchoolAccountWriteResult` | 当前输入交设置页持有；Success 仅本机提交成功，Failure 为固定 `SchoolAccountErrorCode` |
| `SchoolAccountAdmin.delete()` / `retryCleanup()` | suspend；`SchoolAccountWriteResult` | 由账号设置持有；完成必要失效协调，失败不能假装清理已完成 |
| `SchoolAccountInvalidator.invalidate(request: AccountInvalidationRequest)` | suspend；`AccountInvalidationResult` | request 含原因、范围、新旧代次；幂等，只返回固定失败，不携带异常原文 |

`SchoolAccountController` 合并 reader/admin，但不作为业务插件的通用管理能力。`blocksPersonalSessions` 在 LOADING、cleanupRequired、SWITCHING、UPDATING、REMOVING 时阻断个人会话。`SESSIONS_ONLY` 与 `PERSONAL_DATA` 决定清会话或连同归属个人数据清理；消费者不能按界面短文案推断范围。

`SchoolAccountId` 为内部不可逆标识，不是学校官方身份。2.0.8 的 `StudentIdFormat` 统一接受整串 8–16 位 ASCII 数字，以及大写 S/Z/M 加 8 位数字、TS 加 9 位数字、BY 加 10 位数字。2.1.2 开发版补充大写 BZ 加 8 位数字。受控身份、卡业务 CAS 和流水本人核验共用该规则；不截取前缀、不自动改变大小写，学校返回身份必须完整一致。前缀取自已核对的校方学号示例。研究生学号的学校端校园卡业务仍待实测，真实身份字段不得写入诊断。 [校方学号格式依据](https://cmee.upc.edu.cn/2025/1011/c21211a473147/page.htm)

## 受控认证

[SchoolCredentialAccess.withLoginCredential(block)](core/account/src/main/kotlin/com/upcpocket/app/account/SchoolCredentialAccess.kt) 只供 `upc-auth` 以 `RestrictedSchoolCredentialUse` opt-in 调用，返回 `SchoolCredentialUseResult<T>`；暂用 `SchoolLoginCredential` 由作用域释放/清零。普通 feature、页面、组件和 Worker 不得获得它。

[TimetableAuthenticator](core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcAuthModels.kt) 的精确签名：

```kotlin
suspend fun authenticate(
    expectedAccountId: SchoolAccountId,
    expectedCredentialGeneration: Long,
): UpcAuthResult
```

`Success` 返回业务 Cookie 列表；`Failure` 返回固定 `UpcAuthFailure`，仅 `INTERACTION_REQUIRED` 可带学校正常登录入口。失败枚举区分凭据、交互、网络、TLS、上游、协议、账号不可用/变化、访问拒绝。结果到达后调用方仍复核账号及代次，不能只凭 Success 持久化。

[GradesAuthenticator](core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcGradesAuthenticator.kt) 使用相同的账号与代次入参，并建立独立的成绩会话。认证适配校验 CAS 的成绩回调，成绩服务仅对学校成绩接口使用业务 Cookie。当前响应的归属依据本次认证会话与本机账号引用。

校园卡、libseat、超星、石光、e站通与教务系统各有业务结果/适配接口，不强制套用课表结果类型。入口索引：[UpcCardAuthenticator](core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcCardAuthenticator.kt)、[LibraryAccountAuthenticator](feature/library/src/main/kotlin/com/upcpocket/app/library/LibraryAccountAuthenticator.kt)、[ChaoxingAccountAuthenticator](feature/library/src/main/kotlin/com/upcpocket/app/library/ChaoxingAccountAuthenticator.kt)、[石光认证契约](core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcShiguangAuthModels.kt)、[e站通认证契约](core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcServicePortalAuthModels.kt)、[教务认证契约](core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcJwxtAuthModels.kt)。`UpcJwxtCookie` 限定 `jwxt.upc.edu.cn` 与 `/`、`/jsxsd` 路径，经 `/sso.jsp` 观测有效 HSTS 后再升级 CAS 回调，单次提交密码且不泄漏 CAS Cookie。业务 token/Cookie 均为敏感值，不输出结果对象作调试记录。

## 业务能力与系统消费者

这些能力由 app 装配并交给页面、首页或系统入口，不是 feature 之间直接引用实现的许可。新增跨 feature 协作应先设计小型独立契约。

| 公开入口/源码 | 典型调用与结果 | 注意事项 |
| --- | --- | --- |
| [CardBalanceService](feature/card/src/main/kotlin/com/upcpocket/app/card/CardBalanceService.kt) | `suspend prepare()`、`cached(): DirectCardSnapshot?`、`refreshCurrent(): DirectCardSnapshot`、`readWidgetState(): CardWidgetRead`、`observeMonthlySummaryRead(month: YearMonth)`、`clearCache()` | 查询目标来自受控账号。月度订阅只读当前绑定的本机汇总，区分无绑定、清理中、读取失败和读取成功。`Ready(null)` 表示该月没有可用汇总。清理涵盖余额快照、采样和月度汇总 |
| [DirectCardSnapshot](feature/card/src/main/kotlin/com/upcpocket/app/data/ecard/DirectCardBalance.kt) | 原始 `balanceCents`/`transitionCents`、格式化 `balanceText`/`transitionText`；新增派生 `totalBalanceText` | 总额以十进制相加，页面与组件用总额为主值、小字展示过渡余额；不改原始字段含义或持久化格式 |
| [PowerService](feature/power/src/main/kotlin/com/upcpocket/app/power/PowerService.kt) | 电量查询、`cachedRead()` 与快照流 | 首页区分暂无快照和读取失败。常用校区为古镇口且确认没有唐岛湾缓存时，打开古镇口学校页面 |
| [TimetableService](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt) | `state`、`todayState`、`suspend open()`、`refresh()`、`selectTerm(term)`、`selectWeek(week: Int)`、`fetchSelectedWeek()`、`refreshToday()`、`readHomeWeekCache(anchorDate: LocalDate)`、`readWidgetSnapshot()` | `open()` 与缓存命中切换零联网；`refresh()` 联网核对当前学期/周并刷新首页/组件；`fetchSelectedWeek()` 按需单周拉取；查看周与今日分离，`refreshToday` 仅恢复本机数据 |
| [GradesService](feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesService.kt) | 恢复当前账号的成绩快照，用户主动同步学校可查学期，按账号失效范围清理 | 各学期的完整结果独立更新，快照同时保存部分失败的范围。筛选由界面根据已加载的快照完成 |
| `CampusMapCapabilities.PLACE_REQUESTS` | `CampusMapPlaceRequests.offer(location: String)`、`offer(campus: CampusId, placeId: String)` | 宿主从活动插件解析并在内存中交给地图页。第一种用于课表的地点文字，第二种用于通讯录的已关联地址。两种请求都由用户主动触发 |
| [TodoStore](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoService.kt) | `tasks: Flow<List<TodoTask>>`；原 `add(title, reminderAt)` / `edit(id, title, reminderAt)` 保留，新增带 `dueAt: Long?` 的重载；`delete(id): TodoTask?` | 截止与提醒独立；原新增无截止，原编辑保留已有截止，新编辑可显式清除；写入维护 revision；失败不捏造已保存任务 |
| `TodoStore.setCompletedIfRevision(id: String, revision: Int, completed: Boolean): TodoTask?` | suspend；成功条件更新后返回任务，否则 null | 提醒/撤销旧动作必须守住 revision，不能退化成无条件更新 |
| `TodoStore.snapshot` / `supportsOrdering`（2.1.1 开发版） | `Flow<TodoSnapshot>` 同时包含任务和排序，完整列表与日程共用 | Room 在同一次读事务取得任务、模式和各项排序记录。旧 Store 默认日期模式，排序控件按排序能力显示 |
| `TodoStore.setSortMode` / `moveTask(id, direction, expectedNeighborId)` | 选择模式或按当前同组邻居换位，返回请求是否生效 | 换位事务复核手动模式、任务和相邻位置，只更新独立排序记录 |
| `TodoStore.add/edit(..., importance)` / `setImportance` | 可在内容保存时指定重要程度，也可只更新重要程度 | 内容和重要程度共用写事务。纯重要程度修改保留提醒时刻、发送状态和 revision |
| `TodoStore.deleteWithOrder` / `restoreWithOrder` | 删除与撤销通过 `TodoDeletedTask` 携带任务、重要程度和手动位次 | 同一事务写任务和其排序记录。恢复时拒绝覆盖已存在的任务 |
| `TodoCapabilities.personalSchedule` (`todo.schedule`) | [PersonalScheduleStore](feature/todo/src/main/kotlin/com/upcpocket/app/todo/PersonalSchedule.kt) 按 `observeWindow(fromInclusive, untilExclusive)` 订阅本机日程，窗口使用毫秒时点 | 记录使用独立 ID 与 `revision`。编辑和删除按当前版本提交，冲突时由表单保留草稿并提示 |
| [LibraryService](feature/library/src/main/kotlin/com/upcpocket/app/library/LibraryService.kt) / [ChaoxingService](feature/library/src/main/kotlin/com/upcpocket/app/library/ChaoxingService.kt) | 各系统会话、本人验证、读取与受控提交 | 两套协议/结果不混用，未知提交保持防重 |
| [FocusService](feature/focus/src/main/kotlin/com/upcpocket/app/focus/FocusService.kt) | 本机计时/记录能力 | 独立于学校账号，Room 历史兼容 |
| [ShiguangService](feature/shiguang/src/main/kotlin/com/upcpocket/app/shiguang/ShiguangService.kt) / [ServicePortalService](feature/service-portal/src/main/kotlin/com/upcpocket/app/serviceportal/ServicePortalService.kt) | 各自只读查询/分页与 UI 状态 | 失败、有效空、部分结果与登录回退分别表达 |
| [JwxtService](feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/JwxtService.kt) | `openSection`、`closeSection`、8 类子模块按需查询、`invalidateForAccount(scope)` | 建立会话前必先经 `/jsxsd/grxx/xsxx` `#xjkpTable` 学号核验；首版纯内存，换号/改密即清；单次失效最多重认证一次 |

各能力键在所属 `*Plugin.kt` 中声明，修改前检查所有引用。稳定 route/entry/action/provider/Worker 标识也会被通知、桌面和系统持久化任务消费；修改需兼容策略，不能只改 UI 调用处。

宿主学习平台二级页使用 `learning-platforms` 路由和 `official.learning_platforms` 首页固定 ID。页面从固定 HTTPS 目录向系统发送浏览器 Intent。该入口默认未固定，用户的选择与其他常用服务一起保存。 [学习平台目录](app/src/main/java/com/upcpocket/app/ui/learning/LearningPlatforms.kt)

课表页和首页时间轴的课程详情通过宿主注入的 `TimetableCampusMap.select(location: String): PluginRouteId` 提交地点并打开地图。地图插件缺失时，详情省略地图操作。收到同名、不明确或只含房间编号的地点时，由用户在地图中核对候选。

校园卡详情注册 `card.balance`。首页账户卡和固定系统入口 `WidgetLaunchTarget.CARD_BALANCE` 统一打开该页，插件页未注册时系统入口回首页。页面在前台就绪时，对该导航条目中的当前有效绑定自动尝试刷新一次直连余额。服务在请求与提交时复核账号代次和清理状态。月度消费仍从余额页手动同步，流水页通过插件内存预选月份。 [宿主导航](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt) · [余额服务](feature/card/src/main/kotlin/com/upcpocket/app/card/CardBalanceService.kt)

Todo 新增 `pendingCreateRequest: StateFlow<String?>`、`openCreate(): String`、`openCreate(requestId: String): Boolean` 与 `consumeCreateRequest()`，与原任务打开请求分别消费；只有活动页面打开编辑器。`TodoLaunchContract` 的新建/打开只接受完整 UUID 分组，合法大小写规范为同一 UUID，拒绝 `UUID.fromString` 宽松接受的缩写。`readWidgetSnapshot(maxVisibleRows: Int = 4)` 异步读取本机库，区分 `NotRestored`、`ReadFailed` 与 `Ready(tasks, incompleteCount)`；Ready 空列表才是有效空，总数包含全部未完成任务。`onTasksChanged` 是宿主注入的窄本地刷新回调，覆盖存储/revision 的成功变化、首次恢复成功与首次恢复失败的状态更新，不向 feature 暴露 AppGraph；回调失败不改变已提交结果。

个人日程的时间窗包含起点、排除终点。宿主从最终激活的待办插件取得日程能力，将窗口订阅和打开编辑器的动作交给课表 UI。`AgendaEditorHost` 接收所选日期及其时区，或接收已有日程的 ID。日程表单统一按 `Asia/Shanghai` 录入，课表和首页按上海日期订阅，日程待办按设备本地日期订阅。日程写入只更新个人日程表。 [能力声明](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoPlugin.kt) · [Room 数据库](feature/todo/src/main/kotlin/com/upcpocket/app/todo/data/TodoDatabase.kt)

首页 `HOME_TIMETABLE` 区域读取当前账号连续七天的课表缓存覆盖，并按选中的日期合并同一天的个人日程。缓存缺失、读取失败、学期外和完整同步后无课分别处理。选日不调用课表联网入口，也不改变课表页的学期和周次。 [课表服务](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)

[TodoWidgetRenderer](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoWidgetRenderer.kt) 只接收本机摘要、实际尺寸派生的 `TodoWidgetLayout` 和宿主提供的 `TodoWidgetActions`；最多四行，总数不限于可见行。标题/数量、正文、新建与完成分别绑定动作，完成使用 `setOnCheckedChangeResponse`，PendingIntent 的身份/可变性与实例验证归宿主；null 摘要表示插件不可用，不等同有效空。

[WidgetAppearance](core/designsystem/src/main/kotlin/com/upcpocket/app/designsystem/WidgetAppearance.kt) 的全局偏好识别 `SOLID`、`TRANSLUCENT`、`GLASS`，缺键或未知值回退近实底。宿主按 Widget ID 的 Provider 给独立玻璃版传入 `FROSTED_GLASS`，给原组件传入 `UiPrefsStore` 异步恢复的全局偏好。`WidgetRenderSupport.applyAppearance(views, rootViewId, appearance)` 设置静态背景，`WidgetAppearance.textColorResource` 为磨砂背景选择次要文字与状态颜色资源。两种 Provider 共用 renderer、数据发布屏障和每类刷新任务。电量的显式刷新动作指向实际 Provider，待办完成校验两个同类 Provider 的当前实例归属。待办文字用资源 ID 交 Launcher 解析，校园卡、电量和课表的部分文字由应用渲染时解析。保存全局外观只触发本地重绘。

2.0.7 第二部分组件调度仍由宿主拥有：课表边界和 30 分钟兜底只调用本地快照/恢复路径，不能把 `open()` 或前台联网刷新放入自动周期；校园卡 30 分钟联网读取仅在有组件时保留，目标执行时从当前受控绑定取得。移除课表/校园卡刷新按钮时须联查正式宿主、debug 预览及 renderer 测试消费者；旧系统组件和动作身份保持兼容，电量刷新及全部整卡导航保留。

2.0.9 开发版的课表组件沿用首页的分钟口径，使用一次上海时区时刻判定快照日期、当前课程和剩余分钟。有可靠起止时间且正在上课时，宿主在同一课表本地任务中安排下一个整分钟。实际执行时重新读取本机快照和时钟，因此系统延迟后会直接显示当时的课程状态。 [课表组件开发记录](docs/design/2.0.9-update-plan.md#今日课表组件显示剩余上课时间)

2.1.0 的 `TimetableService.readWeekWidgetSnapshot()` 从当前账号缓存取出上海实际日期所在的周日至周六，按天给出覆盖状态和课程名、节次。相邻成功周可按实际日期补齐。完整覆盖且无课才是空周。宿主使用 `isWeekWidgetSnapshotCurrent()` 在发布前复核账号绑定、读取版本和日期，周组件整卡沿用 `WidgetLaunchTarget.TIMETABLE`。 [课表服务](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)

2.1.1 的「今明课表」和「本周课表」可通过 `readCalendarWidgetSnapshots()` 共用一次本机缓存读取。今明快照按上海日期查找今天和次日各自的覆盖，周六的次日可来自另一教学周。每一天分别报告课程、已同步无课、未同步、学期外、冲突或读取失败。`isTodayTomorrowWidgetSnapshotCurrent()` 在发布前复核账号、凭据、业务与缓存代次、读取版本和日期。整卡沿用不可变的课表导航动作。 [课表服务](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)

## Web 本机导入契约

[`web/`](web/) 是静态站点，没有本项目提供的远程接口。课表导入、日程、待办、专注和偏好使用浏览器本机能力。通讯录、地图、卓越楼 A/B 矢量图层和第 5 页共用线稿是随站资源。校历显示固定官方原图，其他学校业务由官方页处理。

来源：[V3 解析器](web/timetable-import.js)、[本机存储](web/timetable-store.js)、[IndexedDB 封装](web/db.js)、[课表页面](web/timetable.js)。

| 契约 | 输入与结果 | 约定/错误 |
| --- | --- | --- |
| V3 学期导出 | JSON 对象须含 `version: 3`、`encoding: "UTF-8"`、空的 `errors` 数组、学期信息、`totalWeeks` 与等长 `weeks` | 文件上限 16 MiB、最多 30 周；周编号唯一且连续，每周七天日期与课程字段完整；课程节次 1–14，1–12 节使用官方作息，13–14 节时刻待确认。任一校验失败整体拒绝，保留旧课表 |
| 文件读取 | `readSemesterFile(file)`、`readSemesterText(text)` 返回同一 `Semester` 结构 | 严格 UTF-8；损坏字符、空文件、非 JSON 或版本不符抛出 `TimetableImportError`；不把缺失周当成成功空周 |
| 本机保存 | `saveTimetableSemester(semester)` 以学年和学期为键写入 IndexedDB `timetableSemesters` | 在事务提交成功后才返回；同一学期整体替换；`deleteTimetableSemester(key)` 只删除选中学期 |
| `todos` / `focusState` / `focusHistory` | IndexedDB 数据库 `upc-pocket` 的对象仓库 | 待办与专注独立于学校账号；专注到点或提前结束时在同一事务内生成历史并清除活动状态 |
| 个人日程 | IndexedDB v3 新增日程仓库，保存日期、起止时刻、标题、可选地点 | 沿用 `upc-pocket`。新旧仓库分离。日程按上海校园日期显示，事务提交后才更新界面 |
| 校园入口 | `#directory`、`#learning`、`#official`、`#map?place=…`、`#floorplan?room=…`、`#calendar` | 链接都支持直接打开。地图地点可以是公开点位 ID 或搜索词，房号筛选只匹配图中印出的编号 |
| 校园与外观偏好 | 浏览器 `localStorage`。常用校区为 `all`、`tdw` 或 `gzk`，服务固定按稳定 ID 保存 | 旧数据缺字段时读取默认值。主动取消所有固定项时保留空集合 |
| `.ics` 预览 | [ical.js 2.2.1](web/vendor/ical.js) 按需导入，解析结果只留在页面内存 | 离线且此前未加载解析器时提示先联网；关闭页面不保留预览。许可证见 [`ical-LICENSE`](web/vendor/ical-LICENSE) |

静态资源的离线缓存由 [`web/sw.js`](web/sw.js) 按部署范围和版本维护；`.ics` 解析器与 Safari 书签脚本按需缓存，不随安装预下载。修改静态资源需同步缓存版本。见 [ADR 008](docs/adr/008-ios-pwa-local-data-and-school-links.md)与 [ADR 009](docs/adr/009-web-semester-timetable-import.md)。

## 错误与验证约定

边界返回固定错误或清晰异常语义，禁止用任意上游自由文本作为公共错误或诊断。空值表示的不可用、未查过或条件更新失败，以对应接口定义为准；不能跨接口假设 null 等于成功空集合。异步结果在最终提交前重新核对上下文。

修改契约后，按 [CONTRIBUTING](CONTRIBUTING.md) 运行受影响生产者/消费者验证及模块边界；本机/Mock、设备和真实校园证据分别记录。公开面变化同步本文；重大边界变化记录 ADR，避免以一次接口整理扩大产品或学校写操作权限。
