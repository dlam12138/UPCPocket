# 校园通讯录教师名录与公开培养方案解析设计计划（2026-12-02）

本文件记录基于 2026-12-02 公开来源调研（`researcher`）与架构规划（`planner`），并经用户确认 5 项产品决策后的定稿实施计划。两项功能均**纯离线/公开信息只读、免登录、零个人敏感联系方式打包**，不触及学校 CAS 登录。

---

## 1. 已确认范围与决策边界

| 编号 | 决策项 | 已确认结论 |
| --- | --- | --- |
| 1 | 校园通讯录教师信息范围 | **方案 A**：仅收录「学院教师名录 + 学院/学校官网教师主页外链」，**不内置个人手机号、办公电话或私人邮箱**；点击直达校方官方主页查看联系方式 |
| 2 | 独立隐私撤除渠道 | **暂缓**：因方案 1A 不打包个人联系方式，普通资料纠错沿用既有反馈入口 |
| 3 | 培养方案模块位置 | **方案 A**：新建独立免登录离线插件模块 **`:feature:curriculum`**（路由 `curriculum.home`，服务页「学习与空间」下展示「公开培养方案」），与需登录的 `:feature:jwxt` 彻底解耦 |
| 4 | 培养方案首期覆盖范围 | **方案 A**：覆盖 **2025 级全校普通本科培养方案汇编 PDF + 2026 级已公开可核验学院分册（地院、石工、机电、计院等）**；首期聚焦「核验后的专业学分汇总 + 方向/实践/第二课堂规则 + 直达官方 PDF 对应页」，逐门课程明细表与 2021–2024 级留待后续阶段 |
| 5 | Web / iOS PWA 同步 | **暂缓**：本轮仅实现 Android 端，不改 `web/` 静态站点 |

### 隐私、合规与数据铁律

1. **严禁打包个人联系方式**：教师名录 JSON、测试夹具、脚本输出与文档中严禁出现教师手机号、座机号、个人邮箱、微信号/QQ 号等联系信息。
2. **严禁绕过校方访问控制**：教务处部分正文页在校外返回校内 IP 限制提示时，直接跳过并如实标注覆盖状态，不得尝试绕过认证、代理或爬取需登录内容。
3. **官方域名白名单**：两项功能内嵌的所有外链仅允许 `https://*.upc.edu.cn/...`（含 `upc.edu.cn` 主域及各二级学院/职能部门子域），并在运行时打开前做 `https` 与域名校验。
4. **诚实表达与零伪造**：无法提取或未核验的学分字段必须保持 `null` 并展示为「待核对」，禁止填 `0` 冒充已确认；未收录学院如实提供官方师资/教务栏目直达入口。
5. **工具链对齐**：当前 `main` 主线已升级至 AGP `9.5.3` / Kotlin `2.3.10` / `compileSdk = 36` / `minSdk = 31`（参见 `gradle/libs.versions.toml` 与 `feature/directory/build.gradle.kts`），新模块严格对齐现有 sibling 模块配置，不迁移 Hilt、Navigation 3 或 Glance。

---

## 2. 功能一：校园通讯录扩展「教师名录」（`:feature:directory`）

### 2.1 现有基线与公开数据源

- **现有基线**：`feature/directory/src/main/assets/campus_directory.json` 含 39 个单位（含 21 个学院）、124 个办事窗口（2026-12-10 补充后勤、图书馆、校医院及心理咨询电话后；原 36 个单位、111 个窗口，原文件 84,852 B，Release APK 压缩后 11,612 B）。新增窗口沿用既有单位/窗口模型，不改变原有行为。
- **公开来源核实**：
  - 学校概况载明全校专任教师 1,734 人（`https://www.upc.edu.cn/xygk/xxjj.htm`），全校教学科研单位入口为 `https://www.upc.edu.cn/jxkydw.htm`。`faculty.upc.edu.cn` 不可访问，无全校统一教师公开 API，需按学院 CMS 师资公开栏目分院采集。
  - 已核对首批 6 个学院公开名录（去重后主页链接数）：
    - 石油工程学院：180（静态 JS 列表 `https://pe.upc.edu.cn/jsml_20276/list.htm`）
    - 地球科学与技术学院：202（`https://geori.upc.edu.cn/10927/list.htm`）
    - 化学化工学院：188（`https://cce.upc.edu.cn/2568/list.htm`、`https://cce.upc.edu.cn/yjsds/list.htm`）
    - 机电工程学院：153（`https://cmee.upc.edu.cn/21238/list.htm`）
    - 青岛软件学院、计算机科学与技术学院：98（`https://computer.upc.edu.cn/jsml/list.psp`、`https://computer.upc.edu.cn/6306/list.htm`）
    - 理学院：专家学者 15 + 基础数学系 32 + 基础物理系 21（`https://sci.upc.edu.cn/6762/list.htm` 等）
  - 实施时可补充采集其余可公开稳定访问的学院师资列表；暂无法稳定采集或无公开独立列表的学院，在 `index.json` 中登记 `coverageStatus = "link_only"` 及该院官方师资栏目 URL，确保全校学院均有明确落点。

### 2.2 分片资产结构与离线生成脚本

- **资产位置**：
  - `feature/directory/src/main/assets/faculty/index.json`
  - `feature/directory/src/main/assets/faculty/<collegeId>.json`
- **体积预算**：`assets/faculty/` 整体在 APK 中压缩后 **≤ 512 KiB**。
- **`index.json` 字段**：
  ```json
  {
    "schemaVersion": 1,
    "dataVersion": "2026-12-02",
    "checkedOn": "2026-12-02",
    "sourceNote": "整理自中国石油大学（华东）各学院官网公开师资名录，不含个人联系方式",
    "totalCount": 889,
    "colleges": [
      {
        "collegeId": "pe",
        "collegeName": "石油工程学院",
        "shortName": "石工院",
        "directoryUnitId": "可选，映射 campus_directory.json 对应学院 ID",
        "officialRosterUrl": "https://pe.upc.edu.cn/jsml_20276/list.htm",
        "shardFile": "pe.json",
        "count": 180,
        "coverageStatus": "indexed"
      }
    ]
  }
  ```
- **学院分片 `<collegeId>.json` 单条教师字段（白名单，严禁扩增联系字段）**：
  ```json
  {
    "collegeId": "pe",
    "checkedOn": "2026-12-02",
    "rosterSourceUrl": "https://pe.upc.edu.cn/jsml_20276/list.htm",
    "faculty": [
      {
        "facultyId": "pe-001",
        "name": "示例姓名",
        "department": "油气田开发工程系",
        "title": "教授",
        "pinyin": "shilixingming",
        "initials": "slxm",
        "officialProfileUrl": "https://pe.upc.edu.cn/..."
      }
    ]
  }
  ```
  - `department`、`title`、`officialProfileUrl` 均允许 `null`；当 `officialProfileUrl == null` 时退回使用学院 `officialRosterUrl` 并在按钮文案上注明「学院师资页」。
  - `facultyId` 采用稳定确定性生成规则（如 `<collegeId>-<shortSha1(name|department|officialProfileUrl)>`），避免重跑乱序。
- **离线采集与校验脚本**（`tools/faculty/`）：
  - 只读抓取各学院公开页面，输出格式化、确定性排序的分片 JSON。
  - **内置强制合规校验**：
    1. 检查输出 JSON 键名严格在白名单内，拒绝 `phone`、`mobile`、`tel`、`email`、`office`、`qq`、`wechat` 等字段。
    2. 对输出 JSON 全文扫描大陆手机号正则 `(?<!\d)1[3-9]\d{9}(?!\d)` 与邮箱正则 `[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}`，命中即失败。
    3. 所有 `officialProfileUrl` / `officialRosterUrl` / `rosterSourceUrl` 必须为 `https://` 且 host 属于 `upc.edu.cn` 或 `*.upc.edu.cn`。

### 2.3 运行时加载、检索与自适应 UI

- **懒加载与性能（遵循 `jetpack-compose-performance`）**：
  - 仅在用户切换到「教师名录」或发起跨栏搜索时在 `Dispatchers.IO` 加载 `faculty/index.json` 并按需读取分片（缓存于内存）；停留在「办公单位」页签时**零教师资产 I/O**。
  - 搜索在后台线程执行，使用最新 query 取消/覆盖策略避免乱序回写；支持姓名、全拼、首字母、学院名、系所名匹配；**精确姓名匹配优先，其次前缀匹配，再模糊匹配**；同名教师在列表中并列显示学院与系所。目标：本地搜索 P95 ≤ 150 ms。
- **路由与入口**：
  - 复用 `DirectoryPlugin.ROUTE`（`directory.home`），不新增重复服务入口；将 `DirectoryPlugin` 的 `subtitle` 更新为「查询学院部门、办公方式与教师官方名录」，`keywords` 补充「教师 师资 老师 导师 主页 教研室」。
- **页面布局（遵循 `adaptive`）**：
  - 顶部保留搜索框，下方设「办公单位 / 教师名录」两段切换（默认「办公单位」）。
  - 教师名录页提供学院筛选（窄屏/大字号下用下拉选择器或横向可滚动筛选，保证不截断标签）+ 教师列表（`LazyColumn` 稳定 `key = facultyId`）。
  - 宽屏（如平板/横屏展开态）使用左侧学院列表 + 右侧教师结果双栏，窄屏及大字号使用单栏。
  - 列表项展示：姓名、职称标签（有则显示）、学院 · 系所、右侧操作按钮「官方主页」（点击经外部浏览器安全打开，校验 `https` + `upc.edu.cn` 域）。
  - 明确区分四种状态：
    1. 加载中；
    2. 所选学院为 `link_only`（提示「暂未收录该院详细名录」并提供「打开学院官方师资页」按钮）；
    3. 分片读取或解析失败（提供重试按钮）；
    4. 已确认无匹配结果（展示清空筛选/关键词提示）。
  - 页面内给出简明说明：「名录整理自各学院官网公开页面，个人联系方式请点击进入官方主页查看。」

---

## 3. 功能二：公开培养方案解析模块（`:feature:curriculum`）

### 3.1 模块边界与宿主集成

- **新建模块**：`:feature:curriculum`，路径 `feature/curriculum/`，namespace `com.upcpocket.app.feature.curriculum`。
- **模块依赖边界**：
  - 内部依赖**仅限** `:core:designsystem`、`:core:plugin-api`、`:core:plugin-ui`。
  - **严禁依赖** `:core:account`、`:core:account-api`、`:core:upc-auth`、`:app` 或任何其他 `:feature:*`。
  - 第三方依赖对齐 `feature/directory/build.gradle.kts`（Compose BOM、Material3、Material Icons Extended、Activity Compose、Coroutines、Kotlinx Serialization JSON；单测加 JUnit / Coroutines Test）。
- **插件契约与入口**：
  - `CurriculumPlugin(context: Context) : Plugin, PluginUiContributor`
  - `PluginId.parse("curriculum")`，路由 `CurriculumPlugin.ROUTE = PluginRouteId.parse("curriculum.home")`。
  - 注册 `PluginEntry`：
    - `entryId = UiEntryId.parse("curriculum.home")`
    - `surface = UiSurface.SERVICE_DIRECTORY`
    - `category = UiCategory.STUDY`
    - `icon = UiIcon.LIBRARY`（复用现有 `UiIcon`，不改 `:core:plugin-ui` 契约）
    - `title = "公开培养方案"`
    - `subtitle = "按年级、学院、专业查看学分要求"`
    - `keywords = "培养方案 学分 毕业要求 专业 学院 年级 通识 实践 第二课堂 教学计划"`
  - 与 `:feature:jwxt` 彻底解耦：免登录离线可用，关闭/移除 `:feature:jwxt` 时完全正常；支持按宿主既有能力固定到首页。
- **宿主接线**：
  - `settings.gradle.kts` 添加 `":feature:curriculum"`；
  - `app/build.gradle.kts` 添加 `implementation(project(":feature:curriculum"))`；
  - `app/src/main/java/com/upcpocket/app/core/AppGraph.kt` 注册 `CurriculumPlugin(appContext)`。

### 3.2 首期公开 PDF 来源与离线解析流水线（`tools/curriculum/`）

- **首期目标公开 PDF（决策 4A）**：
  1. **2025 级全校普通本科培养方案汇编**（825 页 / 23.61 MB）：
     - 页面：`https://computer.upc.edu.cn/2026/0518/c22616a490839/page.htm`
     - PDF：`https://computer.upc.edu.cn/_upload/article/files/b5/2c/2d8784ba40d6a948e35f063b138d/565ca777-037a-4fe1-b4b9-4d7266b46fa4.pdf`
     - 可辅以信息院公开单专业 PDF（`https://cie.upc.edu.cn/rcpy/bksjy.htm`）做交叉校验；2025 本研一体班汇总（207 页 / 3.65 MB，`https://jwc.upc.edu.cn/2026/0512/c22474a490327/page.htm`）若可公开直链下载且通过校验可并入 2025 级。
  2. **2026 级已公开可核验学院分册**：
     - 地球科学与技术学院：`https://geori.upc.edu.cn/11325/list.htm`（分册 PDF `df992048-e7fa-4f98-a057-f75bd3682af1.pdf` + 2026 通识教育说明 PDF）
     - 石油工程学院：`https://pe.upc.edu.cn/2016/0321/c20420a395827/page.htm`（分册 PDF `9d895db7-29eb-450d-ab9a-2bdc920a902d.pdf`）
     - 机电工程学院：`https://cmee.upc.edu.cn/2026/0928/c21305a501393/page.htm`
     - 青岛软件学院、计算机科学与技术学院：`https://computer.upc.edu.cn/2026/1027/c22616a504436/page.htm`
     - 如实施时发现其他学院官网可公开下载 2026 级分册 PDF 且通过自动化核验，可一并纳入并在 `index.json` 的 `coverageNote` 如实标注已覆盖学院清单；遇教务处校内 IP 限制页面直接跳过。
  - **严禁将大体积原始 PDF 提交进 Git 仓库**；原始 PDF 仅在离线解析时临时下载至未跟踪目录（如 `.local/`），仓库仅提交 `tools/curriculum/` 解析脚本与精简核验后的分片 JSON 资产。

- **解析工程铁律（针对前期实测已暴露的 6 类陷阱）**：
  1. **定点小数运算**：所有学分数值在 Python 中使用 `decimal.Decimal`，在 JSON 中以规范化十进制字符串存储（如 `"166"`、`"36.5"`、`"45.25"`），在 Kotlin 中使用 `java.math.BigDecimal` 校验与计算；严禁 `Float`/`Double`，完整保留 `0.25` 精度。
  2. **互斥累加学分与跨类别统计严格隔离**：
     - `additiveModules`：互斥计入毕业最低总学分的模块（如通识必修、通识选修、大类基础、专业必修、专业选修、跨学科等）。
     - 离线构建时必须逐专业核验：`sum(additiveModules.minCredits) == graduationMinCredits`。对所有能精确闭合的专业标记 `verificationStatus = "verified"`；若原表存在跨行缺省、分流差异或未闭合情况，**严禁私自改数字凑平**，必须如实标 `verificationStatus = "needs_review"` 并附 `verificationNote` 说明差异原因。
     - `nonAdditiveStats`：实践教学、集中实践、创新创业等跨模块统计项独立存储，显式标记 `includedInTotal = false`，**绝不加到总学分上**（例如地院 2026 资源勘查工程总学分 `166`，其中实践教学 `45.25`、集中实践 `34.5` 均不另计入）。
  3. **第二课堂独立建模**：单独存储 `secondClassroom`（`minCredits`、`includedInTotal`、`ruleText`），准确区分 2025 级（总表留空、续表说明 ≥ 5 学分）与 2026 级（明确 5 学分不计入 166 毕业总学分）。
  4. **最低要求学分与推荐排课学分分离**：如专业选修最低 `11.5` vs 推荐 `12`（总计 `166` vs `166.5`），分别存入 `minCredits` / `graduationMinCredits` 与可选 `recommendedCredits` / `recommendedTotalCredits`。
  5. **多方向 / 多培养类型 / 本研一体支持**：允许同专业下存多个培养方案变体（`programType`，如「普通本科」「未来本研」「本研一体」「拔尖班」等）或 `tracks`（方向说明与差异学分）。遇到石工 2026 PDF 第 56 页（印刷页 52）这类单表并列 2 方向 × 本/硕/博三阶段的表格，提取本科阶段学分并保留方向与阶段原文备注，防止把硕博阶段学分误并入本科。
  6. **PDF 物理页码与印刷页码分离 + 防符号错读**：
     - 同时记录 1-based 物理 `pdfPage`（用于生成 `<officialUrl>#page=<pdfPage>`）与可选 `printedPage`（用于界面标注「原文印刷页第 X 页 / PDF 第 Y 页」）。
     - 以 PyMuPDF (`fitz`) 字符/块坐标提取为主、pdfplumber 表格线辅助校验，避免默认 pdfplumber 将 `516+30周` 错读为 `516130周` 的符号识别错误。
     - 无法确认的单元格必须输出 `null`，禁止输出 `"0"`。

### 3.3 分片资产设计

- **资产位置**：
  - `feature/curriculum/src/main/assets/curriculum/index.json`
  - `feature/curriculum/src/main/assets/curriculum/<cohort>/<collegeId>.json`
- **体积预算**：`assets/curriculum/` 整体在 APK 中压缩后 **≤ 1 MiB**。
- **`index.json` 结构**：
  ```json
  {
    "schemaVersion": 1,
    "dataVersion": "2026-12-02",
    "checkedOn": "2026-12-02",
    "disclaimer": "以教务处最新公开文本及本人教务系统执行计划为准",
    "sources": [
      {
        "sourceId": "upc-2025-all",
        "cohort": "2025",
        "title": "中国石油大学（华东）2025级本科专业培养方案汇编",
        "officialUrl": "https://computer.upc.edu.cn/_upload/article/files/b5/2c/2d8784ba40d6a948e35f063b138d/565ca777-037a-4fe1-b4b9-4d7266b46fa4.pdf",
        "sourcePageUrl": "https://computer.upc.edu.cn/2026/0518/c22616a490839/page.htm",
        "pdfSha256": "...",
        "pageCount": 825,
        "checkedOn": "2026-12-02"
      }
    ],
    "cohorts": [
      {
        "cohort": "2026",
        "label": "2026 级",
        "coverageType": "partial_colleges",
        "coverageNote": "已收录公开发布分册的学院，其余学院待官网公开后补充",
        "colleges": [
          {
            "collegeId": "geori",
            "collegeName": "地球科学与技术学院",
            "shardFile": "2026/geori.json",
            "majorCount": 6
          }
        ]
      }
    ]
  }
  ```
- **学院分片 `<cohort>/<collegeId>.json` 专业条目核心字段**：
  ```json
  {
    "cohort": "2026",
    "collegeId": "geori",
    "collegeName": "地球科学与技术学院",
    "majors": [
      {
        "majorId": "2026-geori-081403K-regular",
        "majorCode": "081403K",
        "majorName": "资源勘查工程",
        "programType": "普通本科",
        "degreeType": "工学学士",
        "studyYears": "4年",
        "graduationMinCredits": "166",
        "recommendedTotalCredits": "166.5",
        "verificationStatus": "verified",
        "verificationNote": null,
        "additiveModules": [
          {
            "name": "通识教育必修",
            "minCredits": "45",
            "recommendedCredits": null,
            "note": null
          }
        ],
        "nonAdditiveStats": [
          {
            "name": "实践教学（跨模块统计）",
            "credits": "45.25",
            "includedInTotal": false,
            "note": "含实验、实习与课程设计，已计入上方各模块，不另累加"
          }
        ],
        "secondClassroom": {
          "minCredits": "5",
          "includedInTotal": false,
          "ruleText": "须修满 5 学分，不计入 166 毕业总学分"
        },
        "trackRules": [],
        "sourceId": "geori-2026",
        "pdfPage": 12,
        "printedPage": 8,
        "notes": []
      }
    ]
  }
  ```

### 3.4 4 级浏览体验与自适应 UI

- **4 级路径**：**入学年级 → 学院 → 专业（含培养类型/方向）→ 学分详情**，同时顶部支持跨年级/跨学院搜索（按专业名、专业代码、学院名、培养类型快速直达详情）。
- **列表与筛选层**：
  - 年级切换清晰展示覆盖说明（例如 2025 级标注「全校汇编」、2026 级标注「已公开学院分册」及已收录学院数）。
  - 筛选标签严格遵循 `adaptive` 规范：窄屏/大字号下使用下拉选择或 `FlowRow` 折行，禁止截断文字（避免出现类似「2026-...」截断）。
  - 宽屏采用左侧年级/学院/专业导航 + 右侧学分详情双栏；窄屏与大字号采用逐级钻取单栏，返回栈语义清晰。
- **专业学分详情页**：
  1. **总览卡片**：专业名、专业代码、年级、学院、培养类型、学制/学位、大号呈现 **毕业最低总学分**（如有推荐总学分并列标注）；若 `verificationStatus == "needs_review"`，以醒目提示条说明「部分细分待核对，请对照下方官方 PDF 原文」。
  2. **学分构成区（互斥累加）**：仅对 `additiveModules` 展示比例条与明细列表；空学分项一律展示「待核对」；底部展示模块合计值与毕业最低总学分对照。
  3. **实践学分与第二课堂独立卡片**：
     - 展示 `nonAdditiveStats`，明确标注「跨模块统计，不另计入总学分」；
     - 展示 `secondClassroom`，明确标注是否计入总学分及最低要求与原文说明；
     - 如有分流/方向规则（`trackRules`）或备注（`notes`），完整呈现原文要点。
  4. **原文跳转与免责提示**：
     - 提供「打开官方 PDF（PDF 第 X 页）」按钮（附注印刷页码），打开 `<officialUrl>#page=<pdfPage>`（做 `https` + `upc.edu.cn` 域校验；并附一句小字提示部分浏览器需手动跳至对应页码）；
     - 页面底部统一展示免责说明：**「以教务处最新公开文本及本人教务系统执行计划为准」**。

---

## 4. 实施阶段与文档同步清单

### 4.1 推荐实施顺序

1. **离线数据管线与资产构建**：
   - 先实现 `tools/faculty/` 采集、去重、拼音生成与隐私合规校验脚本，生成 `feature/directory/src/main/assets/faculty/` 分片 JSON 并确认压缩体积 ≤ 512 KiB。
   - 再实现 `tools/curriculum/` 解析、定点小数学分闭合校验、审校报告生成脚本，产出 `feature/curriculum/src/main/assets/curriculum/` 分片 JSON 并确认压缩体积 ≤ 1 MiB；人工复核脚本标记的 `needs_review` 异常专业，修正解析规则后再锁定资产。
2. **`:feature:directory` 教师名录改造**：
   - 新增分片数据加载器、懒加载仓库与后台检索逻辑；
   - 改造 `DirectoryScreen` 增加「办公单位 / 教师名录」切换、学院筛选、安全外链与自适应排版；
   - 更新 `DirectoryPlugin` 副标题与搜索关键词。
3. **`:feature:curriculum` 独立模块实现与宿主接线**：
   - 新建 `:feature:curriculum` Gradle 模块、数据模型（`BigDecimal` 解析）、分片仓库、4 级浏览/搜索与学分详情 UI、`CurriculumPlugin`；
   - 接入 `settings.gradle.kts`、`app/build.gradle.kts` 与 `AppGraph.kt`。
4. **验证与文档同步**：
   - 补齐两模块定向单测与边界/构建检查；
   - 同步更新仓库文档后推送 `origin/main`。

### 4.2 文档同步清单

实现完成后需同步以下文档：
- `ARCHITECTURE.md`：新增 `:feature:curriculum` 模块职责、依赖边界与两类新离线分片资产归属。
- `API.md`：核对插件入口/路由表（新增 `curriculum.home`，确认无 `:core:*` 契约破坏）。
- `docs/PRIVACY.md`：补充说明教师名录仅含官方公开姓名/院系/职称/主页外链（不含个人手机/邮箱）；公开培养方案为离线打包的校方公开培养方案汇总与 PDF 外链、免登录零上报。
- `docs/m5/README.md`：同步服务页「学习与空间」新增「公开培养方案」入口及「校园通讯录」能力扩展。
- `README.md` 与 `docs/README.md`、`feature/AGENTS.md`：同步当前功能范围与模块列表。

---

## 5. 最小必要验证清单

本轮**不触发学校 CAS 登录**，**不做极端状态压测/穷举设备矩阵**，**不发布 GitHub Release**；完成以下必要验证即可交付：

1. **架构边界检查**：
   ```powershell
   .\gradlew.bat checkModuleBoundaries
   ```
2. **定向单元测试**：
   ```powershell
   .\gradlew.bat :feature:directory:testDebugUnitTest :feature:curriculum:testDebugUnitTest :app:testDebugUnitTest
   ```
   单元测试须覆盖：
   - **`:feature:directory`**：`faculty/index.json` 与全部分片加载测试；合规守卫测试（扫描全部资产 JSON 不含大陆手机号、不含 `@` 邮箱、所有 URL 严格为 `https://*.upc.edu.cn`）；姓名/全拼/首字母/学院检索与同名区分排序；`link_only` 学院与分片失败降级状态。
   - **`:feature:curriculum`**：`curriculum/index.json` 与全部分片加载测试；`BigDecimal` 学分守恒测试（所有 `verified` 条目 `sum(additiveModules.minCredits) == graduationMinCredits`，且未将 `nonAdditiveStats` 或 `secondClassroom(includedInTotal=false)` 混入总学分）；`pdfPage >= 1` 与官方 `upc.edu.cn` 域名校验；空值渲染为「待核对」而非 `"0"`；年级/学院/专业筛选与跨年级搜索。
3. **Debug 组装与体积检查**：
   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```
   核查生成的 Debug APK 中 `assets/faculty/` 压缩增量 ≤ 512 KiB、`assets/curriculum/` 压缩增量 ≤ 1 MiB，确认无大体积 PDF 被打进 APK。
4. **未验证与后续项记录**：
   - 如本轮未构建签名 Release APK，在交付中明确说明仅完成 Debug 构建与单测，待用户确认后再按需构建预览 Release APK。
   - 明确记录本轮 2025/2026 级各自覆盖的学院/专业总数、`verified` 与 `needs_review` 数量，以及未公开学院清单。
