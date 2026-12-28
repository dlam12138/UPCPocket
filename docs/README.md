# 项目文档

2026-12-08 当前公开源码范围与实际验证见 [本轮调整记录](design/2026-12-08-public-source-boundary.md) 和 [ADR 011](adr/011-public-source-closed-interfaces.md)。历史在线功能与验收记录不表示当前公开构建仍可连接学校业务。

开发/Agent 入口：[根 AGENTS](../AGENTS.md) → 受影响目录局部指令 → 按根任务矩阵读正文；文档写作与排版规范见[中文技术文档规范](DOC-STYLE.md)。当前知识从[架构](../ARCHITECTURE.md)、[内部契约](../API.md)、[贡献流程](../CONTRIBUTING.md)、[ADR](adr/README.md) 进入；[Agent 手册](agent-native/README.md)说明显式加载、协作与维护，[兼容记录](agent-native/agent-compatibility.md)区分官方机制与实际验证，[建设报告](agent-native/2026-11-16-audit-and-delivery.md)记录审计、文件职责和未验证项。

这些是当前开发入口。下列阶段/候选资料保留当时状态；遇到旧路径、旧文案或「未实现」，先核对当前架构和正式发布记录，不能直接当迁移计划执行。原始总体计划保留原文。

**UPC Pocket 2.2.3**（versionCode 89，`com.upcpocket.next`）已于 2026-12-24 正式公开并设为 latest。新版 `2.0.4–2.2.2` 及同包名同签名的 `2.2.3-preview.1`–`2.2.3-preview.8` 可检查更新或覆盖安装，旧版 `2.0.3` 可独立安装，详见 [2.2.3 发布记录](releases/2.2.3.md)与[更新公告与下载](https://github.com/dlam12138/UPCPocket/releases/tag/v2.2.3)。

当前产品包括余额、本人流水与微信充值、电量、空闲教室、三个图书馆座位入口、石光、e站通、课表（含本机自建课程）、个人日程、待办、专注、六类桌面组件，以及成绩与学分、古镇口教学楼平面图、校园地图、通讯录（含学院教师名录）、免登录「公开培养方案」、原生校历、学习平台、只读教务系统、小石子和场馆预约入口；`2.2.4` 开发中新增独立社区服务失物招领、食堂评价与课程评价（详见各设计计划与 [ADR 012](adr/012-lost-and-found-community-service.md)–[ADR 015](adr/015-course-eval-and-unified-community-auth.md)）。研讨间已撤下，相关研究保留为历史资料。

2.0.5 新增石光、e站通并完善流水、自动登录与诊断，已获用户验收并正式发布。最终签名 Release 四项真实账号只读验收已完成，详见 [2.0.5 更新说明](releases/2.0.5.md)。

2.0.6 将今日课程移至首页，收紧待办与服务，重排空闲教室筛选和结果，优化课表、查询页与设置；图书馆登录默认折叠，学校账号状态简化为「已保存」。本人充值流程为「输入金额 → 点击充值 → 拉起微信」。用户已验收，开发侧真实只读准备和最终 Release 空账号/组件检查完成，真实下单、微信付款与到账未独立执行。需求见 [工程方案](design/2.0.6-ui-refresh.md)，历史证据分别见 [首批界面](releases/2.0.6-development.md) 和 [充值集成](releases/2.0.6-card-recharge.md)。

M0–M5 文档保留各阶段的实施、真实证据与当时限制；其中「未发布 / 待评审」等文字是历史现场，以当前 README 与发布记录为准。

| 文档 | 内容 |
| --- | --- |
| [中文技术文档规范](DOC-STYLE.md) | 仓库文档排版、引号、留白、术语表与覆盖约束 |
| [安全策略](../SECURITY.md) | 支持版本、私密漏洞报告渠道与自建服务/更新双签安全文档入口 |
| [安全应急处置手册](SECURITY-RUNBOOK.md) | 发布/更新密钥失陷、社区服务与数据库泄露、`admin-hub` 接管、敏感图片误传与手机丢失应急流程 |
| [无障碍声明](../ACCESSIBILITY.md) | 动态字体、减弱动态效果、色彩对比度、预测性返回与已知限制 |
| [用户使用手册](USER-GUIDE.md) | Android 2.2.4 的首次与更新引导、安装、课表、外观字体、校园服务、失物招领、食堂评价、课程评价、待办、桌面组件和反馈 |
| [贡献者名单](CONTRIBUTORS.md) | 开发、功能建议、问题反馈和调试致谢 |
| [文件交接目录](../handoff/README.md) | 设计稿、素材与非代码文件的 PR 交接规范及贡献者提交流程 |
| [学校使用手册](SCHOOL-GUIDE.md) | Android 2.2.3 的服务接入范围、公开源码边界、独立社区服务、数据处理、核对和反馈 |
| [校内后端建设计划书](design/campus-backend-pilot-plan.md) | 现有校园接口不变，校方托管加密账密并代发请求的安全架构、运维分工、验收与阶段一工程进度 |
| [校内后端工程说明](../backend/README.md) | 独立 `backend/`（Spring Boot + PostgreSQL）阶段一账密托管与会话核心服务、构建部署与 [OpenAPI 契约](../backend/openapi.yaml) |
| [独立社区与边缘服务说明](../services/lost-found/README.md) | 独立 Go 社区与基础设施：[失物招领](../services/lost-found/README.md)、[食堂评价](../services/dining/README.md)、[课程评价](../services/course-eval/README.md)、[统一管理中台](../services/admin-hub/README.md)、[抗量子边缘代理](../services/pqc-edge/README.md) |
| [校方收编与推广潜在问题清单](design/campus-adoption-risk-checklist.md) | 高危风险、校园高峰与老系统保护、合规分发、客服分流及毕业交接排查清单 |
| [统一管理中台（`admin-hub`）架构与实施计划](design/2026-12-26-admin-hub-plan.md) | 独立管理网关、两层 RBAC、三模块接入、TOTP 2FA 与公网 `/admin*` 封禁说明 |
| [2.2.4 失物招领架构与安全设计计划](design/2026-12-25-lost-and-found-plan.md) | 独立 Go 后端与 `upcpocket.cn` 部署拓扑、7 天自动硬删除、薄审核与第三方审图成本对比、公开源码抗攻击纵深防御、API 契约及 `:feature:lost-found` 模块设计 |
| [2.2.4 课程评价架构与统一社区账号设计计划](design/2026-12-27-course-eval-plan.md) | 原 `xiaoshizi` 迁入独立 Go 后端（`eval.upcpocket.cn`）、与食堂评价共用校邮社区账号（`:core:community-auth`）、默认关闭并预留热开启文字评论、`admin-hub` 接入及 `:feature:course-eval` 设计 |
| [2.2.4 食堂评价架构与安全设计计划](design/2026-12-26-dining-review-plan.md) | 独立 Go 后端与 `dining.upcpocket.cn` 部署、校园邮箱验证码认证与防刷、PR #93 珠山 2F/3F 种子目录与后端托管封面图、薄审核、API 契约及 `:feature:dining` 可开关底栏集成设计 |
| [石光登录反馈与诊断包排查登记（2026-12-23）](design/2026-12-23-shiguang-login-diagnostics-triage.md) | 2.2.3-preview.2 诊断包取证：石光本体未取证、校园卡 WebView 回调升级后被 MAIN 导航策略拦截的原因与待办 |
| [UPC Pocket 技术系列](articles/README.md) | 架构、安全、校园协议、离线地图和工程治理五篇开发故事 |
| [AI 百事通（mcp-mobile）端内模块设计计划](design/2026-12-07-campus-assistant-mcp-mobile-plan.md) | 端内只读 AI 百事通页、进程内 `mcp-mobile` 工具调度、DeepSeek 首发与 1B 隐私边界、学校账号同页 API Key 槽位及校园网容错方案 |
| [下一步待办清单（Issue #43 / #44 / #45）](design/2026-12-03-next-backlog.md) | 汇总本地账号清理与专注恢复、应用图标学校配色优化，以及构建门禁、插件隔离、接口收窄与数据兼容等 P1–P3 工程化待办 |
| [公开培养方案应用内全量课程明细与正文阅读设计计划（v2）](design/2026-12-02-curriculum-full-courses-plan.md) | `:feature:curriculum` 升级至 `schemaVersion = 2`，全量 139 专业具体课程明细、年级通识选修快照、文字正文、四子视图阅读体验与 6 组原页硬校验方案 |
| [校园通讯录教师名录与公开培养方案解析设计计划](design/2026-12-02-faculty-directory-and-curriculum-plan.md) | 校园通讯录扩展学院教师名录+官网主页外链（零个人联系方式）与独立离线 `:feature:curriculum` 培养方案解析模块的定稿方案 |
| [独立教务系统（JWXT）模块设计计划](design/2026-12-01-jwxt-module-plan.md) | 历史只读规划、当前闭源骨架与离线模块边界 |
| [2.2.3 正式发布](releases/2.2.3.md) | 正式 APK、六件附件及两条更新线路的公开复核记录 |
| [2.2.3 更新公告](releases/2.2.3-notice.md) | 2.2.3 详细功能说明、升级指引与下载链接 |
| [2.2.2 正式发布](releases/2.2.2.md) | 正式 APK、六件附件及两条更新线路的公开复核记录 |
| [2.2.2 更新公告](releases/2.2.2-notice.md) | 2.2.2 详细功能说明、升级指引与下载链接 |
| [2.2.1 正式发布](releases/2.2.1.md) | 正式 APK、六件附件及两条更新线路的公开复核记录 |
| [2.2.1 更新公告](releases/2.2.1-notice.md) | 详细功能说明、使用入口、宣传图与下载链接 |
| [2.2.0 正式发布](releases/2.2.0.md) | 正式 APK、六件附件及两条更新线路的公开复核记录 |
| [2.2.0 更新公告](releases/2.2.0-notice.md) | 详细功能说明、使用入口、宣传图与下载链接 |
| [2.2.0 更新计划](design/2.2.0-update-plan.md) | 每次启动检查更新与双选项弹窗、首页头图与时间轴连线优化、首页设置汇总与模块显隐、进入校园卡自动刷新及全局交互动效规范 |
| [2.1.1 正式发布](releases/2.1.1.md) | 更新内容、正式 APK、六个附件和两条更新线路 |
| [2.1.1 更新计划](design/2.1.1-update-plan.md) | 卡片拖动与自定义背景的合入情况，待办原位勾选与排序、今明课表组件、个人日程、首页纪念日、成绩与学分、古镇口卓越楼平面图和「仅看课程」的开发进度、备忘录预研及待修缺陷登记 |
| [2.1.0 正式发布](releases/2.1.0.md) | 正式 APK、附件校验、两条更新线路和定向验收 |
| [2.1.0 更新计划与完成情况](design/2.1.0-update-plan.md) | 日程待办位置（课表/专注）、校园地图、官网固定、场馆预约入口与关于页的开发和验收进度 |
| [校园导航核心开发计划](design/2026-11-19-campus-navigation-implementation.md) | 地图定位、步骑选路、偏航重算与验收，选型结果见 [ADR 007](adr/007-offline-campus-navigation.md) |
| [校园地图导航共创提案](design/2026-11-19-campus-map-navigation-plan.md) | 两校区校内步骑行导航和首轮共创验证 |
| [2.0.9 正式发布](releases/2.0.9.md) | 正式 APK、发布校验、宣传图与两条更新线路 |
| [2.0.9 开发与验收](design/2.0.9-update-plan.md) | 常用校区与服务分组、课表排版与组件剩余时间、图书馆「现在」预约与古镇口座位入口图标、可选轻量玻璃（真机待验）与前端重构评估 |
| [长期计划](design/long-term-plan.md) | 独立 iOS 仓库链接、保留 MyGo 前端备选、改进桌面小组件的玻璃质感、内置衬线字体包体压缩登记 |
| [2.0.8 更新优先级与 PR 合入计划](design/2.0.8-update-plan.md) | 页面稳定性为发布前提；#8→#9、五 Tab、图钉与旧数据兼容；已本地实施，本轮未执行远端合并 |
| [2.0.8 更新摘要](CHANGELOG.md#208--正式发布--2026-11-18) | 服务页、待办组件、校历、选座、课表与组件外观 |
| [2.0.8 发布记录](releases/2.0.8.md) | 正式 APK、六个附件与两条更新线路的复核结果 |
| [2.0.8 更新公告](releases/2.0.8-notice.md) | 版本亮点、下载与致谢 |
| [2.0.8 开发记录](releases/2.0.8-development.md) | 实施检查点、验证证据、候选产物与未验证边界 |
| [2.0.8 选座布局与玻璃外观方案](design/2.0.8-library-layout-and-widget-appearance.md) | 列表/地图、缩放与隐藏偏好；四类组件分别新增静态液态玻璃版；应用内使用 Material 3 |
| [Android 玻璃效果项目比较](research/2026-11-17-android-glass-projects.md) | 12个独立效果项目、同系列技术备选和回滚实验；真实截图/动图、许可与 RemoteViews 边界 |
| [2.0.8 待办清单组件调研](design/2.0.8-todo-widget.md) | 用户需求、独立截止字段与迁移、桌面完成/新建、刷新导航及后续验收计划 |
| [2.0.8 官方校历查看调研](design/2.0.8-academic-calendar.md) | 教务处公开校历、固定栏目外链、首页/目录入口及验证边界 |
| [2.0.7 发布记录](releases/2.0.7.md) | 用户验收、原字节安装包、六附件公开发布与两条更新线路 |
| [2.0.7 更新公告](releases/2.0.7-notice.md) | 小组件自动更新、总余额、校园卡连接修复及两位贡献者的致谢 |
| [2.0.6–2.0.7 合并推广公告](releases/2.0.6-2.0.7-promotion.md) | 合并两次更新的推广正文、致谢与 2.0.7 下载链接 |
| [2.0.7 开发记录](releases/2.0.7-development.md) | 两部分开发、各轮验证与候选产物的完整历史及验收边界 |
| [2.0.6 发布记录](releases/2.0.6.md) | 用户验收、原字节签名包、正式公开与附件核对记录 |
| [2.0.6 更新公告](releases/2.0.6-notice.md) | 可转发文案、GitHub/gh-proxy 下载和更新说明 |
| [2.0.6 推广截图](images/2.0.6/promo/README.md) | 真实页面的合成数据演示与图片范围 |
| [2.0.6 界面与交互工程方案](design/2.0.6-ui-refresh.md) | A+B 设计方向、今日课程迁移、空闲教室重排、设置/账号、动效与验收清单 |
| [2.0.6 开发与验收记录](releases/2.0.6-development.md) | 首批界面的实施、实际构建/测试证据与历史边界 |
| [2.0.6 校园卡充值集成](releases/2.0.6-card-recharge.md) | PR #5 增量、单按钮微信充值、待查防重及 candidate4 验证 |
| [2.0.5 重大更新发布记录](releases/2.0.5.md) | 石光、e站通、流水、自动登录、诊断的详细更新，用户验收、安装包及六件附件 |
| [2.0.5 更新公告](releases/2.0.5-notice.md) | 可转发文案、GitHub 与百度网盘下载、提取码和覆盖安装说明 |
| 认证与集成说明（已闭源移除） | 自 2026-12-08 起，涉及 CAS、课表、校园卡流水/充值、e站通及石光的协议研究文档已闭源移除 |
| [2.0.4 发布记录](releases/2.0.4.md) | 公开资产、签名校验及新旧更新线路 |
| [2.0.4 安装公告](releases/2.0.4-notice.md) | 可选安装、网盘下载、旧版保留与安装包校验 |
| [2.0.3 发布记录](releases/2.0.3.md) | 更新内容、Issue 致谢、安装包校验与验证范围 |
| [构建指南](BUILD.md) | 工具版本、本机配置、构建与签名 |
| [应用内更新说明](updates/README.md) | 清单/签名信任链、固定线路、发布脚本与受控 E2E |
| [隐私与数据](PRIVACY.md) | 查询所需数据、本地缓存、会话与清除方式 |
| [更新与验证](CHANGELOG.md) | 当前封板范围、检查结果与已知限制 |
| [官方入口](upc/官方入口.md) | 当前服务的学校来源与接入方式 |
| [入口目录 JSON](upc/official-entrypoints.json) | 不包含个人参数的开发资料目录 |
| [开发规范](../AGENTS.md) | 后续修改的约定 |
| [M0 执行记录](m0/README.md) | 模块化进度、基线、兼容清单与验证结果 |
| [M1 执行记录](m1/README.md) | 统一账号边界、加密存储、失效协调、测试与未验证项 |
| [M2 执行记录](m2/README.md) | 余额绑定、迁移/清理协议、页面组件 Worker、验证与限制 |
| [M3 执行记录](m3/README.md) | 课表认证/协议/会话缓存、并发清理、验证与限制 |
| [M4 执行记录](m4/README.md) | libseat 统一认证、本人校验、账号/代次绑定、验证与限制 |
| [M5 页面与视觉第一版](m5/README.md) | 三 tab 信息架构、旧→新入口映射、视觉规范、截图与限制 |
| [三组件视觉修订](m5/2026-11-05-组件视觉修订.md) | Apple 式近实底、尺寸/1.5× 阈值、删除文案、R8 精简 Release 与验收 |
| 图书馆/教务协议研究（已闭源移除） | 自 2026-12-08 起，涉及图书馆座位与教务系统内部接口的协议研究文档已闭源移除 |
| [中国石油大学（华东）智慧笑联洗衣房调研与接入规划](research/2026-12-08-xiaolian-laundry-research.md) | 智慧笑联与海乐生活六项目源码机制、许可边界、五条接入路线对比及现场核实清单（暂不实施） |
| [Android Skills](android-skills.md) | 固定来源、许可证与技能索引 |
| [校园系统探索方法](research/校园系统探索方法.md) | 数据来源、认证、契约与业务验证的区分 |
| [上游参考](archive/zzu/README.md) | 原项目与许可证归属 |
| [原始总体计划](../UPC-Pocket-总体计划-v0.1.md) | 历史规划原文；当前产品范围以 README 为准 |

本目录只维护当前必要文档。历史调试材料、过程记录、数据库、个人截图及临时网络资料不作为公开项目文件发布。当前安装包与校验文件通过 GitHub Releases 分发，下载加速使用 gh-proxy；旧版本公告中的历史分发记录保留。
