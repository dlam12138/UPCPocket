# UPC 本科教务系统只读协议研究

2026-12-01 在 Windows 本机直连中国石油大学（华东）本科教务系统 `jwxt.upc.edu.cn`。使用获授权的本人账号完成一次 CAS 密码认证，在同一内存会话查询学生端业务。学籍卡片返回的完整学号与本人标识一致。报告保留协议结构和脱敏核对结果。 [研究方法](校园系统探索方法.md) · [教务处官网](https://jwc.upc.edu.cn/)

| 证据状态 | 本轮结论 |
| --- | --- |
| 已实测确认 | CAS 到教务的实际回调、学生框架和 52 个菜单叶节点。核对了本人课表、成绩及明细、考试、执行计划、学习完成情况、选课、周历、教室课表、学籍等查询的响应，详见第 2 节 |
| 未开放或受限 | 匿名访问受保护页时返回 CAS 导航。补考报名入口显示当前不在报名时间。本人菜单未见独立空教室、教室借用、教材或重修状态查询 |
| 需校内网或待确认 | 本机经 HTTPS 直连完成本次验证，无需 WebVPN。其他网络、账号权限、原生登录、真实挑战、自然过期阈值和浏览器回调实测仍待确认 |
| 校方及第三方参考 | 校方公告用于核对业务用语和日期。两份外校客户端用于提出解析核对点 |

业务样本取自当前菜单、学期选项、可见弹窗和页面脚本。查询 POST 使用表单编码。所有状态码指单次响应，页面结构和业务标记决定该次查询结果。路径默认为 `https://jwxt.upc.edu.cn`。动态参数和原始页面只在内存中处理。

## 1. 认证与会话

教务处主页链接到 `/sso.jsp`。Pocket 现有外部浏览器入口为 `/jsxsd/framework/xsMainV.htmlx`。2026-11-19 的记录是指定学生页访问超时，以下为 12 月 1 日本机实测。 [教务处主页](https://jwc.upc.edu.cn/) · [仓库官方入口](../upc/官方入口.md#209-校园官方网页)

| 入口 GET | 匿名响应 |
| --- | --- |
| `/` | 200 HTML。强智原生表单声明 `POST /Logon.do`，字段为 `userAccount`、`userPassword`、`encoded`。同页提供 `/sso.jsp`。原生密码提交及其验证条件待验 |
| `/sso.jsp` | 200 HTML，脚本导航至 HTTPS `cas.upc.edu.cn/cas/login`。`service` 解码后为 HTTP 方案、教务主机、`/sso.jsp` |
| `/jsxsd/framework/xsMainV.htmlx` | 200 HTML，脚本导航至同一 CAS 路径。该入口的 `service` 解码目标为 HTTP 方案、教务主机、学生框架原路径 |
| `https://cas.upc.edu.cn/cas/login` | 单独访问及使用上述两个 `service` 时均返回 200 密码表单。带 `service` 的表单 action 保留学校下发的原始参数 |

### 本人登录实测

采用教务处公布的 `/sso.jsp` 路径，CAS 密码表单提交一次。表单字段为 `username`、`password`、`type`、`execution`、`_eventId`、`submit`。本次正常认证未触发验证码或二次验证。从学生框架发起的另一种 `service` 验证到匿名表单阶段。

| 实际传输均为 HTTPS | HTTP 状态 | 响应中的下一跳 |
| --- | --- | --- |
| `GET /sso.jsp` | 200 | 脚本进入 CAS，`service` 字面方案为 HTTP |
| `GET cas.upc.edu.cn/cas/login`，键 `service` | 200 | 同路径的 CAS 密码表单 |
| `POST cas.upc.edu.cn/cas/login`，键 `service` | 302 | `Location` 声明 HTTP `/sso.jsp`，键 `ticket` |
| `GET /sso.jsp`，键 `ticket` | 302 | `Location` 声明 HTTP `/sso.jsp`，无查询参数 |
| `GET /sso.jsp` | 302 | HTTPS `/jsxsd/xk/LoginToXk`，键 `method`、`ticket1` |
| `GET /jsxsd/xk/LoginToXk`，键 `method`、`ticket1` | 302 | HTTPS `/jsxsd/framework/xsMainV.htmlx` |
| `GET /jsxsd/framework/xsMainV.htmlx` | 200 | 学生菜单及 `/jsxsd/framework/xsMainV_new.htmlx` 内页，后者键 `t1` |
| `GET /jsxsd/framework/xsMainV_new.htmlx`，键 `t1` | 200 | 本人学生首页 |

教务 `/sso.jsp` 和学生框架的 HTTPS 响应声明有效期大于零的 `Strict-Transport-Security`。本次客户端按已观察到的 HSTS 将表中两次 HTTP `Location` 升级为 HTTPS，再发请求。CAS 的 `service` 保持校方下发的字面表示，包含票据的跳转均经 HTTPS 传输。浏览器实际回调还需从正常登录入口验证。 [RFC 6797 `8.3](https://www.rfc-editor.org/rfc/rfc6797.html#section-8.3)

### Cookie 作用域、保活线索与失效

| 响应阶段 | Cookie 主机与 Path | 实测属性 |
| --- | --- | --- |
| CAS 初始表单 | `cas.upc.edu.cn`，`/` | host-only，`HttpOnly` |
| CAS 密码提交 302 | `cas.upc.edu.cn`，`/cas/` | host-only，`HttpOnly` |
| 匿名教务 `/sso.jsp` | `jwxt.upc.edu.cn`，`/` | host-only，两个条目中有一个声明 `HttpOnly` |
| 匿名教务学生框架及保护页 | `jwxt.upc.edu.cn`，`/` 和 `/jsxsd` | host-only，`/jsxsd` 条目声明 `HttpOnly` |
| 教务携票回调至学生框架及首页 | 教务容器保有 `/` 与 `/jsxsd` | 上述响应没有新增 `Set-Cookie` |

抽样的 `Set-Cookie` 未显式声明 `Secure`、`SameSite` 或持久过期时间。会话内普通重访 `GET /jsxsd/grxx/xsxx` 返回 200 和学籍卡片，没有新的 `Set-Cookie`。Cookie 属性和重访只能说明本次会话行为，所需最小 Cookie 集合尚未核验。

个人课表、教室课表的内联脚本每 10 分钟将页面内一个 iframe 的 `src` 设为 `/jsxsd/framework/blankPage.jsp`。本机手动执行一次同路径 GET。有效会话得到 200 的空白页，未下发 Cookie。独立无 Cookie 请求同样得到 200，正文为 CAS 导航脚本。一次约 10 分钟的请求间隔后，原会话仍取得学籍卡片。该请求是否延长服务端会话、延长多久以及自然过期阈值均待确认。

无 Cookie 对照涵盖学生框架、个人课表、学籍卡片和上述空白页。均为 200 HTML，正文含跳往 CAS 的脚本，无 `Location`，缺少对应的学生菜单/课表/学籍结构。可用这组标记识别未认证响应。自然过期、凭据拒绝、验证码、二次验证与异地/校外访问的实际响应另需观察。校方提供正常 WebVPN 入口。 [WebVPN 说明](https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp)

## 2. 学生端只读查询

以下状态来自同一本人会话。明确的空结果以成功表格和「未查询到数据」为依据。表单、iframe 外壳和缺少业务结构的 200 分别记录。

### 2.1 学籍与本人身份

`GET /jsxsd/grxx/xsxx` 返回 200 HTML。`table#xjkpTable` 的 `td` 中有「学号」标签及值。本次从该单元格提取完整学号，与已授权的本人标识比对一致。该路径可用于同一 JWXT 会话的本人验证，提取范围限于学号字段。查询或缓存仍需绑定应用内账号与凭据代次。 [内部契约](../../API.md#账号状态与受控身份) · [账号与业务会话 ADR](../adr/002-account-generation-and-business-sessions.md)

### 2.2 学期理论课表

| 请求 | 已实测响应 |
| --- | --- |
| `GET /jsxsd/xskb/xskb_list.do` | 200 HTML。`xnxq01id` 的 `option` 提供学期，值格式为 `YYYY-YYYY-N`，默认项与当期校历一致。`zc` 为空显示整学期，也可选教学周 |
| `POST /jsxsd/xskb/xskb_list.do` | 使用页面表单查询学期和一周，均得 200。实发字段 `cj0701id`、`zc`、`demo`、`xnxq01id`、`sfFD`、`wkbkc`、`kbjcmsid`。表单另声明选项 `xstzd`、`xswk`，样本未勾选 |
| `/jsxsd/xskb/viewtable.do` | 页面脚本出现的另一个查看动作，本轮课表结果通过上面的表单取得 |

`#timetable` 按周日至周六排列，含合并列。课程块可定位至 `.kbcontent1 .item-box`，页面还有 `.kbcontent` 显示层。课次内可见 `title` 标签「教师」「周次(节次)」「教室」。将原数字替换为 `N` 后，周次和节次格式样本有 `N(周)`、`N,N(周)[N-N节]` 和 `N-N(周)[N-N节]`。选择周次后响应保留选中值，课次块是学期视图的子集。另有 `#dataTables`「无课表课程」和 `#dataTables2`「有课表课程」，表头含上课班级、课程编号、课程名称、授课教师、排课/选课人数、课程性质和课程属性。

样本课表中见「实验」文字。周次文本的单双周专用标记、非连续节次的所有形态及停调课专用字段仍待有对应案例时核对。校方实验系统另提供「我的排课」，选课处理期间教务课表可能暂缺。 [校方课表指南](https://io.upc.edu.cn/2021/1111/c18610a353572/pagem.htm) · [实验教学通知](https://jwc.upc.edu.cn/2026/0717/c18519a497341/page.htm) · [选课通知](https://jwc.upc.edu.cn/2026/0903/c18519a498934/page.htm)

### 2.3 课程成绩、绩点及明细

| 请求 | 参数与实测结构 |
| --- | --- |
| `GET /jsxsd/kscj/cjcx_frm` | 200 HTML，分别加载 `GET /jsxsd/kscj/cjcx_query` 和 `GET /jsxsd/kscj/cjcx_list` 两个 iframe。初始列表链接含 `kksj`、`zylx` |
| `POST /jsxsd/kscj/cjcx_list` | `kksj`、`kcxz`、`kcsx`、`kcmc`、`xsfs`、`sfxsbcxq1`、`sfxsbcxq`、`mold`。在同一代表学期，`xsfs` 的「显示全部成绩」和「显示最好成绩」均返回 200 和成绩行。另一学期选项返回明确空表 |
| `GET /jsxsd/kscj/pscj_list.do` | 从本人结果行的可见弹窗链接读取。键 `xs0101id`、`jx0404id`、`cj0708id`、`zcj`。200 HTML 的 `#dataList` 有平时成绩及比例、期中成绩及比例、期末成绩及比例、总成绩 |

成绩列表 `#dataList` 的字段为序号、开课学期、课程编号、课程名称、成绩、成绩标识、学分、总学时、课程绩点、补重学期、考核方式、考试性质、课程属性、课程性质、通选课类别、计划内课程、操作。成绩区另有「平均学分绩点」和「学分绩」，代表学期的样本有数值。两项统计随筛选和重复修读方式变化的口径尚未核定。列表中未确认另外的算术均分字段或接口。弹窗形状来自一个本人样本，仍需核对各种记分制和无明细情况。 [校方成绩指南](https://cie.upc.edu.cn/info/1101/1882.htm) · [教务处成绩计算说明](https://jwc.upc.edu.cn/2023/1219/c478a418791/page.htm)

### 2.4 考试、等级考试与补缓考

| 查询 | 请求及响应 |
| --- | --- |
| 考试安排 | `GET /jsxsd/xsks/xsksap_query` → `POST /jsxsd/xsks/xsksap_list`。键 `xnxqid`、`xqlb`、`xqlbmc`，分类有期初、期中、期末选项。200 HTML `#dataList` 有校区、考试校区、场次、课程编号/名称、教师、考试时间、考场、座位号、准考证号、备注、操作。抽样得到明确空表，日期格式和单行状态待有记录时核对 |
| 随堂考试 | `GET /jsxsd/xsks/xsstk_query` → `POST /jsxsd/xsks/xsstk_list`，键同上。分类见提前期末考试、平时考察。200 HTML `#dataList` 有学年学期、课程编号/名称、考试周次、星期、节次、监考/主考、教室、考试时间、类型、备注 |
| 等级考试成绩 | `GET /jsxsd/kscj/djkscj_list` 得 200 HTML `#dataList`。表头含考级课程（等级）、分数类成绩、等级类成绩、开始/结束时间、审核状态、笔试、机试、总成绩、非百分制成绩 |
| 缓考记录 | `GET /jsxsd/kscj/hksq_query` → `POST /jsxsd/kscj/hksq_list`，键 `xnxqid`、`kch`、`iswfmes`。200 HTML 显示明确空表，表头含学期、课程、学时、学分、考试方式、成绩标识、缓考原因、审核状态、申请时间 |
| 补考报名状态页 | `GET /jsxsd/kscj/bkbm_query` 为 200，页面提示不在报名时间。此次访问停在入口状态 |

教务处说明补缓考和期末安排均可从「考试安排查询」查看，部分安排由学院另行通知。本次样本未确认补缓考在一般考试列表中的具体分类值或独立重修查询。 [校方补缓考通知](https://jwc.upc.edu.cn/2026/0917/c18519a500196/page.htm) · [期末考试通知](https://jwc.upc.edu.cn/_t34/2025/1216/c475a480134/page.psp)

### 2.5 执行计划、学业进度和通识学分

- **执行计划**　`GET /jsxsd/pyfa/pyfa_query` 返回 200 和 `#dataList`。课程字段含开课学期、课程编号/名称、开课单位、学分、总学时、考核方式、课程性质、课程属性、是否考试。行内课程大纲查看链接是 `GET /jsxsd/pyfa/pyfa_kcdg_query`，键 `jx02id`。一次样本返回 200，尚无可用的大纲结构证据。校方培养方案栏目按年级发布。 [培养方案栏目](https://jwc.upc.edu.cn/492/list.htm)
- **学习完成及专业对比**　`GET /jsxsd/xxwcqk/xxwcqk_idxOnkcz_10425.do` 返回 200。用该页给出的本专业表单提交 `POST /jsxsd/xxwcqk/xxwcqkOnkcz_10425.do`，键 `ndzydm`、`jx0301zxjhid`。200 HTML 含多张表，见课程属性、要求学分、已修学分、课程类别、获得学分、通识教育和课程模块。明细分表含课程编号/名称、学分、课程属性、课程性质、课程类型及备注。可就同一模块并列展示要求与已修。独立在修/未修学分字段和重复修读计入规则待核。页面另有 `nj`、`yxdm`、`ndzydm` 的专业筛选表单及 `/jsxsd/xxwcqk/xxwcqk_loadNdzy.do` 联动线索，核对限定在本人方案。
- **通选与通识**　成绩列表提供「通选课类别」，学业完成页提供通识教育模块和学分。已证实这两处数据结构。本人菜单未见独立通选学分统计页，类别编码与适用方案之间的映射仍需核对。

### 2.6 选课结果和教学进度

| 查询 | 请求与实测结构 |
| --- | --- |
| 选课结果 | `GET /jsxsd/xkgl/xsxkjgcx` → `POST /jsxsd/xkgl/loadXsxkjgList`，键 `xnxqid`。200 HTML 的课程表含课程名称/编号、上课班级、教师、总学时、学分、课程属性、课程性质。结果页表单另声明 `cxsj` |
| 学生预选查询 | `GET /jsxsd/xkgl/xsyxcx` → `POST /jsxsd/xkgl/loadYxxkList`，键 `xnxqid`。200 HTML 的表头含课程组、学分要求、课程编号/名称、开课单位、已选人数、总学时、学分 |
| 教学进度 | `GET /jsxsd/xkgl/skjhQuery.do` → `POST /jsxsd/xkgl/skjhxx`，键 `xnxqid`、`kkyx`、`kcmc`、`skjs`。200 HTML 提供课程编号/名称、上课人数、总学时、开课单位、教师、上课班级、分组名称、操作。结果页声明 `tzdid`、`rylx`，并有进度明细路径 `/jsxsd/xkgl/skjhxxck` 的脚本线索 |

选课结果的学分是课程信息。取得学分以成绩和培养记录的口径为准。选课学分确认属于单独的业务动作。 [教务处学分核对通知](https://jwc.upc.edu.cn/2026/0602/c18519a492314/page.htm)

### 2.7 教学周历与校历

`GET /jsxsd/jxzl/jxzl_query` 返回 200 HTML。`POST` 同一路径选另一个学期，经 `xnxq01id` 及表单中重复的 `xqt` 取得 200，响应保留选中学期。`#kbtable` 的每行以教学周序号开头，随后是周日至周六和备注。日期字面包含「月」「日」及单独的日号，周日、周六的完整月日可作为周边界。默认学期与本人课表一致，实测日期所在周的首尾与教务处公开校历相符。可由当日匹配周历行得到当前周，尚未确认单独的当前周接口或全校期末日字段。 [2026–2027 学年公开校历](https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm)

### 2.8 教室课表与空教室

| 方法及路径 | 实测请求与响应 |
| --- | --- |
| `GET /jsxsd/kbcx/kbxx_classroom` | 200 HTML，表单提供学期、节次模式、单位、校区、楼栋、教师/教室、周次、星期、节次范围。校区选择有两个非空项 |
| `POST /jsxsd/kbcx/getJxlByAjax` | 键 `xqid`。两项分别调用均返回 JSON 数组，代表性元素结构为 `[{dmmc: string, dm: string}]`，已核对其中一项的 200 响应标注为 `text/html` |
| `GET /jsxsd/kbxx/initJc` | 键 `xnxq`、`kbjcmsid`。200，响应标注 `text/html`，正文为 JSON `{mtdjs: integer, success: boolean}`，页面据此构造节次选项 |
| `POST /jsxsd/kbcx/kbxx_classroom_ifr` | 键 `xnxqh`、`kbjcmsid`、`skyx`、`xqid`、`jzwid`、`jxlvalue`、`skjsid`、`skjs`、`jsid`、`zc1`、`zc2`、`skxq1`、`skxq2`、`jc1`、`jc2`。单楼栋的节次及整周样本均返回 200 HTML，`#timetable` 为周一至周日的排课网格。整周样本有非空的 `.kbcontent1` 课次块，可结合教室、星期、节次所在行列定位 |

班级、教师、课程课表的入口 GET 均返回 200 筛选表单，表单声明 `POST /jsxsd/kbcx/kbxx_xzb_ifr`、`/jsxsd/kbcx/kbxx_teacher_ifr`、`/jsxsd/kbcx/kbxx_kc_ifr`。共同键有 `xnxqh`、`kbjcmsid`、`skyx` 和周、日、节次的起止字段。各自筛选补充班级 `sknj`、`skzy`、`skbjid`、`skbj`，教师 `jszc`、`skjsid`、`skjs`，课程 `kkyx`、`zzdKcSX`、`kcid`、`kcmc`。三类证据止于筛选表单。

「各类课表查询」还有一条真实的框架链。各跳为同源 GET，结果均为 200。

| 路径 | 查询键与结构 |
| --- | --- |
| `/jsxsd/view/kbxx/kbcx/llsykb_frm.jsp` | 框架入口 |
| `/Logon.do` | `method`、`token`，该用法由已登录页面的 iframe 下发，并加载下面两个框架 |
| `/tkglAction.do` | `accountType`、`init`、`isview`、`kbtype`、`method`、`nologin`、`sjms`、`sourceType`、`userid`、`xnxq01id`、`xx04id`。响应为课表筛选表单 |
| `/jiaowu/pkgl/llsykb/llsykb_kb_sd.htmlx` | `accountType`、`init`、`isview`、`nologin`、`sjms`、`xnxq01id`、`xx04id`。响应有周日至周六的 `#timetable` 网格 |

本人菜单、已测课表表单及框架均未给出独立的空教室或教室借用查询。`/jsxsd/kbxx/jsjy_*` 在本轮没有 UPC 入口证据。排课网格缺课次无法证明场地空闲，仍需独立源核对占用覆盖范围。Pocket 已有另一路两校区空闲教室数据。 [移动空闲教室实现](../../feature/classroom/src/main/kotlin/com/upcpocket/app/data/classroom/FreeClassroomRepository.kt)

### 2.9 其他实测列表、状态与入口

| GET 路径 | 200 HTML 证据 |
| --- | --- |
| `/jsxsd/ggly/ysgg_query`、`/jsxsd/ggly/ysly_query`、`/jsxsd/ggly/xxtz_query` | 三个 `#dataList` 均为明确空表。公告/留言有标题、类别、发送人、发送时间，公告另有状态。消息有业务名称、消息内容、推送时间。表单声明 `pageIndex` |
| `/jsxsd/xsxj/xsyjxx.do` | 学籍预警表明确为空。表头有预警学期、名称、条件、处理结果、提示信息、对象名称、实际值 |
| `/jsxsd/xsxj/xsydxx.do` | 学籍异动表有原班级、原学籍、新院系/专业/班级/学籍、异动类别、终审状态等。只读取列表 |
| `/jsxsd/bygl/bygl_ckxsList` | 毕业结论页有 `#dataList`，列含学年学期、课程体系、课程、总成绩、课程属性/性质及学分 |
| `/jsxsd/kscj/cjrd_list` | 成绩认定列表是明确空表。表头含异动后学期、姓名、异动结果、申请日期、已修/替换课程、审核状态 |
| `/jsxsd/xspj/xspj_find.do` | 学生评价批次列表明确为空。表头含学年学期、评价分类、批次、课程类别、开始/结束时间、操作。样本无法判定单门课评价完成状态 |
| `/jsxsd/mydgl/mydgl_query` | 满意度调查批次/年度专业表单。声明 `POST /jsxsd/mydgl/mydgl_list`，键 `kzid`、`zyid`、`mydkznd`、`mydkzmc`、`ndzymc`。样本无可选年度或批次，证据止于入口 |

## 3. 本人学生菜单树

`/jsxsd/framework/xsMainV.htmlx` 的学生导航可见 6 个一级组和 52 个叶节点。HTML 的 `li[id^="NEW_XSD_"]` 含 `data-yjcode`、`data-ejcode`。`checkPerson` 取节点的路由参数，加 `/jsxsd` 后在框架中打开。层级取页面实际父节点，部分菜单 ID 的前缀与所在组不同。完整路径来自节点参数，含必要空白清理。标「菜单」的项目保留导航证据，写操作无调用。

| 一级 | 二级 | 叶节点与路径 | 实测范围 |
| --- | --- | --- | --- |
| 我的桌面 | 公告留言 | 已收公告 `/jsxsd/ggly/ysgg_query` | 列表 |
| 我的桌面 | 公告留言 | 已收留言 `/jsxsd/ggly/ysly_query` | 列表 |
| 我的桌面 | 公告留言 | 消息通知 `/jsxsd/ggly/xxtz_query` | 列表 |
| 我的桌面 | 个人信息 | 修改个人信息 `/jsxsd/grsz/grsz_xggrxx.do` | 菜单 |
| 我的桌面 | 个人信息 | 修改密码 `/jsxsd/grsz/grsz_xgmm` | 菜单 |
| 我的桌面 | 在线问答 | 在线问答 `/jsxsd/zxwd/zxwd_opt` | 菜单 |
| 我的桌面 | 教学周历 | 教学周历查看 `/jsxsd/jxzl/jxzl_query` | 学期查询 |
| 我的桌面 | 文档管理 | 文档内容管理 `/jsxsd/wdgl/wdnr_list` | 菜单 |
| 学籍成绩 | 学籍管理 | 学籍卡片 `/jsxsd/grxx/xsxx` | 本人学号比对 |
| 学籍成绩 | 学籍管理 | 学籍信息管理 `/jsxsd/xsxj/xjxxgl.do` | 菜单 |
| 学籍成绩 | 学籍管理 | 学籍预警查询 `/jsxsd/xsxj/xsyjxx.do` | 列表 |
| 学籍成绩 | 学籍管理 | 学籍异动信息 `/jsxsd/xsxj/xsydxx.do` | 列表 |
| 学籍成绩 | 学籍管理 | 异动选课处理 `/jsxsd/view/xsxj/ydxk_main.jsp` | 菜单 |
| 学籍成绩 | 学籍管理 | 学习完成及专业对比 `/jsxsd/xxwcqk/xxwcqk_idxOnkcz_10425.do` | 本人学业查询 |
| 学籍成绩 | 我的成绩 | 课程成绩查询 `/jsxsd/kscj/cjcx_frm` | 学期查询、明细 |
| 学籍成绩 | 我的成绩 | 等级考试成绩 `/jsxsd/kscj/djkscj_list` | 列表 |
| 学籍成绩 | 我的成绩 | 成绩认定 `/jsxsd/kscj/cjrd_list` | 列表 |
| 学籍成绩 | 我的成绩 | 成绩转换申请 `/jsxsd/kccjzh/cjzhsq_frm` | 菜单 |
| 学籍成绩 | 我的成绩 | 学分冲抵申请 `/jsxsd/kscj/ydcjrd_list_10425` | 菜单 |
| 学籍成绩 | 提前毕业管理 | 提前毕业申请 `/jsxsd/tsbygl/tqby_sq` | 菜单 |
| 学籍成绩 | 延后毕业管理 | 延后毕业申请 `/jsxsd/tsbygl/yhby_sq` | 菜单 |
| 学籍成绩 | 毕业管理 | 毕业生信息核对 `/jsxsd/bygl/bysxx` | 菜单 |
| 学籍成绩 | 毕业管理 | 毕业结论查看 `/jsxsd/bygl/bygl_ckxsList` | 列表 |
| 学籍成绩 | 证明出具 | 可信证明申请打印 `/jsxsd/kxzm/kxzmsq_list` | 菜单 |
| 培养管理 | 培养方案 | 执行计划 `/jsxsd/pyfa/pyfa_query` | 课程列表 |
| 培养管理 | 我的课表 | 学期理论课表 `/jsxsd/xskb/xskb_list.do` | 学期及周视图 |
| 培养管理 | 我的课表 | 班级课表查询 `/jsxsd/kbcx/kbxx_xzb` | 筛选表单 |
| 培养管理 | 我的课表 | 教师课表查询 `/jsxsd/kbcx/kbxx_teacher` | 筛选表单 |
| 培养管理 | 我的课表 | 教室课表查询 `/jsxsd/kbcx/kbxx_classroom` | 筛选、联动、网格 |
| 培养管理 | 我的课表 | 课程课表查询 `/jsxsd/kbcx/kbxx_kc` | 筛选表单 |
| 培养管理 | 我的课表 | 各类课表查询 `/jsxsd/view/kbxx/kbcx/llsykb_frm.jsp` | 框架、表单及网格 |
| 培养管理 | 我的课表 | 选课学分核对 `/jsxsd/xskb/xsxkxfhd_list.do` | 菜单 |
| 培养管理 | 选课管理 | 学生选课中心 `/jsxsd/xsxk/xklc_list` | 菜单 |
| 培养管理 | 选课管理 | 学生预选管理 `/jsxsd/xkgl/xsyxgl` | 菜单 |
| 培养管理 | 选课管理 | 学生预选查询 `/jsxsd/xkgl/xsyxcx` | 学期查询 |
| 培养管理 | 选课管理 | 教学进度查询 `/jsxsd/xkgl/skjhQuery.do` | 学期查询 |
| 培养管理 | 选课管理 | 选课结果查询 `/jsxsd/xkgl/xsxkjgcx` | 学期查询 |
| 培养管理 | 选课管理 | 学生免听选课 `/jsxsd/mtxk/mtxk_query` | 菜单 |
| 培养管理 | 辅修管理 | 辅修报名 `/jsxsd/fxgl/fxbmxx_query` | 菜单 |
| 培养管理 | 微专业管理 | 微专业报名 `/jsxsd/wzygl/fxbmxx_query` | 菜单 |
| 考试报名 | 我的申请 | 缓考申请 `/jsxsd/kscj/hksq_query` | 本人记录查询 |
| 考试报名 | 我的考试 | 考试安排查询 `/jsxsd/xsks/xsksap_query` | 学期查询 |
| 考试报名 | 我的考试 | 随堂考试查询 `/jsxsd/xsks/xsstk_query` | 学期查询 |
| 考试报名 | 成绩管理 | 补考报名 `/jsxsd/kscj/bkbm_query` | 当前时段提示 |
| 教学评价 | 教学评价 | 学生评价 `/jsxsd/xspj/xspj_find.do` | 批次列表 |
| 教学评价 | 教学评价 | 满意度网上调查 `/jsxsd/mydgl/mydgl_query` | 筛选表单 |
| 交流申请 | 交流申请 | 学生报名 `/jsxsd/jlsgl/jlxm_find.do` | 菜单 |
| 交流申请 | 交流申请 | 材料上传 `/jsxsd/jlsgl/jlxmclsc_find.do` | 菜单 |
| 交流申请 | 交流申请 | 项目变更 `/jsxsd/jlsgl/jlxmbg_find.do` | 菜单 |
| 交流申请 | 交流申请 | 返校申请 `/jsxsd/jlsgl/jlxmfx_find.do` | 菜单 |
| 交流申请 | 交流申请 | 成绩提交 `/jsxsd/jlsgl/jlcjtj_find.do` | 菜单 |
| 交流申请 | 交流申请 | 交流成绩替换 `/jsxsd/view/jls/cjth_main.jsp` | 菜单 |

## 4. 两个外校客户端对照

山财与山建的请求、常量、认证编码和解析器按固定提交核对。外校的原生认证分别有各自的验证码、表单或握手。UPC 已实测学校 CAS，原生表单的提交条件仍待确认。 [山财常量](https://github.com/888866669999/hisdufe_flutter/blob/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/common/constants.dart) · [山财编码](https://github.com/888866669999/hisdufe_flutter/blob/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/crypto/qz_encoder.dart) · [山建常量](https://github.com/888866669999/hisdjzu_flutter/blob/f659735d2a260c1c924525dd08dd30718663957a/lib/common/constants.dart) · [山建编码](https://github.com/888866669999/hisdjzu_flutter/blob/f659735d2a260c1c924525dd08dd30718663957a/lib/crypto/qz_encoder.dart)

| 主题 | 对照结果与 UPC 解析要点 |
| --- | --- |
| 日历与课表 | 两客户端涉及 `xnxq01id`、`zc`。UPC 实测使用这两个键，个人课表及周历周日开周，教室排课网格周一开周。按实际表头定位星期 |
| 成绩与培养方案 | 两项目分离查询表单和结果页，成绩学期键见 `kksj`。UPC 实测还区分课程性质与属性、补重学期和显示方式。学业完成页面有多张表，需要保留类别与汇总层级 |
| 通选学分 | 山财在同一 HTML 中解析类别表和课程表。山建先解析分类汇总，展开某类时再查询独立详情页。UPC 实测可从成绩和学业完成读取对应字段，独立接口待确认。 [山财解析器](https://github.com/888866669999/hisdufe_flutter/blob/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/parser/elective_parser.dart#L13-L28) · [山建查询实现](https://github.com/888866669999/hisdjzu_flutter/blob/f659735d2a260c1c924525dd08dd30718663957a/lib/network/qz_api.dart#L325-L345) |
| 空教室 | 外校样本包含建筑联动、占用矩阵及 200 错误页等差异。UPC 本轮实测的是教室课表 HTML 和两个 JSON 联动响应 |
| 学籍 | 两校的本人字段来源不同。UPC 已验证学籍卡片「学号」的完整比对 |
| 考试、教材、评教 | 外校客户端的覆盖范围有限，UPC 的考试和评教证据见第 2 节 |

[山财请求与解析](https://github.com/888866669999/hisdufe_flutter/blob/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/network/qz_api.dart) · [山财解析器目录](https://github.com/888866669999/hisdufe_flutter/tree/8a524616afd879fd53406e48bbf0e2a1bb6af1e5/lib/parser) · [山建请求](https://github.com/888866669999/hisdjzu_flutter/blob/f659735d2a260c1c924525dd08dd30718663957a/lib/network/qz_api.dart) · [山建解析器目录](https://github.com/888866669999/hisdjzu_flutter/tree/f659735d2a260c1c924525dd08dd30718663957a/lib/parser)

## 5. 与 UPC Pocket 衔接

仓库既有课表和成绩来自 `app.upc.edu.cn`。移动课表已有单周验证，移动成绩已有学期索引和一个学期的验证。已核对的移动响应以会话归属为依据，`jwxt` 则有单独可比对的学籍卡片。沿用移动来源作为默认入口，JWXT 如进入实现，先验收一个单学期查询，再扩展范围。 [课表 M3](../m3/README.md) · [移动成绩来源](../upc/官方入口.md#211-成绩与学分学校来源)

| 模块 | 工程建议 |
| --- | --- |
| `core:upc-auth` | 复用受控凭据调用、CAS 表单校验、有状态 Cookie 容器和交互挑战结果。现有 `UpcCasService.isCallbackUrl` 要求 HTTPS，无法直接接受本次的首个 HTTP `Location`。JWXT 适配应限定学校主机、路径、查询键和已观察到的 HSTS 条件，先规范实际传输目标，再逐跳验证。保留原 `service`、一次密码提交和一次票据消费。使用独立内存会话，CAS 与 JWXT host/path 分离。已有固定到 `app.upc.edu.cn` 的移动 Cookie 类型适合原业务。 [CAS 实现](../../core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcCasLogin.kt) · [认证类型](../../core/upc-auth/src/main/kotlin/com/upcpocket/app/upcauth/UpcAuthModels.kt) |
| `feature:timetable` | 建立独立 JWXT 来源，从 `xnxq01id` 和周历取得真实日期，按 `#timetable` 行列及课程块解析。保留单双周、离散节次和重叠课程的待验输入。只有范围、学期、日期与课程结构完整时才发布周结果。首页和组件继续消费已经过校验的本机周快照。 [课表服务](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableService.kt) · [课表协议](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetableProtocol.kt) |
| `feature:grades` | 声明 JWXT 自己的学期值和显示口径，复用可映射的成绩模型。将学校「平均学分绩点」「学分绩」保留为来源指标，标注筛选范围，和应用按移动课程估算的指标分别呈现。保留补重和原始记分类型。先验证一个完整学期及明细覆盖，再考虑多学期或跨源合并。 [成绩服务](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesService.kt) · [移动成绩协议](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesProtocol.kt) |
| 本人归属、缓存和装配 | 宿主装配认证适配，业务查询及解析位于对应 feature。先走 `#xjkpTable` 完整学号比对。非学号登录别名需有经校方核对的本人映射。发布或持久化前复核账号引用、凭据代次、业务代次、来源与查询范围，处理改密、换号和删除后的清理。现有缓存键缺少来源维度，首版 JWXT 结果可留在内存。需要离线时再以来源区分持久快照，保留各源上一次完整结果。 [架构](../../ARCHITECTURE.md#本机账号与业务会话) · [ADR 002](../adr/002-account-generation-and-business-sessions.md) · [隐私规则](../PRIVACY.md) |

后续验收覆盖正常浏览器的 HSTS 回调、真实挑战及自然失效、本人标识缺失或不匹配、代表学期的完整查询与有效空结果。课表补充单双周和停调课样本，成绩补充各种修读口径，教室确认完整占用数据及独立空闲来源。一次认证和本次抽样仅覆盖本报告的网络、角色及数据范围。
