<div align="center">

<img src="docs/images/app-icon.svg" width="80" height="80" alt="UPC Pocket 图标" />

# UPC Pocket

面向中国石油大学（华东）的非官方校园工具，支持 Android 12 及以上。

[**下载 2.2.1**](https://github.com/dlam12138/UPCPocket/releases/download/v2.2.1/UPC-Pocket-2.2.1.apk) · [**国内加速**](https://gh-proxy.org/https://github.com/dlam12138/UPCPocket/releases/download/v2.2.1/UPC-Pocket-2.2.1.apk) · [更新说明与校验文件](https://github.com/dlam12138/UPCPocket/releases/tag/v2.2.1)

Android 12 以下机型请看社区维护的 [**低版本安卓兼容版（已适配 Android 9）**](https://github.com/SPV233e6/UPCPocket-LowAndroid-Compat)；iOS 端请看独立项目 [**UPCPocket-iOS**](https://github.com/UPC-Open-Dev/UPCPocket-iOS)。

[用户手册](docs/USER-GUIDE.md) · [隐私说明](docs/PRIVACY.md) · [反馈问题](https://github.com/dlam12138/UPCPocket/issues)

<img src="docs/images/2.2.1/promo/UPC-Pocket-2.2.1-promo.png" width="850" alt="2.2.1 晶透玻璃、学习平台、双校区电量与包体优化" />

<sub>2.2.1 宣传图，界面示意。</sub>

</div>

## 主要功能

开发中的小石子（原 AI 百事通）尚未随 2.2.1 发布：服务页提供统一只读查询入口，模型和自带 API Key 在学校账号设置页独立配置。出站与本机数据边界见[隐私说明](docs/PRIVACY.md#小石子开发中未发布)。

| 功能 | 可以做什么 |
| --- | --- |
| 课表与学习 | 在首页查看本周已同步课程和个人日程，已同步的课表可离线查看。服务页集中提供学习平台、免登录「公开培养方案」、教务网页入口与只读「教务系统」。公开培养方案收录 2024–2026 级 247 个专业条目，可查看明细与官方 PDF 原文。 |
| 地图与通讯录 | 在唐岛湾和古镇口搜索地点，预览步行、骑行路线。骑行接步行时会标出下车点。前台导航需定位，古镇口西区路网待补。古镇口卓越楼平面图可离线查看并搜索房号。通讯录可查公开办公电话与地址，可在「教师名录」检索学院公开师资并打开教师主页或学院名录。 |
| 校园生活 | 查校园卡余额和本人流水、微信充值、查宿舍电量、找空闲教室和图书馆座位。古镇口西区本科生电量支持原生只读查询（仅发送公开楼栋/楼层/房间参数，不传学号），跳转学校网页缴费需输入本人学号并由外部浏览器以 HTTP 明文打开。场馆预约在学校公众号办理。 |
| 校园办事 | 石光可查活动、学分学时与参与记录。e站通可查办事指南和本人事项。 |
| 待办与专注 | 本机待办支持截止时间与一次性提醒，可从课表页移到专注页。专注页提供番茄钟、记录与统计。 |
| 桌面组件 | 今日课表、4×2「今明课表」、4×4「本周课表」、校园卡、电量和待办。 |

> 2.2.1 新增「晶透玻璃」外围实时光学材质与「液态玻璃」主题、平板与折叠屏多栏布局、「学习平台」惟真学堂课程进度与三平台离线作业清单、古镇口西区本科生原生只读电量查询与唐岛湾双表趋势折线图，并大幅缩减安装包体积与提升整机流畅度（课表打开与翻周优先读取本机缓存，点刷新或拉取后再联网）。 [2.2.1 详细更新公告](docs/releases/2.2.1-notice.md)

「校园账户」集中显示余额、电量、本月支出和待办，支持隐藏概览数值。「首页 → 设置 → 首页设置」可调整头图、座右铭、纪念日、卡片拖动和模块显隐。校园卡余额页可从首页或桌面校园卡组件打开。已绑定账号进入页面时会尝试刷新余额，也可查看本机采样曲线和手动同步月度消费。 [首页与校园卡入口](docs/m5/README.md#首页与校园卡余额详情改版)

可在「公开培养方案 → 专业 → 学分」设置目标，在此处和「成绩与学分 → 总览」查看基于本机已同步成绩的分类进度。毕业审核以学校教务结论为准。

## 开始使用

1. **安装。** 下载 APK，按系统提示安装。已安装 2.0.4–2.2.0 可覆盖升级，也可在「首页 → 设置 → 关于 UPC Pocket → 更新」检查更新。同包名、同签名的 `2.2.1-preview.10 / 66` 可覆盖升级。
2. **同步课表。** 在「首页 → 设置 → 学校账号」保存本人账号和密码，再回到课表页点右上角刷新。若学校要求验证，请按提示打开学校登录，完成后等待课表页面加载。账密加密保存在本机，校园查询直连对应学校服务。
3. **按需设置。** 在「首页 → 设置 → 校园」选常用校区，长按桌面空白处添加小组件。课表组件使用已同步的课程。

**外观风格**。原「轻量玻璃」设置升级后自动切换为「液态玻璃」，也可在「首页 → 设置 → 外观 → 界面风格」选择液态玻璃。页面、卡片、按钮、筛选、输入框和弹层采用中性材质，卡片和按钮带有柔和亮边。支持光学底栏的设备上，按住当前标签可抬起镜片，每拖过一个标签都会触发系统触感，松手切换页面。同时新增第四套独立风格「晶透玻璃」：仅对底栏胶囊与拖起色散镜片、侧边导航栏、顶栏独立胶囊按钮与渐隐顶栏、悬浮按钮、跨窗口下拉菜单、提示条、首页设置按钮、服务搜索栏及地图浮层启用实时 AGSL 光学折射，页内卡片与常规按钮保持干净平实的细线分组（Android 13 及以上硬件加速生效，Android 12 / 12L 回退半透明浮层）。 [2.2.1 更新记录](docs/CHANGELOG.md#221--正式发布--2026-12-07)

周课表按可用宽度优先同屏显示周日至周六。分屏或放大字号后空间不足时，可按提示横滑查看完整一周。

空闲教室可直接选择楼栋，点选或划选节次。清空节次后可浏览教室目录，点教室查看所选日期的全天课表。

2.2.1 的更新弹窗提供应用内下载、浏览器下载 APK、复制下载链接和同版本 SHA-256 校验文件。应用内安装由 Android 系统确认，安装结果可在更新界面查看。HarmonyOS 5.0 及以上设备可用华为浏览器下载并打开 APK，由卓易通尝试安装。 [更新说明](docs/updates/README.md#221-的更新选项) · [华为浏览器安装说明](https://consumer.huawei.com/cn/support/content/zh-cn16010239/)

唐岛湾电量分为寝室电量和空调电量，可分别保存房间和读数，查看当前房间的本机查询趋势。点「学校电量页面」可在浏览器打开学校查询页。

2.0.3 旧版可与新版并存。从旧版转用新版时需重新设置账号、提醒和小组件。 [下载旧版 2.0.3](https://github.com/dlam12138/UPCPocket/releases/download/v2.0.3/UPC-Pocket-2.0.3.apk) · [旧版国内加速](https://gh-proxy.org/https://github.com/dlam12138/UPCPocket/releases/download/v2.0.3/UPC-Pocket-2.0.3.apk)

## iOS 版

iOS 端已有独立项目维护，本仓库不再保留静态网页版（`web/`）。请前往独立仓库查看详情与使用说明：[**UPCPocket-iOS**](https://github.com/UPC-Open-Dev/UPCPocket-iOS)（[https://github.com/UPC-Open-Dev/UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS)）。

## 开发

Android 版使用 Kotlin、Jetpack Compose、Room 和 WorkManager。 [构建指南](docs/BUILD.md) · [贡献流程](CONTRIBUTING.md) · [项目文档](docs/README.md) · [更新记录](docs/CHANGELOG.md) · [Dependency graph](https://github.com/dlam12138/UPCPocket/network/dependencies)

仓库的第三方依赖清单通过 [Dependency Graph Submission](.github/workflows/dependency-graph.yml)（覆盖 Android 与 `backend/` Gradle）及 [tools/requirements.txt](tools/requirements.txt) 声明至 GitHub [Dependency graph](https://github.com/dlam12138/UPCPocket/network/dependencies)，Android 版本目录见 [gradle/libs.versions.toml](gradle/libs.versions.toml)。

## 许可与致谢

- **开源许可**　当前源码按 [AGPL-3.0-only](LICENSE) 开源。
- **商业授权**　如需按其他条款在闭源软件或商业服务中使用、集成或分发本项目，请联系 [@dlam12138](https://github.com/dlam12138) 洽谈。授权范围以相关权利人的书面协议为准。

本项目基于 ZZUPocket 演进，保留上游版权与 [MIT 许可证](app/src/main/assets/third-party/zzupocket/LICENSE)。自 v2.2.1 起正式 APK 按 [AGPL-3.0-only](LICENSE) 分发；历史 v2.2.0 及更早发布标签的 APK 仍按当时标签对应的 [MIT 许可证](https://github.com/dlam12138/UPCPocket/blob/v2.2.0/LICENSE) 分发。 [ZZUPocket](https://github.com/3beuml/ZZUPocket) · [Android 技能来源与许可](docs/android-skills.md)

液态玻璃的中性色、半透控件和柔和亮边参考 Lody Android；新增的「晶透玻璃」悬浮光学玻璃引擎改编自 [Lody Android](https://github.com/LodyAI/lody-android/tree/ead28b8d33bd47b739afb109adb8090352d6f0d3)（MIT，固定提交 `ead28b8d33bd47b739afb109adb8090352d6f0d3`）。玻璃轮廓、边缘折射与镜片色散光学参数移植自 Comma Android 的 AGSL 着色器，沿用 AGPL-3.0-only。 [Lody Android 外观说明](https://github.com/LodyAI/lody-android/blob/80f34d2c6bb4eb939b2e7cc1c9e6b3e51ca6f505/README.md#appearance) · [Lody 移植与许可记录](app/src/main/assets/third-party/lody-android/NOTICE.md) · [Comma Android 着色器](https://github.com/AFK-surf/Comma/blob/b403221fc9d90764606b9c0cbdaa1ec5946e4a16/clients/apps/android/app/src/main/java/surf/comma/android/ui/widget/LiquidGlass.kt) · [Comma 移植与许可记录](core/designsystem/src/main/assets/third-party/comma/NOTICE.md)

校园地图及派生路网使用 © OpenStreetMap contributors 数据，按 ODbL 1.0 分发。 [地图数据来源与许可](docs/adr/007-offline-campus-navigation.md)

感谢参与开发、提出建议、报告问题和协助调试的同学。 [贡献者名单](docs/CONTRIBUTORS.md)
