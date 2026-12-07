# 更新与验证

## AI 百事通 · 开发中，未发布 · 2026-12-07

- 增加端内只读工具引擎、百事通插件和学校账号页的独立模型配置槽位；首发预设 DeepSeek，支持用户自带 Key 和自定义 HTTPS 兼容端点。
- 开发代码提供版本化校历、公开通讯录、空闲教室、近期本人核验后的校园卡余额、用户确认的宿舍表计和图书馆只读查询；洗衣房仅为静态点位导览，实时状态未接入。结果保留来源与时间信息，个人结果留在本机。
- 本节描述开发中的代码，不改变已发布的 2.2.1 工件；真实模型 API、校园网/VPN、真实 CAS 和真机测试尚未完成。验证结果以本轮交付报告为准。 [设计与范围](design/2026-12-07-campus-assistant-mcp-mobile-plan.md)

## 2.2.1 · 正式发布 · 2026-12-07

2.2.1 / 67 于上海时间 14:52:36 正式公开并设为 latest，沿用冻结候选 APK 原字节。旧版更新线路继续指向 2.0.3 / 24。 [详细更新公告与宣传图](releases/2.2.1-notice.md) · [发布记录与工件核验](releases/2.2.1.md) · [应用内更新说明](releases/2.2.1-update-notes.txt)

- **惟真学堂待办**。在「服务 → 学习平台」查看 AI 智课和图谱课的已读取进度，添加带截止时间的个人待办。学生主动同步，在官方页面登录并确认本人。中国石油大学（华东）机构登录以 HTTPS 打开学校统一身份认证，提交后也以 HTTPS 接续智慧树回跳。同步结束尝试清理专用浏览资料，失败时会提示重试。 [Issue #61](https://github.com/dlam12138/UPCPocket/issues/61)
- **作业清单**。手动添加课堂派、学习通和标准雨课堂的作业与截止时间，关闭应用后仍可查看。可打开原平台或保存符合格式的官方作业链接，雨课堂提供微信小程序入口指引。三平台的作业和通知自动读取待核对授权渠道及真实样本后接入。作业详情跳转待真机验证。 [Issue #62](https://github.com/dlam12138/UPCPocket/issues/62)
- **QQ 交流群**。「设置 → 关于 UPC Pocket」新增「加入群聊」，点击后尝试打开 QQ；无法打开时提示复制群号并在 QQ 中搜索。仍可复制群号，复制失败会提示重试；加群结果由 QQ 处理。
- **液态玻璃外观**。在「首页 → 设置 → 外观 → 界面风格」可选择液态玻璃。移除轻量玻璃选项，原轻量玻璃设置升级后自动切换为液态玻璃。页面、卡片、按钮、筛选、日期时间控件和弹层采用统一的中性材质。输入框保留原生轮廓，原生底部弹层使用内部柔光。
- **晶透玻璃外观**。在「首页 → 设置 → 外观 → 界面风格」新增第四套独立风格「晶透玻璃」（`UiStyle.LODY_GLASS`），保留「石油大学 / Material 3 / 液态玻璃」并存；克制地仅在悬浮外围交互控件（底栏胶囊及抬起色散镜片、侧边导航栏、顶栏独立圆形/胶囊操作按钮与顶部渐隐、FAB、跨窗口屏幕坐标采样下拉菜单、浮层提示、首页头图右上角设置按钮、服务页悬浮搜索胶囊与校园地图浮层控件）使用实时 AGSL 光学玻璃并支持自定义壁纸透光，页内卡片与常规按钮保持 0.5 dp 细线分组；硬件加速 Android 13 及以上生效，Android 12 / 12L 回退静态半透明浮层。
- **底栏镜片**。支持光学底栏的设备可按住当前标签抬起镜片。拖动时隐藏静止选中底色，每跨过一个标签触发一次系统触感，松手切换页面。Android 12 和 12L 使用静态玻璃。
- **材质来源**。「液态玻璃」质感参考 Lody Android；「晶透玻璃」悬浮光学引擎改编自 [Lody Android](https://github.com/LodyAI/lody-android/tree/ead28b8d33bd47b739afb109adb8090352d6f0d3)（MIT，固定提交 `ead28b8d33bd47b739afb109adb8090352d6f0d3`）。两者的玻璃轮廓、边缘折射与镜片色散参数均沿用 Comma Android 的 AGPL-3.0-only 实现。 [Lody Android 外观说明](https://github.com/LodyAI/lody-android/blob/80f34d2c6bb4eb939b2e7cc1c9e6b3e51ca6f505/README.md#appearance) · [Lody 移植与许可记录](../app/src/main/assets/third-party/lody-android/NOTICE.md) · [Comma 移植与许可记录](../core/designsystem/src/main/assets/third-party/comma/NOTICE.md)
- **博士生学号**。修复校园卡对大写 B 加 8 位数字的学号识别，覆盖 `B26…`。已经保存的账号会在应用恢复时重新识别。真实博士账号的校园卡业务仍待校方服务验证。 [学号格式与依据](../API.md#账号状态与受控身份)
- **公开培养方案**。复核 2024–2026 级随包收录的 247 个条目，修正 2024 级经管实验班、2024 和 2025 级人工智能类本研一体班、2025 级碳中和拔尖班的学院归属。以前保存的目标仍可打开。 [Issue #60](https://github.com/dlam12138/UPCPocket/issues/60) · [学院归属复核记录](design/2026-12-02-curriculum-full-courses-plan.md#221-学院归属复核)
- **课表网页登录**。学校要求交互时可在统一身份认证页面继续。课表业务页加载完成后再检查会话，检查失败时提示如何继续。关闭登录窗口或旋转屏幕会取消该窗口仍在进行的验证，已经开始保存的会话可能写入完成。
- **周课表排版**。按实际可用宽度分配周日至周六的列宽，修复部分小屏和显示缩放下周六被截断的问题。节次栏与课程网格在缩放后也能对齐。空间不足时提示横滑。
- **校园卡**。诊断可定位到登录回调、本人核验、流水或汇总，并区分本人学号不匹配、学校服务异常和数据格式错误。校园卡回调未返回登录结果时，流水和充值可手动尝试学校网页登录。通过本人核验后，可恢复流水查询、充值准备或待查订单的只读查询。 [实测与接口复核](research/native-card-history.md#221-反馈复核2026-12-05) · [校方校园卡指南](https://nic.upc.edu.cn/7489/list.htm)
- **应用内更新**。更新弹窗新增同版本官方 APK 下载、链接复制和 SHA-256 校验文件入口。应用内更新会反馈系统安装状态，返回应用后核对实际已装版本。 [Issue #63](https://github.com/dlam12138/UPCPocket/issues/63) · [更新说明](updates/README.md#221-的更新选项)
- **宿舍电量**。新增古镇口西区本科生原生只读电量查询（仅传公开楼栋/楼层/房间参数，不携带学号；跳转校方缴费页面仍交由外部浏览器）；唐岛湾电量拆分为寝室电量与空调电量并对齐界面风格，可分别保存房间和读数、查看当前房间的本机查询历史与趋势折线图，消除进入/查询抖动并明确表计采集时间。
- **空闲教室**。支持直接选择楼栋，点选或划选节次；清空节次后可浏览教室目录，点击教室查看所选日期的全天课表。
- **大屏适配与交互细节**。新增平板/折叠屏宽屏侧边导航栏与多栏布局（含首页、课表、专注双栏及宽屏头图适配）；扩充首页头图激励诗句词库；修复 UPC 悬浮底栏切换落位后胶囊抖动、底部弹层顶部 inset 反馈循环、服务页切页搜索栏延迟显示与弹窗底色/分段预设换行问题。
- **性能与安装包体积**。保持视觉与功能不变，通过横幅/校徽 WebP、赞赏码量化、R8 优化资源收缩、语言资源过滤、DEX 压缩、精简重复 ProGuard 规则与新增 Baseline Profile 显著缩小全架构 Release 安装包体积；拆分专注页 500 ms 计时重组与后台统计聚合，新增 `LodyGlass`/底栏渲染缓存，收窄 `AppNav` 重组范围，预缓存平面图多边形路径与校园卡趋势样本、补齐列表 `key`/`contentType`，并将更新检查/清理及桌面组件广播 I/O 与 IPC 移出主线程。
- **底座与许可**。接入固定版本 `UPCPocketCore 0.4.0`（空闲教室、课表日期/周次/节次、校园地图、平面图、通讯录与公开网页入口）；项目开源许可切换为 `AGPL-3.0-only`，补充商业授权联系说明与社区鸣谢。 [构建与 Core 依赖说明](BUILD.md#upcpocketcore-依赖)

## 2.2.0 · 正式发布 · 2026-12-04

2.2.0 / 56 于上海时间 10:14:12 正式公开并设为 latest，承接原 2.1.2 预览线。旧版更新线路继续指向 2.0.3 / 24。 [详细更新公告与宣传图](releases/2.2.0-notice.md) · [发布记录与工件核验](releases/2.2.0.md)

- **只读教务系统**。在「服务 → 学习与空间」新增独立工作台，核验本人学号后按需查询成绩明细、考试等级、学业方案、教务周历、选课进度、教室排课、学籍毕业和教务通知。子页可从顶栏下拉切换，较长的筛选项使用下拉菜单。学校教务网页继续提供选课、报名和申请入口。 [教务入口与边界](m5/README.md#教务系统jwxt独立只读模块)
- **公开培养方案**。离线收录 2024、2025、2026 级分别 81、80、86 个专业条目，共 247 个。「课程 / 学期 / 学分 / 说明」提供课程明细、通识选修参考、学期安排和正文。修正部分本研一体班跨页续表、双语课名拆分及方向识别。部分课程明细仍待核对，可直达官方 PDF 对应页复核。「成绩与学分 → 总览」可根据本机已同步成绩查看目标方案进度，缓存读取中有单独的状态提示。
- **校园通讯录**。新增学院公开教师名录，支持按学院筛选、按姓名或拼音检索，可打开教师官网主页或学院官方名录。
- **首页**。七天日期条将已同步课程与本机个人日程并入时间轴，时刻与节点对齐。「校园账户」集中展示余额、电量、本月支出及待办，并可遮挡概览数值。「首页设置」集中管理时段头图、座右铭、纪念日、卡片拖动与模块显隐。隐藏「常用服务」保留固定项，可在服务页重新开启。
- **课表与日程待办**。打开课表和切换学期、周次时优先读取本机缓存，用户点击刷新或拉取课表后再联网，失败时保留已有课表。待办截止、提醒及个人日程起止时间采用统一的日期与时间选择器。 [课表刷新逻辑](design/2026-12-02-jwxt-layout-and-timetable-cache-first.md)
- **校园卡**。桌面余额组件直达余额详情，对有效绑定的账号在进入详情后尝试一次直连刷新。可查看本机余额采样趋势、按需同步月度消费，从月度汇总打开流水时沿用月份筛选。全局背景与校园卡余额背景可分别设置。新增大写 BZ 加 8 位数字的完整学号格式识别，学校端仍待对应账号核验。
- **外观与交互**。默认风格切换为「石油大学」，更新深浅配色、底栏图标和选中胶囊。桌面应用名称改为「UPC Pocket」，启动图标底色调整为深蓝。按钮及卡片加入短按压反馈，统一弹窗、筛选菜单、周条和分段操作动效。二级页面支持系统预测性返回。 [2.2.0 更新计划](design/2.2.0-update-plan.md)
- **应用内更新**。打开应用时按自动检查偏好查询已签名更新清单。可选择下载或跳过该版本的自动提醒，关于页保留手动检查，安装由 Android 确认。
- **可靠性与构建校验**。修复专注计时恢复后的重复结算，补齐 Room v1 旧库兼容校验。图书馆插件未激活时仍可随账号清理本机会话。插件描述符与实例构造解耦，隔离构造及恢复失败。收窄宿主业务接口、集中 Gradle 公用配置，并加入 PR 构建、测试和 Lint 校验以及发布脚本的新旧两条更新线路核查。 [Issue #43、#45 实施记录](design/2026-12-03-next-backlog.md)

## 2.1.1 · 正式发布 · 2026-11-29

- 「服务 → 学习与空间 → 成绩与学分」提供总览和课程明细，可按学期、课程性质或成绩分段查看。学期筛选默认收起无课程记录的学期，也可展开核对空记录、未同步和失败状态；统计按所选学期范围内可计入的成绩计算，待核记录另行提示。 [学校来源与范围](upc/官方入口.md#211-成绩与学分学校来源)
- 「服务 → 学习与空间 → 卓越楼平面图」离线提供古镇口卓越教学楼 A、B 两区共十个楼层图层，可搜索房号并查看校准后的房块、墙线、门洞和走廊。B 栋有可靠楼层对应关系的图层按楼栋楼层显示，其余保留原图图注；现场楼层牌、A514 门牌和实际通行仍待核对。 [图层与来源](design/2.1.1-update-plan.md#古镇口卓越教学楼-ab-平面图)
- 课表页新增「全部 / 仅看课程」切换，可隐藏日程待办与个人日程展示；所选展示模式保存在本机。
- 日程待办支持原位完成、排序；可创建本机个人日程并在首页「今日安排」查看。新增「今明课表」桌面组件和首页正计时/倒计时纪念日，并修正今明组件显示课程数量及轻量玻璃日期选择器遮挡问题。
- 外观支持自定义背景和取色；首页与课表卡片可选长按排序，默认关闭。轻量玻璃底栏及拖动卡片的材质表现也有调整。 [卡片拖动与外观 PR #19](https://github.com/dlam12138/UPCPocket/pull/19) · [PR #20](https://github.com/dlam12138/UPCPocket/pull/20)

2.1.1 / 45 于上海时间 12:00:51 正式公开并设为 latest。旧版更新线路继续指向 2.0.3 / 24。 [正式记录](releases/2.1.1.md) · [应用内更新说明](releases/2.1.1-update-notes.txt) · [开发计划与范围](design/2.1.1-update-plan.md)

## 2026-11-23 · iOS 静态网页版整合（不属于应用发版）

- 从 PR [#16](https://github.com/dlam12138/UPCPocket/pull/16)（作者 Lycoris）整合独立的静态 PWA 到 `web/`，只保留应用外壳、Safari 书签与 V3 学期课表导入、`.ics` 临时预览、待办、专注和离线缓存。图书馆（唐岛湾、古镇口东区、求是）、空闲教室、学校校历和 e站通改为固定学校官方入口。
- 站内登录、站内预约、`server/`、`deploy/`、代登录服务与相关加密脚本不进入本版；`web/` 不请求 `/api/config`、`/api/calendar` 或其它后端接口。保留原设计、官方地址、浏览器数据约定、第三方 ical.js 及其 MPL-2.0 许可证。
- 同步 [README](../README.md)、[架构](../ARCHITECTURE.md)、[内部契约](../API.md) 的 Web 本机导入契约、[隐私说明](PRIVACY.md)与[文档索引](README.md)，新增 [ADR 008](adr/008-ios-pwa-local-data-and-school-links.md)、[ADR 009](adr/009-web-semester-timetable-import.md)与 `docs/web.md`（`web/` 与 `docs/web.md` 已于 2026-12-02 从本仓库移除，iOS 端见独立仓库 [UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS)）。保留 Android 2.1.0 开发内容与 [ADR 007](adr/007-offline-campus-navigation.md)。
- 本轮实际执行：源码、静态资源引用、相对链接与差异核查。未构建、未运行单元测试或浏览器、未访问学校服务，也未验证真机安装与离线行为。不改变 Android 行为，不新增应用版本。

## 2.1.0 · 正式发布 · 2026-11-23

- 新增「服务 → 学习平台」。集中打开知到（智慧树）、雨课堂、课堂派、石大云课堂和惟真学堂，提供云课堂校外访问帮助。聚合入口支持搜索和固定到首页。
- 新增 4×4「本周课表」桌面组件。按周日至周六显示已同步的课程与节次，点整卡打开课表。缺少缓存时提示同步。
- 日程待办卡片默认在「课表」页顶部，可通过「设置 → 应用 → 日程待办位置」改到「专注」页计时控制下方。两个位置共用同一份本机待办与提醒，通知和组件都能打开完整待办页面。
- 新增「服务 → 校园地图」，可固定到首页，支持两校区地点搜索、步行与骑行路线预览。课表详情可点「在校园地图查看」。地图与路网随应用提供，在本机算路。 [范围与数据来源](adr/007-offline-campus-navigation.md)
- 骑行路线可在已有路网的接点转为步行。地图用蓝色实线和橙色虚线分别标示骑行、步行，显示下车点和分段距离。下车后偏航按步行重算。 [连通条件与数据](adr/007-offline-campus-navigation.md)
- 补录唐岛湾看台东侧网球场和关联入口，以及体育馆东南门、讲堂群西北门和文理楼西南门的室外步道。 [点位与离线验证](adr/007-offline-campus-navigation.md)
- 校园地图启用前台定位后，显示实时位置、转向指引与剩余路线，确认偏航后从新位置重新规划。手选起点用于预览；现场楼门、通行和真机定位仍待验收，古镇口西区主要路网待补。 [开发计划](design/2.1.0-update-plan.md#校园地图与前台导航)
- 新增「服务 → 校园通讯录」，支持按校区查找学院、部门和办事窗口。可打开系统拨号器，已关联地图的地址可查看校内路线。
- 「服务 → 官方网页」支持把教务系统、数字石大、教务处官网、学院官网等校园网页固定到首页「常用服务」。点图钉固定或取消，从首页点卡片交给浏览器打开。
- 新增「体育馆预约」。在「中国石油大学体育场馆」公众号依次打开「场地预定 → 场地预定」。入口提供学校的公开规则。 [预约规则](https://sports.upc.edu.cn/2023/0606/c7678a405213/page.htm)
- 新增唐岛湾「游泳馆预约」。在同一公众号依次打开「场地预定 → 游泳馆预定」。服务页按常用校区筛选游泳馆，完整的官方网页目录会显示该入口。 [游泳馆介绍](https://news.upc.edu.cn/info/1432/114958.htm)
- 可在「服务 → 校园生活」或「校园官方网页 → 生活」找到两项入口，点击「复制公众号名并打开微信」后在微信内查看场次、提交预约及核对结果。Android 真机交接与预约提交待验证。 [入口来源与验证范围](upc/官方入口.md)
- 「首页 → 设置 → 关于 UPC Pocket」新增 QQ 交流群和「支持开发」。可复制群号，展开微信赞赏码并保存原图到相册。赞赏自愿，所有功能免费使用。
- 修复唐岛湾图书馆选座未及时显示新开放日期的问题。进入选座页、从预约记录切回选座，或点刷新和重试时，会重新读取学校提供的日期和馆区。原选择有效时保留，失效时改用学校返回的第一项。 [开发说明](design/2.1.0-update-plan.md#唐岛湾选座日期刷新2026-11-22)

2.1.0 / 41 于上海时间 12:25:47 正式公开并设为 latest。正式 APK 沿用验收包原字节，旧版更新线路继续指向 2.0.3 / 24。 [正式记录](releases/2.1.0.md) · [开发与验收](design/2.1.0-update-plan.md) · [应用内更新说明](releases/2.1.0-update-notes.txt)

## 2.0.9 · 正式发布 · 2026-11-19

- 「校园官方网页 → 学习」和「服务 → 官方网页」新增教务系统、数字石大、教务处官网和学院官网，点按后由外部浏览器打开。 [官网来源与验证范围](upc/官方入口.md#209-校园官方网页)
- 在「首页 → 设置 → 校园」选择常用校区。空闲教室、图书馆和电费按此选择打开，页内可以切换校区。服务页显示所选校区及通用的官方网页，另一校区的网页可从完整目录查看。 [2.0.9 开发与验收](design/2.0.9-update-plan.md#常用校区与服务分组)
- 修复唐岛湾图书馆布局图放大后座号缺字、重叠的问题。座位格能容纳完整号码时显示座号。 [座位图修复](design/2.0.9-update-plan.md#唐岛湾座位图号码重叠)
- 图书馆用打开的书本和阅读者图标区分古镇口的东区座位与求是座位。 [入口说明](design/2.0.9-update-plan.md#古镇口两馆座位入口图标)
- 标准版和固定磨砂版「今日课表」在上课时显示「剩 N 分钟」，以本机已同步课表计算。系统调度可能延迟刷新。 [显示与验收](design/2.0.9-update-plan.md#今日课表组件显示剩余上课时间)
- 「首页 → 设置 → 外观」可选择界面风格：默认 Material 3，可选轻量玻璃。轻量玻璃为 opt-in 且真机性能尚未验证；光学底栏仅用于 API 33 及以上，桌面组件外观不变。 [外观与采用条件](design/2.0.9-update-plan.md#底栏样例与采用条件)
- 修复首页快速下拉后的回弹与底栏周围留白拦截滑动。轻量玻璃底栏以主题渐变和导航图标绘制水滴，待办浮层与短提示采用更易读的底色。 [滚动修复](design/2.0.9-update-plan.md#首页快速下拉异常回弹)
- 周课表单独课程占满日列，重叠课程按组并排。首页重新读取同日、同账号的课表缓存时，保留已显示课程直至结果返回。 [课表调整](design/2.0.9-update-plan.md#课表周网格半宽与课名截断)
- 唐岛湾选座可对学校返回且仍有效的「现在」进入预约确认。真实预约结果待验。 [时段修复](design/2.0.9-update-plan.md#图书馆选择现在后无法确认预约)

2.0.9 / 34 于上海时间 23:34:23 正式公开并设为 latest。正式 APK 沿用送审包原字节，旧版更新线路继续指向 2.0.3 / 24。 [正式记录](releases/2.0.9.md) · [更新公告](releases/2.0.9-notice.md) · [应用内更新说明](releases/2.0.9-update-notes.txt)

## 2.0.8 · 正式发布 · 2026-11-18

版本为 **2.0.8 / 29**，基于 `39ca82f` 定向整合 PR [#8](https://github.com/dlam12138/UPCPocket/pull/8) → [#9](https://github.com/dlam12138/UPCPocket/pull/9) 的相关改动。以下是本版更新，测试与未验证部分见 [开发记录](releases/2.0.8-development.md)，前期目标与来源见 [总计划](design/2.0.8-update-plan.md)。

- **研究生校园卡**：受控本人身份、余额查询、卡业务 CAS 表单和流水本人匹配统一采用完整学号规则；保留原 8–16 位 ASCII 数字，新增大写 S/Z/M 加 8 位数字、TS 加 9 位数字、BY 加 10 位数字。保留前缀及大小写，不从脱敏信息推导目标；账号代次、缓存隔离与未知订单防重保持。学校公告只是格式示例，研究生真实 CAS、余额、流水及充值准备尚未验证。
- **五 Tab 与服务**：开发导航为“首页 / 课表 / 服务 / 待办 / 专注”，按稳定 route 定位；服务支持分类、搜索与首页固定。首次未设置使用四个默认快捷，主动取消全部固定后保持空集合。首页今日课程、待办、余额与统一设置入口保留。
- **官方校历**：服务“学习”、首页固定及“校园网页 → 学习”共用固定的[教务处校历栏目](https://jwc.upc.edu.cn/603/list.htm)，由系统浏览器打开。无需账号或课表插件，不解析图片推算周次，不新增课程提醒、导出或系统日历写入。
- **应用内外观与图表**：继续使用 Material 3，保留动态取色、配色与深色模式。流水、专注、电量图表按本地已有数据展示，部分分页数据继续说明加载范围。液态玻璃候选的取舍见 [开发记录](releases/2.0.8-development.md)。
- **4×2 课表组件**：按实际 dp 高宽与字体决定后续课程区，修复宽而矮的 Launcher 网格仅显示一节课的问题；空间不足时优先保留主课，沿用已缓存今日课表与本地刷新边界。
- **待办截止与组件**：新增独立可空截止 `dueAt`，与提醒分别编辑和清除；v1→v2 显式新增字段，旧任务截止为空，原任务、提醒、revision 和文件名保留。新桌面组件显示有限事项摘要及全部未完成数，支持完成、打开任务和“＋”直达新建；宿主动作、冷暖启动和本地时间重绘已接入，实际验证范围见开发记录。详见 [待办计划](design/2.0.8-todo-widget.md)。
- **选座开发**：唐岛湾、古镇口东区和求是接入“座位列表 / 布局图”；列表按原座号稳定排序，地图只裁外围空白并保留通道，提供概览、缩放、平移与复位。展示切换共用原座位和时段，进入房间恢复个人隐藏偏好，读取未完成或失败时阻止选中及确认。学校协议与预约预检分别保留，详见 [选座与外观计划](design/2.0.8-library-layout-and-widget-appearance.md)。
- 校园卡、电量、今日课表和待办可在系统桌面组件列表中各自添加**玻璃版**。组件和预览使用自带雾面与弧形反光的静态材质，底色略透。普通组件按全局外观显示，默认近实底。两种版本共用功能与更新。
- **应用内课表**：普通字号恢复紧凑的 44dp 节高和 40dp 星期表头。普通手机在同一行选择学期和周次。周日到周六及 14 节均保留，大字号按需横滑。长课名在卡片中显示省略号，点开详情可见全名。
- **兼容基线**：采用 AGP 8.13.2 / Gradle 8.13、Kotlin 2.3.10 / KSP 2.3.6、Compose BOM 2026.02.01、Room 2.8.5；保留 Navigation Compose、手动 AppGraph 与 RemoteViews。不导入 #9 的四项全局 Lint 禁用，focus 独立 v1 数据库及兼容表保留，见 [ADR 005](adr/005-2.0.8-toolchain-and-widget-state.md)。

首轮手机验收反馈后，座号改为独立全宽行，根主题及面板内容色已统一。用户已确认此前修改的原组件通过验收。新增玻璃版与课表的两轮手机反馈及实际验证见开发记录。

显示修复的 25 项定向测试、design system 与课表 Lint、签名 R8 Release 构建通过；修复包已保留数据安装 API 36 模拟器，深色新增待办的输入、键盘及保存路径已检查。原候选的 341 项测试是独立历史范围，本轮没有重复全量回归；Lint 与微信 SDK 构建警告保留。实际帧率、Launcher 检查与遗留问题见[开发记录](releases/2.0.8-development.md)，修复包仍待用户手机复验。研究生真实业务未验；本轮预约、取消、签到、下单、付款均未执行，离线测试不能代替真实校园验收。

2026-11-18 16:16:30（上海时间）正式公开并设为 latest。正式 APK 沿用固定磨砂候选原字节，旧版更新线路继续指向 2.0.3 / 24。桌面组件玻璃质感列入长期计划。 [2.0.8 发布记录](releases/2.0.8.md) · [更新公告](releases/2.0.8-notice.md)

## 2.0.7 · 正式发布 · 2026-11-16

- 校园卡连接恢复、余额及流水读取、充值准备与网络诊断改进沿用已验收第一部分；详细范围与各轮验证见开发记录，不扩写为真实付款或到账验证。
- 课表组件按课程开始、结束与上海午夜安排本地重绘，增加 30 分钟本地兜底；修复边界任务续排时同名替换自身的问题，不周期登录学校或遍历学期。
- 校园卡组件在存在组件时每 30 分钟、联网条件下读取本人余额，首次添加安排一次读取；移除最后一个组件停止周期，账号和缓存代次隔离继续生效。
- 删除课表与校园卡组件刷新键，保留整卡导航；电量沿用现有手动刷新。校园卡页面和组件主金额统一为卡内余额加过渡余额的总额，小字显示过渡余额。
- 系统后台限制可能延迟更新；未同步、未缓存、离线和失败保留历史值继续真实表达。版本仍为 2.0.7 / 28，最终小组件候选已通过用户验收，正式包沿用其原字节；开发侧实际验证和未验证边界保留于 [开发记录](releases/2.0.7-development.md)。
- README、[更新公告](releases/2.0.7-notice.md)与[合并推广公告](releases/2.0.6-2.0.7-promotion.md)增加对或许是小鸡、讨厌星期四两位同学的意见反馈及调试支持致谢。公告审核后推送 `main`/`v2.0.7`，上海时间 17:37:08 正式公开并设为 latest；六附件沿用已验收 APK 和旧更新文件原字节。详见[正式记录](releases/2.0.7.md)。

## 2026-11-16 · Agent 文档体系（不属于应用发版）

- 精简根 AGENTS、保留原文归档，新增 7 份有独立约束的局部指令；加入排除非必要极端测试、真实 CAS 验收使用本人已授权真实账密、任务读取与文档维护规则。
- 新增当前 ARCHITECTURE、内部 API、CONTRIBUTING、四条追溯 ADR、Agent 加载/兼容说明与[审计交付报告](agent-native/2026-11-16-audit-and-delivery.md)；纠正 BUILD 的 Kotlin 版本及流水网页登录隐私表述，不改业务代码或公共接口。
- 当前开发仍为 2.0.7 / 28，candidate3 已验收并仅本地提交，尚未公开发布，见[2.0.7 第一部分记录](releases/2.0.7-development.md)；公开下载仍为下述 2.0.6。本轮不生成 APK、不触发 CAS、不推送或发布，实际文档检查结果见建设报告。

## 2.0.6 · 正式发布 · 2026-11-15

- 今日课程移至首页顶部，待办与服务更紧凑；优化课表网格、详情、查询页和设置。图书馆登录默认折叠，学校账号状态显示“已保存”。
- 空闲教室重排常用条件、详细筛选、当前结果和楼栋/房间层级，保留两校区、卓越 A/B 及真实错误状态。
- 纳入 [PR #5](https://github.com/dlam12138/UPCPocket/pull/5) 的本人校园卡微信充值，保留作者归属；输入金额后单次点击直接拉起微信，保留未知订单防重、账号守卫和单次请求。
- 修复业务会话失效、待查标记可靠提交及空额度配置兼容；开发侧本人账号原生只读准备复验通过，未独立执行真实下单、微信付款或到账。
- candidate4 用户验收通过，原字节 5,596,216 bytes / 2.0.6 / code 27；最终定向 261 通过、1 跳过，独立审查、Lint、R8/资源收缩、保留数据安装和空账号组件冷启动检查完成。上海时间 18:48:33 正式公开并设为 latest；六附件保留旧更新线路原字节。[正式记录](releases/2.0.6.md) · [更新公告](releases/2.0.6-notice.md)。

## 2.0.5 重大更新 · 正式发布 · 2026-11-14

- 新增石光只读服务：活动搜索、分页、原生详情、五模块学分学时与本人参与记录；支持学校网页登录与手动继续，不提供报名、取消或签到。
- 新增 e站通“事项 / 待处理 / 在办”：名称及部门多关键词搜索、分页、原生指南和本人队列；保留进页自动认证，增加登录、重试和学校账号入口，不执行申请或审批写操作。
- 流水按月改为年月点选；稳定保留网页登录入口，完成验证及本人核验后恢复当前筛选的第一页，加载全部仍由用户主动触发。
- 修复普通 CAS 表单字段超过旧长度上限时提前拒绝，以及 e站通成功信封数组被错误当整数的问题；区分普通表单、确认挑战、明确拒绝与未知拒绝，每次前台操作有界认证。
- 诊断升级 schema 4，贯穿凭据恢复、密码提交、挑战、回调及业务会话；账号/诊断清理拒绝迟到记录，不记录凭据或业务正文。完善石光深色学校验证页与手动继续。
- 用户验收通过；最终签名 Release 在 API 36 模拟器用真实账号完成四项正常密码登录及本人只读读取，课表组件冷刷新和整卡导航通过。最终 XML 849 项、847 通过、2 跳过、零失败或错误；真实验证码/二次验证和完整设备矩阵仍未验证。
- 沿用已验收的长期签名 R8 + resource shrink APK，2.0.5 / code 26，5,497,912 bytes；六件发布附件已同批公开，旧包更新元数据原字节保留。当时设为 latest，旧版线路保持 2.0.3。详见 [发布记录](releases/2.0.5.md) 与 [更新公告](releases/2.0.5-notice.md)。

## 2.0.4 可选独立安装 · 2026-11-12

- 已发布 [2.0.4 GitHub Release](https://github.com/dlam12138/UPCPocket/releases/tag/v2.0.4)，[百度网盘](https://pan.baidu.com/s/15ulVIs3PrZ2gQlc1gmE9vA?pwd=tvdv) 为备用下载，提取码 `tvdv`。旧版可继续使用，旧版数据无法迁移到新版，请按需更新；新旧包可并存。见 [安装公告](releases/2.0.4-notice.md) 与 [发布记录](releases/2.0.4.md)。

- 新版独立应用标识 `com.upcpocket.next`，显示名“UPC Pocket 新版”，沿用源码命名空间；与旧包数据、桌面组件分离并可并存。使用独立长期 Release 签名和 `update-next.json` / `update-next.sig` 更新线，不覆盖旧版更新资产、不执行数据迁移。

- 古镇口空闲教室新增“全部 / 卓越 A / 卓越 B”本地分类过滤，数量与列表同步，可叠加“仅看空闲”；切换分类不额外查询。

- 2026-11-12 整合超星两馆区升级与 main 中的校园卡原生流水；流水含本人核验、分页、按月、搜索与学校收支汇总，真实只读验收见 [记录](research/native-card-history.md)。历史图书馆候选 APK 不包含流水。

- 评审增量：POST 后畸形响应/协议异常保持 Unknown 并防重，不冒充未提交；时段默认与选择器统一遵守时长规则和上海时区，最终预检拒绝未知房间座号。旧 3fbc389… APK 为评审中间包。

- 古镇口东区与求是房间页对齐唐岛湾，默认按座位选；新增按时段找、个人隐藏、撤销及房间隐藏管理。复用生产时段控件、候选行、底部摘要和隐藏面板。
- 分别核对超星 seat / seatengine 官方完整时段占用查询；不套用 libseat 时间 ID、分页或当前地图状态。严格处理异常、禁用座位与不完整集合。
- 预检及异步结果绑定账号、会话、房间与查询代次；POST 边界登记防重，结果未知在同进程同会话内跨页面/新 ViewModel 禁止重复提交。预检失败或验证码不登记已发送。
- versionName 2.0.4 / versionCode 25；可选独立安装。发布新版四件套，并原字节附带旧版 `update.json` / `update.sig`，使 latest 下旧线路仍返回 2.0.3；旧 Release 资产不变。没有真实预约、取消或签到验证。历史候选验收见 [候选记录](releases/2.0.4-chaoxing-library-parity.md)。

## 2.0.3 正式版 · 2026-11-07

- 新增本机待办、一次性提醒、首页摘要，以及支持整页滑动的首页/课表/待办/专注四项悬浮导航。
- 空闲教室记住校区，进入默认今天上午，切换校区/日期/预设时段自动查询，自选节次手动查询；补齐首次使用引导。
- 图书馆新增按时段找座位和本机个人隐藏，**本轮先适配唐岛湾**，古镇口东区与求是保留原流程。感谢 [@kujochisaki3378](https://github.com/kujochisaki3378) 的 [Issue #1](https://github.com/dlam12138/UPCPocket/issues/1) 建议。
- 完善分页、并发存储、迟到响应、提醒旧动作与预约会话保护；保留真实错误/未知状态。未执行真实预约/取消/签到。
- R8 通用 Release：5,082,641 bytes，SHA-256 `641a8da010d04b4e17ba97c009cab33e2dfd8d0131353df555f0c30a261b1bb1`。同批发布签名更新清单，沿用原开发证书覆盖升级。
- 完整说明、下载与验证边界见 [2.0.3 发布记录](releases/2.0.3.md)。下方候选条目保留当时阶段状态，以正式发布记录为准。


## 2.0.3 图书馆按时段找座位与个人隐藏候选 · 未发布

- 最终评审补齐合法空终页、预约预检期间换号/取消、迟到提交响应隔离；library 198 / app 99 项测试无失败（各 1 skip）。最终精简包为 `UPC-Pocket-2.0.3-library-time-search-final.apk`，完整校验信息见本节验收记录。
- 唐岛湾房间页新增「按座位选 / 按时段找」，默认原座位流程；按时段找用 HH:mm 起止、点「查找座位」
  才联网，只查当前房间、首次一页、手动加载更多，按服务端 `page/hasMore` 与稳定 id 去重，
  识别重复页/倒退/不推进并封顶 20 页；部分失败保留同条件结果，完整读完才写「共 N 个」。
- 先用当前公开前端与本人账号最小只读请求核实 `searchSeats/{date}/{begin}/{end}` 是 UPC 真实协议：
  `begin/end` 为当天分钟数，`data.seats` 按 row*1000+col 还原座位，`page/hasMore` 真实分页，
  不同区间返回不同数量说明结果对区间敏感（未实测完整区间逐座逐分钟行为）；候选选中后按官方 `startTimes/endTimes` 匹配真实 HH:mm
  并使用服务端原始 id。两模式确认守卫分离，当前占用不否决未来区间可约；最终提交只发一次，
  未知/超时不重提。详见 [验收记录](releases/2.0.3-library-time-search.md)。
- 本机个人隐藏：独立 DataStore 命名空间（system+馆区+房间+seatId），候选更多/座位图长按/已选
  均可隐藏，选中即清空，Snackbar 撤销；地图弱化并独立标记、不重排；房间更多菜单「隐藏的座位（N）」
  底部面板逐个/全部恢复。仅本机偏好，不上传、换号不误删、恢复不改变学校状态。超星独立协议未改。
- 评审修正（同分支新提交）：隐藏存储改为 DataStore 单 `edit` 原子变换（并发/异常不丢更新、不假成功）；
  隐藏响应校验房间+代次、单次 entries 派生 ids、选中隐藏立即清选；分页严格校验 page/hasMore 与坏条目、
  用服务端页号/同页去重/终页重叠、失败后重试真发请求；会话范围预约防重闩（close/reenter/新 VM 不再
  POST，POST 前验证码不冒充已发送）；预览改用生产组件+同一 UiState 派生规则并真实点交互流程；
  已隐藏数改为已加载候选交集；证据措辞按实际强度（不同数量只说明区间敏感）。
- 验证：`feature:library` 179 tests（1 skip）/ `app` 99 tests 0 失败，模块边界、Debug/Release Lint、
  `lintVitalRelease` 通过；11 张主场景 + 5 张交互流程合成截图（生产组件、UI 文本核对「共 5 个」无
  「加载更多」、部分失败、确认时长、已加载中隐藏），可控合成服务真实点查找/选座/隐藏/撤销/恢复/
  失败重试；Release 覆盖安装保留数据并冒烟首页四 tab/Pager 与待办/空闲教室/图书馆入口。
- 独立产物 `artifacts/2.0.3/UPC-Pocket-2.0.3-library-time-search.apk`，**5,082,641 bytes**，
  SHA-256 `7F1021FFE01BEE1F8C891B0D3C6823552043942E0BBD2089B9F57EA38CB770F8`，
  R8 + resource shrink universal，签名证书 `07aaae87...1d06281`（开发签名，与已验收 pager 包一致），
  versionCode 24；已验收 `UPC-Pocket-2.0.3-pager-dock.apk` 不覆盖。未执行真实预约/取消/签到，
  未发布。

## 2.0.3 使用引导、空闲教室与本机待办候选 · 未发布

- 学校账号保存成功后，明确提示返回课表并点击右上角刷新；保留“已保存，尚未验证”的真实状态。
- 课表首次使用、账号变更后等待查询、未读取学期和需要学校网页验证时，显示对应下一步；读取成功后不再显示等待刷新提示。
- 电量输入提示选择楼号、填写房间和主动查询；桌面组件页说明先查询、添加、手动刷新及返回功能页。
- 在现有“设置 → 关于”中增加使用指南，保留原有设置入口与页面结构。
- 空闲教室记住上次校区；每次进入默认上海时区今天与上午，预设条件变化自动查询，自选节次保持手动查询；日期区移除“今天”按钮。
- 请求取消与代次隔离继续生效；失败或无完整响应不显示空闲，`d.js` 空闲交集与完整查询键缓存不变。关于页使用指南同步为新行为短文案。
- 新增本机独立待办：仅标题/完成/可选一次性提醒，支持添加、编辑、完成/撤销、删除/撤销误删；独立 Room 库与学校账号清理分离，换号不删个人待办。
- 首页页头下、常用服务上方新增全宽待办摘要：未完成数量、至多两条、独立勾选与添加，列表和计数共用同一 Repository Flow。
- 底部改为首页/课表/待办/专注四项悬浮胶囊 dock：视觉/覆盖结构移植 ZZUPocket（3beuml，MIT，commit `dda318e9...`），只换 UPC 四入口；胶囊覆盖内容、不占整条底栏，浅色半透明/深色 surface、0.5dp 渐变描边、圆形选中泡与窄软影。
- 四个一级页本身支持整页左右拖动（左滑下一页/右滑上一页，两端不循环），连续跟手下拉、松手吸附/取消回弹；胶囊选中泡与图标色态随 Pager 进度连续动画，点击只 `animateScrollToPage`，不压 Nav 返回栈。通知/组件/首页卡片与 Pager 选中同步；二级页/键盘/编辑 sheet 不翻页，课表内部横向控件优先。
- Pager 预加载保留四页状态但不自动登录/查课表：`LocalPluginPageActive` 门控课表 `start()`、Focus 权限请求和 Todo pending 通知；`LocalDockClearance` 给滚动末尾/FAB/Snackbar 留出 88dp+导航栏余量。
- 提醒使用 AlarmManager + 持久化 revision：通知/精确闹钟拒权真实提示，完成/删除/编辑/稍后 10 分钟取消旧调度，旧通知动作按 taskId+revision 拒绝；普通进程死亡、重启、包更新和授权变化后可重建，不依赖常驻 Worker。
- 专注/热力图的数据与样式不属于本轮范围；`FocusHeatmap.kt`、`Heatmap.kt`、`FocusStatsScreen.kt` 保持 `3905611`，仅 `FocusScreen` 增加活动页权限门控与 dock 底部余量。
- 本地候选版本为 2.0.3 / versionCode 24，正式下载与在线更新仍以已发布的 2.0.2 为准。
- 构建、宿主与相关模块单测、Release Lint 和模块边界检查通过；完成 API 36 覆盖安装、首次使用提示、今日课表组件与空闲教室校区恢复/自动查询冒烟。详见 [候选验证记录](releases/2.0.3-candidate.md)。
- 本轮待办候选最终验证：app 99（1 skip）/ todo 24 / timetable 133 / focus 34 单测 0 失败，模块边界与 Debug/Release Lint 通过；R8 + resource shrink 通用 Release 为 **5,000,721 bytes**，SHA-256 `11281640C259D529582412DA9C41C3B8591BE7A2A2BF127802757510EDA344F8`；专用 probe 完成普通进程死亡提醒、完成/稍后/点击、拒权再授权、精确闹钟、重启、强停边界、旧动作零副作用、包更新重排，以及本轮整页 Pager 拖动/取消/点击、首尾/快速切页、组件/通知深链、键盘/二级页保护、四 tab 浅深×1.0/1.5 截图。详见 [待办、Pager 与 dock 验收记录](releases/2.0.3-todo-home-dock.md)。

## 2.0.2 正式版 · 2026-11-06

- 用户验收通过，合并课表修复、诊断与更新支线；版本 2.0.2 / versionCode 23。2.0.1 为未正式发布的本地候选。
- 修复课表 CAS 网页布局与周响应 MIME 误判，保留严格业务校验；反馈用户已确认课表恢复。
- 新增有界本机诊断导出、签名清单验签、多线路下载与系统确认安装；发布四件套后客户端可检查正式更新。
- 沿用原签名，R8 精简通用 APK；不卸载、不清数据，保留历史研究。详见 [2.0.2 发布记录](releases/2.0.2.md)。

以下 2.0.1 各候选条目保留当时未发布状态，不代表当前发布版本。

## 2.0.1（22）应用内更新候选 + 课表 r3 用户复测确认（本地，未发布）· 2026-11-06

- **课表 r3**：反馈用户已明确复测正常；前条 5081 记录的“未复现/未确认”保留为当时证据，不再作为当前用户状态。
- **更新入口**：设置 → 关于 → 更新，显示当前版本；前台每天最多一次元数据检查，可关闭，只用 Toast；手动检查才弹出版本、大小、3–5 条纯文本说明和“更新/稍后”，不增加首页卡/顶级入口。
- **清单信任**：固定 GitHub 仓库与 `gh-proxy.org`/`ghproxy.net`/官方线路；清单原始 UTF-8 字节用内置 ECDSA P-256/SHA256withECDSA 公钥验签；固定字段、整数 versionCode、minSdk、tag/asset、大小、SHA-256、最高已见版本重放保护；不接受清单给的任意主机/算法。
- **下载与安装**：单任务 `.part` 下载、进度/取消/切换线路，完整 size+SHA-256+包名/versionCode/minSdk/证书兼容校验；PackageInstaller 会话交由系统最终确认，不静默、不卸载、不清数据；未知来源授权拒绝/安装取消不循环。
- **发布准备**：新增仓库外私钥的 `tools/release_update.ps1`，生成 APK + `update.json` + `update.sig` + `SHA256SUMS.txt`；公钥入库，私钥路径只从环境变量读取，脚本不打印私钥。**未上传、未 push/merge/publish**，`v2.0` tag/附件未改。
- **验证**：全仓 **565 tests / 84 suites / 0 failures / 0 errors / 2 skipped**；lint 0 errors / 7 warnings；boundaries 与 R8 Release 通过。新增 updater 单测、.NET→Android 签名交叉夹具、真实网络手动测试入口；独立 probe 模拟器完成 22→23 的检查/下载/校验/系统确认安装，并实测取消安装、未知来源拒绝与错误 APK 证书拒绝。完整结果与最终 APK 路径/hash 见 [2.0.1 发布记录](releases/2.0.1.md) 第 10 节。

## 2.0.1 续修 r3 · 周响应 MIME/正文分类与有效 JSON 误标修复（本地构建，未发布）· 2026-11-06

- 新报告（schema 2，39 事件）实际显示：两次网页登录均完成 CAS→APP_CALLBACK→APP_PAGE，Cookie 解析 2 项并保存，`get-index` 成功 27 个学期；四次 `WEEK_REQUEST` 都在 HTTP 200 / 5081 bytes 后 `QUERY_FAIL reason=SCHEMA phase=WEEK detail=RESPONSE_NON_JSON`。该 detail 在旧代码同时表示“MIME 非 JSON”和“JSON decode 失败”，无法据此认定 WAF/登录页/错误 MIME。
- 同账号/同协议本机只读对照：索引 2493 bytes、`application/json`、27 学期；当前周 2827 bytes、`application/json`、`e=0`、7 天/7 日；官方页面 JS 的 `scheduleLists` 同样调用 `/timetable/wap/default/get-datatmp`，body 同为 `year/term/week/type=2`。端点/账号/协议形状有效，用户 5081 未在本机复现，不能据此声称用户已修复。
- 诊断 schema 3 新增固定 `mediaType`（JSON/JSON_SUFFIX/TEXT/HTML/OTHER/MISSING）与 `bodyType`（JSON_OBJECT/JSON_ARRAY/HTML/LOGIN_LIKE/EMPTY/MALFORMED/OTHER）；失败事件同时带 `responseBytes`，导出仍不含 URL/query/头原文/正文/HTML 片段/字段值/课程或账号数据。
- 固定受信 endpoint 的 200 响应先做有界正文分类：有效 JSON（含 UTF-8/UTF-16 BOM）即使 Content-Type 为缺失/`text/html`/`text/plain`/其它误标也接受，并记录同 `operationId` 的 `RESPONSE_MIME_MISMATCH`；随后仍执行完整 envelope/业务 schema。HTML/登录页、JSONP/文本、malformed 一律拒绝；普通 HTML 为 `RESPONSE_HTML`，以 `{`/`[` 开头的 malformed 为 `RESPONSE_MALFORMED_JSON`；2 MiB 上限、TLS/域名/固定路径/禁重定向/单次认证恢复未改。
- UI 按真实类别：登录页、普通网页、格式异常、响应过大、网络/TLS/超时分别提示，并保留“已保留上次缓存/暂无可用的旧缓存”的真实差别，不再把所有格式错误归为一句“无法识别的数据”。
- 验证：`feature:timetable` **133 tests / 0 failures**；全仓 **516 tests / 75 suites / 0 failures / 0 errors / 1 skipped**；`:app:lintDebug` 0 errors / 7 warnings；`:feature:timetable:lintDebug` 0 errors / 4 warnings；`checkModuleBoundaries` 通过；`:app:assembleRelease` 通过（R8 + resource shrink，通用 ABI）。新增覆盖有效 JSON 误标接受、`+json`、HTML 含 JSON 片段拒绝、malformed 区分、错误 MIME 下 10013 仍走认证、超限、BOM、错误 MIME 的周仍发布、普通 HTML 保留完整缓存、格式文案、同 operationId 的 MIME_MISMATCH 事件。
- 模拟器 `emulator-5554`（`upcpocket_api36`，Android 36）`adb install -r` 覆盖保留数据，课表已有缓存正常显示，点刷新后显示“已更新”，今日时间更新到 10:42，无崩溃。该次为正常 JSON，不产生 MIME_MISMATCH；不是用户 vivo 真机复测。
- 交付：`E:\UPCpocket\.local\artifacts\UPC-Pocket-2.0.1-timetable-response-classify-r3.apk`，**4,708,133** bytes，SHA-256 `4A759EA8E7251E8A21966788DDCE44D23A6A9927318B8DC7568C7341BE774177`；`2.0.1`（21），证书 SHA-256 `07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281`，仅“压缩 Release 构建、开发签名”。未 push/merge/publish，未改 v2.0 tag/附件；r2 APK 保留为中间证据。
- 仍未确认用户 5081 的正文类别；下一次报告会给出 `mime=` 与 `body=`。若 `body=JSON_OBJECT/ARRAY` 且 MIME 误标，本版接受并记录 MIME_MISMATCH；若 `body=HTML/LOGIN_LIKE/MALFORMED`，本版不会假成功，按新类别继续处理。

## 2.0.1 续修 · 课表返回原生“无法识别的数据”诊断与兼容（本地构建，未发布）· 2026-11-06

- 用户录屏：网页登录里学校课表已完整显示彩色课程，返回原生先短暂“连接中”后提示“学校返回了无法识别的数据；已保留上次缓存”，同时下面又说“查询失败，且没有缓存”。20:15 诊断 ZIP 是另一次操作，只有 7 条 WebView 事件；`WEBVIEW_FINISH OK` 仅是 `onPageFinished`，无 `QUERY_*`，因此**没有该用户原始响应，具体根因未确认**，不能把“用户数据不兼容”写成已证实。
- 诊断 schema 2：新增固定 `phase/detail`、HTTP 状态、响应字节数、条目数；`operationId` 从网页登录贯穿 Cookie 接管→索引→会话/缓存→周查询→发布/失败；新增空 Cookie/旧上下文、非 JSON/登录页、索引/周解析规则、缓存保存、发布与兼容规则码。仍不含 URL/query/头/正文/字段值/课程名/教师/地点/账号/异常 message，沿用 24h/1MiB/队列/epoch 清理与导出白名单。
- 兼容修复（评审后收紧）：只保留冗余 `order`/`totalLength`/声明 `weekday`/`c_N` 起始容错、整数值浮点、空单元格、非 `c_N` 元数据、`week` 分隔符/范围格式和重复节次去重；`week` 无法解析或明确排除请求周、相邻错周日期、空 `classes` 日、带课程的 `c_15`、缺名/缺 `lessArr`/越界条目一律明确失败，不补周、不跳过、不产生部分周；UI 恢复周日至周六固定框架，未覆盖日期标未知；历史/暑期无效学期仍可跳过，当前学期不可用则失败。
- Cookie 接管：按业务/页面/根路径合并 `CookieManager`，页面完成后延迟 350ms 再自动提交；Service 在采纳成功后直接查当前周，避免二次 refresh 断链和重复索引。
- 文案：有缓存才说“已保留上次缓存”，否则“暂无可用的旧缓存”；WeekPanel 改为“查询失败，暂无缓存”；网络超时/TLS/HTTP/登录页分别提示，不一律 `SCHEMA`。
- 验证：`feature:timetable` 119 tests；全仓 502 tests / 74 suites / 0 failures / 0 errors / 1 skipped；`:app:lintDebug` 0 errors / 7 warnings；`:feature:timetable:lintDebug` 0 errors / 4 warnings；`checkModuleBoundaries` 通过；`:app:assembleRelease` 通过。新增相邻错周拒绝、周标签排除请求周拒绝、缺名/缺 `lessArr`/空日/`c_15` 失败、解析失败不覆盖完整缓存、今日读旧完整缓存、周日框架边界课程、同名不同 path Cookie 优先级。模拟器 `emulator-5554` 覆盖安装：本机授权账号真实只读 27 学期/第 9 周 7 课，同 operationId 的 AUTH/INDEX/WEEK/CACHE 事件齐全；断网 10s 超时记录 `TRANSPORT_TIMEOUT` 且保留缓存，恢复网络重试成功。
- 交付：`E:\UPCpocket\.local\artifacts\UPC-Pocket-2.0.1-timetable-schema-fix-r2.apk`，**4,708,133** bytes，SHA-256 `97D7A0B570C80C38E51B0C434E02D8E1910D27BD8D89CD2BFF8FD1A27947B2CE`；`2.0.1`（21），证书 SHA-256 `07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281`，仅“压缩 Release 构建、开发签名”。未 push/merge/publish，未改 v2.0 tag/附件；上一轮 `...schema-fix.apk`（E52D…）保留为中间证据、不作为交付包；该用户真机未复测，核心结构不兼容时仍会失败但下一次报告可给出具体规则码。

## 2.0.1 · 课表网页登录空白修复（本地构建，未发布）· 2026-11-05

- 真实用户反馈：课表自动登录触发验证码后打开网页登录，WebView 像此前图书馆登录一样没有正常加载。排查确认不是 tab/Insets/遮罩，而是 Compose `AndroidView` 内 WebView 缺显式 `MATCH_PARENT`：修复前 `layoutParams=-2×-2`、CAS `body=0`、移动登录 iframe `0×0`，用户名顶部 `-124`；补齐后 iframe `412×839`、用户名/密码/`LOGIN` 均在视口内。
- 修复：显式 `MATCH_PARENT`、首次布局后再导航；新增课表专用 HTTPS host/path/端口策略（CAS `/cas/`，课表 `/a_upc/api/cas/login`、`/site/weekschedule/`、`/timetable/wap/default/`，不含 Chaoxing 域）；主框架非法跳转显示可恢复错误，SSL/HTTP/网络错误有明确提示；渲染进程退出可重建，旧代次回调按账号/代次/epoch 丢弃；只保留 4dp 顶部进度条，错误页可“重新加载”。未照搬图书馆的 CAS iframe JS 注入。
- 合成回归：`feature:timetable` 100 tests（新增 8 URL/目标码策略 + 2 挑战地址服务测试），全仓 482 tests / 0 failures / 1 skipped；`:app:lintDebug` 0 errors / 7 既有 warnings；`checkModuleBoundaries` 通过；`:app:assembleRelease` 成功。
- API 36 `upcpocket_api36`（`emulator-5556`）`install -r` 覆盖保留数据：CAS 空表单可见（Release 蓝色 `LOGIN` 按钮 `y=1403–1406`）；深色、1.5× 字体、键盘、断网错误→恢复网络重载、返回均实际检查。未故意触发真实验证码，不声称验证码流程成功；真实账号仅完成一次正常 CAS/只读课表加载，未预约/取消/签到。
- 本机诊断：关于页新增“导出诊断报告/清除诊断记录”和记录开关；私有 noBackup 目录滚动 24h/约 1 MiB 的固定枚举事件，用户主动生成 `summary.txt`+`events.jsonl` ZIP 后经系统分享面板发出；FileProvider 仅开放专用导出子目录，临时只读授权，不自动上传。事件不含账密/Cookie/URL/请求响应/课程或房间内容；换号/删号先清空诊断，诊断失败不影响业务。详见 [隐私说明](PRIVACY.md)。
- 合成回归新增诊断 schema/拒收/编码、TTL/容量/并发清理/坏文件/FileProvider 范围/分享 Intent 与课表目标码测试；`feature:classroom` 实机公开查询、`feature:library` 实机断网 WebView 错误均产生固定码报告。
- 精简包：`release/UPC-Pocket-2.0.1-diagnostics.apk`（构建产物 `app/build/outputs/apk/release/app-release.apk`），**4,675,365** bytes，SHA-256 `E0829FB1FA60EB7053F9A1D614E23628CEBF97C7A6DA992E981AB1E7E8092017`；版本 `2.0.1`（21），证书 SHA-256 `07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281`，只能标为“压缩 Release 构建、开发签名”。未改 v2.0 tag/附件，未 push/merge/publish。详见 [2.0.1 修复记录](releases/2.0.1.md)。

## 2.0 正式版 · 2026-11-05

- 用户验收通过，合并 M0–M5 到 main；版本 2.0（versionCode 20）。
- 包含统一学校账号、本人余额绑定、课表、图书馆座位认证与预约、空闲教室语义修复、三 tab 与三个简洁桌面组件。
- 默认签名 R8 精简 Release，沿用兼容开发证书；删除本地过时预览 APK，保留研究资料与有用途的 debug 测试工具。
- 详细范围、验证与已知限制见 [2.0 发布记录](releases/2.0.md)。以下 M0–M5 条目保留开发时的历史现场。

## M5.9 · 全应用文案精简与压缩 Release（开发分支，未发布）

- 在 `490914c` 上只改用户可见文案与少量无信息重复布局，不改组件视觉、认证协议、数据字段/账号隔离、后台更新和原生预约/状态守卫。
- 首页删除问候后半句、页脚长免责声明与服务卡泛化小字；校园卡改为“余额 / 已绑定 / 上次读取 / 更新时间”，删除常驻“查询目标/学号/读取于”重复。
- 课表首连、网络/失效、空周、今日未查询、课程详情与说明全部收短；删除“原始时间字段/单双周源信息/只读”等实现或自证文字，保留 13–14 节“时间待确认”、缓存/离线/失败区分和课表说明中的作息来源。
- 空闲教室页脚收为“绿色：所选节次均空闲。仅反映学校排课；临时占用或调课以现场为准。”；删除数据来源/只读/不提供预约的重复说明；查询按钮不再在出错时重复显示第二个“重试”。
- 电费入口删除两校区系统差异和证书细节，只保留“唐岛湾 楼号 + 房间号查询 / 查询电量”“古镇口 在学校页面查询 / 打开学校页面”；唐岛湾页删除流程教学与“不提供充值”。
- 图书馆入口删除 libseat/Chaoxing/原生等实现名，统一为唐岛湾/古镇口/求是 + 功能短句；登录页删除受控账号/密码不进入插件的自证；libseat 时间与预约说明收短。
- 超星预约保留“提交后会占用座位；超时或结果未知先到学校记录核对，不要连续重试”；删除“真实提交/官方预约记录/不签到”等重复；`原生预约` 改为“预约”，结果未知按钮改为“先查看学校记录”。
- 学校账号删除“凭据版本/整串识别/AES-GCM/FLAG_SECURE”等实现描述，保留“已保存，尚未验证”、余额学号、清理未完成门闩和删除后果；保存按钮从“加密保存到本机/保存新密码”统一为“保存”。
- 外观删除整段 Material You/种子色/算法说明；组件设置删除快照/M2/合成值自述，尺寸标签去重；关于页把长验证边界收成两条“使用边界”，技术事实仍在关于/数据说明/课表说明。
- 保留：真实离线/缓存/未验证/失败/验证码/清理未完成/未知提交状态，带后果的删除与预约确认，单位/日期/时间，课表 13–14 节限制，空闲教室只反映排课的限制，以及“超星结果未知先核对、勿连续重试”。
- 验证：8 个模块 **412 tests / 0 failures（1 skipped）**；`:app:lintDebug` **0 errors / 7 warnings**（均为既有 manifest/mipmap 与 debug-only 预览 warning）；`checkModuleBoundaries` 通过；`:app:assembleRelease` 成功。`emulator-5556` 覆盖安装遍历主要页面，断网检查错误态，1.0/1.5 字体无新增空白卡/按钮消失。
- 精简包：`release/UPC-Pocket-M5.9-copy-compact-release-debug-signed.apk` **4,625,793** bytes（上一版 4,642,177），SHA-256 `610E458C745A6800280D1E943F77C301995656EA6E9A2E93B7A1CB37202E124C`；版本 `0.2.7-lightly-preview`（19），证书仍为 debug keystore SHA-256 `07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281`，只能标为“压缩 Release 构建、开发签名”。release manifest/APK 未发现 Synthetic provider/WidgetPreviewActivity。
- 未执行真实学校登录、查询、预约、取消或签到；未卸载/`pm clear`/改签名；release 课表真实数据分支未单独复测。详见 [文案精简验收](m5/2026-11-05-文案精简.md)。

## M5.8 · 三组件 Apple 式视觉、自适应与精简 Release（开发分支，未发布）

- 三组件统一为近实底浅白 `#F7F7F9` / 深炭 `#1C1C1E`、24dp 圆角、无 stroke；删除旧玻璃底、渐变描边、可见刷新圆盘和重阴影。刷新改为 20dp 细线 `rotate-cw` + 44×44dp 透明热区 + 轻 ripple；图标不吞整卡点击。
- 今日课表：标题 13sp、日期/状态 11sp、主课 16–17sp 最多两行、时间/地点 12–12.5sp 各一行、次课 11.5sp、页脚 10sp。色条从主课左侧改为日期行前 2×12dp 课程 tick，并在 dense 时隐藏，160dp 宽、1.0× 时也能完整显示 17 字主课。2×2 高 234dp 显示一条次课（只给开始时间），160–180dp 短卡保持单主课；4×2 显示完整主课/次课/更新时间。删除常驻“点按打开课表”。
- 校园卡：删除学号/账号常驻行，保留余额大数字 + 小“元” + 一行更新时间；真实空态/换号撤旧/失败保留旧值不变。电量：楼栋次文、房间主文、kWh 大数字；`kWh` 比“元”宽，长数值更早收缩。两组件标题 `paddingEnd=28dp`，header `wrap_content + minHeight=30dp`，1.5× 字体不再上下裁切。
- 删除课表页整行“周日至周六 · 上海时区”；删除首页“学校账号已保存，尚未验证学校密码；余额查询成功不代表 CAS 登录成功。”。真实“已保存，尚未验证”仍只在设置页展示。
- `TimetableWidgetLayout.forSize` 统一尺寸决策：dense/compact、日期、地点、次课、页脚各有阈值；160/172/180/234/360dp、1.0/1.5× 已用 `WidgetPreviewActivity`（debug-only）逐项测量行数、省略号、bounds 与上下裁切。完整矩阵见 [组件视觉修订](m5/2026-11-05-组件视觉修订.md)。
- 精简包：`app-release.apk` **4,642,177** bytes（debug `67,465,995`），SHA-256 `FE61368B88127FE092838F7D3A1601B8E8A60A60A10312DD9703DC57C44D3B3B`。R8 + resource shrink 沿用既有配置；universal ABI；无 `keystore.properties`，使用标准 debug keystore，证书 SHA-256 `07aaae87a235e3e1e99c364164a0a0774e27d8cbfd4bd68f32c03b31f1d06281`，只能标为“压缩 Release 构建、开发签名”。release manifest 无 synthetic provider/WidgetPreviewActivity；`adb install -r` 覆盖安装保留数据。
- 验证：`core:designsystem` 6、`feature:card` 53、`feature:power` 27、`feature:timetable` 90、`app` 36，合计 **212 tests / 0 failures**（debug）。Release 模拟器：三组件正常渲染；关网后 `am kill` + 点校园卡刷新，进程重建、`WidgetRefreshWorker` SUCCESS、旧缓存余额保留，页脚 `更新失败 · HH:mm`；整卡点击分别打开首页/课表 tab；设置页仍显示“已保存，尚未验证”。未执行真实学校登录/查询/预约/签到；release 课程数据分支由 debug fixture 覆盖，MIUI 网格未直接复测。
- 截图：`docs/m5/screenshots/80-85`（合成预览），README 组合图 `docs/images/widgets-light.png`；修订前参考 71/72。未 push/merge/publish。

## M5.7 · 课表周日起点/官方作息/今日组件、余额冷启动刷新与超星原生提交（开发分支，未发布）

> 历史记录：本节组件“玻璃底/48dp 圆盘刷新/67MB debug 包”已被上方 M5.8 取代，保留用于追溯。

- 课表周网格改为真实日期连续周日至周六；UPC 学期从周日起，源周顺序直接保留，不再按 ISO weekday 把周日排到最右。若源周不是周日起，按真实日期构造视窗并标出未覆盖日期，不旋转/重标课程。今日课程移到网格之前，查看其他教学周不再清空实际今天的快照；今日日期固定 `Asia/Shanghai`。
- 左轴 48dp，按学校官方 1–12 节显示起止时间（响应 `course_time` 优先）；13–14 节无官方时刻显示“时间待确认”，不推算、不新增第 15 节。页面顺序固定为页头 → 单行学期/周次 → 今日 → 周网格，连接成功条和大段只读说明移除，说明/作息来源/网页登录收进信息按钮。
- 新增今日课表 RemoteViews：默认 2×2，可拉宽 4×2；复用玻璃底/圆角/内边距/课程色槽；整卡进课表，右上 48dp 刷新独立 PendingIntent；无账号/恢复中/清理中/未同步/非教学周/今天无课/缓存日期不符分别显示，未知不显示成“无课”。只读账号归属的当前周缓存，不新建整份桌面快照。
- 余额/课表组件冷启动：`hasTargetNow` 不再在 LOADING 时丢弃点击；Worker 有界等待 `account.restore()`，CARD 冷启动 token 为空时仍由服务内部绑定/代次门闩保护。API 36 模拟器 `emulator-5556` 用户 0 实测：添加余额 2×2 → `am force-stop` → 不打开 Activity 直接点刷新 → 进程重建、Worker `SUCCESS`、组件更新为一次真实查询并显示时间；未使用 `pm clear`/卸载。
- 超星 seat/seatengine：从当前官方选座页脚本核对到 `data/apps/{seat,seatengine}/submit` 与页面级 `submit_enc`；`enc` 按官方 `submitVerify` 的 `[key=value]…[submit_enc]` 小写 MD5 形状生成，seat 含 `deptIdEnc`、seatengine 含 `wfwEngineEnc`。原生 UI 增加时段/座位选择、确认对话框、成功/拒绝/需验证/未知状态；已用未知或已用座位不能确认；只提交一次，超时/无法解析提示核对记录而不重试；验证码/风控只回官方页。`ChaoxingService` 还会在会话内按用户+房间+日期+时段+座位记住 `Unknown`，关闭/重进详情或重建 ViewModel 后同一请求不再发 GET/POST，退出会话才清空。取消/签到未实现。
- 今日课表视觉验收使用 **debug-only** `SyntheticTimetableWidgetProvider` / `SyntheticTimetableWideWidgetProvider`（`app/src/debug/`），不读账号/Service/缓存；release manifest 已确认不含 Synthetic 组件。真实 Launcher 已验证 2×2/4×2 的上课中、下一堂、今日已结束、长名称/地点、次课、浅深色和 1.5× 字体；2×2 当前场景同时显示主课和次课，48dp 刷新按钮不挤占标题；窄 2×2 在 1.5× 隐藏日期，4×2 保留日期。截图见验收记录 71–79。
- 新增本地 `TimetableWidgetTicker` + `TimetableWidgetTickWorker`：只重绘缓存，不联网；先从本机恢复账号绑定；按当前课结束/下一课开始/上海午夜安排唯一一次性 WorkManager。实测 `dumpsys jobscheduler` 有 `TimetableWidgetTickWorker`（无数据时延迟到午夜），`am kill` 后 job 仍在；`am force-stop` 会移除系统任务，Doze/厂商调度也可能延后，因此不承诺分钟级自动刷新。
- 验证：`feature:timetable` **87 tests / 0 failures**（含周日起点、周一边界不重标、跨月/学期、官方 12 节、13–14 待确认、组件状态、今日跨周保留）；`feature:library` **114 tests / 0 failures**（含 5 个原生提交协议合成测试 + 1 个服务层 Unknown 防重，均 fake transport，无真实写）；`app` **36 tests / 0 failures**（含 4 个本地边界调度测试）。`checkModuleBoundaries`、`:app:assembleDebug` 通过；timetable/library lint 0 errors/0 warnings，app lint 0 errors/2 个既有 warnings。
- 模拟器：真实今日课表 2×2 添加、拖动右边框到 4×2、整卡点击打开课表 tab、刷新启动 Worker；因本机用户 0 的课表 CAS 要求交互，真实组件保持“未同步”，另有 debug 合成 Launcher 实例完成 71–79 视觉验收。未执行真实预约/取消/签到，未恢复研讨间，未 push/merge/publish。
- APK：`release/UPC-Pocket-M5-timetable-widget-reservation-debug.apk`，`67,466,009` bytes，SHA-256 `5F923DA1DC17FED0FAD4B65FF7B4B524C3D7421E2EC71DBA40D05B95FF0CB4D8`。

## M5.6 · 空闲教室假空闲与超星保存学校账号自动登录（开发分支，未发布）

- 空闲教室假空闲根因是字段语义反转：学校 `search-all` 的 `d.js` 是**空闲教室列表**（多节为“每一节都空闲”的交集），`d.all` 是全部目录；旧代码把 `d.js` 当占用列表，B328 第 1–2 节有课、第 3–5 节空闲，查询 1–5 节时未命中 `js` 反而显示绿色“空闲”。现改为 `available = code in js`，未命中/空列表/缺字段/未知码/解析失败/网络失败一律不默认空闲；默认日期固定 `Asia/Shanghai`，筛选变化取消在途请求并递增代次，只展示完整查询键相同的缓存与上海时区读取时间。
- 交叉核对：2026-11-05 10:54 当前同一天/同校区/同楼/同节次响应 `js=89`、`all=179`、B328 不在 `js`；App UI 显示“空闲 89 / 全部 179”，B328“占用”、B341“空闲”。这是当前响应，不冒充 09:19 历史重现；09:21 官方截图不是同教室对照。合成回归覆盖混合时段、空/缺失 `js`、错误码、日期/校区/楼、1–13 边界、默认时区与迟到响应。
- 超星自动认证：新增 `UpcChaoxingAuthenticator`，复用保存的学校账密与公共 `UpcCasLogin`，走已确认的 `office → tyrzfw cas/init → cas.upc.edu.cn → tyrzfw cas/index → passport2-api casreceive → office` 链路；密码只提交给精确 CAS 地址，不提交给 passport2 手机号/超星号表单。逐跳校验 HTTPS host/path/端口、无 userinfo/fragment 与允许 query；只取 `office.chaoxing.com` 可用 Cookie 头，不持久化/不写日志；`userLoginInfo.sno` 本人核验后按 accountId/代次/epoch/revision/清理门闩发布，自动成功使旧 WebView entry 失效，失败不清理已有会话；验证码/二次验证回退受限 WebView。旧“必须独立学习通密码”的结论撤回。
- 验证：`feature:classroom` **26 tests**、`core:upc-auth` **27 tests**、`feature:library` **108 tests（1 skipped）**、`feature:timetable` **77 tests**、`app` **32 tests**，均 0 failures；`RealChaoxingAutoAuthTest` 在 API 36 模拟器独立用户内 **1 test / 5.343s / 0 failures（最终 APK）**（无 Cookie 注入，CAS→office、本人核验、seat/seatengine 只读；测后删除私有凭据/账号并移除临时用户）；App UI 已验证空闲教室 B328 占用与 Chaoxing 自动登录入口/验证码回退；用户 0 的 UI 自动登录成功未复现，不冒充。`checkModuleBoundaries`、`:app:assembleDebug`、classroom/upc-auth/library lint 通过；app lint 0 errors/2 既有 warnings。
- APK：`release/UPC-Pocket-M5-classroom-chaoxing-debug.apk`，`65,540,522` bytes，SHA-256 `159EFC4A137A50B1D6BDAC69AE64563C2CB91E3B1E8C30D4DFF4CBAA0872A277`。未 push/merge/publish；未执行真实预约/取消/签到；未恢复研讨间。

## M5.5 · 座位图浮点坐标、登录落点、课表整周/配色与首页顺序（开发分支，未发布）

- 超星座位图空白根因是真实 `getdrawseat` 返回浮点 `xleft/ytop/width/height`（如 `166.0/75.0`），旧 Int 解析失败后退化为 0，所有座位叠在左上角；改为 Float、旋转归一化、真实包围盒缩放，并保留可读下限/横滑。已用座位查询与座位图分开，失败时明确“已用未知/已用座位未取得”，不再用 0 个已用掩盖未取得。
- 超星登录后误拦的实际落点是 `passport2-api.chaoxing.com/api/v2/casreceive` 成功页 → `https://i.chaoxing.com/base`；精确放行 `i.chaoxing.com` 的 `/`、`/base`、`/base/`，仍强制 HTTPS/443/无 userinfo。到达落点且无 office 会话时只回跳一次座位入口，再走本人核验、账号代次/epoch/revision/清理门闩。
- 课表默认竖屏七天同屏：按可用宽度均分日列（最小 34dp，极窄才横滑），节高 52→34dp、星期头 46→34dp、周次 chips 改为下拉、今日课程移到网格后；保留重叠分栏、非连续节次源语义、课程详情，长名称/1.5× 字体用裁剪与省略避免重叠。
- 课程颜色由 `String.hashCode()%4` 改为账号 + 学期归属的持久注册表：20 色手工调色板、首次出现分配未占用槽位、只存身份摘要/槽位；同课跨日/周、冷启动、输入重排、新增课程保持，12 门示例课逐块采样 12 色，两两最小 CIE76 ΔE=18.1，浅/深对比度 ≥4.5:1；超过 20 门如实复用。
- 首页“校园卡”区块移到“常用服务”之后，余额查询/绑定/历史/清缓存/组件能力不变。
- 验证：`feature:library` **104 tests（1 skipped，真实回放）**、`feature:timetable` **77 tests**、`app` **32 tests**；`RealChaoxingAuthTest` 在 **API 36 模拟器进程内**通过（本人核验→seat 6 区域/48 座详情→已用座位→seatengine 21 区域，3.173s，未跳过）；`:app:assembleDebug`、三个模块 `lintDebug` 通过（app 0 errors/2 既有 warnings）。App 内完整 WebView 登录仍未重放，第 2 项按部分验证记录；未执行真实预约/取消/签到，未恢复研讨间。
- APK：`release/UPC-Pocket-M5-five-fixes-debug.apk`，`65,531,778` bytes，SHA-256 `AA1435165805B1B06840B5E905E8166931E66F245D9C3F1254CC47E57B15F4B3`。验收与截图见 [2026-11-05 验收记录](m5/2026-11-05-验收.md)。

## M5.4 · 座位预约时长选择回归（开发分支，未发布）

- 用户反馈“预约时间好像只能约一个小时”；排查不是学校接口被写死，而是 libseat 在拿到 `endTimes` 后自动把 `ends.firstOrNull()` 设为结束时间，首个选项通常是 1 小时；Chaoxing 只读查看则固定 `+60` 分钟，且只显示开始时间。
- libseat：开始时间变化后保留学校返回的全部结束选项，不再自动选第一个；未选结束不能确认；结束时间变化立即更新底栏、时长和确认参数；开始时间变化后清除旧结束并重新请求有效结束；切换座位/日期/楼层/区域清除旧时段。学校 `maxHour` 仅作为真实提示展示，不用它臆造上限，最终以 `endTimesForSeat` 返回为准。
- Chaoxing：只读查看不再固定 1 小时；按 `timeUnit` 生成开始/结束选项，结束不超过开放结束时间；开始变化重取可用结束和已用座位；结束变化按所选区间重取已用座位；仍只打开官方页，不新增原生写协议。
- 新增回归：30/60/90/120 分钟与数小时结束选项、超过 1 小时的学校选项、结束到关门时间、无效步长、切换座位/日期清空结束、maxHour 只展示不截断、Chaoxing 开始/结束选项和时长格式；不可用/暂离座位即使被旧状态选中也不能确认，结束必须属于当前学校返回列表。
- 预览与生产共用有效性规则：Debug 预览使用同一个 `UiState` 与 `canConfirmReservation()`，选中 A01 可用座位和同一组 08:00–10:00；不再出现 A03 暂离却被选/可确认，或开始结束高亮与摘要不一致。
- 验证：`feature:library` **99 tests（1 skipped，真实座位回放）**、`app` 32 tests、`core:upc-auth` 18 tests；`checkModuleBoundaries`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest` 通过；library lint 无问题、app lint 0 errors/2 既有 warnings。
- APK：`release/UPC-Pocket-M5-library-seat-pages-debug.apk`，`65,502,318` bytes，SHA-256 `D65C3AE1FB4826DA94C0380A78A192A5D77BCA3AE37B9A6407BF2E5E01C2EF76`。

## M5.3 · 图书馆三个座位页重做（开发分支，未发布）

- 只优化唐岛湾 libseat、古镇口 Chaoxing seat、求是 Chaoxing seatengine，不恢复研讨间、不新增认证/预约协议、不执行真实预约。
- libseat 区域页：馆区/日期/楼层集中为紧凑筛选，区域行展示名称、楼层、总数/余座、进度和“选座/查看”；请求自动刷新并防止迟到响应覆盖新筛选。
- libseat 座位页：真实 row/col 网格改为可横纵滚动的全页布局，加文字+颜色图例、选中座位、持续可见的日期/座位/时段底栏；选时段改为底部面板，确认仍是原有二次确认；返回区域保留筛选、楼层和列表滚动位置。
- Chaoxing 区域页：校区/日期条、开放时间、座位总数/余座/进度、当前非开放时段提示；座位页使用学校 x/y 真实坐标绘制可横纵滑动的楼层座位图，显示编号、已用/已选图例、时段面板和官方预约动作；只读，不伪装原生提交。
- 增加稳定纯状态测试：楼层筛选、关闭座位页保留馆区/日期/楼层/列表、关闭 Chaoxing 详情保留校区/日期；区域统计解析测试。
- 新增 Debug-only 座位视觉预览 Activity，明确标注合成内容；用于浅色/深色/1.5× 截图，不进入 release，不创建账号/会话/缓存或网络请求。
- 验证：`feature:library` **88 tests（1 skipped，真实座位回放）**、`app` 32 tests、`core:upc-auth` 18 tests；`checkModuleBoundaries`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest` 通过；library lint 无问题、app lint 0 errors/2 既有 warnings。
- M5.3 的本地 APK 已被 M5.4 替换，不再作为现行交付物。

## M5.2 · 图书馆研讨间/空间预约撤下（开发分支，未发布）

- 用户 2026-11-04 明确决定：研讨间研究文档保留，相关产品功能直接删除。范围包括唐岛湾东馆 nspace、古镇口东区 reservepc、求是 reservepc。
- 已删除 nspace 的协议/模型/Repository/Service/认证 provider/WebView 回退/表单/本人预约/取消/队伍与 UI；删除 reservepc 的模型/解析/Repository/Service/租户上下文桥接/页面；删除 `core:upc-auth` 的 nspace 认证实现与测试、`LibraryPlugin` 的 nspace 能力/装配、`AppGraph` 的 nspace 失效器与认证适配。
- 图书馆统一页只保留三个座位入口：唐岛湾 libseat、古镇口 Chaoxing seat、求是 Chaoxing seatengine。宿主首页/设置/官方网页目录不再提供研讨间专属可点入口；旧研讨间路由仅作为兼容落点打开图书馆首页，不注册房间/预约接口。
- 保留 libseat 座位查询/预约/取消、Chaoxing seat/seatengine 原生只读、Chaoxing WebView 登录/身份核验/清理门闩/退出并发修复，以及 CAS 课表/账号清理。
- 研究资料保留：`docs/research/图书馆与空间预约六入口接口研究-20261103.md`、`docs/m5/图书馆六入口.md`（加归档说明）、`E:\UPC-MCP\docs\LIBRARY_M5_RESEARCH.md` 不删除；原始 HAR 未改。旧 nspace/reservepc 专属测试随功能删除，座位/CAS/清理测试保留。
- 验证：`core:upc-auth` 18 tests、`feature:library` 85 tests（1 skipped，座位真实回放）、`app` 32 tests；删除范围为测试数下降原因。未执行真实预约/取消/签到，未 `pm clear`。
- 当时 APK（历史文件，已删除）：`release/UPC-Pocket-M5-library-seats-only-debug.apk`，`64,426,840` bytes，SHA-256 `5CCEF1C1DADC409DD7C30FA71EE34A3FAD86EDC5BA8C20E54BFB3A83CD447F21`。

## M5.1 · 图书馆统一入口与六入口审计（历史记录，2026-11-04 撤下研讨间）

- 首页原“图书馆座位”改为统一“图书馆”入口，按唐岛湾/古镇口/求是分组展示六个平台；保留既有 `library.seat` 页面，新增 `library.home` 和 `library.nspace`，不改变三 tab 与设置入口。
- 新增独立 nspace 认证：libspace 的 nspace SSO 入口 → 正常 CAS → app token（query/fragment）→ `/spa/static/public/api/remoteCasLogin` → `userInfo` 本人核验；入口 302 到 CAS 已实测。nspace token 只存内存，使用独立 `library.nspace` 能力和 `/spa` Repository，绝不与 libseat seat token 混用。
- 新增 nspace 原生只读：馆区/空间类型/开放日期/房间分页，严格解析 `status/code/data`、区分 401 与空 `pageList`；每个房间提供官方 `#/detail?id=...&selectDate=...` 预约深链（只带房间/日期，不带 token/uid/enc）；新增原生“我的预约”列表与确认式取消（`GET cancelBook/{id}`）；新增单人预约表单（详情/用途/时段/必填/最终真实确认），对多人、选座、附件或未知字段明确拒绝。未点击真实最终提交；`stopBook`/团队/签到未实现。
- 新增 nspace 官方 WebView 验证码回退：学校 CAS 401 验证码页转 `INTERACTION_REQUIRED`；应用内加载固定学校入口，只捕获 `/nspace` app token，经 `remoteCasLogin`、本人核验和账号代次/epoch/revision 门闩发布；换号/退出后的迟到回调不发布。token 不持久化、不与 libseat 混用。
- 修复空间类型灰置：HAR 的 4 个空间类型 `status` 均为 `0`，旧解析把 `0` 当禁用；公开页面/用户手机可切换。现按 `status=0` 可用、`status=1` 停用处理，并新增协议测试。nspace 页面文案去掉“原生只读/不提交新预约”等与现有表单矛盾的实现术语；A123 等多人/选座房间不再显示会失败的个人表单入口，明确引导官方组队。
- Chaoxing 原生只读（新增）：seat/seatengine 使用固定 `fidEnc/mappId[/seatId]`，类型化解析 room-list/room/info/seat-map/used-seat/used-times；新增 `ChaoxingService` 内存会话、受限官方 WebView 登录、`userLoginInfo.sno` 本人核验、账号代次/epoch/revision 门闩和 WebView Cookie 清理。seat 东区 6 区域（48/44/52/44/66/66 座，08:00–21:30，30 分钟）、seatengine 求是 21 区域（16–240 座，08:00–22:00，30 分钟）已在真实 Android 进程内只读验证；模拟器加载真实区域/座位图/已用人数。真实预约仍走官方页。
- reservepc 原生解析/UI 已实现，但稳定 URL 当前 302 到“未查询到应用”：列表要求学校业务目录页面渲染的 `reserveIdEnc`，不是用户票据；HAR 中的 `enc/code/state/wfwEnc` 不硬编码。无上下文时应用显示精确错误并回退官方页，不伪造 8/23 个房间。此前“稳定 URL 可打开列表”的浏览器结论被本轮真实请求纠正。
- 新增 `ChaoxingReserveContext` 内存桥接：`adoptReserveContext` 只接受固定 reservepc 来源、匹配租户、16 位上下文，绑定 accountId/代次/epoch/revision/来源路径；Repository 可直接用该上下文调用 `item/list/time`。用两个租户页面 `reserveIdEnc` + 当前 Cookie 的私有回放分别读到 8/23 项；尚未接入 WebView 自动采集，因为还没有当前可加载的学校/微信入口链接。
- Chaoxing 会话安全回归：WebView 打开时捕获 `entryId/epoch/revision/accountId/代次`，旧 onPageFinished 不能重绑定；`signOut`/`signOutForAccountChange` 进入单飞清理门闩，清理挂起期间拒绝新登录，旧清理完成后不会删除新会话；清理失败/超时保持 `FAILED` 并阻止登录，`retryCookieCleanup` 成功后才恢复。新增确定性挂起/并发/失败/旧回调测试。
- 修复 CAS 挑战误判：CAS 以 401/403 返回登录/验证码页时，不再直接报 `ACCESS_DENIED`，而是解析页面并返回 `INTERACTION_REQUIRED` + 学校交互 URL；无表单才拒绝。模拟器真实凭据尝试到达验证码挑战后停止，不绕过、不重复失败密码。
- 独立 Chrome 使用修正后的文件解析（第一行首个冒号后账号、第二行首个冒号后密码；保留值内冒号、不交换）正常登录一次成功，读取到 1 馆区/4 类型/3 日期和 A123 详情/表单（11/05、11/06 有时段；11/04 当天无可用时段）。未执行真实预约/取消/签到，未添加成员/团队。
- 统一页标签区分“原生/原生只读”；Chaoxing 四卡不再跳系统浏览器，而是进入原生只读页；seat/seatengine 已原生查询，reservepc 明确受租户上下文阻塞，不把入口页、HTTP 200 或浏览器列表当作业务成功。
- 账号门闩：nspace 登录与 libseat 一样绑定当前 accountId/凭据代次；换号/删号同时清理两面会话，迟到认证结果不发布；新增合成测试覆盖协议分页、401、本人不一致、代次变化和独立 token。
- 验证：`core:upc-auth` 28 tests、`feature:library` **129 tests（2 skipped，需显式 Cookie/租户上下文的真实回放）**、`app:testDebugUnitTest` 32 tests、`assembleDebug` 通过；`feature:library:lintDebug` 无问题、`app:lintDebug` 0 errors / 2 既有 warnings。`RealChaoxingAuthTest` 在 API 36 模拟器进程内通过（账号保存→本人核验→seat/engine 真实只读；reserve 返回租户上下文错误）；模拟器验收原生 seat/seatengine 区域/座位图/reserve 错误态（29–32 截图），测试进程只清理私有账号/Cookie，本轮未再 `pm clear`；未执行任何真实预约/取消/签到/团队。详见 [六入口记录](m5/图书馆六入口.md)。

## M5 · 首页/课表/专注与统一设置入口（开发分支，未发布）

- 顶级导航收束为 **首页 / 课表 / 专注**：课表从“更多 → 学习”提升为插件 tab（order 5），专注 tab 保留（order 10）；删除宿主“更多”页与旧学习统计入口。
- 首页改为日期问候、校园卡摘要和“常用服务”四宫格；账号、图书馆登录、桌面组件、官方网页、外观、关于统一收进首页右上角设置；校园网页同时保留首页快捷卡，学习统计同时保留专注顶栏/今日卡入口（同一路由，不是两套实现）。
- 新增原生设置页、桌面组件说明/可选系统 pin、学校官方网页外链目录；官方链接来自既有 `docs/upc/官方入口.md`，不预填账号、不代理登录。
- 视觉系统去掉半透明玻璃叠层/重阴影，统一 `surfaceContainerLow + 1dp outlineVariant + 20dp` 卡片、字号层级、20dp 页面边距和 filled/outlined 图标状态。
- 课表重做教学周头部、今日课程、7 天×14 节横向周网格、重叠分栏、当前日强调、在线/缓存/空周/未查询/失败标签和课程详情；缺失字段仍显示“未提供”，不推测量纲/钟点/校区。
- 校园卡卡片保留账号绑定、脱敏、历史值、失败、清除缓存和安全说明；安全细节改为可展开，不删除语义。账号页 `FLAG_SECURE` 与密码清空保留。
- 插件契约未新增字段；课表/专注改用既有 `PluginBottomNav`，`MORE_LEARNING` 保留枚举兼容但不再挂载。缺插件仍由宿主原子裁剪，无空 tab。
- 修复宿主底部导航与内层 Scaffold 重复消费底部 Insets；`adjustResize` 已加入 Manifest。
- 验收修正：初始专注截图此前在页面已滚动后截取，重拍 1.0×/1.3×/1.5× 初始进入；实测环顶、状态、开始按钮完整，不需裁掉文案。标签按钮从“图标 + ＋ 新建”改为单加号“图标 + 新建”。补测 360×640dp + 1.5× 可滚动。文档明确校园网页/统计存在快捷入口重复，并审计 `CampusScreen`（仅入口壳）与 `WeChatHandoff`（基线无调用点）删除不丢功能；稳定插件路由和组件身份不变。
- 验证：按项目基线 `testDebugUnitTest` **50 套件 / 357 tests，0 failures/errors/skipped**；JVM 16 tests 通过；`assembleDebug`、`lintDebug` 通过（0 errors / 2 warnings）；模拟器 Android 16 实测浅/深色、1.0×/1.3×/1.5× 字号和主要页面/返回。详见 [M5 记录](m5/README.md)。
- 限制：未重跑真实学校登录/只读查询，未做 release/R8、真机、其他 ROM 或第三方桌面 pin；截图中的课表为 Debug-only 明确标注的合成预览。

## M4 · 图书馆 libseat 统一认证（开发分支，未发布）

- 从 `:core:upc-auth` 课表认证中提取公共 `UpcCasLogin`：官方 CAS 表单、错误页、验证码/二次验证识别、service/callback 主机与路径、Cookie 作用域共用；课表 M3 认证回归保持通过。
- 新增 `UpcLibraryAuthenticator`：固定 libseat SSO 入口 → CAS service ticket → app token（query 或 `#/login?token=...` fragment）→ `/rest/ssoAuth` seat token → `/rest/v2/user` 本人校验；只接受官方 HTTPS 主机/路径，不跟随 OkHttp 自动重定向，密码只提交一次。
- `feature:library` 通过窄接口 `LibraryAccountAuthenticator` 接收核验后的 seat token/本人标识，不依赖 `:core:account`、不读取密码；公开 HMAC 签名由 `UpcLibrarySigning` 共用。新增 `SchoolAccountIdentityVerifier` 受控契约，只比较候选登录名，不暴露密码/通用解密。
- 手动 WebView 登录改由 Service 先兑换本人、再核验身份、最后统一提交；A 账号下登录 B 不会短暂发布或持久化。登录门新增“使用已保存学校账号登录”，验证码/二次验证时明确提示并保留学校官方 WebView 登录；没有保存账号时手动会话只保留内存。
- `SchoolSessionStore` 图书馆密文新增 accountId/凭据代次绑定；旧格式、跨账号、跨代次读取即删除。恢复时服务端返回的本人标识还要与副本一致。
- 自动认证/手动登录捕获登录上下文与会话修订；网络/身份核验在登录锁外，最后持久化、发布与修订递增在同一提交门闩内复核账号门闩、Repository 代次与当前账号引用。旧恢复/旧自动/旧手动失败只做条件清理，旧查询失效只能按当前 token 清理，迟到操作不能删除新登录。换号/删号/改密/清理失败沿用 M1 失效器并清理图书馆会话。
- 验证：**Android 50 套件/357 tests + JVM 16 tests**，均 0 failures/errors/skipped；`checkModuleBoundaries`、`assembleDebug`、`assembleDebugAndroidTest`、相关 lint 通过。`RealLibraryAuthTest` 在 `emulator-5554` 的历史现场（`c1299da`）曾以本人账号完成真实 CAS、只读 `filters`/`myReservations`；本次初审修正未重跑真实 CAS。详见 [M4 执行记录](m4/README.md) 与 [验收记录](m4/验收记录.md)。
- 限制：未做真机/release/R8、真实验证码/二次验证、长期 TTL；`nspace`/Chaoxing 四入口与所有座位写操作不在本轮范围。

## M3 · 真实课表认证、查询、展示与离线缓存（开发分支，未发布）

- 新增 `:core:upc-auth` 与 `:feature:timetable`：课表认证只由受控 CAS 适配使用统一账号凭据；页面/Repository 不接触密码或通用解密能力。新增 `SchoolAccountReferenceReader` 提供任意合法已保存账号的内部 accountId/代次，保留原学号读取面。
- “更多 → 课表”提供学期选择、教学周切换、周网格、页内今日课程、课程详情与主动刷新；入口只增加在“学习”分组，不改首页内容、底部导航或整体页面安排。
- 移植 UPC-MCP 固定提交的正常协议：`GET /timetable/wap/default/get-index`、`POST /timetable/wap/default/get-datatmp`（`type=2`）；严格校验学期、起止日期、周日起算、日期/ISO weekday、节次 1–14、课程周次、非连续节次与重叠课程，字段矛盾不静默纠偏。
- 认证：核对 CAS 登录页/表单 action/service/ticket 回调/主机与 HTTPS，密码只提交一次；区分错误密码、网络、验证码/二次验证、协议与账号变化；缺会话或明确 10013 最多恢复一次，不循环试密码；验证码走学校正常网页登录并绑定账号/业务代次。
- 会话：独立 Keystore alias `upcpocket.timetable-session.v1` 加密，绑定内部 accountId 与凭据代次；缓存只保存完整成功教学周，按 accountId + 学年/学期/教学周归属，未查询/失败/空周分开展示，离线只显示成功缓存。
- 并发与清理：所有认证、索引、周查询、会话保存与缓存发布捕获账号/凭据/业务/选周代次；换号/删号/清缓存/选周旧响应被拒绝，插件隔离时宿主仍清理个人文件；同号改密保留历史课表但清旧会话。
- 审阅修正：terms 为空时首次验证码/二次验证入口与正常网页登录可达；冷启动/刷新重取 index，更新 currentTerm/currentWeek，同时保留手选历史周；session/cache/UI 发布与账号失效共用 commitMutex，网络在锁外，文件/crypto 在 IO；账号切换立即撤下旧详情/旧登录弹窗。
- 验证：**353 tests，0 failures/errors/skipped**（含新增 83 项）；`checkModuleBoundaries`、`assembleDebug`、`assembleDebugAndroidTest`、全部相关 lint 通过。上述真实设备 CAS/单周读取/离线重开是 `e22e60d` 初次实现的历史记录，本次审阅修正未重跑线上认证。详见 [M3 执行记录](m3/README.md) 与 [验收记录](m3/验收记录.md)。
- 限制：release/R8、真机、其他 ROM/WebView、校园网特殊策略、设备级“清理中杀进程”未验证；WebView 回退读取的 Cookie 属性由系统接口简化，详见验收记录。

## M2 · 校园卡余额强关联（开发分支，未发布）

- 余额查询目标唯一来自当前统一账号的受控本人学号：只接受登录名整串 8–16 位数字，不截取、不猜测；账号未保存、恢复中、换号/删号清理中、密文不可用或学号无效时不联网。
- 首页取消独立可编辑学号，展示脱敏绑定、账号设置入口、查询/刷新和“仅清除余额缓存”；余额与过渡余额分别展示，失败保留同账号历史值和绝对时间并明确标注。
- 页面、2×2 RemoteViews 组件和 WorkManager Worker 共用 `CardBalanceService`；查询捕获 accountId、学号、凭据代次和业务代次，响应发布、落盘与组件刷新前再次校验，迟到的换号/改密/清缓存结果不能复活。
- 已绑定但无历史快照的组件也能直接刷新；换号/删号立即撤下旧值，不等新账号查询成功；同号改密保留历史余额，但旧请求被拒绝。
- 组件发布增加 ticket + 完整 revision（绑定/账号代次/业务代次/快照版本）门闩：Provider onUpdate/resize、requestCard、Worker finally 重绘统一走同一发布器，读取可挂起但旧读取不能在换号/删除/清缓存的新空态之后写回；`cached()`/`cachedBlocking()` 读后复核，迟到读取不回填旧内存。
- 余额缓存升级为带 accountId/学号/代次的 v2；旧 v1 未绑定不展示，仅同号且用户主动绑定时迁移并保留原时间，异号/损坏/未知归属隔离。FIRST_SAVE 同样核对旧快照。
- 新增迁移 marker 与清理门闩：迁移幂等、可中断恢复；清理失败时旧值立即隐藏，重启后继续隐藏并重试，不自动查询。
- `cardStudentId` 旧草稿只作为账号设置脱敏提示，不再作为数据源；账号绑定后删除，绝不自动建号。
- 保留既有 Provider/Worker/Service/PendingIntent FQCN、刷新 action、唯一任务名和组件实例；旧任务执行时重新读取当前绑定，任务参数不含学号/密码。
- 账号失效器清理余额时不反向读取账号读取面，避免账号锁与卡片锁顺序死锁；“仅清除余额缓存”不删除学校账号、图书馆会话、专注、电量或主题数据。

验证结果与限制见 [M2 执行记录](m2/README.md) 和 [M2 验收记录](m2/验收记录.md)。

## M1 · 统一学校账号基础（开发分支，未发布）

- 新增 `:core:account-api` 小型类型化账号读取/结果/失效契约，以及 `:core:account` Android 实现和设置页。
- “更多 → 学校账号”支持主动保存一个当前学校账号、更新密码和删除；默认不保存，保存成功固定显示“已保存，尚未验证”。
- 凭据使用 Android Keystore 独立 alias `upcpocket.school-account.v1` 的 AES-256-GCM、随机 IV 和版本化密文，写入 `noBackupFilesDir/school-account/`，不降级明文。
- 保存采用 pending + journal + state + 正式密文的可恢复提交协议；加密、写盘或清理失败保留旧可用版本或停留在固定清理状态。
- 同账号更新递增凭据代次并失效旧业务会话；换号/删号先落盘切换/清理状态，再清理图书馆会话、学校 Cookie 与校园卡个人缓存，可跨进程恢复。
- 删除不触碰专注历史、主题、公开教室与独立寝室配置；旧“记住学校登录”明确只是图书馆 token 偏好，不是保存密码的同意。
- 账号设置页使用 `FLAG_SECURE`、离页/保存清空密码输入、不进入 `rememberSaveable`/SavedStateHandle；页面对未接入业务给出真实说明。
- 审阅修正：WebView Cookie 按根/`/cas`/`/libseat/`/`/remote/...` 与 `.upc.edu.cn` 域作用域清理并确认；图书馆登录上下文绑定打开时账号代次，清理中/失败重试时 Repository 与 UI 同步阻断；journal 增加已提交 tombstone，收尾删文件失败不重放换号/删号失效，且显式删除 base/`.bak`/`.new`。
- M2 余额绑定、M3 课表认证与 M4 图书馆认证见上方各节；M1 本阶段保存时尚未发送账密，之后只由课表/图书馆认证适配在需要时使用。仍不把本机保存状态标成学校已认证或全部业务已连接。

验证结果与限制见 [M1 执行记录](m1/README.md)。

## v0.2.7 · Lightly 封板

- 校园卡余额、唐岛湾剩余电量提供默认 **2×2** 桌面小组件。
- 半透明渐变、细描边与紧凑布局，保留 48dp 刷新按钮、账号/房间、主数值与绝对查询时间。
- 修复深浅色切换后的次要文字颜色；大字号优先保留寝室号与主数值。
- 组件仅点击刷新，无周期轮询；失败保留最后成功值。页面与组件共用持久快照，清除后不接受迟到请求复活旧记录。
- 保留原生校园卡余额、唐岛湾电量、两校区空闲教室、图书馆座位及专注功能；古镇口继续使用学校页面。
- 移除课表、校园卡流水、数字石大、图书馆主页等轻量版范围外入口。
- 整理公开文档、演示图与发布目录，保留上游版权、原计划和开发技能来源。

## 已完成验证

此次发布沿用封板源码已完成的检查，没有因纯文档整理重复生成安装包。

| 检查 | 结果 |
| --- | --- |
| assembleDebug | 通过 |
| testDebugUnitTest | 20 类、163 项，0 失败、0 错误 |
| lintDebug | 0 errors、7 warnings；其中 3 条为紧凑次要文字的 SmallSp 提示 |
| Android 36 / Pixel Launcher | 覆盖安装；实际新增两个 2×2 实例，约 172×224dp |
| 显示与失败状态 | 浅/深色，1.0×/1.3×/2.0× 字号；离线刷新保留旧值和成功时间 |

组件测试使用虚构数据，没有为此向学校提交虚构学号或寝室。历史手机验收确认过图书馆功能；本次没有重新执行本人账号预约、校园卡或电量查询。

## 已知限制

- 仅实测 Pixel Launcher；其他桌面的透明度、圆角和网格尺寸可能不同。
- 旧 2×3 实例不会自动变成 2×2，需重新添加。大字号或极窄尺寸可能省略楼号等次要文字，可拉大组件。
- 半透明磨砂外观不等于实时模糊壁纸。
- 古镇口未实现原生查询，学校证书、网络与页面变化可能影响访问。
- Room 中保留旧课表表结构仅用于覆盖升级兼容；M3 课表使用独立 JSON 缓存，不读写这五张旧表，也不把它们当作 UPC 当前账号课表。
- APK 内部版本 `0.2.7-lightly-preview`（19），沿用此前调试证书；本次以 GitHub Release 形式分发同一已验证包。
