# UPC Pocket 中文文档写作规范（项目覆盖）

本文件参照 [Tech-Doc-Style-Chinese](https://github.com/Fenng/Tech-Doc-Style-Chinese)（MIT）的 `references/project-overrides-example.md` 模板编写，作为 UPC Pocket 仓库的文档写作规范与项目覆盖约定。

## 适用范围

- 项目：UPC Pocket（GitHub 仓库 `UPCPocket`，`com.upcpocket.next`）
- 文档范围：入口页、架构文档、内部契约、贡献流程、安全与无障碍说明、用户与学校手册、构建与更新说明、隐私说明、后端与独立服务工程说明、交接目录说明、贡献者名单、现行文档索引与更新记录（`README.md`、`ARCHITECTURE.md`、`API.md`、`CONTRIBUTING.md`、`SECURITY.md`、`ACCESSIBILITY.md`、`backend/README.md`、`services/*/README.md`、`handoff/README.md`、`docs/CONTRIBUTORS.md`、`docs/README.md`、`docs/BUILD.md`、`docs/PRIVACY.md`、`docs/USER-GUIDE.md`、`docs/SCHOOL-GUIDE.md`、`docs/updates/README.md`、`docs/upc/官方入口.md`、`docs/android-skills.md`、`docs/adr/README.md`、`docs/agent-native/README.md`、`docs/agent-native/agent-compatibility.md`、`docs/CHANGELOG.md`）
- 目标读者：开发者、仓库维护者、校园信息化人员以及 UPC Pocket 用户
- 地区和语言：中国大陆，简体中文

## 事实来源

- 产品能力与公开源码边界：仓库源码、各模块 Gradle 配置、[ARCHITECTURE](../ARCHITECTURE.md)、[ADR 011](adr/011-public-source-closed-interfaces.md) 及[公开边界调整记录](design/2026-12-08-public-source-boundary.md)
- 版本、包身份、更新线与校验和：[BUILD](BUILD.md)、[应用内更新](updates/README.md)、[更新与验证](CHANGELOG.md)及 `docs/releases/` 对应正式发布记录
- 校园公开入口与规则来源：[官方入口](upc/官方入口.md)、[`official-entrypoints.json`](upc/official-entrypoints.json) 及校方公开网页
- 无法确认时的处理方式：如实标明未验证、待确认或闭源限制，不自行补充未在源码或公开记录中确认的接口、参数或结论

## 首选术语与避用词

| 概念 | 首选术语 | 避免词 | 允许例外 |
| --- | --- | --- | --- |
| 账号本机保存状态 | `已保存` | `已登录`、`学校认证通过` | 内部枚举保持原样（`SAVED_UNVERIFIED`） |
| 镜像与更新分发线路 | `加速线路` | `加速链路` | — |
| 应用内更新校验过程 | `验签流程` | `验签链路` | — |
| 本地持久化写入 | `写入本地`、`写入磁盘` | `落盘` | — |
| 组件/规则兜底机制 | `本地周期刷新`、`共同保底方式` | `本地周期兜底`、`共同兜底` | — |
| 键盘配合交互 | `键盘交互` | `键盘协同` | — |
| 几何排版与列表匹配 | `网格对齐`、`周对齐`、`下标匹配` | 滥用 `对齐` 代替「核对」「统一」 | 确指界面排版对齐或周次对齐时可用「对齐」 |
| 未授权状态提示 | `认证未通过`、`未登录` | 机械译作 `未授权` | 协议字段或枚举名保持原样 |
| 接口拒绝状态 | `显式拒绝（fail-closed）` | 含混写成「不响应」或「自动忽略」 | 代码注释或原文引用保持原样 |

## 产品与专名写法

- 产品正式名称：`UPC Pocket`；仓库名与置顶开发团队声明原文保持 `UPCPocket`。
- 依赖与模块专名：`UPCPocketCore`、`e站通`（校方正式专名，中间不加空格；使用 `lint_copy_rules.py` 检查排版时传入 `--keep 'e站通'` 跳过整行并人工复核）、`libseat`、`RemoteViews`、`PackageInstaller`、`Android Keystore`、`WebView`。
- 机器可读标识符与文件名使用行内代码保护：`publicOss`、`privateFull`、`com.upcpocket.next`、`com.upcpocket.app`、`蜀ICP备2026078494号-2A`、Kotlin 类/接口/字段名、Gradle 模块名以及文件名（如 `` `official-entrypoints.json` ``、`` `android-skills.lock.json` ``、`` `package.json` ``、`` `lib/index.js` ``）。
- 版本展示方式：公开版本写明主版本号或 `versionName` / `versionCode`（如 `2.2.2` 或 `2.2.2 / 80`），同时明确区分当前公开源码（`publicOss`）与历史正式发布 APK 的能力范围。

## 语气、称呼与操作结构

- 语气：使用克制、准确、可执行的中文陈述；保留原文中的条件、范围、例外、警告和不确定程度，不把估计或本地验证写全为线上或真实校园验收。
- 称呼：技术文档默认使用无主句或明确角色（`用户`、`开发者`、`维护者`、`学校业务部门`），不使用不必要的第二人称（如 `` `你` ``、`` `您` ``）或泛称（如 `` `同学` ``）；固定历史致谢和外部引用原文按需单独处理。
- 操作与故障排查文档：前置条件与风险提示先于操作动作；每个编号步骤只承载一个主要动作，并明确执行者、操作对象与预期结果。

## 标点、留白与段落格式

- 引号：中文正文统一使用直角引号 `「」`，嵌套引用使用 `『』`；不使用中文弯引号（如 `` `“”` ``）或 ASCII 双引号标记中文词组（代码、命令和固定原文除外）。
- 中西文留白：中文与英文单词、阿拉伯数字、版本号和行内代码之间留一个半角空格；数字与半角计量单位之间留一个半角空格（如 `150 ms`、`64 KiB`、`44 dp`），百分号紧贴数字（如 `50%`）。
- 全角标点与链接：中文全角标点（含 `，。！？；：、（）「」『』《》【】……`）前后不额外加空格。禁止在句号后留一个空格再接独立链接（即不写 `` `。 [链接]` ``）；应将链接自然融入正文句子（如 `详见[隐私说明](PRIVACY.md)。`），链接文字以英文或数字开头时按正文留白规则处理（如 `参见 [ADR 006](adr/006-2.0.8-material-theme-and-glass-widgets.md)。`）。
- 段落换行：中文 Markdown 正文段落和列表项在源文件中保持一段一行，不做硬换行；代码块、表格、标题与引用块保持结构原样。

## 必须保留的内容

- `README.md` 置顶开发团队声明（含 AGPL-3.0 协议合规与部分接口闭源说明）必须逐字原样保留。
- 公开源码与完整版变体的功能边界说明、安全边界声明及 `ADR 011` 决策约束必须保留，不得因精简文案删除前置条件、例外或风险警告。
- 历史归档、原字节备份文件（如 `docs/agent-native/legacy-agent-instructions-2026-11-16.md`）、`LICENSE` 及各处第三方 `NOTICE.md` 保持原样，不重写历史现场。
- 已被其他文档锚点引用的标题文字保持兼容，修改标题时同步检查全仓入站锚点。
