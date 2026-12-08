# 中国石油大学（华东）智慧笑联洗衣房调研与接入规划

日期：2026-12-08。状态：**只读调研归档，暂不实施代码改动（待现场核实或校方授权后再排期）**。

基线：`main@92bd58ee`（`2.2.2-preview.3 / 70`）。关联：[AI 百事通 / 小石子设计计划](../design/2026-12-07-campus-assistant-mcp-mobile-plan.md)、[官方入口](../upc/官方入口.md)、[隐私与数据说明](../PRIVACY.md)、[校园地图定位](../../feature/campusmap/src/main/kotlin/com/upcpocket/app/campusmap/CampusMapController.kt#L87) 与 [后勤服务指南](https://hqc.upc.edu.cn/2026/0904/c22148a499027/page.htm)。

---

## 一、核心结论

- 围绕第 17 题「校园百事通统一查询服务」对 6 个 Star 参考项目做了只读源码核对：`XiaolianShowerSense` 证实笑联云端曾存在带登录会话的**淋浴**设备状态查询（河北大学实例，历史站点已下线）；两套洗衣机实时看板（`WeShirt`、`peili_wash_machine`）均面向**海乐生活**而非智慧笑联；Xposed Hook 与离线扫码工具（`XiaoLianPlus`、`mj-scanner`）均未提供可供 UPC Pocket 使用的公开笑联洗衣机状态接口。
- **推荐演进策略**：
  1. 在未获校方/运营方正式数据授权或现场型号接口确认前，**暂不实施洗衣房实时状态接入与蓝牙探测**，继续保留 [CampusAssistantAssembly](../../app/src/main/java/com/upcpocket/app/core/CampusAssistantAssembly.kt#L132) 与 [LocalReaders](../../feature/campus-assistant/src/main/kotlin/com/upcpocket/app/campusassistant/LocalReaders.kt#L32) 的未接入边界（后续可按需独立排期）；
  2. **低风险首版路线**：优先规划为「三片区静态导览（后勤指南地点与营业时间 + 校园地图已核对父楼栋定位）+ 官方智慧笑联 App（`com.xiaolian.prometheus`）主动点击交接」，同时向后勤管理处与智慧笑联运营方申请**按洗衣房/楼栋聚合的只读实时状态接口**；
  3. 只有取得获准只读数据源或经现场证实的安全方案后，才新增 `:feature:laundry` 接入真实状态，严禁跨系统套用海乐生活域名或照搬无许可证/Hook 代码。

---

## 二、六个开源参考项目源码核查与许可证边界

| 仓库与核查提交 | 许可证与兼容性 | 源码证实的机制与适用边界 |
| --- | --- | --- |
| [`aquamarine5/XiaolianShowerSense`](https://github.com/aquamarine5/XiaolianShowerSense) (`5b2bc68`) | `LGPL-2.1`（按 LGPL §3/§6 核对或随副本适用 GPLv3 可组合；本方案不复用其凭据与刷新日志实现） | **云端 HTTP 查询。** Spring Boot 定时读取笑联淋浴设备列表入 MySQL 并由 Vue 展示；服务端持久化访问令牌和刷新令牌（含自动重新登录分支），状态请求路径未见独立客户端签名计算，强依赖楼栋/浴室/楼层映射。虽含 `Washer` 命名，实际消费代码与表结构为河北大学**淋浴**业务（站点已下线），UPC 洗衣机型号、类别与授权均需另证。仅可借鉴忙闲时间口径与状态展示。 |
| [`Yilink1/XiaoLianPlus`](https://github.com/Yilink1/XiaoLianPlus) (`8c0a8e2`) | `GPL-3.0`（README 另含禁止商业用途声明，与 GPL 第 13 条组合 AGPLv3 前需权衡并与权利人澄清） | **宿主进程 Hook。** 基于 LibXposed 在智慧笑联宿主进程内修改启动、饮水机 WebView 与快捷方式；直达功能依赖宿主内部页面路由 Hook，源码未提供独立公开洗衣状态 API 或小程序开放入口；含跳过确认与结算逻辑，严禁纳入 UPC Pocket。 |
| [`Xposed-Modules-Repo/io.github.yilink1.xiaolianplus`](https://github.com/Xposed-Modules-Repo/io.github.yilink1.xiaolianplus) (`bbf16d2`) | 无独立 `LICENSE` | 仅包含 README、图标、发布摘要与指向 `XiaoLianPlus` 的 `SOURCE_URL`，属分发仓库，不可作为独立 API 或素材授权依据。 |
| [`castorice139128446-star/mj-scanner`](https://github.com/castorice139128446-star/mj-scanner) (`42b9456`) | 无项目级 `LICENSE`（未获单独许可前不得直接移植代码或素材） | **离线识码与实验性交接。** 笑联分支校验固定 HTTPS 主机及路径后，尝试交给笑联 App 的 NFC 入口并回退 URL Scheme 启动或普通启动；联网查询状态的是**U净**分支，笑联分支无 BLE 读取、也无公开云端状态 API。 |
| [`LaokeQwQ/WeShirt`](https://github.com/LaokeQwQ/WeShirt) (`bfb02e5`) | `MIT`（可与 `AGPL-3.0-only` 兼容组合，需保留版权与许可文本） | **海乐生活 + 云端看板。** 基于 EdgeOne Pages + CloudBase 同步海乐上游点位、请求头与状态。可借鉴合并刷新、部分失败保留旧快照及「设备上报 vs 用户估计」语义区分；所有海乐域名、点位、请求头和状态映射**严禁用于智慧笑联**。 |
| [`luehunnie/peili_wash_machine`](https://github.com/luehunnie/peili_wash_machine) (`5da2da4`) | `MIT`（可与 `AGPL-3.0-only` 兼容组合，需保留版权与许可文本） | **海乐生活 + 零自建后端。** 静态网页直连 `yshz-user.haier-ioc.com` 轮询海乐点位，30 秒刷新且页面隐藏暂停，单楼失败保留旧缓存。可借鉴纯前端限流、楼栋筛选和故障降级；不可照搬将未识别状态一律归为「维修」（UPC 应保留「未知」），亦不可套用海乐域名。 |

---

## 三、五条可行接入路线对比与最小对接字段清单

| 路线 | 能解决的问题 | 前提条件与适用评估 |
| --- | --- | --- |
| **① 公开或获准只读云端状态接口** | 在宿舍或校外直接按楼栋查空闲机位，最贴合第 17 题统一查询。 | 目前未核实到覆盖 UPC 洗衣点位、且授权第三方客户端调用的笑联公开状态接口；拿到正式接口文档、覆盖范围和使用许可后再接入。 |
| **② 独立第三方账号授权查询** | 当且仅当厂商正式提供 OAuth / 只读范围授权并要求登录后查看时采用。 | 需厂商明确授权与退出/撤权机制，独立保存会话；**UPC CAS 账密、Cookie 与模型 Key 绝不参与**；若厂商仅支持官方 App 内登录，则继续交由官方 App 完成。 |
| **③ 近场 BLE 蓝牙扫描** | 站在洗衣房门口或机旁时作为辅助感知。 | 需先由校方与厂商确认机器是否真会广播可公开解码的忙闲字段；仅见设备名或 RSSI 无法得知运行中/故障语义，且离开洗衣房即不可用；Android 12+ 需申请 `BLUETOOTH_SCAN` 运行时权限（若启用 `neverForLocation` 需实测避免误过滤设备）。 |
| **④ 静态导览 + 官方 App 交接（优先可落地）** | 立即提供唐岛湾、古镇口东区与西区洗衣房位置/营业时间导览，并一键拉起官方智慧笑联 App（应用商店可核对包名 `com.xiaolian.prometheus`）。 | 仅需在导览阶段零权限声明精确 `<queries>` 并通过真机启动核对；扫码操作留在智慧笑联官方 App 内完成，UPC Pocket 不采集设备号、二维码或支付状态。小程序直达如后续扩展须由运营方确认原始 ID 与路径。 |
| **⑤ 向后勤与笑联申请楼栋级只读聚合接口（并行推进）** | 首批争取「每栋楼当前多少空闲/运行中」，即可干净回答「哪栋楼有空位」。 | 若接口需机构密钥，则由校方/运营方只读网关代为持有；不涉及订单、手机号、住户身份或支付字段。 |

### 给后勤 / 智慧笑联对接方的最小只读字段清单

1. **范围与目录**：校区和片区、公开楼栋名称、楼层、稳定洗衣房 ID、设备类型（洗衣机 / 烘干机 / 洗鞋机）；仅厂商批准单机位展示时才包含公开编号。
2. **状态计数**：总量、空闲数、运行中数、故障数、离线数、未知数，以及该房间覆盖是否完整（完整且明确时才允许展示 `0 台空闲`）；可选预计剩余结束时间并注明来源（设备上报 / 估算）。
3. **时间语义**：上游状态观测时间、快照生成时间、时区（`Asia/Shanghai`）、更新频率与过期阈值。
4. **接入与配额**：获准 HTTPS 入口（严禁放宽客户端明文策略）、只读鉴权方式、限流阈值与缓存建议、脱敏测试样例及变更/撤权联系人。

---

## 四、UPC Pocket 端内平滑演进架构（备忘）

1. **若先落实加强版导览（未获实时接口前）**：
   - 由 `:feature:campusmap` 向 `:app` 暴露薄的只读洗衣房点位投影（唐岛湾现有 7 处已核对 `verified-building` 点位，核对日 `2026-11-20`；点「在地图看楼栋」传入已核对父楼栋 ID；古镇口东、西区先展示后勤指南文字位置与营业时间，公告发布日 `2026-09-04`）。
   - `laundry.status` 继续保留 `{}` 空参数签名并切换为结构化导览 `ToolResult.Value(..., cacheState = CacheState.VERSIONED_ASSET)`，显式附带「实时状态尚未接入」，**分别填写**后勤发布日 `publishedAt` 与地图核对日 `fetchedAt`（纠正当前占位的日期混淆），静态导览卡片**不显示机器数量**。
   - 用户主动点击「打开智慧笑联」时复用固定包启动封装，无敏感权限扩展；传给小石子大模型与历史存储的白名单仅限公开楼名、片区覆盖与接入状态，严禁模型输出任意 URL、原始二维码或厂商设备标识。
2. **若后续取得获准只读实时接口**：
   - 新增独立纵向模块 `:feature:laundry`（遵循 [ADR 001](../adr/001-module-and-plugin-boundaries.md)）向 `:app` 提供只读 `LaundryStatusReader`；工具 `laundry.status` 保留原有 `{}` 兼容并新增受本地目录枚举约束的可选 `campus` / `room` 参数。
   - 仅完全公开授权的接口标为 `ToolNetworkScope.PUBLIC_INTERNET`，限校内网段访问的接口标为 `ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE`；全程使用系统校验的固定 HTTPS，**禁止修改 [network_security_config.xml](../../app/src/main/res/xml/network_security_config.xml)** 放宽明文配置。
   - 结果通过 `ToolSource` 分别记录**本次查询时间、快照获取时间、上游状态观测时间**，合并同点位并发刷新并在超时后按规则降级旧快照或「状态未知」。

---

## 五、待校内现场核实的 5 项实证清单

1. **三片区运营品牌覆盖**：分别核对唐岛湾、古镇口东区、古镇口西区各宿舍楼洗衣房是否全部为智慧笑联，以及洗衣与烘干设备是否混用其他品牌。
2. **机身入口与标牌形态**：核实洗衣机机身提示使用智慧笑联 App 扫码、微信/支付宝小程序、HTTPS 网页二维码还是 NFC 碰一碰（若留影核对，分享前务必遮住二维码、设备号及个人信息）。
3. **官方 App 远程状态可见性**：在本人已登录的智慧笑联官方 App 中仅做只读查看，确认人在宿舍或校外时是否能直接按楼栋查看全部空闲机位与剩余时间，还是必须到洗衣房扫描单机后才能看到状态。
4. **现场设备 BLE 广播用途**：确认现场机身蓝牙是仅用于到场连接下单控制，还是具备可被公开读取的被动状态广播（无公开说明与授权前不开发蓝牙扫描）。
5. **校方与运营方对接接口人**：确认后勤管理处、校内洗衣房运营商及智慧笑联技术侧接口联系人，优先沟通提供楼栋聚合只读状态接口、脱敏测试点位及正式 App/小程序交接方式。

---

## 六、调研范围声明

本调研仅查阅公开开源仓库特定提交源码、后勤公开网页指南与本仓库既有代码/文档（`main@92bd58ee`），未修改代码或打包，未向智慧笑联、海乐生活或任何第三方业务系统发起探测、抓包逆向或登录请求，也未触发学校 CAS 登录。
