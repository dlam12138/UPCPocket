# 教务系统子页排版优化与课表独立页缓存优先刷新设计方案

日期：2026-12-02。状态：**设计定稿，待实施**。

基线：`main`（`33e7ba3`，基于 `2.1.2-preview.5` 真机体验反馈）。本方案解决两项用户明确反馈的体验问题：
1. **教务系统（`:feature:jwxt`）子页面排版截断与导航拥挤**；
2. **课表独立页（`:feature:timetable`）刷新逻辑改为「优先读本机缓存，手动点右上角刷新才联网更新」**。

---

## 一、教务系统（`:feature:jwxt`）子页面排版全面优化

### 1. 现状问题（来自真机截图与全模块排查）
1. **双层横滑导航堆叠拥挤**：[JwxtScreen.kt](../../feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/ui/JwxtScreen.kt) 进入子模块后，顶部保留了一排 8 模块横滑 `FilterChip`，下方子页又叠了一层二级 `CampusSegmentedTabs`，两层横排导航既占空间又在右侧硬截断。
2. **二级子标签文字严重截断**：[JwxtExamsTab.kt](../../feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/ui/JwxtExamsTab.kt)（4 个标签）等页面使用固定等分 `CampusSegmentedTabs(tabStyle = true)`，在常规手机宽度下标签被截断为 `考试...`、`随堂...`、`等级...`、`缓考...`。
3. **筛选选项被卡片右边缘硬切且露出原始占位符**：[JwxtUiCommon.kt](../../feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/ui/JwxtUiCommon.kt) 的 `JwxtOptionRow` 对所有筛选维度一刀切使用 `Row.horizontalScroll`：
   - 强智原生占位文案 `---请选择---` 未清洗，占据大量宽度，把后续选项（如「期末」）挤到右边缘硬裁切；
   - 学年学期（8–10 项）、教学楼、周次（1–20）、节次（1–12）等长列表用横向滑动查找效率极低且边缘硬切。

### 2. 统一改版方案

#### (1) 去除顶部冗余横滑模块条，改为顶栏下拉切换（[JwxtScreen.kt](../../feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/ui/JwxtScreen.kt)）
- 进入任一具体子模块后，**移除顶部那排 8 模块横滑 `FilterChip` 条**，将首屏垂直空间全部还给当前子页内容。
- 顶栏标题支持点击展开轻量 `DropdownMenu`（标题右侧附小下箭头 `▾`，保留 48dp 点击热区），用户既可点返回回到教务工作台，也可点标题一键切换到其他 7 个子模块，彻底告别横向硬切。

#### (2) 统一二级子标签组件 `JwxtSubTabBar`（[JwxtUiCommon.kt](../../feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/ui/JwxtUiCommon.kt)）
- 替换各教务子页（`JwxtExamsTab`、`JwxtPlanTab`、`JwxtScheduleTab`、`JwxtSelectionTab`、`JwxtProfileNoticeTab`）中的固定等分 `CampusSegmentedTabs(tabStyle = true)`：
  - **2 项子标签**（如「学业完成 / 执行计划」「学期理论课表 / 教学周历」）：保留等分样式，确保大字体下仍完整展示不截断；
  - **≥ 3 项子标签**（如「考试安排 / 随堂考试 / 等级考试 / 缓考记录」「选课结果 / 学生预选 / 教学进度」「学籍卡片 / 毕业结论 / 学籍预警 / 学籍异动」「已收公告 / 消息通知 / 已收留言」）：使用可横向滚动的自适应宽胶囊栏（或 `PrimaryScrollableTabRow` + `edgePadding = 16.dp`），**标签按文字自然宽度渲染、禁止 `Ellipsis` 截断成两字省略号**。

#### (3) 筛选控件分层重构 + 原生占位文案清洗（[JwxtUiCommon.kt](../../feature/jwxt/src/main/kotlin/com/upcpocket/app/jwxt/ui/JwxtUiCommon.kt)）
- **占位文案清洗（仅改变展示文案，不改提交给教务系统的原始 `value`）**：
  - 统一识别 `---请选择---`、`--请选择--`、`请选择`、空白标签，按维度显示友好文案（如「全部类别」「全部学期」「全部」）。
- **两类筛选控件按选项数量自适应**：
  1. **多选项 / 长选项选择器 `JwxtDropdownSelector`**（用于选项数 > 4 或长标签维度：学年学期、教学楼、周次 1–20、节次 1–12、节次模式等）：
     - 展示为紧凑圆角选择框（`标签` + 当前选中值 + `▾`），点击弹出 `DropdownMenu` 或 `ModalBottomSheet` 列表选择；列表项完整展示、选中态高亮，多条件（如「学年学期 + 考试类别」）可紧凑排布在卡片内，大幅压缩筛选区高度。
  2. **少量短选项折行芯片组 `JwxtChipGroup`**（用于选项数 ≤ 4 且单条简短的维度：如考试类别「全部 / 期初 / 期中 / 期末」、成绩显示方式「全部成绩 / 最好成绩」、校区「唐岛湾 / 古镇口」等）：
     - 使用 `FlowRow` 自动折行，**所有选项完整可见，彻底消除卡片右边缘硬裁切**。

#### (4) 全 8 个子页信息完整性排查
- 逐一检查 `JwxtGradesTab`、`JwxtExamsTab`、`JwxtPlanTab`、`JwxtScheduleTab`、`JwxtSelectionTab`、`JwxtClassroomTab`、`JwxtProfileNoticeTab`：
  - 卡片标题、课程名、考场、备注与模块名称允许自然换行（`maxLines = 2` 或不截断关键字段），不因窄屏或大字体（1.3x / 1.5x）丢失信息；
  - `JwxtKeyValueRow` 保证左侧标签不挤压、右侧长值自然折行；
  - `JwxtScheduleTab` 与 `JwxtClassroomTab` 的星期选择使用 7 等分紧凑单字（`日 一 二 三 四 五 六` / `一 二 三 四 五 六 日`）或 `FlowRow`，确保全部 7 天一眼完整可见。

---

## 二、课表独立页（`timetable.week`）改为「缓存优先、手动刷新才联网」

### 1. 现状问题
- 当前 [TimetableViewModel.kt](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableViewModel.kt) 在课表页首次成为活动页时调用 `service.open()`，而 [TimetableService.kt](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt) 的 `open()` 在加载本地缓存后**无条件调用 `loadIndexLocked()`** 发起在线 CAS + 索引 + 周课表请求。
- 结果：用户每次打开 App 切换到课表页，即使本地已有完整缓存，也必须先看着顶部进入「连接中/刷新中」等待网络返回。

### 2. 新刷新逻辑设计（严格遵守真实状态与账号隔离）

#### (1) 打开课表页（`open()`）：100% 缓存优先，不自动联网
- `TimetableService.open()` 仅读取当前受控账号的本机 `TimetableCacheStore` 并发布状态，**不再自动调用 `loadIndexLocked()`**：
  - **存在本机缓存时**：
    - 优先通过 `findCachedWeekCoveringDate(cached, todayProvider())` 定位覆盖「今天（上海日期）」的已缓存学期与教学周，实现打开即看本周课表；
    - 若今天所在周未缓存，但存在 `cached.index` 或其他已缓存周，则选中 `cached.index` 对应当前学期（或最新缓存学期/周），如该周有缓存则直接展示，无缓存则显示「本周尚未同步 · 点击右上角刷新」。
    - 连接状态标为 **`TimetableConnection.DEGRADED_CACHE`（或清晰的缓存态，如 UI 显示「本机缓存 · 更新于 MM-dd HH:mm」而非虚假的「已连接」/「已更新」）**，让用户清楚当前是离线缓存数据、随时可点右上角手动更新。
  - **完全无本机缓存时（首次使用 / 换号清缓存后）**：
    - 不自动静默联网等待；展示清晰的空态引导（「尚未同步课表，点击右上角刷新按钮从学校同步」+ 卡片内快捷「立即同步」按钮，点击后触发 `refresh()`）。
  - **账号状态不变**：未设置学校账号、账号恢复中、账号清理阻断仍按原状态提示。

#### (2) 手动刷新（右上角刷新图标 → `refresh()`）：唯一联网更新索引入口
- 用户主动点击课表页右上角刷新按钮（或空态/未缓存态中的「立即同步 / 刷新」按钮）时，调用 `TimetableService.refresh()`：
  - 发起在线 `loadIndexLocked()` 刷新学校当前学期与当前教学周，并拉取当前周课表；
  - 成功后写入本机缓存，更新「今日课程」、首页 7 天缓存版本号与桌面课表组件重绘；
  - 失败时保留既有本机缓存，清晰提示失败原因与缓存时间，不清空页面已有课表。

#### (3) 切换周 / 切换学期（`selectWeek` / `selectTerm`）：优先秒读本机缓存
- 目标学期与教学周在本地已有完整成功缓存时：**零联网直接切换展示**，丝滑无等待。
- 目标周在本地**尚未缓存**时：
  - 保持本方案「手动刷新才联网」的一致预期，不自动触发后台 CAS 阻塞，在周网格区清晰提示「第 N 周尚未缓存」，提供一键「拉取本周课表」按钮（或点右上角刷新）；点击后再按需执行单周联网请求 `loadSelectedWeek()`。
  - 这样用户随手连点 `<` / `>` 翻看周次时绝不会卡住或反复触发登录请求。

#### (4) 联动检查与文档同步
- 核对 [TimetableScreen.kt](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableScreen.kt) 顶部状态胶囊文案：缓存读取态显示「本机缓存」而非「已更新」，仅当本次进程内刚完成手动联网同步后显示「已更新」。
- 核对现有 `TimetableServiceTest` / `TimetableFirstLoginScreenTest` / `TimetableScreenStateTest` 中依赖旧 `open()` 自动联网的测试用例，按新「缓存优先、手动刷新才联网」语义更新并补充回归用例（覆盖：有缓存进页零联网且优先定位今日所在周、无缓存进页零联网并显示同步入口、点右上角刷新才触发联网并更新缓存、翻到未缓存周零自动联网且点按钮可按需拉取）。
- 同步更新 [feature/timetable/AGENTS.md](../../feature/timetable/AGENTS.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md) 与 [API.md](../../API.md) 中关于课表首入刷新的描述。

---

## 三、验证与预览包交付要求

1. **自动化验证**：
   - `.\gradlew.bat checkModuleBoundaries :feature:jwxt:testDebugUnitTest :feature:timetable:testDebugUnitTest :app:testDebugUnitTest`
   - 补齐 `JwxtScreenTest`（覆盖无双层横滑条、4 标签不被截断、下拉选择器与 `FlowRow` 筛选、占位文案清洗）及课表缓存优先回归测试。
2. **真机/预览包交付**：
   - 提交并推送全部改动到 `origin/main`；
   - 构建并校验 **`2.1.2-preview.6 / versionCode 51`**（R8 + resource shrink、长期 Release 签名、universal APK，归档至 `.local/artifacts/2.1.2-preview.6-20261202/UPC-Pocket-2.1.2-preview.6.apk`），核对 merged manifest、证书指纹、ABI 与 SHA-256 后交付。
