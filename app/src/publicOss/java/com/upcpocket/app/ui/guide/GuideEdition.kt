package com.upcpocket.app.ui.guide

import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.ui.nav.AppRoutes

internal object GuideEdition {
    val currentRelease: ReleaseGuide = ReleaseGuide(
        releaseId = "2.2.4",
        versionLabel = "2.2.4",
        headline = "2.2.4 新变化",
        subtitle = "公开版新增失物招领、全应用线性新图标与离线使用说明书",
        highlights = listOf(
            ReleaseHighlight(
                id = "lost_found",
                title = "新增失物招领",
                summary = "无需登录即可浏览与发布校园寻物、拾物信息，记录保留 7 天。",
                icon = CampusIcons.Filled.Inventory2,
                action = GuideAction.PluginRoute("去看看", "lostfound.home"),
            ),
            ReleaseHighlight(
                id = "kubai_icons",
                title = "全新线性图标与去重",
                summary = "全应用替换为 Kubai 线性图标，并为服务页、官方网页和学习平台消除重复图标。",
                icon = CampusIcons.Filled.Sparkles,
                action = GuideAction.MainTab("去服务页", AppRoutes.SERVICES),
            ),
            ReleaseHighlight(
                id = "guide_manual",
                title = "首次引导与使用说明书",
                summary = "首次安装可一步完成校区与外观偏好；关于页内置可搜索的离线使用说明书。",
                icon = CampusIcons.Filled.NotebookText,
            ),
        ),
    )

    val onboardingWelcomeHighlights: List<OnboardingPoint> = listOf(
        OnboardingPoint(
            title = "离线公开资料",
            subtitle = "免登录查阅公开培养方案、原生校历、校园通讯录与学习平台入口。",
            icon = CampusIcons.Filled.LocalLibrary,
        ),
        OnboardingPoint(
            title = "本机待办与专注",
            subtitle = "待办清单、个人日程、一次性提醒与番茄钟均在本地运行。",
            icon = CampusIcons.Filled.Timer,
        ),
        OnboardingPoint(
            title = "隐私与公开边界",
            subtitle = "本公开构建已停用校内在线接口与定位权限，仅保留本机与公开功能。",
            icon = CampusIcons.Filled.Lock,
        ),
    )

    const val onboardingReadySummary: String =
        "常用校区与界面风格已即时生效，后续可在「首页 → 设置」随时调整。"
    const val onboardingAccountHint: String =
        "当前公开版已停用校内在线认证接口，无需保存学校账号即可直接使用全部公开与本机功能。"
    const val showAccountShortcut: Boolean = false

    val manualCategories: List<GuideCategory> = listOf(
        GuideCategory(
            id = "quickstart",
            title = "快速上手",
            subtitle = "安装、公开版范围与常用校区",
            icon = CampusIcons.Outlined.School,
            entries = listOf(
                GuideEntry(
                    id = "install_upgrade",
                    title = "安装与升级覆盖",
                    summary = "支持 Android 12 及以上，同包名同签名可直接覆盖升级。",
                    steps = listOf(
                        "从官方 Releases 或国内加速线路下载同包名（com.upcpocket.next）安装包。",
                        "直接覆盖安装会保留本机待办、专注与偏好设置，无需卸载或清除数据。",
                        "若需再次查看本版新变化或重设偏好，可从「设置 → 关于 → 使用指南」重新打开。",
                    ),
                    note = "旧版 2.0.3 与新版独立安装并存，不共享数据。",
                    keywords = "安装 升级 覆盖 更新 2.0.3 Android",
                    action = GuideAction.HostRoute("打开关于页", AppRoutes.ABOUT),
                ),
                GuideEntry(
                    id = "preferred_campus",
                    title = "设置常用校区",
                    summary = "统一控制服务页与官方入口的默认校区范围。",
                    steps = listOf(
                        "进入首页右上角「设置 → 校园 → 常用校区」。",
                        "选择唐岛湾、古镇口或全部校区，选择会立即保存。",
                    ),
                    keywords = "校区 唐岛湾 古镇口 默认",
                    action = GuideAction.HostRoute("打开设置", AppRoutes.SETTINGS),
                ),
            ),
        ),
        GuideCategory(
            id = "home_appearance",
            title = "首页与外观",
            subtitle = "模块管理、界面风格与自定义背景",
            icon = CampusIcons.Filled.Palette,
            entries = listOf(
                GuideEntry(
                    id = "ui_styles",
                    title = "切换四套界面风格",
                    summary = "支持石油大学、液态玻璃、晶透玻璃与 Material 3。",
                    steps = listOf(
                        "进入「首页 → 设置 → 应用 → 外观」。",
                        "选择喜欢的界面风格、配色预设或取色卡种子色，以及浅色/深色模式。",
                        "可按需导入首页自定义背景图并调节可见度。",
                    ),
                    note = "晶透玻璃实时 AGSL 光学折射需 Android 13 及以上，Android 12 回退半透明浮层。",
                    keywords = "外观 主题 风格 液态玻璃 晶透玻璃 深色 浅色 背景",
                    action = GuideAction.HostRoute("打开外观设置", AppRoutes.APPEARANCE),
                ),
                GuideEntry(
                    id = "home_modules",
                    title = "管理首页模块与纪念日",
                    summary = "自定义首页卡片显隐、拖动排序、座右铭与纪念日。",
                    steps = listOf(
                        "进入「首页 → 设置 → 应用 → 首页设置」。",
                        "按需隐藏或显示「教学周」「常用服务」等模块，开启拖动开关后可长按排序。",
                        "在「首页设置 → 首页纪念日」设置单条标题、日期与正/倒计时。",
                    ),
                    keywords = "首页 排序 拖动 隐藏 座右铭 纪念日 教学周 防窥",
                    action = GuideAction.HostRoute("打开首页设置", AppRoutes.HOME_SETTINGS),
                ),
            ),
        ),
        GuideCategory(
            id = "study_life_local",
            title = "课表、待办与专注",
            subtitle = "本地快照、自建日程、提醒与番茄钟",
            icon = CampusIcons.Filled.CalendarMonth,
            entries = listOf(
                GuideEntry(
                    id = "timetable_local",
                    title = "离线课表与自建课程",
                    summary = "查看本机已有课表缓存，公开版停用校内在线同步。",
                    steps = listOf(
                        "打开底部「课表」可查看已保存在本机的课程快照与个人日程。",
                        "支持添加本机自建课程、设定重叠时段与使用「全部 / 仅看课程」切换。",
                    ),
                    note = "公开构建不包含学校在线课表同步接口。",
                    keywords = "课表 离线 自建课程 日程 仅看课程",
                    action = GuideAction.MainTab("去课表页", "timetable.home"),
                ),
                GuideEntry(
                    id = "todo_focus",
                    title = "日程待办与专注计时",
                    summary = "同一份本机待办可在课表页与专注页之间自由放置。",
                    steps = listOf(
                        "在课表页顶部「日程待办」新建事项，分别设定截止时间与一次性提醒。",
                        "前往「设置 → 应用 → 日程待办位置」可在课表页与专注页之间切换。",
                        "在底部「专注」开始番茄钟、补录专注记录并查看统计。",
                    ),
                    note = "提醒准时性受系统通知与精确闹钟权限影响。",
                    keywords = "待办 提醒 专注 番茄钟 统计 位置",
                    action = GuideAction.MainTab("去专注页", "focus"),
                ),
            ),
        ),
        GuideCategory(
            id = "public_study",
            title = "公开与学习资料",
            subtitle = "免登录培养方案、校历与学习平台",
            icon = CampusIcons.Filled.NotebookText,
            entries = listOf(
                GuideEntry(
                    id = "curriculum",
                    title = "公开培养方案",
                    summary = "离线查阅 2023–2026 级各专业课程目录、通识选修与学分要求。",
                    steps = listOf(
                        "进入「服务 → 学习与空间 → 公开培养方案」。",
                        "按年级、学院、专业查阅课程明细，可为「待核」课程做本机手动归类。",
                        "需要查阅学校原文时，点击对应入口打开官方公开 PDF。",
                    ),
                    keywords = "培养方案 学分 课程 毕业要求 通识 待核",
                    action = GuideAction.PluginRoute("打开培养方案", "curriculum.home"),
                ),
                GuideEntry(
                    id = "calendar_platforms",
                    title = "原生校历与学习平台",
                    summary = "随包离线查看学年周次安排，集中打开公开学习平台。",
                    steps = listOf(
                        "在「服务 → 校历」或首页「教学周」卡片查看官方周次、节假日与作息。",
                        "在「服务 → 学习平台」打开知到、雨课堂、课堂派、惟真学堂或作业清单。",
                    ),
                    keywords = "校历 教学周 学习平台 知到 惟真 雨课堂 课堂派 作业",
                    action = GuideAction.HostRoute("打开校历", AppRoutes.CALENDAR),
                ),
            ),
        ),
        GuideCategory(
            id = "tools_campus",
            title = "校务与实用工具",
            subtitle = "失物招领、通讯录、小石子与官方网页",
            icon = CampusIcons.Filled.Apps,
            entries = listOf(
                GuideEntry(
                    id = "lost_found",
                    title = "失物招领",
                    summary = "免登录查看与发布寻物、拾物信息，记录自动保留 7 天。",
                    steps = listOf(
                        "进入「服务 → 常用工具 → 失物招领」，按寻物或拾物筛选并搜索关键词。",
                        "点击发布填写物品信息与联系方式，也可随时举报异常内容。",
                        "可点击服务卡片右侧图钉将其固定到首页「常用服务」。",
                    ),
                    note = "到期记录会自动清理；涉及证件或贵重物品请注意保护隐私。",
                    keywords = "失物招领 寻物 拾物 丢东西 捡到 7天",
                    action = GuideAction.PluginRoute("打开失物招领", "lostfound.home"),
                ),
                GuideEntry(
                    id = "directory_assistant",
                    title = "校园通讯录与小石子",
                    summary = "检索公开办公电话与学院教师名录，离线提问公开资料。",
                    steps = listOf(
                        "在「服务 → 校园通讯录」查询公开单位电话与「教师名录」。",
                        "在「服务 → 小石子」可查询公开培养方案、校历与通讯录等离线信息。",
                        "使用「服务」搜索框与图钉，将常用入口固定到首页。",
                    ),
                    keywords = "通讯录 教师 电话 小石子 AI 图钉 搜索 固定",
                    action = GuideAction.MainTab("去服务页", AppRoutes.SERVICES),
                ),
            ),
        ),
        GuideCategory(
            id = "widgets_faq",
            title = "桌面组件与常见问题",
            subtitle = "添加组件、公开版边界与诊断导出",
            icon = CampusIcons.Outlined.Widgets,
            entries = listOf(
                GuideEntry(
                    id = "widgets",
                    title = "添加与调整桌面组件",
                    summary = "提供今日、今明、本周课表、校园卡、电量与待办组件。",
                    steps = listOf(
                        "长按桌面空白处打开小组件列表，或进入「首页 → 设置 → 桌面组件」。",
                        "选择尺寸与外观（含独立静态磨砂版），添加至桌面。",
                        "组件读取本机已保存数据；公开版不会发起校园在线刷新。",
                    ),
                    keywords = "组件 小组件 磨砂 桌面 今明 本周 待办",
                    action = GuideAction.HostRoute("打开组件设置", AppRoutes.WIDGETS),
                ),
                GuideEntry(
                    id = "diagnostics_boundary",
                    title = "公开版范围与导出诊断报告",
                    summary = "说明已闭源接口边界及无敏感信息的本机诊断导出。",
                    steps = listOf(
                        "公开源码已按学校安全要求闭源停用 CAS 登录、校园卡、电费、空闲教室、图书馆座位、石光、e站通及地图路网数据。",
                        "遇到应用异常时，进入「设置 → 关于 → 诊断 → 导出诊断报告」，主动分享不含账号与业务内容的固定状态码报告。",
                    ),
                    keywords = "闭源 公开版 诊断 报告 隐私 反馈 问题",
                    action = GuideAction.HostRoute("打开关于页", AppRoutes.ABOUT),
                ),
            ),
        ),
    )
}
