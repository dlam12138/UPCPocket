# UPC 本科教务系统只读协议研究

记录于 2026-12-01。目标为中国石油大学（华东）的 `jwxt.upc.edu.cn`。本机验证到教务入口、登录前回跳和 CAS 密码表单。指定的本机凭据文件未找到，本人登录、登录后菜单和业务查询待验。仓库已有的移动课表、成绩和空闲教室属于 `app.upc.edu.cn`，其验证记录见第 5 节。

| 证据状态 | 本轮范围 |
| --- | --- |
| 已实测确认 | Windows 本机对教务、CAS 官方入口做匿名 HTTPS GET。记录 HTTP 状态、脚本导航、表单字段名和匿名 Cookie 属性 |
| 未开放或受限 | 匿名学生框架跳转到 CAS。当前账号能看到哪些菜单、是否受院部、培养层次或办理时段限制，待本人会话核对 |
| 需校内网或待确认 | 当前网络可以到达匿名入口。登录后的网络要求、认证结果、真实回调、菜单和逐项查询待确认。学校公开资料提供校外 WebVPN 路径 |
| 校方公开资料 | 教务处现行公告、校历及历史学生手册。用来确认功能名称、菜单文字和业务口径 |
| 第三方对照 | 两个开源强智客户端的固定版本。用来确定需验证的协议差异 |

请求使用独立内存会话和正常证书校验，逐跳检查学校主机和路径。本轮学校协议请求均为 GET，形成的记录仅保留路径、字段名、状态和属性。 [研究方法](校园系统探索方法.md) · [校方 WebVPN 说明](https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp)

## 1. 认证入口和会话

教务处首页的「教务系统」链接为 `https://jwxt.upc.edu.cn/sso.jsp`。UPC Pocket 已登记的浏览器入口是 `https://jwxt.upc.edu.cn/jsxsd/framework/xsMainV.htmlx`。2026-11-19 曾记录公开网络访问学生页超时。2026-12-01 本机直连取得以下匿名响应。 [教务处首页](https://jwc.upc.edu.cn/) · [仓库官方入口](../upc/官方入口.md#209-校园官方网页) · [入口目录](../upc/official-entrypoints.json)

| HTTPS 请求 | 实测状态 | 响应与下一步 |
| --- | --- | --- |
| `GET jwxt.upc.edu.cn/` | 200，HTML | 强智原生登录表单指向 `POST /Logon.do`，字段为 `userAccount`、`userPassword` 和隐藏字段 `encoded`。页面同时引用 `/sso.jsp` |
| `GET jwxt.upc.edu.cn/sso.jsp` | 200，HTML | 脚本通过 `location.href` 导航到 `https://cas.upc.edu.cn/cas/login`。查询键为 `service`，解码目标的方案、主机和路径为 `http`、`jwxt.upc.edu.cn`、`/sso.jsp` |
| `GET jwxt.upc.edu.cn/jsxsd/framework/xsMainV.htmlx` | 200，HTML | 同一脚本导航机制。解码后的 `service` 为 `http`、`jwxt.upc.edu.cn`、`/jsxsd/framework/xsMainV.htmlx`。匿名响应只有登录导航，没有学生菜单 |
| `GET cas.upc.edu.cn/cas/login` | 200，HTML | 直接访问出现密码表单。分别带上前两条导航提供的原始 `service` 后，仍返回 200 和密码表单，响应未带 `Location`，表单 action 保留原 `service` |

CAS 密码表单声明的方法为 `POST`，action 为同一 HTTPS `/cas/login`。输入字段名为 `username`、`password`、`type`、`execution`、`_eventId` 和 `submit`。两条带 `service` 的初始页面未观察到活动验证码配置或可见二次验证输入。提交后的挑战、拒绝特征、CAS 票据和最终回调均待验。强智原生入口只确认表单存在。旧版学生指南提到原生验证码，当前账号是否仍需该验证待验。 [校方课表指南](https://io.upc.edu.cn/2021/1111/c18610a353572/pagem.htm)

### 传输和 Cookie

`/sso.jsp` 与学生框架的 HTTPS 响应均声明有效期大于零的 `Strict-Transport-Security`，两页内的 `service` 字面方案仍为 HTTP。遵循 HSTS 的浏览器会在发起对已知 HSTS 主机的 HTTP 导航前升级为 HTTPS。需在正常登录中分别核对 CAS 实际返回的位置和浏览器实际发出的 HTTPS 请求。仓库的 CAS 回调校验要求 HTTPS 并匹配固定主机和路径。 [RFC 6797 §8.3](https://www.rfc-editor.org/rfc/rfc6797.html#section-8.3) · [UpcCasLogin](../../core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcCasLogin.kt)

| 发出响应的路径 | 匿名 Cookie 的主机与 Path | 观察到的属性 |
| --- | --- | --- |
| 教务首页 `/` | `jwxt.upc.edu.cn`、`/` | host-only。两条中一条声明 `HttpOnly`，均未声明 `Secure` |
| 教务 SSO `/sso.jsp` | `jwxt.upc.edu.cn`、`/` | host-only。两条中一条声明 `HttpOnly` |
| 学生框架 | `jwxt.upc.edu.cn`、`/` 和 `/jsxsd` | host-only。`/jsxsd` 条目声明 `HttpOnly` |
| CAS `/cas/login`（两种 `service`） | `cas.upc.edu.cn`、`/` | host-only，声明 `HttpOnly` |

SSO、学生框架及两种带 `service` 的 CAS 响应中，观察到的条目均未显式声明 `Secure`、`SameSite` 或到期时间。上述作用域来自匿名请求。登录后 Cookie 是否轮换、哪些条目对业务必需、保活机制、服务器超时和失效响应均待验。匿名框架可通过 `200` 携带跳向 CAS 的脚本来识别。自然过期需要正常会话中的对应证据。

### 当前验证条件

本机两域名均可解析，以上 HTTPS 请求收到响应，未出现校园网拦截页。校方旧版课表和成绩指南曾提示校外先进入学校 VPN。信息化部门当前说明中的 WebVPN 使用企业微信动态验证码。本轮 WebVPN、校内网络差异及登录后权限未测，仍以校方正常浏览器路径为准。 [课表指南](https://io.upc.edu.cn/2021/1111/c18610a353572/pagem.htm) · [成绩指南](https://cie.upc.edu.cn/info/1101/1882.htm) · [WebVPN 说明](https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp)

## 2. 学生导航和逐模块证据

当前实测路径止于 `/jsxsd/framework/xsMainV.htmlx` 的登录导航。教务处 2019 年上线公告和学生手册列出学期理论课表、培养方案、学习完成情况、课程成绩、班级课表、学生评价、学籍卡片、学生选课中心、补考报名和缓考申请等快捷功能。2026 年公告另提供若干菜单层级。完整菜单树、关联脚本请求、子页面 URL 和每个账号的可见性需通过本人会话确认。 [上线公告](https://jwc.upc.edu.cn/2019/0401/c475a202426/page.htm) · [历史学生手册](https://jwc.upc.edu.cn/_upload/article/files/a3/4f/1fd3b4254c7c9016699179e584e1/8e8e16ee-7a26-4455-82bd-7f27f8382b73.docx)

| 模块 | 校方已公开的业务或菜单 | `jwxt` 登录后需确认的协议 |
| --- | --- | --- |
| 课表 | 学期理论课表可选学期。2026–2027-1 选课公告说明待抽签课程在处理完成前可能未进入课表，实验排课另有「数字石大 → 教学应用 → 实验教学管理系统 → 我的排课」。 [课表指南](https://io.upc.edu.cn/2021/1111/c18610a353572/pagem.htm) · [2026 年选课通知](https://jwc.upc.edu.cn/2026/0710/c18519a496932/page.htm) | 学期选项、当前学期、整学期与周视图的真实请求及表头。核对单双周、多段周次、非连续节次、教学周日期边界、实验课覆盖和停调课信息 |
| 成绩 | 「课程成绩查询」支持按开课学期查询。教务处公开本科百分制、五级和二级记分及学分绩口径。 [成绩指南](https://cie.upc.edu.cn/info/1101/1882.htm) · [成绩计算说明](https://jwc.upc.edu.cn/2023/1219/c478a418791/page.htm) | 学期列表、参数名、分页、成绩与学分字段、课程性质与属性、考试性质、补考与重修标记、绩点均分来源及成绩详情是否独立请求 |
| 考试安排 | 补缓考和期末考试公告均指向「考试报名 → 我的考试 → 考试安排查询」并选择学年学期。补缓考公告列出时间、地点、座次及备注。 [补缓考安排](https://jwc.upc.edu.cn/2026/0917/c18519a500196/page.htm) · [期末考试安排](https://jwc.upc.edu.cn/_t34/2025/1216/c475a480134/page.psp) | 正考与补缓考是否同一结果页、查询方法、学期键、场次时间格式、座号及状态字段。仅沿明确的查询入口 |
| 培养方案、执行计划、学业进度 | 教务处有按年级发布的培养方案栏目。2019 年公告确认学生可查培养方案和个人学习修读完成情况。2027 届预警的院部核对仍涉及「毕业资格审查」和「学习完成情况」。 [培养方案栏目](https://jwc.upc.edu.cn/492/list.htm) · [上线公告](https://jwc.upc.edu.cn/2019/0401/c475a202426/page.htm) · [2027 届毕业预警](https://jwc.upc.edu.cn/2026/1124/c18519a507513/page.htm) | 当前菜单是否分页面，适用年级和培养版本，树形课程模块、表头、学分要求、已修、在修、未修及重复课程归属 |
| 选课结果、通选和通识学分 | 2026 年学分核对通知给出「培养管理 → 选课管理 → 选课结果查询」和学年学期筛选。通识学分要求按适用培养方案核对。 [选课学分通知](https://jwc.upc.edu.cn/2026/0602/c18519a492314/page.htm) · [毕业预警](https://jwc.upc.edu.cn/2025/1118/c18519a477126/page.htm) | 本人结果的课程及学分字段、通识统计是否独立、已选和已获学分的状态语义。选课学分确认属于业务提交 |
| 教学周历与校历 | 2026–2027 学年公开校历以两张图给出学校安排。第一学期 2026-09-06 至 2027-01-16，周日开周，2026-12-01 对应第 13 周（11-29 至 12-05）。这是从校历推导的日期参照。 [教务处校历](https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm) | 学生系统是否有教学周历页，当前学期、当前教学周和各周起止日期的实际来源。个人周课表的响应日期需要独立对齐 |
| 空教室与教室借用查询 | Pocket 当前有独立的学校移动端空闲教室数据源，覆盖两校区。 [官方入口](../upc/官方入口.md) · [空教室查询实现](../../feature/classroom/src/main/kotlin/com/upcpocket/app/data/classroom/FreeClassroomRepository.kt) | 学生账号是否有 `jwxt` 查询入口，校区和楼栋联动、周次/日期、节次、空闲与占用的结果结构。教室借用状态查询和提交入口分别核对 |
| 学籍、本人身份 | 历史手册列出「学籍卡片」。2026 年新生学籍自查公告引导到学信网，属于另一系统。 [历史学生手册](https://jwc.upc.edu.cn/_upload/article/files/a3/4f/1fd3b4254c7c9016699179e584e1/8e8e16ee-7a26-4455-82bd-7f27f8382b73.docx) · [新生自查公告](https://jwc.upc.edu.cn/2026/0920/c18518a500567/page.htm) | 查看当前框架或明确的本人只读身份页，核对哪个服务端字段确为当前会话的本人学号。照片、姓名等资料不作为接入必要字段 |
| 等级考试成绩 | 2026 年全国计算机等级考试成绩公告指向中国教育考试网。 [教务处公告](https://jwc.upc.edu.cn/2026/1110/c18518a506135/page.htm) | `jwxt` 是否另有本人等级考试历史、考试类型和成绩列 |
| 重修、缓考和评教状态、教材 | 历史学生手册列出学生评价、补考报名和缓考申请。现有公告可证补缓考考试安排和学期选课结果查询。 [历史学生手册](https://jwc.upc.edu.cn/_upload/article/files/a3/4f/1fd3b4254c7c9016699179e584e1/8e8e16ee-7a26-4455-82bd-7f27f8382b73.docx) · [2026 年补缓考安排](https://jwc.upc.edu.cn/2026/0917/c18519a500196/page.htm) | 是否另有独立只读状态、教材查询、申请记录列表、评教完成标识及可见条件。只读页面与报名、申请及评价提交分别核对 |

## 3. 两个外校客户端对照

山财与山建的请求源码、常量、认证编码和解析器均按固定提交检查。山财原生认证采用验证码和握手，山建的验证码、表单和会话组织不同。UPC 首页表单已给出自己的字段，线上应用规则以该校本人会话证据为准。 [山财请求与常量](https://github.com/888866669999/hisdufe_flutter/tree/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib) · [山建请求与常量](https://github.com/888866669999/hisdjzu_flutter/tree/f659735d2a260c1c924525dd08dd30718663957a/lib) · [山财编码](https://github.com/888866669999/hisdufe_flutter/blob/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/crypto/qz_encoder.dart) · [山建编码](https://github.com/888866669999/hisdjzu_flutter/blob/f659735d2a260c1c924525dd08dd30718663957a/lib/crypto/qz_encoder.dart)

| 功能 | 从两项目得到的核对点 |
| --- | --- |
| 课表和周历 | 两客户端以 `xnxq01id` 表示学期，周课表另见 `zc`。周历区分初始页与学期查询。需要验证 UPC 实际表单、周日边界、课次分段、日期与节次语义 |
| 成绩和培养方案 | 两客户端把成绩表单与结果页分开，成绩学期键见 `kksj`。解析要考虑课程性质与属性、双层标题、跨行单元格、缺字段以及成绩口径 |
| 通选学分 | 山财分开读取汇总和课程表，山建从同页提取汇总和明细。适用规则、已修和在修学分需要独立核对 |
| 空教室 | 山财示例含占用矩阵和 JSON 楼栋联动。山建有筛选页、Ajax 与结果页，部分 Ajax 返回 200 错误页。应核对实际页面结构和多节交集的方向 |
| 学籍 | 山财读取学籍卡片，山建读取毕业生核对页。身份核验要定位学校本人字段并检查其适用范围 |
| 考试、教材、评教 | 两个请求封装未提供可用于 UPC 的对应协议证据。优先从学校菜单和实际浏览器请求确认 |

[山财请求实现](https://github.com/888866669999/hisdufe_flutter/blob/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/network/qz_api.dart) · [山财解析器](https://github.com/888866669999/hisdufe_flutter/tree/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/parser) · [山建请求实现](https://github.com/888866669999/hisdjzu_flutter/blob/f659735d2a260c1c924525dd08dd30718663957a/lib/network/qz_api.dart) · [山建解析器](https://github.com/888866669999/hisdjzu_flutter/tree/f659735d2a260c1c924525dd08dd30718663957a/lib/parser)

## 4. 本人会话验收需要的证据

1. 从学校公布的 HTTPS 入口正常登录一次。用独立会话核对表单、真实回调、落地页、业务 Cookie 和普通重访。记录仅保留主机、路径、字段名、HTTP 状态、挑战类别及 Cookie 属性，省略完整回调 URL、表单与查询值、会话值和个人业务正文。出现验证码或二次验证时由学校正常页面处理。对照匿名请求和正常会话，按实际结果记录会话失效及网络限制。
2. 在学生框架记录可见菜单层级和每项的真实路径，标识静态 HTML、脚本请求和 iframe。只从已呈现、明确具有查询语义的入口取样。记录菜单可见但暂未开放、权限不足、完整空数据与请求失败的差别。
3. 每个模块选择一个当前或本人可查询的代表学期，记录请求方法、参数名、内容类型、响应状态、字段名、表头、结果分页和完整性标记。按需核对一次筛选变更。空结果的分辨需依赖明确的成功结构或页面标记。
4. 本人身份验证仅从同一业务会话的学校响应取得受控学号候选，与已授权身份完整比对。只保留一致、不同、不可核验等结果和字段位置。不可核验时保留实际会话归属证据。

## 5. 与 UPC Pocket 的工程衔接

仓库的移动接口有历史本人只读证据。M3 验证过单周课表，2.1.1 来源调查验证过成绩学期索引和一个学期的明细。两次核对的移动课表索引和成绩响应未提供可用于比对的本人学号。网页 V3 课表导入的历史验证也来自移动课表源。 [M3 记录](../m3/README.md) · [成绩来源](../upc/官方入口.md#211-成绩与学分学校来源) · [ADR 009](../adr/009-web-semester-timetable-import.md) · [网页课表来源](../../web/timetable-bookmarklet.js)

| 现有模块 | 已有契约 | `jwxt` 接入条件 |
| --- | --- | --- |
| `core:upc-auth` | `UpcCasLogin` 严格校验 HTTPS、CAS 主机和表单 action、精确 `service` 及票据回调，限制密码提交次数。识别到验证码或二次验证要求时给出 `INTERACTION_REQUIRED`。移动成绩和课表各有认证适配。 [CAS 实现](../../core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcCasLogin.kt) · [ADR 002](../adr/002-account-generation-and-business-sessions.md) | 先验真实回调及传输，再复用公共 CAS 流程中已核对的部分。由窄适配维护教务独立会话，并对 `/`、`/jsxsd` 及实际子路径做 Cookie 匹配。每个业务客户端只取得授权查询所需的会话 |
| `feature:timetable` | 移动端 `GET /timetable/wap/default/get-index` 确认学期及当前周，`POST /timetable/wap/default/get-datatmp` 以 `year`、`term`、`week`、`type` 查询所需一周。 [移动课表客户端](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableHttp.kt) | 在课表模块内增加独立来源前，先验证学期对应、真实日期、单双周、节次和调停课语义。映射到现有周模型，保留完整周成功缓存及来源。组件沿用本机快照 |
| `feature:grades` | 移动端 `GET /score/wap/default/get-index` 解析 `d.terms`，`POST /score/wap/default/get-data` 用 `year`、`xq`、`kcmc` 取 `d.list`。课程字段含 `kcmc`、`kccj`、`xf`、`kclx`、`exame_type`。 [移动成绩客户端](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesHttp.kt) · [解析器](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesProtocol.kt) | 保留逐学期完整更新和加密快照。核对两源学期、课程标识和补考重修规则后再规划合并。学校正式指标与应用估算分别记录口径和覆盖范围 |
| 本人、清理、装配 | `account-api` 提供 `accountReference` 和 `SchoolAccountIdentityVerifier`，宿主负责业务失效协调。 [内部契约](../../API.md#账号状态与受控身份) · [数据归属](../../ARCHITECTURE.md#数据所有权与兼容) · [隐私规则](../PRIVACY.md) | 服务端返回的本人标识与受控账号完整比对。组件和业务页面仅消费本机已确认的结果。使用现有的账号、凭据、业务和查询代次，在返回、写入和发布前复核，覆盖换号、改密与删除 |

如进入接入验证，建议让用户主动选择一项 `jwxt` 查询，首批结果限内存并显示来源和查询时间。现有 `UpcAuthCookie` 将域限定为 `app.upc.edu.cn`，可另定义窄业务会话类型。待验证离线需求后，存储键应纳入来源和学期，旧快照按移动来源读取。认证由宿主注入，查询与解析归对应 feature。 [现有 Cookie 类型](../../core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcAuthModels.kt) · [课表缓存](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableStores.kt) · [成绩快照](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesFiles.kt) · [模块边界](../adr/001-module-and-plugin-boundaries.md)

当前证据支持维护学校浏览器入口。原生接入的第一项验收是「真实本人会话建立 → 读取学生框架 → 核对本人身份 → 完成一项已确认的只读查询」。依该结果决定各模块是否具备接入条件。认证、空数据和协议失败分别使用现有状态表达，诊断继续使用固定枚举和有界数字。 [架构](../../ARCHITECTURE.md#本机账号与业务会话) · [贡献流程](../../CONTRIBUTING.md#真实校园验收与证据)
