# 公开培养方案应用内全量课程明细与正文阅读设计计划（v2，2026-12-02）

本文件记录 `:feature:curriculum` 从 v1（学分汇总 + PDF 外链）升级为 v2（**应用内完整查阅具体课程明细、学期排布、选修规则、通识选修快照与方案文字正文**）的定稿方案。方案基于 2026-12-02 `researcher` 对本地 13 份官方 PDF 的实测抽取数据与 `planner` 的架构交互规划，并经用户确认全部 5 项决策（**1A / 2A / 3A / 4A / 5A**）。

---

## 1. 已确认范围与决策边界

| 编号 | 决策项 | 已确认结论 |
| --- | --- | --- |
| 1 | 内容深度与体积（正文 & 拓扑图） | **1A**：全量纳入具体课程明细表（本科主修 + 集中实践 + 辅修 + 本研阶段）及**全部可提取文字正文**（培养目标、毕业要求与指标点、核心/特色课程、方向/选修/第二课堂/修读说明）；**不打包 25.4 MB 拓扑图图片**（拓扑图页保留官方原页外链），整体 `assets/curriculum/` 压缩体积目标控制在 **≤ 1 MiB** 内 |
| 2 | 全校「通识选修目录」附件 | **2A**：一并解析按年级共享的「公开通识选修参考目录（发布快照）」（2025 级 318 门、2026 级 297 门），在专业内点击「通识选修」模块即可直接展开浏览，同时注明「发布快照，实际开课以每学期教务系统为准」 |
| 3 | 搜课范围 | **3A**：保持外层搜索「跨年级找专业」（零详情分片 I/O），进入专业后支持「专业内按课名/代码/英文名/学期/必选修/实践/核心课/方向组合筛搜」 |
| 4 | 覆盖与验收节奏 | **4A**：一次性用升级后的解析脚本覆盖现有**全部 139 个专业/方向**（2025 级 80 个 + 2026 级 59 个）并修正全部 18 处 v1 错页；以 6 组真实原页样本作为硬验收回归基准，个别原表缺失或原文自身冲突的专业诚实标 `partial` / `needs_review` |
| 5 | 官方 PDF 原文入口 | **5A**：降级收进专业详情顶栏「核对原文」按钮 + 待核对/拓扑图条目旁的小链接，点击校验 `https://*.upc.edu.cn` 并提示物理页码 |

### 既有边界保持不变

- 保持 `:feature:curriculum` 为独立免登录离线插件，内部依赖**严格限于** `:core:designsystem`、`:core:plugin-api`、`:core:plugin-ui`；零依赖 `:core:account*`、`:core:upc-auth`、`:app` 或任何其他 `:feature:*`，与 `:feature:jwxt` 彻底解耦。
- 原始 PDF（`.local/curriculum-pdfs/`）与审校报告（`.local/curriculum-audit.md`）**绝不提交进 Git、绝不打入 APK**。
- 荟萃学院 2026 分册（`2026_huicui.pdf`）因正文字体缺 `ToUnicode/cmap` 映射且官网无替代原件，仍诚实排除结构化正文/课程表并在 2026 覆盖说明中保留官方发布页入口。
- 页面统一展示免责提示：**「以教务处最新公开文本及本人教务系统执行计划为准」**。

---

## 2. 离线数据架构与 `schemaVersion = 2`

### 2.1 分片组织与体积控制

根据实测（139 个专业合计 14,036 条课程编码行、3,175 个唯一课程编码），采用 **「轻量索引/摘要 + 共享课程字典 + 按需懒加载详情分片 + 年级通识选修快照」**：

```text
feature/curriculum/src/main/assets/curriculum/
├── index.json                           # schemaVersion=2：来源清单 + 年级/学院概览 + 轻量专业检索目录
├── course_catalog.json                  # 共享课程字典（仅复用 courseCode -> 中文名 / 可选英文名）
├── <cohort>/<collegeId>.json            # 学院摘要分片（保持轻量：毕业学分汇总、模块汇总、详情引用与覆盖状态）
├── details/<cohort>/<collegeId>.json    # 详情分片（推荐按学院分片配合共享字典，实测课程+正文压缩 ~746 KiB；或 details/<majorId>.json 若实测压缩仍 ≤1 MiB）
└── general_electives/<cohort>.json      # 2025 / 2026 公开通识选修参考目录（发布快照，按模块分组）
```

- **为何共享字典只存代码与中英文名**：实测同代码在不同专业或主/辅修中的学时可不同（如 2026 石油工程 `SPE124111025` 主修第 14 页课内合计 `40` 学时、辅修第 20 页 `80` 学时）。因此 **学分、学时分解、周数、建议学期、必选性质、阶段、方向、主辅修归属与备注必须保留在各专业开课记录上**。
- **体积守卫**：`assets/curriculum/` 全部文件在 APK 中压缩后目标 **≤ 1 MiB**（实测共享字典 + 学院详情分片含课程与可提取正文约 `774 KiB`，加上两份通识选修目录约 `30–60 KiB` 仍舒适落在 1 MiB 内；若因细节超出则优先优化 JSON 紧凑键与冗余空白并如实汇报实际字节数，硬上限不突破 `1.2 MiB`）。

### 2.2 `schemaVersion = 2` 核心数据模型

1. **轻量摘要与目录（`index.json` + `<cohort>/<collegeId>.json`）**：
   - 保留现有 `CurriculumMajor` 全部 v1 字段，新增：
     - `detailRef: String?`（指向详情分片及专业 ID）；
     - `detailStatus: String`（`summary_only` / `partial` / `complete`）；
     - `courseCount: Int`（主修编码课程数，供列表页展示）；
     - `startPdfPage: Int` / `endPdfPage: Int`（准确专业起止物理页）。
   - `index.json` 的 `sources` 补充 2026 通识教育课程说明附件源（`https://geori.upc.edu.cn/_upload/article/files/a8/88/d8e146c74a7b9439163b389101bc/26e7c607-3c0f-4a3e-a185-1bf135b67bee.pdf`，31 页，297 门）。

2. **专业详情模型（`CurriculumMajorDetail`）**：
   - `majorId`、`sourceId`、`startPdfPage`、`endPdfPage`、`detailStatus`、`detailNotes: List<String>`；
   - `sections: List<CurriculumTextSection>`：按原方案编号保序存储可提取正文：
     - `id`、`sectionType`（`objectives` / `graduation_requirements` / `core_courses` / `featured_courses` / `study_rules` / `second_classroom` / `minor_rules` / `topology_ref` / `other`）；
     - `title`、`pdfPage`、`printedPage`、`paragraphs: List<String>`、`bullets: List<String>`；
     - 若为拓扑图章节（`topology_ref`），不存图片，仅记录标题、物理页与简短提示「课程体系拓扑图请点击查看官方原页」。
   - `directions: List<CurriculumDirection>`：方向代码/简称（如 `A`、`B`、`C`、`D`）、方向全称、适用说明（如「建议至少选修 1 个方向」或本研各方向总学分差异），使课程旁标注的 `A–D` 可当场还原为完整方向名。
   - `courseGroups: List<CurriculumCourseGroup>`：
     - `groupId`、`title`（如「通识教育必修」「大类基础」「专业必修」「专业选修」「跨学科选修」「辅修课程」「本研硕博阶段」）；
     - `scope`（`major` / `minor` / `postgrad`）；
     - `category`（`general_required` / `general_elective` / `foundation` / `major_required` / `major_elective` / `interdisciplinary` / `practice` / `minor` / `other`）；
     - `minCredits: String?`、`recommendedCredits: String?`、`poolCredits: String?`（全用 `Decimal` 字符串）；
     - `selectionRule: String?`（完整保留原表「至少修满 X 学分」「四选一」「以下选修不少于 Y 学分」等跨列修读说明）；
     - `catalogMode`（`enumerated` 已列具体课 / `rule_only` 仅列规则 / `shared_general_electives` 关联年级通识选修参考目录）；
     - `pdfPage: Int`、`courses: List<CourseOffering>`。
   - `CourseOffering`（单条开课记录）：
     - `offeringId: String`（专业内唯一，稳定可复现）；
     - `courseCode: String?`（引用 `course_catalog.json` 取中英文名；若无标准代码则允许内联 `courseName`）；
     - `nameOverride: String?` / `englishNameOverride: String?`（仅当与字典默认名有差异时存，减少冗余）；
     - `credits: String?`（定点十进制字符串，未知为 `null`）；
     - `totalHours: String?`、`lectureHours: String?`、`labHours: String?`、`computerHours: String?`、`practiceHours: String?`、`extraHours: String?`、`weeksText: String?`（学时与周数可并存，如 `16周`、`516+30周`）；
     - `semesterRaw: String?`（保留原文本如 `4,5`、`1-8`、`S1`、`9`）、`semesters: List<String>`（规范化拆解列表，如 `["4", "5"]`、`["S1"]`、`["10"]`，用于学期视图聚合）；
     - `required: Boolean`、`isPractice: Boolean`、`isCore: Boolean`（结合「主干学科、专业核心课程」章节反标）；
     - `stage: String?`（本研阶段 `B` / `M` / `D` 或空）；
     - `directionCodes: List<String>`（如 `["A"]`、`["B"]`）；
     - `note: String?`、`pdfPage: Int`、`needsReview: Boolean`。
   - `conflicts: List<CurriculumSourceConflict>`：记录如 2026 软件工程 p.24 (`81.5`) vs p.30 (`18.5`) 这类原文自身冲突，包含两处原值、各自物理页码与说明。

3. **年级通识选修参考目录（`general_electives/<cohort>.json`）**：
   - `cohort`、`sourceId`、`sourceTitle`、`officialUrl`、`checkedOn`、`snapshotNotice`（明确标注发布快照及以每学期教务实际开课为准）；
   - `modules: List<GeneralElectiveModule>`（模块名、模块代码、可选课程列表 `courseCode` / `courseName` / `credits` / `totalHours` / `note` / `pdfPage`）。

4. **兼容与懒加载仓储（`CurriculumRepository.kt`）**：
   - 显式识别 `schemaVersion = 1` 与 `2`，未知版本返回明确格式提示。
   - **全部磁盘读取与 JSON 解码均在 `Dispatchers.IO` / `Dispatchers.Default` 执行**。
   - 外层列表与跨年级专业搜索只读 `index.json` / 学院摘要，**读取 `details/` 与 `general_electives/` 必须为 0 次**。
   - 详情按需加载并维护最近 **3–5 份**详情的 LRU 内存缓存（键含 `dataVersion`），同键并发请求合并，快速切换专业时取消旧加载且绝不覆盖当前选中专业的界面。
   - 若某专业 `detailStatus == "summary_only"` 或详情读取失败，保留学分摘要展示，分别诚实提示「课程明细尚未收录」或提供「重试加载详情」。

---

## 3. PDF 离线解析升级与四道校核（`tools/curriculum/build_curriculum_assets.py`）

### 3.1 解析修正与关键样本处理

1. **修正专业起止页与全部 18 处 v1 错页**：
   - 使用目录条目 + 正文专业标题 + 可用专业代码 + 下一专业起始页交叉定位每个专业的 `[startPdfPage, endPdfPage]`；
   - 修复当前脚本扫描汇总表最多向后扫 12 页而未按专业末页截断的缺陷；确保如 **2026 普通石油工程**从错页第 5 页（大类介绍）修正为正文起始第 **8** 页。
2. **多表型课程抽取（PyMuPDF 表格线与单元格坐标为主，pdfplumber 交叉复核）**：
   - 覆盖 13 叶列普通本科主修表、11 列辅修表、12/13 列本研阶段表；
   - 正确衔接跨页续表（含无重印表头、跨页英文课名尾段拼接、跨页方向名拼接），滤除重复表头，保留跨列「修读说明」与表末脚注；
   - 识别集中实践环节（含「周」行标记 `isPractice = true`）并保留原所属模块；
   - 识别本研「阶段」列（如 2026 石工未来本研 p.59 第 6 学期 `M` 阶段课《最优化方法》绝不误划为本科 `B` 阶段）；
   - 兼容特殊行与已知原文异常：
     - 2026 碳储科学与工程 p.49 编码格含 `SPE111411020` 与编辑备注，放宽编码提取规则并留审校记录；
     - 地院 p.12 `516+30周` 与法学 p.13 `≥14` 字形缺漏问题，在脚本校验与规则原文中做受控校正或保留核对标记；
     - 2026 软件工程 p.24 (`81.5`) vs p.30 (`18.5`) 原文冲突双值同时保留，标 `needs_review`；
     - 2026 音乐学三方向技能必修按原文 p.51 规则区分公共 72 + 单方向 8 = 80；
     - 通过「主干学科、专业核心课程」正文反标课表中 `isCore = true`。
3. **通识选修目录抽取**：
   - 从 `2025_all.pdf` 第 17–49 页提取 2025 级通识选修参考目录（约 318 个唯一编码）；
   - 从 2026「通识教育课程说明部分」PDF（如本地未缓存，离线脚本从地院官方 HTTPS URL 下载到 `.local/curriculum-pdfs/` 后校验 SHA-256，不入 Git）提取 2026 级五大模块 297 门通识选修目录。

### 3.2 四道确定性校核（`--verify-only` + `.local/curriculum-audit.md`）

1. **确定性**：同输入 PDF 重跑产出完全一致的排序与文件哈希。
2. **逐页完整与 6 组硬验收样本**：
   - 2026 计算机科学与技术：主修 ≥ 84 门带代码课程，含 `CST220311080`（毕业设计，8 学分、16 周、第 8 学期）；独立辅修表（45 学分要求）。
   - 2026 软件工程：同时保留 p.24（`81.5`）与 p.30（`18.5`）原文冲突及出处，标 `needs_review`。
   - 2026 资源勘查工程：主修 ≥ 94 门带代码课程，`A–D` 方向映射完整且专业选修明确标示最低 `11.5` 学分与方向建议。
   - 2026 石油工程（普通本科）& 未来本研：普通本科起始页修正为第 8 页；未来本研区分两方向本科总学分（156.5 / 157）且第 6 学期 `M` 阶段课归入硕士阶段不混入本科必修。
   - 2025 建筑学：学制五年、主修 ≥ 97 门带代码课程、完整支持第 9/10 学期与 `S1–S4` 短学期及 A/B 方向规则。
3. **`Decimal` 学分守恒对账**：
   - 全部学分用 `Decimal` / `BigDecimal` 精确处理，绝不用浮点数；
   - 可完整枚举的必修模块核验去重应修学分之和与汇总 `minCredits` 闭合；完整选修池核验池容量 ≥ 最低门槛；未知或冲突字段存 `null`（UI 显示「待核对」，绝不填 `0`）。
4. **体积与合规守卫**：
   - 校验全部源 URL 严格为 `https://*.upc.edu.cn`；
   - 校验 `assets/curriculum/` 全部文件压缩体积 ≤ 1 MiB（超出即在脚本输出明确告警并记录原因）。

---

## 4. 应用内完整阅读 UI 与性能设计（`CurriculumScreen.kt`）

### 4.1 信息架构与四子视图

保留既有「入学年级 → 学院 → 专业」导航与顶部跨年级找专业搜索框（列表项新增主修课程数与详情覆盖标识）。进入专业后：

- **顶栏（决策 5A）**：左侧返回、标题为专业名、右侧提供次级按钮 **「核对原文」**（打开 `<officialUrl>#page=<startPdfPage>`，带物理页提示）。
- **精简页头卡**：仅呈现年级、学院、培养类型、学制/学位、毕业最低学分、核对状态（首屏尽量留给内容阅读）。
- **四个子视图（默认选中「课程」）**（窄屏/大字号下用不截断的水平分段或下拉选择器）：
  1. **课程（默认）**：
     - 专业内搜索框（匹配中文课名、课程代码、英文名，**代码精确匹配优先**）+ 组合筛选（学期、必修/选修、集中实践、核心课、方向；窄屏收进带已选数量的「筛选」按钮/底栏或 `FlowRow` 折行，零截断）。
     - 按原方案的模块、选修组与方向分组，组头直接展示规则（如「专业选修 · 至少修满 11.5 学分 · 建议任选一方向 A–D」），搜索命中自动展开折叠组，并提供清空筛选按钮。
     - 点击「通识选修」模块（`shared_general_electives`）可直接展开浏览本年级的公开通识选修参考目录（按模块分组，醒目标注发布快照提示）。
     - **紧凑课程行（替代手机拖宽表）**：
       - 默认状态即显示：**完整课名（允许换行，绝不省略截断）** + 副行 **「学分 · 建议学期 · 周数/学时 · 性质/核心/实践/方向标签」**（例如 `毕业设计` / `8 学分 · 第 8 学期 · 16 周 · 必修 · 实践`）；
       - 点击行内展开抽屉/详情卡：显示课程代码、英文名、总学时与讲授/实验/上机/实践/课外学时分解、适用方向全称、原表备注、以及出处物理页（异常/待核对行旁附「核对第 X 页」小链接）。
  2. **学期**：
     - 按方案实际学期序列纵向浏览（自动支持大一～大四 1–8 学期、五年制第 9/10 学期、短学期 `S1–S4`、跨学期持续/任选开设、原文未指定学期）；顶部学年或学期快速定位；同一门跨学期课在对应学期均可查到。
  3. **学分**：
     - 保留 v1 毕业最低总学分、推荐学分、互斥模块构成条（点击模块直接跳转「课程」视图并定位到该模块）、实践交叉统计与第二课堂独立卡片；如有原文自身冲突（如软件工程 `81.5` / `18.5`），并列呈现两处原值与对应物理页码。
  4. **说明**：
     - 按原方案编号展示目录锚点与正文章节：培养目标、毕业要求与指标点、主干学科与专业核心/特色课程、方向与修读规则、辅修要求、本研后续阶段说明，以及拓扑图原页外链提示。

### 4.2 自适应与 Compose 性能准则

- **单栏统一 `LazyColumn`**：取代 v1 `MajorCreditDetailView` 的整页 `Column.verticalScroll`，将头部、模块标题、组规则、课程行、实践行、正文块扁平化为同一 `LazyColumn`；所有 item 配置稳定可保存 `key = "$majorId|$tab|$groupId|$itemId"` 与 `contentType`，防止重组卡顿和跨学期重复 key 崩溃。
- **派生状态外置**：课程筛选、搜课匹配与学期分组在列表渲染外通过记忆化/后台派生完成，单条课程行只消费轻量展示对象。
- **自适应双栏阈值**：窄屏与大字号（如 360 dp / 1.5x 字号）保持单栏完整换行；宽屏（平板/展开折叠屏）左栏约 `260 dp`、右栏保证至少 `420 dp`（约 `720–840 dp` 且考虑字体缩放）才启用双栏，避免 `600 dp` 临界宽度挤压正文；旋转/窗口变更保留专业 ID、当前子视图与筛选状态。

---

## 5. 最小必要验证与文档同步

### 5.1 必跑校验（不触发 CAS，不做极端压测，不公开发布）

1. **离线生成与校验**：
   ```powershell
   python tools/curriculum/build_curriculum_assets.py --verify-only
   ```
   输出 139 个专业的 `complete / partial / summary_only`、`verified / needs_review` 统计、18 处错页修正确认、通识选修目录计数以及完整体积清单。
2. **模块边界与单元测试**：
   ```powershell
   .\gradlew.bat checkModuleBoundaries
   .\gradlew.bat :feature:curriculum:testDebugUnitTest :app:testDebugUnitTest
   ```
   `:feature:curriculum:testDebugUnitTest` 必须新增覆盖：
   - 全量 `schemaVersion = 2` 资产加载、共享字典引用完整性、`BigDecimal` 学分校验、`null` 显示「待核对」、全部 URL 限 `https://*.upc.edu.cn`；
   - 6 组试点回归断言（计科 `CST220311080` + 辅修 45、软工 `81.5/18.5` 冲突展示、资源勘查 `A–D` 方向与 `11.5` 学分、石工未来本研双方向与 `M` 阶段隔离、建筑学第 9/10 学期与 `S1–S4`、石油工程第 8 页修正）；
   - 懒加载与性能护栏：计数 `CurriculumAssetReader` 断言外层列表与跨年级搜专业读取 `details/` 与 `general_electives/` **0 次**，打开专业仅读目标分片，重复打开命中 LRU，快速切专业不串数据，详情读取失败保留摘要并可重试；
   - UI 交互测试：默认进入「课程」子视图、专业内代码/课名搜索、学期视图切换、点击「通识选修」查看年级参考目录、学分/说明视图可读。
3. **Debug 组装与 APK 体积核查**：
   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```
   实测 Debug APK 中 `assets/curriculum/` 全部文件数、原始字节与 ZIP 压缩字节（验证控制在预算内且 `.pdf == 0`）。

### 5.2 文档同步

实现完成后同步更新 `ARCHITECTURE.md`、`docs/PRIVACY.md`、`README.md`、`docs/README.md`、`docs/m5/README.md`、`feature/AGENTS.md`（同步 v2 详情分片、共享课程字典与通识选修快照归属，以及应用内完整查阅说明）。

## 2.2.1 学院归属复核

按官方 PDF 的学院目录、学院分册和本研一体方案复核随包的 247 个条目，其中 2024 级 81 个、2025 级 80 个、2026 级 86 个。复核范围包括两册本研一体汇编的 27 个条目和 2026 级特色班汇编中收录的 3 个条目。

| 年级和方案 | 确认归属 | 校方依据 |
| --- | --- | --- |
| 2024 级经管实验班本研一体班 | 经济管理学院 | [汇编 PDF 第 159 页](https://jwc.upc.edu.cn/_upload/article/files/ff/17/73a2ee624f89a6498e064cb5b76d/817f1c0e-c641-4d62-9999-f3cd541dc4cc.pdf#page=159) · [学院 2024 级导师选聘通知](https://sem.upc.edu.cn/_t1576/2024/0712/c13344a436125/page.psp) |
| 2024、2025 级人工智能类本研一体班 | 青岛软件学院、计算机科学与技术学院 | [2024 汇编 PDF 第 147 页](https://jwc.upc.edu.cn/_upload/article/files/ff/17/73a2ee624f89a6498e064cb5b76d/817f1c0e-c641-4d62-9999-f3cd541dc4cc.pdf#page=147) · [2025 汇编 PDF 第 182 页](https://jwc.upc.edu.cn/_upload/article/files/31/08/11bcdbe34c8eaeeec41f780245a1/4ac986bf-f5f4-42d6-9703-ddd7f698d7be.pdf#page=182) · [2024 级分流方案](https://computer.upc.edu.cn/_t1903/2026/0316/c21968a484787/page.htm) · [2025 级选拔指南](https://huicui.upc.edu.cn/2025/0710/c3861a466002/page.htm) |
| 2025 级碳中和拔尖班本研一体班 | 石油工程学院 | [汇编 PDF 第 37 页](https://jwc.upc.edu.cn/_upload/article/files/31/08/11bcdbe34c8eaeeec41f780245a1/4ac986bf-f5f4-42d6-9703-ddd7f698d7be.pdf#page=37) · [学院 2025 级培养方案解读](https://pe.upc.edu.cn/2025/1013/c21843a473224/page.htm) |

同册的「碳中和未来班本研一体化」依托动力工程及工程热物理、电气工程等学科，归石大山能新能源学院。 [2025 汇编 PDF 第 140 页](https://jwc.upc.edu.cn/_upload/article/files/31/08/11bcdbe34c8eaeeec41f780245a1/4ac986bf-f5f4-42d6-9703-ddd7f698d7be.pdf#page=140) · [新能源学院选拔方案](https://ne.upc.edu.cn/2025/0915/c14962a471010/page.htm)

生成器以汇编来源和 PDF 起始页定位本研一体方案，核对标题后写入已确认的学院。学院归属变化时，沿用已发布的方案 ID、原文页码和课程数据。以前保存的目标通过年级和稳定的方案 ID 找回当前所属学院。 [Issue #60](https://github.com/dlam12138/UPCPocket/issues/60)

## 2023 级贡献版导入

2023 级的普通本科数据以贡献者提供的 752 页版为准，包含目录所列 14 个学院的 69 个方案条目。该版在正文重新从第 1 页编号，专业目录中的印刷页码加 28 为源文件物理页码。地学院公开的 754 页修订版存在课程编码和页码差异，年级页提供独立的官网对照入口。 [地学院培养方案栏目](https://geori.upc.edu.cn/11325/list.htm)

通识选修使用同一版的目录。原表的「国际交流与全球视野」只有模块标题，应用显示该模块的原表未列课程。本研一体班另册不属于此次普通本科导入。

2023 级学分汇总里的必修和选修学分是整个方案的要求。课程组仅展示属于本组的学分要求。汇总项目合计与毕业总学分存在明确冲突时，进度保留已修学分，要求和还需学分显示待核对。随包明细中尚未核对的选修说明与方向要求也会在「说明」页提示。持有同版原件后可重建，导入会按原页保留合并单元格里的「选修说明」，并校验这些说明是否完整写入明细。

贡献版的两项选修总学分以地学院 754 页版和材料学院 756 页版的「选修说明」交叉核对。电子信息工程的选修总量为 30 学分，其中本专业选修最低 20 学分，必修 142.5 学分与选修总量合计 172.5 学分。软件工程的选修总量为 32.5 学分，其中本专业选修最低 22.5 学分，必修 127.5 学分与选修总量合计 160 学分。两处校正仅用于 752 页贡献版对应专业的选修总量，课程和修读要求的原件仍为 752 页版。以下链接使用各 PDF 的文件页码。 [电子信息工程 · 地学院第 488 页](https://geori.upc.edu.cn/_upload/article/files/a8/88/d8e146c74a7b9439163b389101bc/3503096a-78b6-444e-870c-8c7d310f4195.pdf#page=488) · [电子信息工程 · 材料学院第 490 页](https://mse.upc.edu.cn/_upload/article/files/b1/78/d7239d214ecfb25b32470f0d747c/6a0e8d23-8384-41fb-a424-77f4d5ac7ce1.pdf#page=490) · [软件工程 · 地学院第 559 页](https://geori.upc.edu.cn/_upload/article/files/a8/88/d8e146c74a7b9439163b389101bc/3503096a-78b6-444e-870c-8c7d310f4195.pdf#page=559) · [软件工程 · 材料学院第 561 页](https://mse.upc.edu.cn/_upload/article/files/b1/78/d7239d214ecfb25b32470f0d747c/6a0e8d23-8384-41fb-a424-77f4d5ac7ce1.pdf#page=561)

部分学科基础课的课码与初次导入的修读性质不一致，进度暂将这些课程列入待核对，修读性质仍以同版原件为准。

本机持有已核对的 752 页版时，可用 `python -B tools/curriculum/build_curriculum_assets.py --add-2023 <源文件>` 增量生成。全量重建需要将这份原件以 `2023_contributed.pdf` 放入 `.local/curriculum-pdfs/`。生成器核对 PDF 指纹，复用现有资产格式和课程字典。公开检出可用 `--verify-only --skip-pdf-check` 校验随包资产。Git 与安装包只收录生成的结构化数据。
