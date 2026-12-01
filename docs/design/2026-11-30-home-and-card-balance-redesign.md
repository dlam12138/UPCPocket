# 首页与校园卡余额详情页改版设计方案

日期：2026-11-30。状态：**设计定稿（已确认 1A / 2A / 3A / 4A），待实施**。

基线：`main`（`d5e6e06`，基于 2.1.1 / versionCode 45 及 PR #26 课表个人日程解耦改动）。本方案面向 Android 主应用，遵守现有手动 `AppGraph`、插件隔离、`checkModuleBoundaries` 与 [隐私与数据说明](../PRIVACY.md) 边界；不引入 Hilt、Navigation 3、AGP 9、Glance 或新的后台轮询任务。

---

## 1. 用户已确认的设计决策

| 编号 | 决策项 | 已确认结论 |
| --- | --- | --- |
| **1A** | 首页「校园账户」2×2 第 4 格内容（替代 UPC 无接口的校园网流量） | 放置 **待办事项**（读取本机 `TodoStore.tasks`，显示未完成数 + 今日到期数，点击进入待办页） |
| **2A** | 「每月消费」与首页「本月支出」数据持久化策略 | **允许按账号缓存仅限月度聚合汇总**（年月、支出分、收入分、可选总交易笔数、同步时间；不含单笔明细与 token）；须挂入换号/删号/清缓存及无插件静态清理，并同步更新 `docs/PRIVACY.md` |
| **3A** | 首页顶部 Hero 头图风格 | 应用内置**极简风校园时段矢量插画 / 渐变天空**（早/午/晚/夜随上海时区切换，适配浅/深色与轻量玻璃；存在用户自定义背景图时自动避让；在「设置 → 外观」提供显示开关） |
| **4A** | 桌面「校园卡余额」小组件点击目标 | `WidgetLaunchTarget.CARD_BALANCE` 改为直达新的 **`card.balance` 校园卡余额详情页**（插件未激活时安全回退首页） |

---

## 2. 边界与保留项（不可回归）

1. **一级导航不变**：保留 4 Tab 悬浮胶囊与 `HorizontalPager`（`首页 / 课表 / 服务 / 专注`），设置入口保持在首页右上角，不改成三 Tab 或重建「更多 / 我的」目录。
2. **禁止首页静默联网**：首页冷启与周条切日**只读本机缓存/Room**，不调用 `TimetableService.open()`、不自动登录 CAS 查询流水/月消费、不轮询图书馆座位。
3. **真实状态语义**：未绑定账号、清理中、未同步、部分失败、缓存历史与有效空结果分开呈现；绝不把未同步或请求失败渲染成 `¥ 0.00` 或「无课」。
4. **金额口径不变**：校园卡主值始终为 `DirectCardSnapshot.totalBalanceText`（十进制 `balanceCents + transitionCents`）；原始分字段与 `card-balance-v2.json` 兼容格式不变。
5. **模块边界不变**：`feature` 之间不得互相依赖，业务 `feature` 不得依赖 `core:account` 或 `app`；首页跨模块组合由 `app` 经已激活插件能力装配，缺插件时优雅省略对应卡片而不崩溃。
6. **既有能力保留**：保留首页纪念日、常用服务固定项与「全部服务」入口、首页长按拖动模块排序（`ReorderableModuleColumn` + `HomeModuleId`）、校园卡微信充值（`card.recharge`）与完整流水检索（`card.history`）、余额「数据说明」与「清除缓存」、自定义背景与取色卡、Material 3 与轻量玻璃（API 33+）。

---

## 3. 页面一：首页（`app` + `feature:timetable`）

### 3.1 页面整体层级

```text
[沉浸式 Hero 头图：状态栏透出 + 时段矢量插画/渐变天空]
  UPC POCKET                       [☾ 晚上]  [⚙ 设置]
  晚上好
  纪念日副行（开启时显示；未开启时显示紧凑日期/短问候）
────────────────────────────────────────────────────
[ReorderableModuleColumn（保留 HomeModuleId 长按排序）]
  1. TIMETABLE：7 天周日期条 + 竖向时间轴卡片（课程缓存 + 本机个人日程）
  2. CARD（升级为「校园账户」2×2 概览区 + 右上防窥眼睛开关）
       - 校园卡余额  | 宿舍剩余电量
       - 本月支出    | 待办事项
  3. SERVICES：常用服务（沿用两列紧凑卡片 + 「全部服务」）
  4. TODO（若独立插件区块存在则保留，不重复渲染冲突内容）
────────────────────────────────────────────────────
[底部 4 Tab 悬浮胶囊导航（留足 LocalDockClearance）]
```

> 兼容性说明：`HomeModuleId` 枚举名（`TIMETABLE`、`TODO`、`SERVICES`、`CARD`）保持不变以兼容老安装 `UiPrefsStore` 中的 `home_module_order`；可将 `CARD.label` 调整为「校园账户」。若 `todoSections` 已随 2.1.0 合入课表/专注且首页「校园账户」第 4 格已展示待办概览，确保不出现重复占位。

### 3.2 顶部沉浸式 Hero 头图区（决策 3A）

- **布局与 Edge-to-Edge**：头图作为滚动列首项（或在 `Scaffold` 内配合 `WindowInsets.safeDrawing` 顶部内边距绘制通栏背景），底部采用渐变遮罩自然过渡到页面背景色，避免硬切割线。
- **时段判定**：按 `Asia/Shanghai` 小时划为 4 档：
  - `05:00–10:59` 清晨/早上（「早上好」，胶囊 `☀ 早上`）
  - `11:00–13:59` 中午（「中午好」，胶囊 `☀ 中午`）
  - `14:00–17:59` 下午（「下午好」，胶囊 `⛅ 下午`）
  - `18:00–04:59` 晚上（「晚上好」，胶囊 `☾ 晚上`）
- **矢量插画绘制（`core:designsystem` 或 `app` 纯 Compose `Canvas`）**：
  - 绘制轻量化校园剪影（教学楼轮廓、亮灯窗户、远山层次）+ 时段天空元素（夜晚星点与弯月/满月、白天柔和云层、傍晚暖霞），深色与浅色模式各配柔和梯度，避免硬编码低对比度文字。
  - **退让逻辑**：当 `LocalHasCustomBackground.current == true`（用户设了自定义背景图）或用户在「设置 → 外观」关闭「首页时段头图」时，退回透明/紧凑页头，仅保留问候、日期/纪念日与右上角设置按钮。
- **偏好持久化**：`UiPrefsStore` 新增 `home_hero_banner_enabled`（Boolean，缺键默认 `true`，不随学校账号清理），在 `AppearanceScreen.kt` 增加对应开关。

### 3.3 7 天周条 + 竖向时间轴卡片（`feature:timetable`）

- **数据层扩展（[TimetableService.kt](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt)）**：
  - 新增纯本机只读方法，例如 `readHomeWeekCache(anchorDate: LocalDate)` 或 `observeHomeWeekState()`：按 `Asia/Shanghai` 的实际今天，计算所在连续 7 天（默认周一至周日，与参考图一致；也可复用周日–周六并标清星期），对每一天从当前账号 `TimetableCacheStore` 查找覆盖周，分别返回：
    - `READY(meetings, fetchedAt, colorSlots)`
    - `EMPTY(fetchedAt)`（完整成功且无课）
    - `NOT_SYNCED` / `OUTSIDE_TERM` / `READ_ERROR` / `ACCOUNT_REQUIRED` / `ACCOUNT_BLOCKED` / `ACCOUNT_RESTORING`
  - **硬约束**：严格纯本机读取，不调用 `open()`、不登录 CAS、不修改课表页正在查看的学期/周；账号换号/清理/跨日时复核 `accountId + credentialGeneration + businessEpoch` 并撤下旧数据。
- **本机个人日程合并**：
  - 复用宿主已注入的 `LocalTimetablePersonalAgenda`，订阅该 7 天窗口 `timetableAgendaWeekWindow(weekDates)`，按选中的 `selectedDate` 经 `projectTimetableAgendaDay` 投影并与该日课程按开始分钟数合并排序。
  - 日期条上每个日期下方的小圆点：当该日存在课程或本机个人日程时点亮。
- **卡片结构与交互**：
  - **顶栏**：选中日期大字 `M月d日 星期X`（非今天时可附轻量「回今天」点击动作）+ 右侧图标按钮：新增个人日程（`+`，调用 `personalAgenda.openCreate(selectedDate)`）+ 完整课表入口（日历图标，调用 `onOpenTimetable`）。
  - **7 天周条**：7 列等宽，上行为日期数字、下行为单字星期（`一`..`日`）；选中日使用高饱和主题色圆角药丸高亮；点击任一日立即切换下方时间轴，不发网络。
  - **竖向时间轴**：
    - 左侧固定宽度轨道：时间轴圆点 + 上下连接竖线 + 起始时刻文本（如 `08:30`；无官方时刻的 13–14 节显示 `13节`）。
    - 右侧圆角子卡片（`surfaceContainerHighest` / 深色卡片层次）：
      - 标题（课程名 / 日程标题，最多 2 行）
      - 副行：`地点 · 起止时间 · 教师`（课程）或 `地点 · 起止时间`（日程）
      - 右侧紧凑胶囊：来源标签（`课程` / `日程`）+ 仅当 `selectedDate == 实际今天` 时显示状态标签（`上课中` / `进行中` / `已结束`）；上课中保留现有剩余分钟进度条。
    - 点击课程打开现有 `CourseDetailBottomSheet`（保留「在校园地图查看」）；点击日程打开 `personalAgenda.openEdit(id)`。
  - **状态行**：当选中日学校课表为 `NOT_SYNCED / ACCOUNT_REQUIRED / READ_ERROR` 时，在时间轴顶部显示紧凑状态条与短动作（「去课表」/「学校账号」），下方仍正常渲染该日本机个人日程。

### 3.4 「校园账户」2×2 指标概览区（`app` 装配 + 各插件只读能力）

- **标题行**：左 `校园账户`，右「防窥眼睛开关图标」（48dp 热区，写入 `UiPrefsStore.homeOverviewMasked`，缺键默认 `false`，不随学校账号清理）。
- **卡片网格**：2 列等宽 `Row` 排列，每卡固定最小高度（约 `116.dp`），包含：左上彩色语义图标 + 标题、中部大号加粗数值（防窥开启时显示 `••••`）、左下状态/副文案 + `›`、右下低透明度水印大图标。
- **4 张卡定义**（由宿主从 `AppGraph.activePlugins` 解析，缺插件则省略对应卡，自适应剩余数量）：

| 卡片 | 数据能力来源 | 正常展示 | 异常 / 未就绪展示 | 点击跳转 |
| --- | --- | --- | --- | --- |
| **校园卡余额** | `CardCapabilities.balance`（`CardBalanceService`） | `¥ 3.13` / `更新于 HH:mm ›`（过渡>0 可附短提示） | 未绑定账号→`去设置账号 ›`；无缓存→`点击查询 ›`；清理中→`清理中` | `card.balance`（新详情页） |
| **宿舍剩余电量** | `PowerCapabilities.tangdaowan`（`PowerService`）+ `preferredCampus` | `196.33 度` / `楼号-房间 ›` | 唐岛湾未查→`去设置寝室 ›`；常用校区为古镇口且无唐岛湾缓存→`古镇口电费` / `学校页面 ›` | `power.tangdaowan`（或古镇口官方页） |
| **本月支出** | `CardCapabilities.balance` / 新增 `CardCapabilities.monthlySummary`（决策 2A） | `¥ 23.84` / `M月支出 · 同步于 MM-dd ›` | 未绑定→`需设置账号 ›`；尚未同步→`未同步` / `点击查看 ›` | `card.balance`（滚动/聚焦至月度消费或顶部） |
| **待办事项**（决策 1A） | `TodoCapabilities`（`TodoStore.tasks`） | `N 项`（未完成数）/ `今日到期 M 项 ›`（或 `全部已完成 ›`） | 读取中→`读取中…` | `todo.list`（复用 `openTodoListPage()`） |

> 注意：不要把四张不同来源卡的时间合并成单一虚假「更新于 HH:mm」，而是在各自卡片底部如实表达各自的同步时间或状态。

---

## 4. 页面二：校园卡余额详情页（`feature:card`，新路由 `card.balance`）

### 4.1 路由与入口注册

- 在 [CardUi.kt](../../feature/card/src/main/kotlin/com/upcpocket/app/card/CardUi.kt) 新增稳定路由：`CARD_BALANCE_ROUTE = PluginRouteId.parse("card.balance")`，注册 `PluginPage`。
- 可选同时在 `UiSurface.SERVICE_DIRECTORY` 注册或保持「校园卡余额」可通过首页账户卡、桌面小组件直达；原有 `card.recharge` 与 `card.history` 路由、入口 ID 与服务目录项完全保留。
- **决策 4A 联动**：在 [AppNav.kt](../../app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt) 中，将 `WidgetLaunchTarget.CARD_BALANCE` 改为：若 `pluginUi.page(CARD_BALANCE_ROUTE) != null` 则导航至 `card.balance`（`launchSingleTop = true`），否则安全回退 `AppRoutes.HOME`。同步更新 `docs/m5/README.md`。

### 4.2 页面模块设计

#### (1) 顶栏
- 左侧圆形返回按钮，居中标题 `校园卡余额`。
- 右侧更多菜单（`⋮`）：
  - **数据说明**（弹出/展开既有说明：总余额含过渡余额、30 分钟桌面组件刷新、HTTP 明文传输提示、本地缓存位置与不加密说明）
  - **清除余额缓存**（同时清理快照、余额曲线历史与月度汇总缓存，不删除学校账号）
  - **学校账号设置**（`host.openSchoolAccountSettings()`）

#### (2) 翠绿渐变主余额卡 + 快捷操作栏
- **主余额卡**：
  - 背景：翠绿/青绿对角渐变 + 右侧柔和同心圆环装饰（浅色与深色模式使用各自对比度达标的文字色与底色）。
  - 左上：钱包图标 + `校园卡余额`；右上：圆形刷新按钮（点击调用 `CardBalanceService.refreshCurrent()`，刷新期间旋转指示器，不清空已有余额）。
  - 中部：`¥` + 超大号 `totalBalanceText`；当 `transitionCents != 0L` 时下方小字展示 `卡内 ¥${data.balanceText} · 过渡 ¥${data.transitionText}`（过渡为 0 时保持简洁单值）。
  - 底部：左侧状态+时间（如 `采集于 10-29 20:59` / `更新失败 · 保留上次余额` / `尚未查询`），右侧胶囊 `本人校园卡`（或绑定异常提示；未绑定账号时主卡下方直接给出「设置学校账号」按钮）。
- **快捷操作栏**：紧接主卡下方并排两个圆角按钮——**「微信充值」**（`host.open(card.recharge)`）与**「交易流水」**（`host.open(card.history)`），当对应能力可用时展示。

#### (3) 「余额曲线」卡片（面积折线图 + 底部滑块）
- **UI 结构**：
  - 头部：折线图标 + `余额曲线`，右侧单位 `元`。
  - 范围分段选择器：`7天` / `30天` / `90天` / `全部`（默认 `30天`）。
  - 当前选中采样点读数行：左 `MM-dd HH:mm`（跨年时显示 `yyyy-MM-dd HH:mm`），右翠绿粗体 `¥ x.xx`（若该采样点含过渡余额可附小字 `含过渡 ¥y.yy`）。
  - **面积折线图（`core:designsystem` 新增 `AreaTrendChart`）**：
    - `Canvas` 自绘：3 条水平虚线网格 + 左侧动态 Y 轴刻度（如最大/中位/最小，保留 1–2 位小数，单值时上下各展宽避免除零）；翠绿折线（平滑或清晰折线）+ 下方垂直渐变面积填充；选中点的垂直虚线与外圈光晕圆点；底部首尾 X 轴日期标签（`MM-dd`）。
    - 支持直接点击/横向拖动图面选点。
  - **底部滑块（Slider）** + 居中小字 `拖动查看各次采集余额`：滑块索引与选中采样点双向同步；默认选中最新一条采样点。
  - **少点/空态**：
    - 0 点：展示占位图框与提示「点击上方刷新按钮查询余额后，将在此自动记录余额变化」。
    - 1 点：绘制水平基线 + 终点发光圆点（与参考图一致），滑块固定在末端并提示「继续采集后将绘制变化曲线」。

- **本地余额采样历史存储（`feature:card`）**：
  - 文件路径：`noBackupFilesDir/card-balance-history-v1.json`（使用 `AtomicFile`，不参与系统备份，未单独加密，与 `card-balance-v2.json` 一致）。
  - 存储格式：
    ```json
    {
      "format": "upcpocket.card-balance.history",
      "version": 1,
      "accountId": "...",
      "studentId": "...",
      "samples": [
        { "fetchedAt": 1730206740000, "balanceCents": 313, "transitionCents": 0 }
      ]
    }
    ```
  - **写入规则**：
    - 仅在 `DirectCardBalanceRepository.refreshCurrent()` 校验账号/代次/清理门闩全部通过、且 `card-balance-v2.json` 写入后，在同一 `fileLock` 内追加采样点。
    - 去重合并：若最新一条记录的总余额（`balanceCents` 与 `transitionCents`）完全相同且距今 `< 30 分钟`，原地更新最新记录的 `fetchedAt` 避免频繁点刷新刷出大量重复点。
    - 容量上限：最多保留 **500 条**，文件上限 **64 KiB**，超出时丢弃最旧样本。
    - 旧用户升级平滑过渡：若已有 `card-balance-v2.json` 且无历史文件，首次读取时可将当前快照作为初始单点（不伪造过去日期）。
  - **清理与安全约束**：
    - 严格校验 `accountId` 与 `studentId`，异号或损坏文件直接忽略/清理；`isClearPending()` 为真时拒绝展示。
    - `DirectCardBalanceStore.clearBalanceData()` 与 `clearAll()` 同步删除 `card-balance-history-v1.json`（含 `.bak`/`.new`）。
    - `AppGraph.invalidateSchoolAccountData` 在插件未激活分支中静态删除该文件。

#### (4) 「每月消费」卡片（月度柱状图，决策 2A）
- **UI 结构**：
  - 头部：柱状图图标 + `每月消费`，右侧分段切换 `半年`（近 6 个月，默认）/ `一年`（近 12 个月）。
  - 选中月汇总区：左侧 `YYYY年M月` + 大号 `¥ xx.xx`（未获取时显示 `--` + 提示文案）；右侧胶囊按钮：
    - 若已同步交易笔数：显示 `N 笔交易`（或有收入时可展示 `收入 ¥x.xx`），点击可进入 `card.history` 并**预选该月份**（需为 `card.history` 或 `CardHistoryScreen` 补充可选初始月份内存传递，不走外部 Intent）。
    - 未同步或同步失败：提供明确的**「同步月度消费」**按钮（以及遇验证码时的受限网页登录入口，复用现有 `CardHistoryLoginDialog`）。
  - **渐变柱状图（`core:designsystem` 新增 `MonthlyGradientBarChart`）**：
    - 暖珊瑚垂直渐变圆角柱（`topStart/topEnd = 6–8dp`，底部小圆角）；柱宽按 6 柱 / 12 柱自适应。
    - 未获取月份不画 `0` 高度实柱冒充无消费，改用浅灰虚线底槽区分；完整同步且支出为 0 的月份画极低基线并明确显示 `¥ 0.00`。
    - X 轴显示月份数字（如 `5 6 7 8 9 10`）；选中月数字高亮并在正下方绘制小圆点。
  - 底栏：左 `● 月消费 · 元`（含上次同步时间），右 `点击柱形查看当月` + 手动刷新图标。

- **协议拉取与缓存存储（决策 2A）**：
  - **数据获取（[CardHistoryClient.kt](../../feature/card/src/main/kotlin/com/upcpocket/app/data/cardhistory/CardHistoryClient.kt)）**：
    - 新增可取消的批量汇总方法 `fetchMonthlySummaries(months: List<YearMonth>, onProgress: ...)`：
      - 若无有效会话先执行 `login()`（仅由用户主动点击同步触发，不自动后台跑）；遇 `INTERACTION_REQUIRED` 返回明确状态交现有 `CardHistoryLoginDialog` 处理。
      - 逐月串行调用既有 `summary(month)`（`GET /berserker-search/statistics/turnover/count`），并可按需调用 `page(month, current = 1, size = 1)` 获取该月 `total`（注意：接口 `total` 为当月全部交易条数含充值，UI 必须诚实标注为 **`N 笔交易`** 而非「N 笔消费」，除非该月全部流水已被用户拉取并按支出过滤）。
      - 每次请求之间保持节流间隔（如 `200ms`），每一步复核 `isCurrent(owner)` 与 `epoch`；某月失败不中断已成功月份，返回 `MonthlySummaryBatchResult(succeeded, failedMonths)`。
  - **本地聚合汇总存储（`CardMonthlySummaryStore`）**：
    - 文件路径：`noBackupFilesDir/card-monthly-summary-v1.json`（`AtomicFile`，不进系统备份）。
    - **严格最小化字段**（绝不存储单笔流水、商户名、token 或 Cookie）：
      ```json
      {
        "format": "upcpocket.card-monthly-summary",
        "version": 1,
        "accountId": "...",
        "studentId": "...",
        "credentialGeneration": 1,
        "updatedAt": 1730206740000,
        "months": [
          { "yearMonth": "2026-10", "expenseFen": 2384, "incomeFen": 0, "transactionCount": 21, "fetchedAt": 1730206740000 }
        ]
      }
      ```
    - 容量上限：最多保留最近 **24 个月**，文件上限 **32 KiB**。
    - **账号失效与清理规则**：
      - 换号 / 删号 / 凭据不可读：`AccountDataScope.PERSONAL_DATA` 时彻底删除该文件并清空内存 Flow；`AppGraph.invalidateSchoolAccountData` 同时支持插件未激活时的静态文件删除。
      - 同号改密：`AccountDataScope.SESSIONS_ONLY` 时使校园卡内存会话失效，可保留同号历史汇总（与余额快照策略一致，展示前核对 `accountId + studentId`，拒绝旧请求写回）。
      - 用户在余额页点击「清除余额缓存」时一并清除该文件（受清缓存门闩保护）。
      - 同步更新 [docs/PRIVACY.md](../PRIVACY.md) 的「校园卡余额与缓存 / 校园卡原生流水」章节，明确说明仅持久化月度聚合汇总数字、不保存单笔流水与 token。

---

## 5. 视觉与主题系统适配（`core:designsystem`）

1. **可选新增「深海夜色」主题预设**：在 [ThemePreferences.kt](../../core/designsystem/src/main/kotlin/com/upcpocket/app/designsystem/ThemePreferences.kt) 新增 `ThemePreset.MIDNIGHT`（或通过深色种子色映射），深色模式下贴近参考图深蓝夜色层次（底层深海军蓝、卡片中深蓝、时间轴子卡略亮蓝灰、高亮天蓝），既有枚举名绝不改名以防 DataStore 兼容破坏。
2. **双主题语义色板**：为翠绿余额卡、暖珊瑚月消费柱、琥珀电量图标、天蓝待办图标建立统一的深浅色适配组（确保浅色模式下文字与图标满足 WCAG 可读对比度）。
3. **材质兼容**：所有新卡片容器复用 `GlassCard` / `GlassSurface` / `appScaffoldContainerColor()`，确保 Material 3、轻量玻璃（API 33+）与自定义背景三种外观均无视觉穿帮。

---

## 6. 推荐分阶段实现与验证清单

按风险与依赖分为 3 个阶段逐步提交、每阶段独立验证：

### 阶段一：余额采样历史 + 月度汇总存储 + 余额详情页（`card.balance`）+ 4A 小组件跳转
- `core:designsystem`：新增 `AreaTrendChart`、`MonthlyGradientBarChart`、`OverviewMetricCard`。
- `feature:card`：
  - 新增 `CardBalanceHistoryStore`、`CardMonthlySummaryStore`，并接入 `DirectCardBalanceRepository`、`CardBalanceService`、`CardHistoryClient` 的写入、读取、清缓存与账号清理。
  - 实现 `CardBalanceDetailScreen` 并注册 `card.balance` 路由；支持从「每月消费」点击带初始月份跳转 `card.history`。
- `app`：
  - `AppGraph.invalidateSchoolAccountData` 补充两个新文件的无插件静态清理。
  - `AppNav` 将 `WidgetLaunchTarget.CARD_BALANCE` 指向 `card.balance`（缺插件回退首页）。
- **验证**：`:feature:card:testDebugUnitTest`（历史采样追加/去重/上限/账号隔离/清缓存门闩、月度汇总缓存与部分失败、账号切换拒绝迟到写回）、`checkModuleBoundaries`、`:app:testDebugUnitTest`。

### 阶段二：首页「校园账户」2×2 概览（1A）+ Hero 时段头图（3A）
- `app`：
  - `UiPrefsStore` 新增 `home_overview_masked` 与 `home_hero_banner_enabled`（含单元测试与缺键默认值回归）。
  - `AppearanceScreen` 增加「首页时段头图」开关。
  - `HomeScreen` 重构：沉浸式 Hero 时段头图（矢量校园插画 + 纪念日 + 设置按钮）+ 「校园账户」2×2 网格（余额 / 电量 / 本月支出 / 待办事项 + 眼睛防窥开关）+ 保留下方「常用服务」与长按排序。
- **验证**：`:app:testDebugUnitTest`（偏好恢复、防窥态、缺插件降级、模块排序保留）、`:app:assembleDebug`、离线模拟器浅/深色 + 轻量玻璃 + 自定义背景视觉走查。

### 阶段三：首页 7 天周条 + 竖向时间轴升级 + 文档同步
- `feature:timetable`：
  - `TimetableService` 新增纯本机 7 天缓存查询方法（不触发联网、不改变课表当前查看周）。
  - 升级首页 `TimetableHomeSection` / `TodayPanel` 为 7 天周条 + 竖向时间轴（合并已缓存课程与 `LocalTimetablePersonalAgenda`，保留上课中进度条、详情弹窗、地图入口与所有真实状态）。
- 文档同步：更新 `ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md`、`docs/m5/README.md`。
- **验证**：`:feature:timetable:testDebugUnitTest`（跨周/未同步/无账号/本机日程合并/不触网断言）、`checkModuleBoundaries`、`:app:assembleDebug`、离线模拟器走查。
- **真实校园验证边界**：余额刷新与月度消费真实 CAS 同步需在获得用户授权的本人真实账密后单独验收；未跑真实 CAS 时，交付报告须如实将真实学校接口链路标记为「待本人真实账密验收」，不得以 Mock 测试冒充。

---

## 7. 后续优化记录（2026-12-01 用户反馈，待实现）

以下条目为针对已落地首页与校园卡改版的后续优化决策，**仅记录，当前源码尚未实施**：

1. **首页头图精简与诗句开关**：
   - 删除首页顶部「早上 / 中午 / 下午 / 晚上」时段状态胶囊。
   - 首页诗句展示增加独立开关（可关闭显示）。
2. **首页多课时时间轴连接线优化**：
   - 修正多节课/多日程场景下左侧时间轴节点圆点、竖向连接线与起止时刻文本的对齐和连贯性问题，避免相邻条目之间连接线断节或错位。
3. **校园账户卡片去底图图标**：
   - 删除「校园账户」2×2 卡片（校园卡余额、宿舍剩余电量、本月支出、待办事项）右下角的大号水印底图图标，保持简洁视觉风格。
4. **设置新增「首页设置」汇总页与模块显隐开关**：
   - 在设置中新增独立的「首页设置」二级页，统一收纳当前分散在设置/外观中的首页相关选项（如首页头图、诗句开关、首页纪念日、卡片拖动排序等）。
   - 新增首页各模块是否显示的独立开关（例如可关闭「校园账户」「常用服务」等模块的首页显示）。
   - **与服务页「固定到首页」的冲突处理**：关闭「常用服务」模块显示时保留用户已固定的服务集合不丢失；并在「服务」页执行图钉固定操作或查看固定状态时做好清晰联动/提示，避免出现“已固定但首页不显示”的困惑。
5. **全局交互动效与特效优化**：
   - 统一优化全局点击、操作反馈、页面与标签切换时的动画和微交互特效。
   - 实施前查阅项目维护者 GitHub 账号（`dlam12138`）Star List 中的前端设计/动效相关参考项目（需确认对应实现与 Jetpack Compose 性能边界，遵循 `jetpack-compose-performance` 约束与系统动画时长）。
6. **校园卡详情页进入自动刷新**：
   - 进入校园卡余额详情页（`card.balance`）时自动发起一次余额请求更新（遵守现有受控账号绑定、凭据代次与清缓存门闩校验，不触发静默 CAS，只请求余额直连接口）。
   - 同时保留页面内原有的手动刷新图标和入口。
