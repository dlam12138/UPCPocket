<div align="center">

<img src="docs/images/app-icon.svg" width="80" height="80" alt="UPC Pocket 图标" />

# UPC Pocket

面向中国石油大学（华东）的非官方校园工具，支持 Android 12 及以上。

[**下载 2.1.1**](https://github.com/dlam12138/UPCPocket/releases/download/v2.1.1/UPC-Pocket-2.1.1.apk) · [**国内加速**](https://gh-proxy.org/https://github.com/dlam12138/UPCPocket/releases/download/v2.1.1/UPC-Pocket-2.1.1.apk) · [更新说明与校验文件](https://github.com/dlam12138/UPCPocket/releases/tag/v2.1.1)

Android 12 以下机型请看社区维护的 [**低版本安卓兼容版（已适配 Android 9）**](https://github.com/SPV233e6/UPCPocket-LowAndroid-Compat)；iOS 端请看独立项目 [**UPCPocket-iOS**](https://github.com/UPC-Open-Dev/UPCPocket-iOS)。

[用户手册](docs/USER-GUIDE.md) · [隐私说明](docs/PRIVACY.md) · [反馈问题](https://github.com/dlam12138/UPCPocket/issues)

<img src="docs/images/2.1.1/promo/UPC-Pocket-2.1.1-promo.png" width="850" alt="卓越楼平面图、成绩与学分和今明课表组件" />

<sub>Android 应用界面，成绩页使用演示数据。</sub>

</div>

## 主要功能

| 功能 | 可以做什么 |
| --- | --- |
| 课表与学习 | 在首页看今日课程，在课表页看一周。已同步的课表可离线查看。服务页集中提供学习平台、免登录「公开培养方案」（247 个 2024/2025/2026 级专业全量课程明细、通识选修目录快照、学期/学分/说明视图与官方 PDF 直达）、教务网页入口与只读「教务系统」（成绩明细、考试等级、培养方案、教务课表周历、选课进度、教室排课、学籍毕业与教务通知）。 |
| 地图与通讯录 | 在唐岛湾和古镇口搜索地点，预览步行、骑行路线。骑行接步行时会标出下车点。前台导航需定位，古镇口西区路网待补。通讯录可查公开办公电话及地址，并可切换「教师名录」检索各学院公开师资并跳转官方主页（不含个人联系方式）。 |
| 校园生活 | 查校园卡余额和本人流水、微信充值、查宿舍电量、找空闲教室和图书馆座位。古镇口电量通过学校网页查询。场馆预约在学校公众号办理。 |
| 校园办事 | 石光可查活动、学分学时与参与记录。e站通可查办事指南和本人事项。 |
| 待办与专注 | 本机待办支持截止时间与一次性提醒，可从课表页移到专注页。专注页提供番茄钟、记录与统计。 |
| 桌面组件 | 今日课表、4×2「今明课表」、4×4「本周课表」、校园卡、电量和待办。 |

> 2.1.1 新增「成绩与学分」和「卓越楼平面图」，均可从「服务 → 学习与空间」打开。可按学期查看教务成绩，也可离线浏览古镇口卓越教学楼 A、B 两区的十个图层并搜索房号。课表可切换「全部 / 仅看课程」，支持本机个人日程与待办排序。首页可设置纪念日，桌面可添加「今明课表」。外观可用自定义背景和取色，开启卡片拖动后可调整首页与课表的卡片顺序。 [2.1.1 更新内容](docs/releases/2.1.1.md)

Android 2.1.2 开发版的首页可按日期查看本周已同步课程和本机个人日程。「校园账户」集中显示余额、电量、本月支出和待办，支持隐藏概览数值。「首页 → 设置 → 首页设置」可调整头图、座右铭（随机诗句或自定义）、纪念日、卡片拖动和模块显隐。校园卡余额页可自动刷新已绑定卡片的余额、查看本机采样曲线和手动同步月度消费，也可从桌面校园卡组件打开。 [改版入口](docs/m5/README.md#首页与校园卡余额详情改版)

开发版可在「公开培养方案 → 专业 → 学分」设置目标，在此处和「成绩与学分 → 总览」查看基于本机已同步成绩的分类进度。毕业审核以教务系统执行计划为准。

## 开始使用

1. **安装。** 下载 APK，按系统提示安装。已安装 2.0.4–2.1.0 可覆盖升级，也可在「首页 → 设置 → 关于 UPC Pocket → 更新」检查更新。
2. **同步课表。** 在「首页 → 设置 → 学校账号」保存本人账号和密码，再回到课表页点右上角刷新。账密加密保存在本机，校园查询直连对应学校服务。
3. **按需设置。** 在「首页 → 设置 → 校园」选常用校区，长按桌面空白处添加小组件。课表组件使用已同步的课程。

2.0.3 旧版可与新版并存。从旧版转用新版时需重新设置账号、提醒和小组件。 [下载旧版 2.0.3](https://github.com/dlam12138/UPCPocket/releases/download/v2.0.3/UPC-Pocket-2.0.3.apk) · [旧版国内加速](https://gh-proxy.org/https://github.com/dlam12138/UPCPocket/releases/download/v2.0.3/UPC-Pocket-2.0.3.apk)

## iOS 版

iOS 端已有独立项目维护，本仓库不再保留静态网页版（`web/`）。请前往独立仓库查看详情与使用说明：[**UPCPocket-iOS**](https://github.com/UPC-Open-Dev/UPCPocket-iOS)（[https://github.com/UPC-Open-Dev/UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS)）。

## 开发

Android 版使用 Kotlin、Jetpack Compose、Room 和 WorkManager。 [构建指南](docs/BUILD.md) · [贡献流程](CONTRIBUTING.md) · [项目文档](docs/README.md) · [更新记录](docs/CHANGELOG.md) · [Dependency graph](https://github.com/dlam12138/UPCPocket/network/dependencies)

仓库的第三方依赖清单通过 [Dependency Graph Submission](.github/workflows/dependency-graph.yml)（覆盖 Android 与 `backend/` Gradle）及 [tools/requirements.txt](tools/requirements.txt) 声明至 GitHub [Dependency graph](https://github.com/dlam12138/UPCPocket/network/dependencies)，Android 版本目录见 [gradle/libs.versions.toml](gradle/libs.versions.toml)。

## 许可与致谢

项目基于 ZZUPocket 演进，保留上游版权与 MIT 许可证。 [ZZUPocket](https://github.com/3beuml/ZZUPocket) · [MIT 许可证](LICENSE) · [Android 技能来源与许可](docs/android-skills.md)

校园地图及派生路网使用 © OpenStreetMap contributors 数据，按 ODbL 1.0 分发。 [地图数据来源与许可](docs/adr/007-offline-campus-navigation.md)

感谢参与开发、提出建议、报告问题和协助调试的同学。 [贡献者名单](docs/CONTRIBUTORS.md)
