# 仓库内部契约

> **当前公开源码边界（2026-12-08）**：校内认证及业务网络实现、签名、学校登录网页注入、校园地图与卓越楼平面图数据已闭源移除；原模块和路由保留可编译契约，在线操作固定返回闭源失败，不建立学校网络请求。本文后续在线流程为历史实现背景，不能作为当前可用性说明。已同步课表/成绩/余额/电量的本机缓存、组件渲染、本地账号清理、公开培养方案、通讯录、学习平台、待办与专注继续保留。小石子提供离线公开培养方案、校历、洗衣说明与公开通讯录；关闭的工具固定拒绝，不解析身份或业务能力。历史 Release、标签与验收 APK 原字节保持不变。

本文索引宿主、基础模块和 feature 之间使用的 Kotlin 契约，包含 2026-11-22 核对的 2.1.0 日程待办位置（课表/专注）。项目没有自建校内业务中转 REST 服务，学校业务由客户端直连对应服务或固定官方页面处理（`2.2.4` 开发中新增的免登录失物招领独立对接 `services/lost-found/` Go 服务，见 [ADR 012](docs/adr/012-lost-and-found-community-service.md)；食堂评价独立对接 `services/dining/` Go 服务，见 [ADR 013](docs/adr/013-dining-review-service-and-email-auth.md)；课程评价独立对接 `services/course-eval/` Go 服务并与食堂共用 `:core:community-auth`，见 [ADR 015](docs/adr/015-course-eval-and-unified-community-auth.md)；原 `web/` 静态网页版已于 2026-12-02 移除，iOS 端见独立仓库 [UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS)）。学校私有协议细节属于各业务适配，不在此复制带身份的请求或会话。完整签名与默认值见源码。公共契约变更需同步文档和消费者，整体模块边界见[架构](ARCHITECTURE.md)。

## 插件、能力与 UI

来源：[PluginDescriptor.kt](core/plugin-api/src/main/kotlin/com/upcpocket/app/plugin/api/PluginDescriptor.kt)、[PluginId.kt](core/plugin-api/src/main/kotlin/com/upcpocket/app/plugin/api/PluginId.kt)、[PluginRuntime.kt](core/plugin-runtime/src/main/kotlin/com/upcpocket/app/plugin/runtime/PluginRuntime.kt)。

| 契约/调用 | 输入与返回 | 约定/错误 |
| --- | --- | --- |
| `PluginDescriptor` | `id`、`version`、`hostApi` 区间、`dependencies`、`capabilities` | 当前宿主 API 为 1；描述静态公开信息；稳定 ID 带归属；不含业务数据 |
| `Plugin.descriptor` / `capabilities()` | 描述符；`List<PluginCapability>` | 实际能力 ID 与描述符一致，值类型匹配 `CapabilityKey<T>` |
| `PluginFactory.create(): Plugin` | 无参数，由宿主闭包注入依赖 | 仅内存装配，不联网或写业务文件；不反射发现 |
| `PluginRuntime.register(descriptor, factory): PluginRuntime` | 描述符与工厂 | 重复注册不覆盖；后续 plan/start 检查兼容、依赖与初始化 |
| `PluginRuntime.plan(): PluginPlan` | 有序插件与固定诊断 | `isValid` 表示诊断为空；不是业务可用性证明 |
| `PluginRuntime.start(): PluginStartResult.Started` | 激活集合及诊断 | 失败插件/传递必需依赖被隔离；宿主决定 debug 报错或 release 降级 |
| `ActivePlugins.capability(key: CapabilityKey<T>): T?` | 具体类型的能力键 | 可选插件缺失返回 null；系统入口处理不可用，不绕过停用直接实例化 |

[PluginAppLifecycle](core/plugin-api/src/main/kotlin/com/upcpocket/app/plugin/api/PluginAppLifecycle.kt) 的 `onAppCreated()` 和 `onAppStart()` 分别处理已激活插件的轻量初始化与本机恢复。插件被隔离时，宿主调用默认空实现的 `onAppDeactivated()`。插件在该回调撤销自己发布的进程入口并释放后台资源，清理失败记录脱敏诊断。

[PluginUi.kt](core/plugin-ui/src/main/kotlin/com/upcpocket/app/plugin/ui/PluginUi.kt) 的 `PluginUiContributor.contribute(registry)` 添加 `PluginEntry`、`PluginPage`、`PluginSection`、`PluginBottomNav`；registry 校验重复 ID/路由和归属后构建 `PluginUiSnapshot`。宿主负责 fork/原子合并及失败隔离。`PluginPageHost.open(route: PluginRouteId)`、`back()`、账号设置入口是窄导航面；feature 不拿任意宿主 NavController。`LocalPluginPageActive` 表示可执行前台动作，`LocalDockClearance` 表示宿主悬浮导航留白。

2.0.8 增加 `UiSurface.SERVICE_DIRECTORY`，`PluginEntry.category: UiCategory = GENERAL` 和 `keywords: String = ""` 作为分类/搜索元数据；分类为学习与空间、校园生活、校务与成长、常用工具。稳定 ID 和路由保持；服务目录与首页固定共用贡献，不复制业务状态。宿主 `official.calendar` 是固定公开外链服务，不塞入课表领域契约，也不要求账号或课表插件。

2.2.4 开发中的失物招领插件（[LostFoundPlugin](feature/lost-found/src/main/kotlin/com/upcpocket/app/lostfound/LostFoundPlugin.kt)）在共享源码中注册 `PluginId("lostfound")`、路由与入口 `lostfound.home`（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.GENERAL`），默认不加入首页固定列表。宿主仅注入 `initialCampus: suspend () -> LostFoundCampus?`，不注入账号或校内能力；模块构造零联网，仅在 `LocalPluginPageActive` 为 true 时访问 `https://lostfound.upcpocket.cn`。`LostFoundService.submitPost` 返回密封结果 `LostFoundSubmitOutcome`（`PublishedAndSaved` / `PublishedCredentialSaveFailed` / `ResultUnknown` / `Rejected`），`LostFoundLocalStore` 显式区分 `Loaded`/`Unreadable` 与 `Saved`/`Failed`（不自动删除无法解密的密文文件）。公开契约与错误码详见[失物招领设计计划](docs/design/2026-12-25-lost-and-found-plan.md)。

2.2.4 开发中的食堂评价插件（[DiningPlugin](feature/dining/src/main/kotlin/com/upcpocket/app/dining/DiningPlugin.kt)）在共享源码中注册 `PluginId("dining")`、路由与服务目录入口 `dining.home`（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.LIFE`、`order = 18`），并贡献底部 Tab `dining.tab`（`order = 8`、`UiIcon.DINING`、`label = "食堂"`）。宿主在 `UiPrefsStore` 保存 `dining_bottom_tab_enabled`（默认 `true`）；关闭后底栏移除 `dining.tab`，`dining.home` 仍作为二级页注册并通过 `LocalDiningPageBack` 接收返回回调。插件零学校账号耦合，复用 `:core:community-auth` 统一校园邮箱会话，构造零联网，仅在 `LocalPluginPageActive` 为 true 时访问 `https://dining.upcpocket.cn`。契约详见[食堂评价设计计划](docs/design/2026-12-26-dining-review-plan.md)。

2.2.4 开发中的课程评价插件（[CourseEvalPlugin](feature/course-eval/src/main/kotlin/com/upcpocket/app/courseeval/CourseEvalPlugin.kt)）在共享源码中注册 `PluginId("courseeval")`、路由与服务目录入口 `courseeval.home`（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.STUDY`、`order = 7`、`UiIcon.COURSE_EVAL`、`title = "课程评价"`），不贡献底部 Tab，并暴露 `CourseEvalCapabilities.searchRequests` 供宿主桥接。宿主 `AppGraph` 按需向 `TimetablePlugin`（`TimetableCourseEval`）、`CurriculumPlugin`（`CurriculumCourseEval`）与 `DirectoryPlugin`（`DirectoryCourseEval`）注入可选检索跳转，实现「查课程评价」直达且零 feature 互依赖。插件复用 `:core:community-auth`，写评价固定携带 `X-Rating-Version: 2`，文字评论按 `/api/v1/meta` 的 `commentsEnabled` 动态显示；仅在 `LocalPluginPageActive` 为 true 时访问 `https://eval.upcpocket.cn`。契约详见[课程评价设计计划](docs/design/2026-12-27-course-eval-plan.md)与 [ADR 015](docs/adr/015-course-eval-and-unified-community-auth.md)。

2.1.1 开发版的成绩使用 `grades.home` 作为服务入口 ID 和应用内路由。宿主为该页注入仅打开固定学校成绩网页的回调，用户主动选择后由系统浏览器处理，源码见[成绩插件](feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesPlugin.kt)与[官方网页目录](app/src/main/java/com/upcpocket/app/ui/official/OfficialWebLinks.kt)。

教务系统独立只读插件使用 `jwxt.home` 作为「学习与空间」服务入口 ID 和应用内路由，与 `timetable.week`、`grades.home` 及空闲教室相互独立。宿主注入 `SchoolAccountReferenceReader`、`UpcJwxtAuthenticator`、`SchoolAccountIdentityVerifier` 与仅打开固定官方教务页（`OfficialWebCatalog.academicSystem`）的回调，源码见[教务插件](feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/JwxtPlugin.kt)。

古镇口教学楼平面图（原卓越楼平面图）使用 `floorplan.home` 作为「学习与空间」服务入口 ID 和应用内路由。服务搜索和首页固定共用该贡献。楼区、原图图注、有来源依据的楼栋楼层、来源页、房间轮廓和图上房号由插件离线资源提供。单层可选带同一图层来源和宽高坐标系的 `contours` 原图线稿及可选 `contourMode`；卓越 A/B 图层不带 `contourMode`，使用 EvenOdd 轮廓覆盖房块填色，保留原图门洞，不补画封闭房块描边或浮动房号标签；惟实楼（C2）图层显式设置 `contourMode: "stroke"`，按原查看器图层顺序绘制走廊地面及细边线、楼梯/电梯填色及边线、房块填色及细描边，最后以描边绘制 `contours` 线稿（不填充闭合轮廓，避免大面积实心盖块）；C2 房号及楼梯/电梯标记按屏幕宽高自适应字号（房号 `6.5–11 sp`、` / ` 分行），选中房号额外显示高亮描边与标签。旧资产缺少 `contours` 时沿用简图渲染。卓越 A 三层与卓越 B 五层仍共用第 5 页线稿，各自的房间由图层及房间下标标识。单层细图视口键包含图层 ID、宽高与描边模式（描边模式为 `linework-stroke-v1`），普通切楼/切层默认整图居中缩放 1 倍；A3/B5 继续使用原共享视口键，旧版视口状态不会串用到新单层细图或新描边模式。没有楼层旁证时显示原图图注。搜索索引图上完整印出的卓越 A/B 房号和惟实楼三位数字（可带字母后缀）房号。楼层图插件缺失时，宿主省略对应入口和页面，源码见[平面图插件](feature/floorplan/src/publicOss/kotlin/com/upcpocket/app/floorplan/FloorPlanPlugin.kt)。

2.1.0 中，宿主在待办页和待办能力可用时，把同一 `TodoScheduleSection` 装配到所选宿主的 CompositionLocal 槽位：默认注入 `LocalTimetableTodoSlot`，在 `timetable.week` 的滚动区域顶部显示；选择专注页时注入 `LocalFocusTodoSlot`，在计时控制与标签之间显示。上区从 `TodoStore.tasks` 按设备本地日期派生，可在学校账号恢复和课表未同步时使用。选择只保存在宿主 `UiPrefsStore`，缺键回退课表页，不改变待办数据、提醒或系统入口。两个宿主都不可用时两个槽位都不注入；只剩一个宿主且偏好指向缺失页面时，`todo.list` 保留为一级页且不改写偏好。`todo.list` 继续承载完整清单以及通知和组件请求的编辑器。宿主把它作为二级页打开时，通过 `LocalTodoListBack` 提供返回动作，相关源码见[课表页](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableScreen.kt)、[专注页](feature/focus/src/main/kotlin/com/upcpocket/app/ui/focus/FocusScreen.kt)、[日程待办](feature/todo/src/main/kotlin/com/upcpocket/app/ui/todo/TodoScheduleSection.kt)与[宿主导航](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt)。

2.1.1 开发版通过 `LocalTimetableDisplayPreference` 接收宿主提供的课表展示偏好和写回回调。`ALL` 展示课程及可用的本机日程，`COURSES_ONLY` 隐藏日程待办、个人日程和日期日程入口，并停用该页的日程窗口订阅及计时。两种视图共用课程网格、学期和选周、详情及同步入口。宿主显式传入 `mode = null` 时先展示课程，等偏好恢复后再显示切换控件。控件需要 `onModeChange` 和至少一种日程来源。未注入的调用默认 `ALL`。`UiPrefsStore` 在 `timetable_display_mode` 保存枚举名，缺键或遇到未知值时使用 `ALL`，源码见[课表页](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableScreen.kt)与[宿主导航](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt)。

2.1.0 后开发改动（未发布）：首页与课表页模块支持长按拖动排序。通用容器 `ReorderableModuleColumn` 归 `core:designsystem`，由宿主传入稳定 key、可见项、`scrollState`、`enabled` 与写回回调；课表页通过 `LocalTimetableModuleLayout`（`TimetableModuleLayout`、`TimetableModuleId`）接收宿主顺序、开关与回调，缺省回退 `[TODO_SCHEDULE, PERSONAL_AGENDA, TIMETABLE]`。个人日程与周课表作为独立模块分别排序与渲染，周课表分组托底不包含个人日程卡。顺序只保存在宿主 `UiPrefsStore`，不改变业务数据或触发校园请求；开关关闭时仍按已保存顺序渲染并锁定，写回前在同一 edit 内复核开关。

2.2.0 开发版的 `home-settings` 路由由宿主管理。设备偏好 `home_poem_enabled` 缺键时开启（控制座右铭总开关），`home_motto_mode` 缺键或未知值回退 `RANDOM_POEM`（随机诗句），`home_custom_motto` 保存本机自定义座右铭；`home_hidden_modules` 缺键时显示全部可用模块。隐藏项以稳定的 `HomeModuleId.name` 保存，可见项拖动只填回可见槽位。「常用服务」的显隐独立于固定项，服务页可将其重新开启。

`ReorderableModuleColumn` 的分组重载接收 `itemGrouped: (T) -> Boolean`，为标记的模块在拖动时绘制覆盖整组的托底。原签名沿用单卡轮廓。拖动外观随当前界面材质变化，Material 3 使用实色托底、圆角阴影和主题描边，液态玻璃使用半透明托底和渐变高光，实现见[拖动容器](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/ReorderableModuleColumn.kt)。

2.1.0 后开发改动（未发布）：外观新增自定义背景与取色卡。`CustomBackgroundStore` 把用户主动选择的图片下采样后保存到私有 `noBackupFilesDir/appearance/custom_background.jpg`，以该 JPEG 为唯一事实来源；导入与清除由存储层互斥串行，成功后 `revision` 变更流通知宿主和设置页重新读盘，`UiPrefsStore` 只保存可见度 `custom_background_opacity` 与取色卡种子色 `custom_theme_seed_argb`。`GlassEnvironment(backgroundImage, backgroundOpacity)` 接收解码后的背景图；`LocalHasCustomBackground` 与 `appScaffoldContainerColor()` 让页面容器在存在背景图时透明，`ThemePreset.CUSTOM` 与 `MaterialYouScheme.extractSeedColors` 提供取色卡配色。

2.1.0 开发版校园地图贡献一个服务目录入口，服务页和首页固定共用 `CampusMapPlugin.ROUTE`。宿主用 `initialCampus: suspend () -> CampusId` 注入常用校区。常用校区为「全部」时，打开地图默认展示唐岛湾，页面内切换仅作用于本次浏览。

校园通讯录的服务入口和首页固定共用 `directory.home`。宿主注入常用校区，「全部」对应空校区筛选。通讯录通过 `DirectoryCampusMap` 向宿主提供选定的校区和地点 ID。宿主将其交给已激活的 `CampusMapPlaceRequests`，由地图在指定校区精确选点。课表继续使用原有的地点文字请求。模块内部的 `FacultyRepository` 仅在用户切换到「教师名录」或搜索时按需读取 `assets/faculty/` 并校验 `https://*.upc.edu.cn` 外链，保持「办公单位」路径零额外 I/O。

公开培养方案插件（[CurriculumPlugin](feature/curriculum/src/main/kotlin/com/upcpocket/app/curriculum/CurriculumPlugin.kt)）贡献免登录离线服务入口与页面路由 `curriculum.home`（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.STUDY`），不依赖账号、网络会话或 `:feature:jwxt`，仅从随包 `assets/curriculum/` 读取结构化培养方案。用户可在系统浏览器打开经过域名校验的学校官网资料。对应源文件可在官网访问时，PDF 链接附有该源文件的物理页码。

宿主通过 `CurriculumProgressLinks` 提供目标偏好、只读成绩缓存投影（由 `GradesCreditReader.creditCacheState` 统一发布读取/缺失/读取失败/就绪状态，基于领域字段投影，不按展示列表下标匹配）及可用的成绩入口，通过 `CurriculumCapabilities.progress` 将进度区块装配到成绩总览。缓存恢复只读本机。课程匹配优先采用已知代码，缺代码时采用规范化名称，移动成绩当前使用后者。确认通过且类别明确的课程参与统计，待核成绩和有归属歧义的课程单列。可选 `manualAssignments`（默认空）与 `saveManualAssignment`（默认空实现）承载用户对待核对课程的手动模块归类，按 `CurriculumTarget.progressStorageKey()`（`cohort|collegeId|majorId|directionCode`）分组、以规范化课程键（`c:<代码>` 或 `n:<名称>`）映射到方案 `additiveModules` 对应的模块键；`moduleKey = null` 表示清除该项恢复自动归类。存储持久化由宿主 `UiPrefsStore` 完成，模块重启或进程重建后仍保留；无法识别的模块键自动忽略。

目标的四项偏好通过同一次编辑清除；成绩页可使用 `curriculum.target` 查看目标详情并返回原页，该路由不贡献服务目录入口。进度计算中无法确认的学分文本归入待核，不修改成绩缓存或 GPA 计算。

## 界面材质

界面风格默认为「石油大学」（`UiStyle.UPC`），另有 Material 3（`UiStyle.MATERIAL3`）、液态玻璃（`UiStyle.COMMA_GLASS`）与晶透玻璃（`UiStyle.LODY_GLASS`）。首页两校区日夜实景头图由「首页时段头图」和自定义背景控制。`UiPrefsStore` 通过 `app_ui_style` 保存枚举名，读取旧值 `LIQUID_GLASS` 时选择 `COMMA_GLASS`，偏好缺失或值未知时使用 `UPC`。应用内字体通过 `AppFontFamily`（`SERIF` / `SYSTEM`）、`LocalAppFontFamily` 与 `app_font_family` 管理，缺键或未知值默认 `SERIF`（对应 `:core:designsystem` 内置的 Noto Serif SC 子集可变字体 `res/font/upc_serif_sc.ttf`，SIL OFL 1.1，覆盖 `Normal` 400 / `Medium` 500 / `SemiBold` 600 / `Bold` 700 四个字重；未收录生僻字回退系统字体），选择 `SYSTEM` 时使用 `FontFamily.Default`；桌面组件的样式与字体由各自 Provider 和布局决定。

宿主通过 `GlassEnvironment` 提供主题背景和采样源。`GlassCard`、`GlassSurface` 和设计系统控件负责材质，Material 组件继续管理启用、焦点、选中和点击语义。自绘容器可用 `Modifier.glassPane`，嵌套窗口内容可用 `GlassNestedSurface`，详见[采样环境](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/GlassSurfaces.kt)。

液态玻璃将 Comma 的玻璃着色器适配到共享 Compose 材质。`Modifier.commaGlassPane` 支持同窗口的可选背景采样。抬起的底栏镜片使用 `Modifier.commaGlassLens`，由宿主提供页面、底栏和图标的合成采样源，镜片绘制在采样层之上。共享按钮、输入框和窗口通过设计系统控件应用相应材质。硬件加速的 API 33 及以上支持着色，其他设备使用静态材质。

晶透玻璃（`UiStyle.LODY_GLASS`）移植复用 [Lody](https://github.com/LodyAI/lody-android)（MIT）的 AGSL 光学玻璃实现（`LodyBackdrop`、`LodyWallpaper`、`lodyBackdropSource`、`lodyGlass`、`LodyTabLensLayer`、`LodyGlassDropdownMenu`、`LodyGlassScaffold`）。该风格克制地将真采样光学玻璃仅用于悬浮外围控件——包含底栏胶囊与拖起色散镜片、自适应侧边导航栏、顶栏独立圆形/胶囊操作按钮与渐隐顶栏过渡、悬浮按钮（FAB）、跨窗口屏幕坐标采样下拉菜单、浮层提示（Snackbar）、首页右上角设置按钮、服务页悬浮搜索胶囊与校园地图悬浮控件，而页内卡片与常规按钮保持干净平实的 0.5 dp 细线描边分组表面。硬件加速的 API 33 及以上运行 AGSL 折射高光着色，API 31–32 或软件画布回退到半透明胶囊与细线轮廓；第三方声明见 [Lody 致谢](app/src/main/assets/third-party/lody-android/NOTICE.md)及随包的 Comma AGPL-3.0 许可，引擎实现见 [Lody 光学引擎](core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/lody/LodyGlass.kt)。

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

`SchoolAccountId` 为内部不可逆标识，不是学校官方身份。`StudentIdFormat` 接受整串 8–16 位 ASCII 数字，以及大写 S/Z/M/B/BZ 加 8 位 ASCII 数字、TS 加 9 位、BY 加 10 位。2.2.1 新增 B 格式，已保存的账号在正常恢复时重新判断学号格式。受控身份、卡业务 CAS 和流水本人核验共用该规则，学校返回的学号必须与查询学号整串、区分大小写一致。真实身份字段不得写入诊断，规则参见[校方学号格式依据](https://cmee.upc.edu.cn/2025/1011/c21211a473147/page.htm)。

校方公开的博士生学号样例包括大写 B 加 8 位数字、大写 BZ 加 8 位数字及 10 位纯数字。已保存账号的本机识别与学校 CAS、校园卡服务的验收是独立阶段，博士账号的学校端业务仍待实测，参见[海洋与空间信息学院博士生考核公示](https://ocean.upc.edu.cn/2026/1204/c15100a510261/page.htm)与[石油工程学院研究生毕业生公示](https://pe.upc.edu.cn/2026/0410/c20430a487321/page.htm)。

2014 年取消学籍公示记录过大写 B 加 7 位数字的学号。同等学力申请博士学位名单使用大写 TB 加 9 位数字，校方将该项目列为非学历教育。当前有效博士学籍账号是否使用这些格式仍缺少证据，详见[历史取消学籍公示](https://gs.upc.edu.cn/2014/0926/c1794a25167/page.htm)、[同等学力名单](https://gs.upc.edu.cn/2025/0709/c20832a465935/page.htm)与[同等学力报名流程](https://gs.upc.edu.cn/2026/0427/c1665a488934/page.htm)。

## 社区账号会话

食堂和课程评价共用应用级 `CommunityAuthRepository`。请求发起前保存 `session` 引用，涉及编辑的操作从打开弹窗时绑定该引用。用引用相等判断是否仍是同一会话，在状态更新内再次判断。仅通过 `onSessionInvalidated(expected)` 使对应会话失效。仅应用级服务注册 `addSessionListener`，回调同步清空个人状态，不做网络或磁盘操作。会话令牌禁止进入 UI 状态、日志和诊断。

退出登录（`logout(expected)`）与退出全部设备（`logoutAll(expected)`，对应食堂服务端 `POST /api/v1/auth/logout-all`）返回密封结果 `CommunityLogoutResult`：`Revoked(allDevices)`、`CurrentSessionExpiredOnly(localCleared)`（仅 `logoutAll` 遇 `401` 时表示未能确认其他设备已退出）、`LocalOnly(localCleared)`（用户显式调用 `forceLocalLogout(expected)`）、`LocalClearFailed(allDevices)`、`ServerRevokeFailed(error, allDevices)`（保留本机状态以便重试）与 `SessionChanged`。本机密文文件删除结果由 `CommunityAuthStore.clear(): Boolean` 校验，未确认删除时 `CommunityAuthState.localClearFailed` 为 `true`，可通过 `retryLocalClear()` 重试清理。

启用共享社区认证时，食堂服务必须配置回环清理地址（`COMMUNITY_PURGE_URLS`）。课程评价清理成功后返回 HTTP 200 和含 `purged=true`、同一 `userId` 的 JSON。确认失败时保留食堂账号，允许重试。课程评价同时暴露回环 HMAC 接口 `POST /internal/auth/v1/revoke`（接受 `scope=TOKEN` + `tokenHash` 或 `scope=USER` + `userId`，固定 `reason` 枚举）；食堂在退出、全端退出、密码重置、禁言/封禁等状态变更提交后统一通知下游立即失效认证缓存（未显式配置 `COMMUNITY_REVOKE_URLS` 时自动由 `COMMUNITY_PURGE_URLS` 主机推导），下游同步失败不阻断本机撤销并返回 `downstreamRevoked: false`（管理端审计记 `SYNC_DEGRADED`）。详见 [ADR 015](docs/adr/015-course-eval-and-unified-community-auth.md)。

## 受控认证

[SchoolCredentialAccess.withLoginCredential(block)](core/account/src/main/kotlin/com/upcpocket/app/account/SchoolCredentialAccess.kt) 只供 `upc-auth` 以 `RestrictedSchoolCredentialUse` opt-in 调用，返回 `SchoolCredentialUseResult<T>`；暂用 `SchoolLoginCredential` 由作用域释放/清零。普通 feature、页面、组件和 Worker 不得获得它。

[TimetableAuthenticator](core/upc-auth/src/publicOss/kotlin/com/upcpocket/app/upcauth/UpcAuthModels.kt) 的精确签名：

```kotlin
suspend fun authenticate(
    expectedAccountId: SchoolAccountId,
    expectedCredentialGeneration: Long,
): UpcAuthResult
```

`Success` 返回业务 Cookie 列表；`Failure` 返回固定 `UpcAuthFailure`，仅 `INTERACTION_REQUIRED` 可带学校正常登录入口。失败枚举区分凭据、交互、网络、TLS、上游、协议、账号不可用/变化、访问拒绝。结果到达后调用方仍复核账号及代次，不能只凭 Success 持久化。

[GradesAuthenticator](core/upc-auth/src/publicOss/kotlin/com/upcpocket/app/upcauth/UpcGradesAuthenticator.kt) 使用相同的账号与代次入参，并建立独立的成绩会话。认证适配校验 CAS 的成绩回调，成绩服务仅对学校成绩接口使用业务 Cookie。当前响应的归属依据本次认证会话与本机账号引用。

校园卡、libseat、超星、石光、e站通与教务系统各有业务结果/适配接口（自 2026-12-08 起校内在线认证与业务接口均已闭源停用，保留接口契约与签名），不强制套用课表结果类型。入口索引：[UpcCardAuthenticator](core/upc-auth/src/publicOss/kotlin/com/upcpocket/app/upcauth/UpcCardAuthenticator.kt)、[LibraryAccountAuthenticator](feature/library/src/main/kotlin/com/upcpocket/app/library/LibraryAccountAuthenticator.kt)、[ChaoxingAccountAuthenticator](feature/library/src/main/kotlin/com/upcpocket/app/library/ChaoxingAccountAuthenticator.kt)、[石光认证契约](core/upc-auth/src/publicOss/kotlin/com/upcpocket/app/upcauth/UpcShiguangAuthModels.kt)、[e站通认证契约](core/upc-auth/src/publicOss/kotlin/com/upcpocket/app/upcauth/UpcServicePortalAuthModels.kt)、[教务认证契约](core/upc-auth/src/publicOss/kotlin/com/upcpocket/app/upcauth/UpcJwxtAuthModels.kt)。业务 token/Cookie 均为敏感值，不输出结果对象作调试记录。

校园卡的 `INTERACTION_REQUIRED` 表示可以由用户尝试受控学校网页登录。它涵盖已识别的学校交互要求，以及本次提交经过精确校园卡回调后仍未取得可用结果。诊断保留实际停止阶段，业务会话须通过本人学号和账号代次核验后使用。

## 业务能力与系统消费者

未发布的小石子查询契约见 [ToolContract](core/mcp-mobile/src/main/kotlin/com/upcpocket/app/mcp/ToolContract.kt) 与 [ToolScheduler](core/mcp-mobile/src/main/kotlin/com/upcpocket/app/mcp/ToolScheduler.kt)。`ToolDefinition` 声明访问类型、网络范围、输入 schema 与超时；注册表静态提供只读工具，调度器限制并发并分别返回值、明确空结果、缺参或不可用。`ToolSource` 分别表达查询、获取、发布、测量时间及缓存状态。宿主的 `AccessGuard` 在请求前和发布前核对账号/表计；schema 拒绝未知参数和隐藏身份字段。学校网络连接失败可使用同表计合法旧缓存，业务错误不等同有效空结果。

宿主从活动插件取得 `CurriculumCapabilities.query`，为两个版本装配 `curriculum.search` 与 `curriculum.plan`。两项均为公开离线读取，返回有界的方案摘要、来源及筛选后的课程；结果截断时返回匹配总数、实际返回数与截断状态。转专业补修与学分认定以学校教务系统及学院官方通知为准。`calendar.query` 支持 `date`、`termId` 和 `keyword`，返回覆盖范围、教学阶段、事件、备注及节次作息。

`grades.read` 在公开版固定拒绝。完整版经当前账号归属核验读取已同步加密缓存，支持学期、课名、通过状态及是否返回课程列表的筛选。该工具归类为个人数据，出站摘要须经过字段筛选，且受「仅本机个人数据」约束。`RecoveryAction.OPEN_GRADES` 引导用户打开 `grades.home` 查看或同步成绩。

业务公开的窄能力包括 `DirectoryCapabilities.publicReader`、`ClassroomCapabilities.free`、`CardCapabilities.currentBalanceReader`、`PowerCapabilities.dormMeter` 和 `LibraryCapabilities.query`。校园卡余额不接受身份参数，复用当前绑定账号的余额实时刷新，按卡内与过渡余额汇总；网络故障可回退同账号缓存，余额查询不发送密码，也不表示流水本人核验。电量优先使用本机已保存宿舍，临时更换表计仍需确认；同表计网络故障可回退缓存。图书馆窄接口不提供预约或取消；用户主动查询时可恢复会话或按需单次受控认证，学校要求交互时停止并引导对应登录页。宿主延迟从最终 `ActivePlugins` 解析，参见[宿主适配](app/src/publicOss/java/com/upcpocket/app/core/CampusAssistantAssembly.kt)。

`TimetableCapabilities.day` 的 `TimetableDayReader.queryDay(LocalDate)` 按日期尝试实时查询，不改变课表页面选中状态；失败时回退当前账号完整周缓存并标明降级原因，兼容没有凭据代次的旧缓存。请求、提交和回退均复核绑定及业务代次；缺少有效缓存时返回不可用。宿舍读取可按 `ROOM` / `AC` 选取唐岛湾已保存表计，并保留古镇口逐级选表。教室和图书馆的日期可默认上海今天，校区可按楼栋或用户偏好推断。

模型对话适配通过 `OpenAiAgent` 接收有限多轮消息，支持流式文本、推理内容、独立只读工具调用及非流式响应；模型函数名经映射还原到注册表，再由调度器校验和执行。公开结果和默认模式下的个人结果摘要经过字段白名单回传；启用「仅本机个人数据」时个人工具仅返回状态占位，并过滤标记为个人数据的历史。敏感文本检测是启发式，无法识别所有自由输入中的凭据。配置支持 DeepSeek、阿里云百炼和自定义 HTTPS 端点，Key 仅可在相同 origin 沿用，HTTPS 请求不跟随重定向。来源链接仅打开本机固定白名单地址。

用户主动刷新模型目录使用同源 HTTPS `/models`；会话可保存服务商返回的用量、最近一次请求用量及模型标识。服务拒绝用量扩展时会重试；自定义兼容服务拒绝思考扩展时也可降级，届时思考档位不保证生效。

`SchoolAccountScreen` 的 `additionalSections` 是默认空的 Compose 尾部槽位，不依赖业务实现。宿主仅在小石子激活时注入模型配置。模型配置与会话分别使用独立加密存储。删除学校账号时保留模型配置，清理标记含个人数据的对话，并拒绝迟到写入。会话保存模型服务的 HTTPS 源，历史仅能发送给同源服务。模型适配在验证完整回复后发布正文和推理；校验前仅发布无正文的阶段事件；会话可保存已验证内容、个人标记及已完成的工具卡；进行中的加载状态不保存，实现见[账号页面](core/account/src/main/kotlin/com/upcpocket/app/account/SchoolAccountScreen.kt)与[模型适配](feature/campus-assistant/src/main/kotlin/com/upcpocket/app/campusassistant/AgentProtocol.kt)。

这些能力由 app 装配并交给页面、首页或系统入口，不是 feature 之间直接引用实现的许可。新增跨 feature 协作应先设计小型独立契约。

| 公开入口/源码 | 典型调用与结果 | 注意事项 |
| --- | --- | --- |
| [CardHostAccess](feature/card/src/main/kotlin/com/upcpocket/app/card/CardBalanceService.kt) / `CardOverviewReader`（实现于 `CardBalanceService`） | `cachedRead()`、`cached()`、`refreshHomeIfCurrent(...)`、`refreshCurrent()`、`readWidgetState()`、`observeMonthlySummaryRead(month)` | 首页缓存读取区分缺失、清理及失败；受控刷新核对当前绑定。月度订阅的 `Ready(null)` 表示该月无可用汇总 |
| [DirectCardSnapshot](feature/card/src/main/kotlin/com/upcpocket/app/data/ecard/DirectCardBalance.kt) | 原始 `balanceCents`/`transitionCents`、格式化 `balanceText`/`transitionText`；新增派生 `totalBalanceText` | 总额以十进制相加，页面与组件用总额为主值、小字展示过渡余额；不改原始字段含义或持久化格式 |
| [PowerHostAccess](feature/power/src/main/kotlin/com/upcpocket/app/power/PowerService.kt) / `PowerHomeReader`（实现于 `PowerService`） | `cachedRead()`、`cached()`、`cachedBlocking()`、`refreshHomeIfCurrent(...)`、`refreshCurrent()` 与快照流 | 首页读取缓存并核对目标；完整变体在符合条件时受控刷新，组件按快照校区刷新。表计变化会使旧结果失效 |
| [TimetableHostAccess](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)（实现于 `TimetableService`） | `state`、`suspend open()`、`refreshToday()`、`readWidgetSnapshot()`、`readCalendarWidgetSnapshots(...)`、`invalidateForAccount(...)` | 宿主与应用入口消费 `TimetableHostAccess` 窄接口；`TimetablePlugin` 支持可选注入 `builtInTermsProvider`（校历学期）与 `onLocalCoursesChanged`（自建课程变更后触发组件重绘），页内选周/刷新/自建课程管理留在模块内部 |
| [GradesHostAccess](feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesService.kt) / `GradesCreditReader`（实现于 `GradesService`） | `state`、`creditCacheState`、`suspend restore()`、`invalidateForAccount(...)` | 学分进度桥仅依赖只读 `GradesCreditReader`；各学期完整结果独立更新并保留部分失败范围 |
| `CampusMapCapabilities.PLACE_REQUESTS` | `CampusMapPlaceRequests.offer(location: String)`、`offer(campus: CampusId, placeId: String)` | 宿主从活动插件解析并在内存中交给地图页。第一种用于课表的地点文字，第二种用于通讯录的已关联地址。两种请求都由用户主动触发 |
| [TodoTaskReader](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoService.kt) / [TodoStore](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoService.kt) | 首页概览只读 `TodoTaskReader.tasks`；完整写入与列表沿用 `TodoStore`（`add`/`edit`/`delete`/`setCompletedIfRevision` 等） | 截止与提醒独立；写入维护 revision；失败不捏造已保存任务 |
| `TodoStore.setCompletedIfRevision(id: String, revision: Int, completed: Boolean): TodoTask?` | suspend；成功条件更新后返回任务，否则 null | 提醒/撤销旧动作必须守住 revision，不能退化成无条件更新 |
| `TodoStore.snapshot` / `supportsOrdering`（2.1.1 开发版） | `Flow<TodoSnapshot>` 同时包含任务和排序，完整列表与日程共用 | Room 在同一次读事务取得任务、模式和各项排序记录。旧 Store 默认日期模式，排序控件按排序能力显示 |
| `TodoStore.setSortMode` / `moveTask(id, direction, expectedNeighborId)` | 选择模式或按当前同组邻居换位，返回请求是否生效 | 换位事务复核手动模式、任务和相邻位置，只更新独立排序记录 |
| `TodoStore.add/edit(..., importance)` / `setImportance` | 可在内容保存时指定重要程度，也可只更新重要程度 | 内容和重要程度共用写事务。纯重要程度修改保留提醒时刻、发送状态和 revision |
| `TodoStore.deleteWithOrder` / `restoreWithOrder` | 删除与撤销通过 `TodoDeletedTask` 携带任务、重要程度和手动位次 | 同一事务写任务和其排序记录。恢复时拒绝覆盖已存在的任务 |
| `TodoCapabilities.personalSchedule` (`todo.schedule`) | [PersonalScheduleStore](feature/todo/src/main/kotlin/com/upcpocket/app/todo/PersonalSchedule.kt) 按 `observeWindow(fromInclusive, untilExclusive)` 订阅本机日程，窗口使用毫秒时点 | 记录使用独立 ID 与 `revision`。编辑和删除按当前版本提交，冲突时由表单保留草稿并提示 |
| [LibraryService](feature/library/src/main/kotlin/com/upcpocket/app/library/LibraryService.kt) / [ChaoxingService](feature/library/src/main/kotlin/com/upcpocket/app/library/ChaoxingService.kt) | 各系统会话、本人验证、读取与受控提交 | 两套协议/结果不混用，未知提交保持防重。能力不可用时，宿主仍清理 libseat 持久会话、学校 Cookie 和超星专用 WebView Cookie，任一清理失败都保留账号重试状态 |
| [FocusService](feature/focus/src/main/kotlin/com/upcpocket/app/focus/FocusService.kt) | 本机计时/记录能力 | 独立于学校账号，Room 历史兼容 |
| [ShiguangService](feature/shiguang/src/main/kotlin/com/upcpocket/app/shiguang/ShiguangService.kt) / [ServicePortalService](feature/service-portal/src/main/kotlin/com/upcpocket/app/serviceportal/ServicePortalService.kt) | 各自只读查询/分页与 UI 状态 | 失败、有效空、部分结果与登录回退分别表达 |
| [JwxtService](feature/jwxt/src/publicOss/kotlin/com/upcpocket/app/jwxt/JwxtService.kt) | `openSection`、`closeSection`、8 类子模块按需查询、`invalidateForAccount(scope)` | 自 2026-12-08 起在线教务接口已闭源停用；保留纯内存/契约骨架，换号/改密即清 |

各能力键在所属 `*Plugin.kt` 中声明，修改前检查所有引用。稳定 route/entry/action/provider/Worker 标识也会被通知、桌面和系统持久化任务消费；修改需兼容策略，不能只改 UI 调用处。

宿主学习平台二级页使用 `learning-platforms` 路由和 `official.learning_platforms` 首页固定 ID。固定的 HTTPS 网页继续交给系统。该入口默认未固定，用户的选择与其他常用服务一起保存。2.2.1 按最终活动 UI 贡献提供 `weizhen.todo`；独立 `learning.assignments` 页面与入口已移除，改由 `LearningAssignmentCapabilities.store`（`LearningAssignmentAccess`）暴露本机作业存储与跳转能力。宿主通过 `HostHomeworkBridge` 适配为 `:feature:todo` 的 `TodoHomeworkBridge`（`LocalTodoHomeworkBridge`）与 `:feature:timetable` 的 `TimetableHomeworkFeed`（`LocalTimetableHomework`），在共享「新建」菜单提供「作业」选项，并将已保存作业融入「日程待办」「全部待办」与首页七日时间轴。惟真插件通过 `SchoolAccountReferenceReader` 绑定课程数据，通过 `WeizhenCapabilities.read` 接收宿主的账号失效；本机作业仍保存于 `noBackupFilesDir/learning-assignments-v1.json`，独立于统一学校账号，目录定义见[学习平台目录](app/src/main/java/com/upcpocket/app/ui/learning/LearningPlatforms.kt)。

课表页和首页时间轴的课程详情通过宿主注入的 `TimetableCampusMap.select(location: String): PluginRouteId` 提交地点并打开地图。地图插件缺失时，详情省略地图操作。收到同名、不明确或只含房间编号的地点时，由用户在地图中核对候选。

校园卡详情注册 `card.balance`。首页账户卡和固定系统入口 `WidgetLaunchTarget.CARD_BALANCE` 统一打开该页，插件页未注册时系统入口回首页。页面在前台就绪时，对该导航条目中的当前有效绑定自动尝试刷新一次直连余额。服务在请求与提交时复核账号代次和清理状态。月度消费仍从余额页手动同步，流水页通过插件内存预选月份，详见[宿主导航](app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt)与[余额服务](feature/card/src/main/kotlin/com/upcpocket/app/card/CardBalanceService.kt)。

Todo 新增 `pendingCreateRequest: StateFlow<String?>`、`openCreate(): String`、`openCreate(requestId: String): Boolean` 与 `consumeCreateRequest()`，与原任务打开请求分别消费；只有活动页面打开编辑器。`TodoLaunchContract` 的新建/打开只接受完整 UUID 分组，合法大小写规范为同一 UUID，拒绝 `UUID.fromString` 宽松接受的缩写。`readWidgetSnapshot(maxVisibleRows: Int = 4)` 异步读取本机库，区分 `NotRestored`、`ReadFailed` 与 `Ready(tasks, incompleteCount)`；Ready 空列表才是有效空，总数包含全部未完成任务。`onTasksChanged` 是宿主注入的窄本地刷新回调，覆盖存储/revision 的成功变化、首次恢复成功与首次恢复失败的状态更新，不向 feature 暴露 AppGraph；回调失败不改变已提交结果。

个人日程的时间窗包含起点、排除终点。宿主从最终激活的待办插件取得日程能力，将窗口订阅和打开编辑器的动作交给课表 UI。`AgendaEditorHost` 接收所选日期及其时区，或接收已有日程的 ID。日程表单统一按 `Asia/Shanghai` 录入，课表和首页按上海日期订阅，日程待办按设备本地日期订阅。日程写入只更新个人日程表，参见[能力声明](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoPlugin.kt)与 [Room 数据库](feature/todo/src/main/kotlin/com/upcpocket/app/todo/data/TodoDatabase.kt)。

首页 `HOME_TIMETABLE` 区域读取当前账号连续七天的课表缓存覆盖，并按选中的日期合并同一天的个人日程。缓存缺失、读取失败、学期外和完整同步后无课分别处理。选日不调用课表联网入口，也不改变课表页的学期和周次，参见[课表服务](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)。

桌面课表的日程摘要由宿主读取最终激活的本机日程与待办能力后按上海时间窗口投影；渲染器接收日期、类型、时间、标题与读取状态，不取得待办仓库。首页概览分别管理缓存状态；仅完整变体允许在页面可见且已有授权、确定目标和过期缓存时进行有界静默刷新。

[TodoWidgetRenderer](feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoWidgetRenderer.kt) 只接收本机摘要、实际尺寸派生的 `TodoWidgetLayout` 和宿主提供的 `TodoWidgetActions`；最多四行，总数不限于可见行。标题/数量、正文、新建与完成分别绑定动作，完成使用 `setOnCheckedChangeResponse`，PendingIntent 的身份/可变性与实例验证归宿主；null 摘要表示插件不可用，不等同有效空。

[WidgetAppearance](core/designsystem/src/main/kotlin/com/upcpocket/app/designsystem/WidgetAppearance.kt) 的全局偏好识别 `SOLID`、`TRANSLUCENT`、`GLASS`，缺键或未知值回退近实底。宿主按 Widget ID 的 Provider 给独立玻璃版传入 `FROSTED_GLASS`，给原组件传入 `UiPrefsStore` 异步恢复的全局偏好。`WidgetRenderSupport.applyAppearance(views, rootViewId, appearance)` 设置静态背景，`WidgetAppearance.textColorResource` 为磨砂背景选择次要文字与状态颜色资源。两种 Provider 共用 renderer、数据发布屏障和每类刷新任务。电量的显式刷新动作指向实际 Provider，待办完成校验两个同类 Provider 的当前实例归属。待办文字用资源 ID 交 Launcher 解析，校园卡、电量和课表的部分文字由应用渲染时解析。保存全局外观只触发本地重绘。

2.0.7 第二部分组件调度仍由宿主拥有：课表边界和 30 分钟本地周期刷新只调用本地快照/恢复路径，不能把 `open()` 或前台联网刷新放入自动周期；校园卡 30 分钟联网读取仅在有组件时保留，目标执行时从当前受控绑定取得。移除课表/校园卡刷新按钮时须联查正式宿主、debug 预览及 renderer 测试消费者；旧系统组件和动作身份保持兼容，电量刷新及全部整卡导航保留。

2.0.9 开发版的课表组件沿用首页的分钟口径，使用一次上海时区时刻判定快照日期、当前课程和剩余分钟。有可靠起止时间且正在上课时，宿主在同一课表本地任务中安排下一个整分钟。实际执行时重新读取本机快照和时钟，因此系统延迟后会直接显示当时的课程状态，详见[课表组件开发记录](docs/design/2.0.9-update-plan.md#今日课表组件显示剩余上课时间)。

2.1.0 的 `TimetableService.readWeekWidgetSnapshot()` 从当前账号缓存取出上海实际日期所在的周日至周六，按天给出覆盖状态和课程名、节次。相邻成功周可按实际日期补齐。完整覆盖且无课才是空周。宿主使用 `isWeekWidgetSnapshotCurrent()` 在发布前复核账号绑定、读取版本和日期，周组件整卡沿用 `WidgetLaunchTarget.TIMETABLE`，实现见[课表服务](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)。

2.1.1 的「今明课表」和「本周课表」可通过 `readCalendarWidgetSnapshots()` 共用一次本机缓存读取。今明快照按上海日期查找今天和次日各自的覆盖，周六的次日可来自另一教学周。每一天分别报告课程、已同步无课、未同步、学期外、冲突或读取失败。`isTodayTomorrowWidgetSnapshotCurrent()` 在发布前复核账号、凭据、业务与缓存代次、读取版本和日期。整卡沿用不可变的课表导航动作，详见[课表服务](feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)。

## 错误与验证约定

边界返回固定错误或清晰异常语义，禁止用任意上游自由文本作为公共错误或诊断。空值表示的不可用、未查过或条件更新失败，以对应接口定义为准；不能跨接口假设 null 等于成功空集合。异步结果在最终提交前重新核对上下文。

修改契约后，按 [CONTRIBUTING](CONTRIBUTING.md) 运行受影响生产者/消费者验证及模块边界；本机/Mock、设备和真实校园证据分别记录。公开面变化同步本文；重大边界变化记录 ADR，避免以一次接口整理扩大产品或学校写操作权限。
