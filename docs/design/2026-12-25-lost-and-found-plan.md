# UPC Pocket 2.2.4 失物招领架构与安全设计计划

日期：2026-12-25。状态：**Go 后端（Go `1.26.0`）已上线 `https://lostfound.upcpocket.cn` 并接入 `admin-hub`（公网 `/admin*` 已封禁返回 `404`），Android `:feature:lost-found` 已接入并通过本地测试；待 `2.2.4` 真机验收与正式发布**。

依据：[架构](../../ARCHITECTURE.md)、[内部契约](../../API.md)、[开发规范](../../AGENTS.md)、[隐私与数据说明](../PRIVACY.md)、[ADR 011](../adr/011-public-source-closed-interfaces.md)、[2.2.3 正式发布记录](../releases/2.2.3.md) 与 [中文技术文档规范](../DOC-STYLE.md)。

## 一、元信息与背景

本方案为 UPC Pocket `2.2.4` 新增的「失物招领」功能定义前后端架构、数据生命周期、薄审核与第三方审图方案、公开源码前提下的抗攻击纵深防御、HTTP API 契约及分阶段验收标准。本阶段仅产出设计文档，不改动业务源码、不构建 APK、不触发学校认证，也不涉及发布或部署操作。

以下核心产品与技术决策已确定：

- **入口位置与按需使用**：参照「小石子」的接入方式（参见 [CampusAssistantPlugin.kt](../../feature/campus-assistant/src/main/kotlin/com/upcpocket/app/campusassistant/CampusAssistantPlugin.kt)），挂在「服务 → 常用工具」（`UiCategory.GENERAL`），不加入首页默认固定列表；用户按需打开，也可点击图钉固定至首页「常用服务」。
- **免登录与双向发布**：不接入统一学校账号与登录体系；丢东西的用户可发布「寻物启事」，捡到东西的用户可发布「失物招领」。
- **分类与必填规则**：按校区（唐岛湾 / 古镇口）划分，并支持物品分类标签筛选；招领场景下「联系方式」与「暂存/领取地点」至少必填一项，允许拾获者将物品交至门卫或服务台后仅填写领取地点而不留私人联系方式。
- **选填图片**：每条信息支持选填 `0–3` 张图片，支持从系统照片选择器选取任意手机原图（含 `10 MB` 以上高像素原图与 HEIC/PNG/JPEG），由客户端在本地按最长边 `≤ 1440 px` + 系统原生 `WEBP_LOSSY`/JPEG 自适应压缩后再上传；服务端单张原始接收上限设为 `5 MiB`。
- **7 天自动硬删除**：所有信息与关联图片自创建起仅保留 7 天，到期即从公开查询中不可见，并由后台定时任务物理删除记录与磁盘文件。
- **薄审核策略**：采用「先发后审 + 举报自动折叠」结合自动敏感词过滤与可选第三方审图 API，配套可管理的响应式 Web 后台；初期默认启用 `noop`（敏感词拦截 + 举报自动折叠 + Webhook 人工提醒）观察真实发帖量，保留第三方审图适配器随时配置切换。
- **后端技术栈与部署载体**：选用 Go 语言，在仓库独立目录 `services/lost-found/` 中维护（不纳入 Android Gradle 构建），部署于已备妥的阿里云轻量应用服务器（华北 1 青岛，Debian 12，2 vCPU / 2 GiB 内存 / 40 GiB ESSD），已确定使用备案域名下的子域名 `lostfound.upcpocket.cn`。
- **源码变体与安全前提**：Android 客户端模块 `:feature:lost-found` 放入共享源码（`publicOss` 与 `privateFull` 共用，不列入 `editionModules`）。鉴于源码公开，所有安全边界必须在服务端强制执行，不假设客户端能够隐藏任何静态密钥。

## 二、系统边界、隐私与合规前提

1. **与校方试点后端彻底物理分离**：仓库既有 [backend/README.md](../../backend/README.md) 承载的是校方主导的账密托管 Spring Boot 试点工程。失物招领服务位于独立的 `services/lost-found/` 目录，使用独立语言栈、独立数据库、独立域名、独立容器与独立运维凭据，不共用端口、数据库、进程或密钥。
2. **与学校账号和闭源接口零耦合**：`:feature:lost-found` 不依赖 `:core:account`、`:core:account-api` 或 `:core:upc-auth`，不读取学号、密码、CAS 会话或任何校内受保护接口。更换、改密或删除学校账号均不影响失物招领数据与本机发布管理凭证；App 启动、首页渲染与后台无主动网络请求，严格受 `LocalPluginPageActive` 门控。
3. **全局强制 HTTPS**：继续遵守 [AndroidManifest.xml](../../app/src/main/AndroidManifest.xml) 与 [network_security_config.xml](../../app/src/main/res/xml/network_security_config.xml) 中的 `usesCleartextTraffic="false"` 与 `cleartextTrafficPermitted="false"` 约束。Release 构建仅允许连接 HTTPS 端点，不降低 TLS 策略，也不允许服务端返回明文 HTTP 图片地址。
4. **公开发布信息与最小化收集**：失物招领是面向全校用户公开展示的匿名信息板，不收集设备唯一标识（IMEI、Android ID、OAID）、学号或定位坐标。发布表单显式提示勿在标题、描述或图片中包含身份证号、银行卡号、密码等敏感信息；服务端对来源 IP 仅以独立密钥计算的 `HMAC-SHA-256` 摘要用于举报去重、限流辅助与临时封禁。
5. **后续编码阶段必须同步的文档清单**：本方案进入代码实施与 `2.2.4` 发布准备时，必须同步更新以下仓库文档与决策记录：
   - [隐私与数据说明](../PRIVACY.md)：首次披露项目引入自建失物招领 UGC 后端（`upcpocket.cn` 子域名）、上传字段、图片去 EXIF 处理、仅保留 7 天自动硬删除及管理端访问边界；澄清该服务不涉及学校账号与校内服务。
   - [架构](../../ARCHITECTURE.md)：在模块表中登记 `:feature:lost-found` 与独立服务目录 `services/lost-found/`，更新「系统轮廓」中的无自建服务器说明。
   - [内部契约](../../API.md)：登记 `lostfound` 插件 ID、路由 `lostfound.home`、入口元数据与网络边界。
   - [M5 入口映射](../m5/README.md)：记录「服务 → 常用工具 → 失物招领」与首页可选固定入口。
   - 新增架构决策记录 `ADR 012`（递增于 [ADR 011](../adr/011-public-source-closed-interfaces.md) 之后）：记录自建公开 UGC 服务引入、匿名管理凭证与公开源码抗攻击取舍。

## 三、部署拓扑与独立 Go 服务目录

面向 2 vCPU / 2 GiB 内存 / 40 GiB ESSD 的轻量服务器配置，服务设计以低内存常驻、单机易维护、强资源上限为原则。

```mermaid
flowchart LR
    A["Android 客户端 (:feature:lost-found)"] -->|"HTTPS / TLS 1.2+"| B["反向代理 (Caddy 或 Nginx)"]
    W["管理员手机或桌面浏览器"] -->|"HTTPS / 管理端强认证"| B
    B -->|"仅本机回环 127.0.0.1:8080"| C["Go 单二进制服务 (services/lost-found)"]
    C --> D[("SQLite (WAL 模式)")]
    C --> E["私有图片目录 (上限 4 GiB)"]
    C -->|"可选同步调用 (受预算阀约束)"| F["第三方审图 API"]
    C -->|"异步事件通知"| G["管理员 Webhook 提醒"]
```

### 1. 目录结构规划

独立于根 [settings.gradle.kts](../../settings.gradle.kts)，不进入 APK 打包：

```text
services/lost-found/
├── go.mod
├── go.sum
├── Dockerfile
├── docker-compose.yml
├── .env.example
├── README.md
├── cmd/
│   └── server/main.go
├── internal/
│   ├── config/          # 环境变量与硬配额校验
│   ├── store/           # SQLite WAL 初始化、迁移、事务与清理任务
│   ├── media/           # 魔数检查、解压炸弹防护、重编码、缩略图与磁盘配额
│   ├── moderation/      # 敏感词归一化匹配、ImageModerator 抽象与云适配
│   ├── security/        # PoW 挑战签发/核验、IP 摘要、内存令牌桶、管理会话与 CSRF
│   ├── notify/          # 管理员 Webhook 异步告警（带冷却节流）
│   └── httpapi/         # 公开 API、管理 API 与 embed 静态管理页
└── web/
    └── admin/           # 极简响应式单页 HTML/CSS/JS（由 go:embed 打入二进制）
```

### 2. 域名、TLS 与网络隔离

- **子域名规划**：已确定启用备案域名 `upcpocket.cn` 下的子域名 `lostfound.upcpocket.cn`，DNS 解析指向服务器公网入口。
- **HTTPS 终结**：使用 Caddy（推荐，内置自动申请与续期 Let's Encrypt 证书）或 Nginx 在宿主机终结 HTTPS，仅开放 TCP `80` / `443`；Go 服务仅绑定 `127.0.0.1:8080`，不直接暴露公网端口。
- **SSH 与宿主机加固**：关闭 SSH 密码登录，仅允许密钥登录；可选修改端口或通过阿里云轻量防火墙限制来源网段；开启系统安全自动更新。
- **反代保护**：管理后台路径与公开接口共享同一域名或独立子域名，但严格校验请求头与 Cookie 作用域；如未来遭遇集中流量攻击，可在域名外层接入国内 CDN/WAF 以隐藏源站真实 IP。

### 3. 数据层与资源配额

- **数据库选型**：SQLite（开启 `WAL` 日志模式、`busy_timeout=5000`、`foreign_keys=ON`、`synchronous=NORMAL`）。应用层拆分为「单写连接池（`MaxOpenConns=1`）」与「有界并发读连接池（`MaxOpenConns=4`）」，消除并发写锁冲突并把数据库内存开销压至数十 MiB。
- **图片存储**：存放在独立数据目录（如 `/var/lib/upcpocket-lostfound/images/`），按 `YYYYMMDD/<uuid>-full.<ext>` 与 `YYYYMMDD/<uuid>-thumb.<ext>` 分片，便于核对磁盘容量与清理过期目录。严禁由反代直接开放静态目录索引。
- **资源硬配额**（适配 2 GiB 内存与 40 GiB ESSD）：
  - Go 进程设置 `GOMEMLIMIT=512MiB`，容器内存上限 `768m`、CPU 上限 `1.5`。
  - 图片目录磁盘硬配额设为 `4 GiB`（预留充足空间给操作系统、容器镜像、日志与 SQLite WAL），达到上限时立即拒绝带图发布并告警，同时保留纯文字发布与浏览能力。
  - SQLite 每日自动执行一次在线 `VACUUM INTO` 或安全热备至独立备份目录（仅保留最近 3 份，随 7 天删除策略同步滚动），并控制日志单文件轮转上限（如 `50 MiB × 3`）。
- **部署选项**：优先提供非 `root` 用户运行的 `Dockerfile` + `docker-compose.yml`（只读根文件系统，仅挂载数据目录与日志目录）；对不希望安装 Docker 的环境，同步在 `README.md` 提供直接部署静态 Go 二进制 + `systemd` 单元的配置说明。所有敏感密钥（`IP_HASH_SECRET`、`POW_SIGNING_SECRET`、`ADMIN_PASSWORD_HASH`、可选云审图凭据）均通过仓库外 `.env` 或受保护文件注入，权限收紧为 `0400`/`0600`。

### 4. 技术栈选型与未来后端合并边界

- **为何选用 Go**：在 2 vCPU / 2 GiB 的轻量服务器上，Go 的核心优势并不局限于高并发吞吐，而是常驻内存极低（典型约 `20–40 MiB`）、通过 `go:embed` 将响应式管理页直接打入单一二进制且无虚拟机或 Python 运行环境维护负担。相比 JVM 常驻约 `300–500 MiB` 或 Python 多依赖部署，Go 反而是更轻便省资源的方案，不存在「杀鸡用牛刀」的资源浪费。
- **未来后端合并边界**：
  - `upcpocket.cn` 承载的自营轻量社区与工具能力（失物招领及后续可能新增的轻量公告、反馈或校园小工具）可按**模块化单体**逐步合并到同一个 Go 服务中，共享 HTTPS 反向代理、限流、PoW、管理台与告警体系，无需拆成多个微服务。
  - 仓内既有的校方主导加密账密托管试点 [backend/README.md](../../backend/README.md)（Spring Boot + PostgreSQL）涉及学生凭据与校内隔离网络，**即便未来并存也必须与公开匿名 UGC 后端保持物理与进程隔离**，防止公网匿名社区的攻击面波及账密库。

## 四、领域模型、分类体系与 7 天生命周期

### 1. 枚举定义

- **信息类型（`type`）**：
  - `LOST`：寻物启事
  - `FOUND`：失物招领
- **校区（`campus`）**：
  - `TANGDAOWAN`：唐岛湾
  - `GUZHENKOU`：古镇口
  - 列表筛选另提供「全部」，不作为发布取值。
- **物品分类标签（`category`）**：
  - `CAMPUS_CARD`：校园卡与证件
  - `ELECTRONICS`：电子数码
  - `KEYS`：钥匙与门禁
  - `BOOKS`：书本与文具
  - `BOTTLE_UMBRELLA`：水杯与雨伞
  - `CLOTHING_BAG`：服饰与包袋
  - `OTHER`：其他

### 2. 字段校验与必填规则

| 字段 | 寻物启事（`LOST`） | 失物招领（`FOUND`） | 长度与格式约束 |
| --- | --- | --- | --- |
| `type` | 必填（`LOST`） | 必填（`FOUND`） | 固定枚举 |
| `campus` | 必填 | 必填 | `TANGDAOWAN` / `GUZHENKOU` |
| `category` | 必填 | 必填 | 7 类固定枚举之一 |
| `title` | 必填 | 必填 | 去首尾空白后 `2–60` 字符；禁换行与控制字符 |
| `description` | 选填 | 选填 | `0–400` 字符 |
| `location` | 必填（遗失地点） | 必填（拾获地点） | `2–80` 字符 |
| `contact` | **必填** | 与 `pickupLocation` 至少必填一项 | `4–80` 字符（微信、QQ、电话等）；仅详情页展示 |
| `pickupLocation` | 不使用（忽略或置空） | 与 `contact` 至少必填一项 | `2–80` 字符（如「图书馆二楼服务台」「某楼门卫处」） |
| `occurredAt` | 选填 | 选填 | 物品遗失或拾获的大致时间（ISO 8601 或日期字符串，不晚于当前时间 + 1 小时） |
| `images` | 选填 `0–3` 张 | 选填 `0–3` 张 | 客户端支持选取手机任意原始照片（含 `10 MB` 以上原图及 HEIC），经系统 `ImageDecoder` 自动纠正方向并缩放至最长边 `≤ 1440 px`、以 Android 12+ 内置 `WEBP_LOSSY`（JPEG 备用）自适应质量压缩至目标 `≤ 600 KiB`（硬上限 `≤ 1.5 MiB`）；服务端单张原始上传硬上限放宽至 `5 MiB`（单次请求体 `≤ 18 MiB`） |

> **隐私提示与联系防爬**：列表接口不直接下发完整 `contact` 字段，只返回摘要、地点、校区、分类、缩略图与 `hasContact` / `hasPickupLocation` 标识；用户打开详情页时再按独立频控读取完整联系方式并提供「一键复制」。

### 3. 免登录管理闭环（匿名管理凭证 `manageToken`）

无登录体系下，发布者需要具备「提前标记已找回/已归还」与「误发/信息填错后立即删除」的能力，同时不能允许他人越权操作。

1. **签发与存储**：`POST /api/v1/posts` 创建成功时，服务端使用密码学安全随机源生成 32 字节随机值，Base64URL 编码为 `manageToken`，数据库仅保存 `SHA-256(manageToken)` 十六进制摘要；明文仅在该次创建响应中返回一次，绝不记入日志或再次下发。
2. **本机保存**：Android 客户端将其写入 `noBackupFilesDir/lost-found/my-posts-v1.json`（仅存 `postId`、`manageToken`、标题摘要、类型、状态缓存、创建时间与 `expiresAt`），不随系统备份上传，也不随学校账号更换或删除清除。
3. **本机状态同步与操作**：在「我发布的」视图中，客户端将未过期的 `postId + manageToken` 列表批量提交至 `POST /api/v1/my-posts/status`（单次上限 20 条），获取最新状态（`PUBLISHED`、`PENDING_REVIEW`、`FOLDED_BY_REPORTS`、`REJECTED`、`RESOLVED`、`REMOVED`、`EXPIRED`），并可携带 `X-Manage-Token` 发起「已找回 / 已归还（`resolve`）」或「删除（`DELETE`）」。服务端使用常量时间比较摘要，匹配失败统一返回 `403 INVALID_MANAGE_TOKEN`。

### 4. 7 天自动硬删除机制

1. **写入过期时刻**：每条记录创建时固定写入 `expires_at = created_at + 7 * 24 * 3600`（UTC 秒级时间戳）。审核通过或解除折叠不延长原始 7 天寿命，避免通过反复申诉变相永久滞留。
2. **读路径强过滤**：所有公开列表、详情、图片读取 SQL 强制包含 `expires_at > ?` 与 `status = 'PUBLISHED'`。过期后毫秒级对外不可见，即使定时清理任务尚未运行也不会暴露内容。
3. **定时物理清理**：服务端后台协程每 `15 分钟` 执行一次有界批次清理（每次最多处理 200 条，防止长事务阻塞读请求）：
   - 删除 `expires_at <= now` 或处于 `REJECTED` / `REMOVED` 超过保留确认期的 `posts` 记录（级联删除关联的 `post_reports` 与 `post_images` 行）；
   - 事务提交后删除对应原图与缩略图文件；若单次文件删除失败，记录待删路径或留给孤儿扫描重试，不静默丢弃；
   - 每日执行一次孤儿图片文件清扫（仅清理修改时间超过 `1 小时` 且数据库无引用的文件），以及过期 `source_bans`、超期 `admin_audit_logs`（建议仅保留 30 天，不留正文）和旧 `moderation_quota` 汇总；
   - 客户端打开「失物招领」页时自动剔除本机已超过 `expiresAt` 的 `manageToken` 条目。

## 五、数据结构草案（SQLite WAL）

以下表结构兼顾性能、7 天硬删除级联与隐私最小化（所有时间戳采用 UTC Unix 秒整数）：

| 表名 | 主要字段 | 索引与约束 | 说明 |
| --- | --- | --- | --- |
| `posts` | `id` (UUID PK)、`type`、`campus`、`category`、`title`、`description`、`location`、`contact`、`pickup_location`、`occurred_at`、`status`、`moderation_reason`、`report_count`、`manage_token_hash`、`ip_hash`、`subnet_hash`、`created_at`、`updated_at`、`expires_at`、`resolved_at` | `idx_posts_feed(status, expires_at, type, campus, category, created_at DESC, id)`；`idx_posts_expires(expires_at)`；`idx_posts_subnet_time(subnet_hash, created_at)` | 公开主表；`ip_hash` 与 `subnet_hash` 均为服务端 HMAC 摘要，不存明文 IP |
| `post_images` | `id` (UUID PK)、`post_id` (FK → `posts.id` ON DELETE CASCADE)、`sort_order`、`sha256`、`mime_type`、`width`、`height`、`size_bytes`、`thumb_size_bytes`、`storage_rel_path`、`thumb_rel_path`、`moderation_state`、`moderation_provider`、`created_at` | `idx_images_post(post_id, sort_order)`；`idx_images_sha(sha256)` | 图片元数据；`sha256` 用于审图结果缓存去重（缓存寿命随记录清理或单独设短 TTL） |
| `post_reports` | `id` (INTEGER PK)、`post_id` (FK ON DELETE CASCADE)、`reporter_ip_hash`、`reason_code`、`detail_note`、`created_at` | `UNIQUE(post_id, reporter_ip_hash)` | 举报记录；同源对同一帖子仅计 1 次，达到阈值自动折叠 |
| `image_moderation_cache` | `sha256` (PK)、`decision` (`PASS`/`REVIEW`/`BLOCK`)、`label`、`provider`、`expires_at` | `idx_img_mod_expires(expires_at)` | 短期（如 7 天）缓存同图审核结论，防重复上传同一图片消耗 API 额度 |
| `blocked_words` | `id` (INTEGER PK)、`word_normalized` (UNIQUE)、`severity` (`BLOCK`/`REVIEW`)、`note`、`created_at` | `UNIQUE(word_normalized)` | 热更新敏感词库；`BLOCK` 直接拒发，`REVIEW` 转人工待审 |
| `source_bans` | `target_hash` (PK)、`scope` (`IP`/`SUBNET`)、`reason`、`expires_at`、`created_at` | `idx_bans_expires(expires_at)` | 临时封禁异常来源；到期自动失效，不长期保存明文 IP |
| `moderation_quota` | `period_key` (PK，如 `2026-12-25` / `2026-12`)、`used_count`、`updated_at` | 主键唯一 | 日/月第三方审图调用硬配额计数器，原子递增防止并发穿透 |
| `system_settings` | `key` (PK)、`value`、`updated_at` | 主键唯一 | 存储热生效全局开关（`service_mode`、`pow_difficulty`、`report_fold_threshold`、`max_posts_per_hour`、`disk_quota_bytes`、`image_mod_daily_cap`、`image_mod_monthly_cap`） |
| `admin_audit_logs` | `id` (INTEGER PK)、`action`、`target_type`、`target_id`、`result`、`created_at` | `idx_audit_time(created_at DESC)` | 管理员操作审计（仅记动作枚举、对象 ID 与结果，不记帖子正文、联系方式或图片） |

说明：`contact` 与 `pickup_location` 因业务本身需向浏览者展示而按明文存储，但在数据库备份、日志、审计与报错中严禁输出其值。管理端账号初期使用单一环境变量注入的用户名与 Argon2id 口令哈希，管理会话存于服务端内存并设空闲/绝对过期时间（如 2 小时 / 12 小时）。

## 六、薄审核机制与第三方审图 API 调研对比

### 1. 主流国内云厂商图片内容安全 API 对比

以下价格与免费额度整理自各厂商截至 2026 年的公开计费文档，仅作选型成本估算，实际接入前必须以对应云控制台实时报价、活动包及最新计费规则为准：

| 服务商与产品 | 覆盖风险维度 | 免费/试用额度 | 参考按量单价 | 按日均 50 张 / 月 1,500 张估算 | Go 本地图片接入方式 | 综合评估 |
| --- | --- | --- | --- | --- | --- | --- |
| **阿里云内容安全增强版（Green 2.0 `ImageModeration`）** | `baselineCheck` 覆盖涉黄、涉政、暴恐、违禁、广告与不良画面；另可选大模型融合版 | 无长期通用大额免费张数；开通按量付费本身免费，不调用不计费（可关注新人/抵扣包活动） | 基础/专家模型约 **`15 元 / 万张`** 起（约 `0.0015 元 / 张`）；大模型版单价更高 | 约 **`2.25 元 / 月`** | 需先调 `DescribeUploadToken` 将本地图片上传至内容安全临时 OSS，再传 Bucket/Object 调 `ImageModeration`（`green-20220302/v3` + `aliyun-oss-go-sdk`） | **同云首选（长期最省）**：单价最低，且与现有阿里云华北 1 服务器同账号同账单，便于统一设置余额预警 |
| **腾讯云图片内容安全（IMS `ImageModeration`）** | 涉黄、涉政、暴恐、违法违规、二维码/广告等；返回 `Pass` / `Review` / `Block` 三态 | 新用户首次开通通常赠送 **`3,000 张`** 试用（有效期约 15 天） | 按量后付费约 **`25 元 / 万张`**（约 `0.0025 元 / 张`） | 约 **`3.75 元 / 月`** | Go SDK `ims/v20201229` 支持 `FileContent` 直接传 Base64（编码后 `≤ 10 MB`），单次 RPC 返回结果 | **接入最简洁**：无需临时 OSS 中转，代码量最小；按量单价略高于阿里云，适合小规模快速试跑 |
| **百度智能云内容审核（图像审核）** | 涉黄、暴恐、违禁、广告、涉政人物/敏感、二维码、恶心图像等，按勾选维度叠加 | 个人实名认证通常一次性赠送 **`5,000 次`**（有效期约 1 个月，QPS=1） | 基础服务 `2.5 元 / 万次` + 各维度费（涉黄 `3`、暴恐 `4`、违禁 `4`、涉政人物 `8`、涉政敏感 `8`）；核心组合约 **`29.5 元 / 万张`**，精简项约 `15–20 元 / 万张` | 约 **`2.3–4.4 元 / 月`** | HTTP/REST 提交 Base64 图像 | 初期试用额度大，但维度叠加计费需仔细核对勾选项，否则单价高于阿里云基础版 |

### 2. 推荐接入与降本防爆策略

考虑到校园失物招领的实际体量（日均图片通常在几十至一两百张，月费用仅数元级别），推荐采用**「可插拔接口 + 预算硬熔断」**设计，初期无需强制绑定某一家：

- **统一抽象**：在 `internal/moderation` 定义 `ImageModerator` 接口（输入净化重编码后的图片字节与 SHA-256，返回 `Pass`、`Review`、`Block` 或 `Unavailable` 与固定标签），提供三个内置实现：
  1. `noop`：**已确定为初期默认模式**，先以敏感词拦截 + 举报自动折叠 + Webhook 人工提醒观察真实发帖量，后续按需在配置中热切至 `aliyun_green` 或 `tencent_ims`；
  2. `aliyun_green`：对接阿里云内容安全增强版（首选长期生产实现）；
  3. `tencent_ims`：对接腾讯云 IMS（备选极简 Base64 接入实现）。
- **四级调用漏斗（兼顾效果与账单安全）**：
  1. **零成本前置过滤**：先完成 PoW、限流、文本敏感词、图片魔数、尺寸与解压校验以及重编码，任何前置失败都不调用付费审图接口。
  2. **哈希缓存复用**：对重编码后的图片计算 `SHA-256`，命中 `image_moderation_cache` 且未过期时直接复用结论，避免同一张图重复计费。
  3. **日/月硬调用预算阀**：默认配置日上限 `200 次`、月上限 `3,000 次`（可在管理后台调整），通过 `moderation_quota` 原子递增校验。按阿里云 `15 元 / 万张` 计算，即便极端情况下全月打满硬上限，最高账单也被锁死在约 `4.5 元 / 月`。
  4. **故障与超限降级**：第三方返回 `Block` 时直接拒绝该次发帖并删除暂存图片，返回固定提示 `CONTENT_BLOCKED`；返回 `Review`、超出预算阀或上游超时/不可用时，**不直接放行也不丢失正常用户投稿**，自动置为 `PENDING_REVIEW` 进入人工待审队列并发送管理员 Webhook 提醒。
- **云侧双保险**：在云账号控制台同步开启按量付费费用预警与账户余额限制，配合低权限 RAM 子账号（仅授予内容安全调用权限，禁止全账单管理权限）。

### 3. 帖子审核与流转状态机

```mermaid
stateDiagram-v2
    [*] --> PUBLISHED: 正常模式 + 过词库 + 审图 Pass/noop
    [*] --> PENDING_REVIEW: 全量先审模式 / 命中灰词 / 审图 Review 或超预算降级
    [*] --> REJECTED: 命中拦截词 / 审图 Block
    PENDING_REVIEW --> PUBLISHED: 管理员审核通过
    PENDING_REVIEW --> REJECTED: 管理员拒绝并删图
    PUBLISHED --> FOLDED_BY_REPORTS: 不同来源举报达到阈值（默认 3）
    FOLDED_BY_REPORTS --> PUBLISHED: 管理员核实无误后恢复
    FOLDED_BY_REPORTS --> REMOVED: 管理员确认违规并删图
    PUBLISHED --> RESOLVED: 发布者持凭证标记已找回/已归还
    FOLDED_BY_REPORTS --> RESOLVED: 发布者持凭证标记已找回/已归还
    PUBLISHED --> REMOVED: 管理员或发布者删除
    PENDING_REVIEW --> REMOVED: 发布者撤回删除
    PUBLISHED --> [*]: 满 7 天自动硬删除
    PENDING_REVIEW --> [*]: 满 7 天自动硬删除
    FOLDED_BY_REPORTS --> [*]: 满 7 天自动硬删除
    RESOLVED --> [*]: 满 7 天自动硬删除
    REJECTED --> [*]: 立即删图，定时清理记录
    REMOVED --> [*]: 立即删图，定时清理记录
```

说明：举报自动折叠后，帖子立即从公开列表与详情接口隐藏，图片接口同步返回 `404`；发布者在「我发布的」中仍可见到「已被举报，等待复核」状态并可主动删除。管理员执行「拒绝」或「下架」时立即删除磁盘图片文件。

## 七、共享源码场景下的抗攻击与纵深防御设计

**核心安全前提**：`:feature:lost-found` 位于公开仓库共享源码中，攻击者可完整阅读 API 路径、参数结构、客户端校验逻辑与 PoW 算法。**严禁在 Android 客户端内置任何被假设为「不可提取」的固定 API Key、HMAC 签名密钥或「客户端专属秘钥」**。一切防刷、权限、容量与账单保护必须由服务端独立强制执行。

设计七道纵深防线：

### 1. 边缘、防火墙与反向代理加固
- 阿里云轻量防火墙仅开放 `80/443` 及受控 SSH；数据库与 Go 后端仅绑定本机回环地址。
- 反代强制 TLS 1.2+，配置严格请求体上限（`20 MiB`，覆盖 `3 × 5 MiB` 图片与表单开销）、Header 大小上限、读写超时（如读取 Header `5 s`、读取 Body `15 s`、响应 `15 s`、空闲 `60 s`）及每连接并发限制，抵御 Slowloris 慢速连接耗尽攻击。
- 若出现针对源站的 DDoS/CC 流量，将 `lostfound.upcpocket.cn` 切换至具备 WAF 与 CC 防护能力的国内 CDN 后方并收紧防火墙仅放行回源 IP。

### 2. 无登录写请求防刷：短时效签名挑战 + 轻量 PoW + 单次 `nonce`
- 所有匿名写操作（发帖 `POST /api/v1/posts`、举报 `POST /api/v1/posts/{id}/reports`）必须先调用 `GET /api/v1/challenge` 获取短时效挑战 JSON（`challengeId`、`nonce`、`difficulty`、`issuedAt`、`expiresAt` 与服务端 `HMAC` 签名，有效期 `120 s`）。
- 客户端在后台线程计算满足 `SHA-256(challengePayload + ":" + solution)` 前导 `difficulty` 个零比特的 `solution`。常规难度（如 `16–18 bit`）在现代手机上静默耗时约 `50–150 ms`，用户几乎无感知，但可大幅抬高自动化脚本的并发灌水成本。
- 服务端校验 HMAC 签名与有效期，并在内存去重表（容量有界、随过期时间淘汰）中以 `nonce` 执行原子消费，严格防止重放。遇攻击时，管理员可在后台即时上调 `difficulty`（如提至 `20–22 bit`）。

### 3. 多级内存限流与全局新增上限
- 仅在内存中维护按「来源 IP 摘要」和「`/24`（IPv6 `/64`）网段摘要」双维度的令牌桶（采用固定容量 LRU 自动回收，防攻击者用海量 IP 打爆内存）。
- 初始默认阈值（均可在服务端配置热调）：

| 接口类别 | 单 IP 默认限制 | `/24` 网段默认限制 | 说明 |
| --- | --- | --- | --- |
| 列表浏览 / meta / 图片 | `60 次 / 分钟` | `300 次 / 分钟` | 正常分页与滚动零阻力；防高频爬虫 |
| 详情查看（含联系方式） | `20 次 / 分钟`、`120 次 / 小时` | `120 次 / 分钟` | 专门抑制批量爬取学生联系方式 |
| 获取 PoW 挑战 | `10 次 / 分钟` | `40 次 / 分钟` | 防止恶意空耗挑战接口 |
| 发布帖子 | `3 次 / 小时`、`8 次 / 天` | `15 次 / 小时` | 考虑校园统一出口 NAT，网段阈值留出合理余量 |
| 举报帖子 | `10 次 / 小时` | `30 次 / 小时` | 同源对同一帖子永久仅计 1 次 |

- **全局保护阀**：默认每小时全站最多接收 `60` 条新帖；若触发上限，自动暂停新发帖并返回 `RATE_LIMITED`，同时触发管理员 Webhook 告警（由管理员决定是否放宽阈值或切入应急模式）。
- **校园 NAT 兼容性提示**：高校校内 Wi-Fi 常共享少量出口公网 IP。网段与全局阈值应保留一定余量，避免误伤正常用户；若观察到某出口出现明显误伤，优先通过「提高 PoW 难度 + 放宽网段读限流」而非直接封禁网段处理。

### 4. 单请求原子上传与磁盘硬上限
- 严禁拆分为「先上传图片拿 ID、再发帖」的两段式接口，避免攻击者只刷上传接口耗尽磁盘而不发帖。
- `POST /api/v1/posts` 统一采用 `multipart/form-data` 在同一次请求中携带表单 JSON 与 `0–3` 张图片。校验、去重、审图、写入磁盘与事务入库全部成功才保留文件；任一步骤失败均在同一请求收尾时清理本次临时文件。
- 服务启动及每次带图发布前统计图片目录总占用，达到 `4 GiB` 硬配额时直接拒绝带图请求（返回 `STORAGE_QUOTA_EXCEEDED`），纯文字发布与浏览不受影响。

### 5. 图片解压炸弹防护与载荷净化
- 限制每张上传文件原始字节数 `≤ 5 MiB`（单次请求体 `≤ 18 MiB`），仅接受 JPEG、PNG、WebP 真实魔数头（不信任扩展名与客户端 `Content-Type`）。
- 完整解码前先调用 Go 标准库 `image.DecodeConfig` 预检宽高（单边 `≤ 6000 px`，总像素 `≤ 25 MP`），拦截恶意压缩的超大分辨率解压炸弹；单张 `25 MP` RGBA 解码内存峰值约 `≤ 100 MiB`，配合最多 `2` 个并发解码槽位信号量可将图片解码峰值控制在约 `200 MiB` 以内，保护 2 GiB 机器不发生 OOM。
- 通过校验后强制重新解码并编码输出两份副本：展示图（最长边 `≤ 1440 px`、质量 `82`，确保校园卡与证件小字清晰可读）与缩略图（最长边 `≤ 360 px`、质量 `78`），可统一输出为 WebP 或 JPEG（优先 JPEG/WebP 标准库兼容方案，避免引入不安全的 C 解码器）。**重编码过程彻底剥离全部 EXIF、拍摄时间与 GPS 经纬度信息**。
- 存储文件名使用随机 UUID，禁止路径拼接用户原始文件名；图片响应固定输出 `Content-Type`、`X-Content-Type-Options: nosniff`、`Content-Security-Policy: default-src 'none'` 与 `Content-Disposition: inline`。

### 6. 审图账单熔断（Cost-Bomb Guard）
- 严格执行第六章所述「零成本前置过滤 → SHA-256 短期结果缓存 → 日/月原子硬配额 → 超限转人工待审」流程，确保任何攻击都不会触发无上限的云审图扣费。

### 7. 管理后台加固、一键应急模式与告警
- **认证与防爆破**：管理后台要求独立强口令（Argon2id 哈希存储），推荐叠加 TOTP 动态口令（二期可选但预留字段）；登录接口单独限流（如 5 次失败锁定 15 分钟）；会话采用 `HttpOnly; SameSite=Strict; Secure` Cookie，所有写操作强制校验 CSRF Token。
- **4 档全局应急模式**（手机打开管理网页点一次即时热生效，无需重启服务）：
  1. `NORMAL`：先发后审 + 敏感词拦截 + 举报自动折叠（日常模式）。
  2. `PRE_REVIEW_ALL`：全量先审后发（遭遇敏感内容集中冲击时切换）。
  3. `TEXT_ONLY`：暂停带图发布，仅保留纯文字发布（遭遇图片攻击或审图额度耗尽时切换）。
  4. `READ_ONLY`：全站只读维护模式，暂停一切发帖与举报（遭遇高强度攻击或维护时止损）。
- **异步 Webhook 告警**：支持配置飞书、钉钉、Bark 或通用 HTTPS Webhook，在出现待审帖、帖子被举报折叠、触发全局新增上限、磁盘接近 `80%`、审图额度接近 `80%` 时推送脱敏摘要（不含学生联系方式与正文全文），并对同类告警设置冷却窗口（如 10 分钟内最多 1 条）防消息轰炸。

## 八、HTTP API 契约草案

所有响应均为 UTF-8 JSON（图片输出接口除外），公开端响应头默认设置 `Cache-Control: no-store`（图片接口除外，按不可变 UUID 设置强缓存），管理端全部响应强制 `Cache-Control: no-store` 与 `X-Frame-Options: DENY`。

### 1. 学生公开接口（`/api/v1/*`）

| 方法与路径 | 请求要点 | 响应要点 | 说明 |
| --- | --- | --- | --- |
| `GET /api/v1/meta` | 无 | `serviceMode`、`imagesAllowed`、`maxImages`、`categories`、`campuses`、`powDifficulty`、`retentionDays` | 客户端进页时读取运行状态与动态能力 |
| `GET /api/v1/challenge` | 无 | `challengeId`、`nonce`、`difficulty`、`issuedAt`、`expiresAt`、`signature` | 获取一次性 PoW 挑战 |
| `GET /api/v1/posts` | 查询参数：`type`、`campus`、`category`、`q`（可选，长度 `≤ 32`）、`cursor`、`limit`（默认 `20`，最大 `30`） | `items[]`（不含完整 `contact`）、`nextCursor` | 仅返回 `PUBLISHED` 且未过期记录 |
| `GET /api/v1/posts/{id}` | 路径 UUID | 完整详情、`contact`、`pickupLocation`、`images[]`（含 `thumbUrl`/`fullUrl`） | 仅返回 `PUBLISHED` 且未过期记录；独立频控 |
| `POST /api/v1/posts` | `multipart/form-data`：Header 含 PoW 证明（`X-PoW-Challenge`、`X-PoW-Solution`）；Part `payload` 为 JSON；Part `images` 为 `0–3` 张文件 | `id`、`status`、`createdAt`、`expiresAt`、`manageToken`（一次性明文）、`notice` | 原子创建；若命中 `PENDING_REVIEW`，明确告知「已提交，等待审核」 |
| `POST /api/v1/posts/{id}/resolve` | Header `X-Manage-Token` | `id`、`status`（`RESOLVED`）、`resolvedAt` | 发布者标记「已找回 / 已归还」，立即从公开列表下架 |
| `DELETE /api/v1/posts/{id}` | Header `X-Manage-Token` | `deleted: true` | 发布者主动删除并立即清除关联图片 |
| `POST /api/v1/posts/{id}/reports` | Header 含 PoW 证明；JSON `reasonCode`（`SPAM`/`INAPPROPRIATE`/`SCAM`/`PRIVACY`/`OTHER`）、可选 `note`（`≤ 120` 字） | `accepted`、`folded` | 同源去重；达阈值自动转 `FOLDED_BY_REPORTS` |
| `POST /api/v1/my-posts/status` | JSON `items[]`（最多 20 项，每项 `id` + `manageToken`） | `items[]`（每项 `id`、`status`、`expiresAt`、`reportCount`） | 「我发布的」同步审核、折叠、过期状态；不返回错误令牌的详细原因 |
| `GET /api/v1/images/{id}` | 查询参数：`size=thumb\|full`（默认 `thumb`） | 二进制图片流 + 安全响应头 + `Cache-Control: private, max-age=3600` | 仅当所属帖子 `PUBLISHED` 且未过期时输出；否则返回 `404` |

### 2. 管理端接口（`/admin` 与 `/admin/api/v1/*`）

- `GET /admin`：返回由 `go:embed` 内置的极简响应式管理页（适配手机浏览器快速点审）。
- `POST /admin/api/v1/login` / `POST /admin/api/v1/logout` / `GET /admin/api/v1/session`。
- `GET /admin/api/v1/overview`：返回在线帖数、待审数、被举报折叠数、近 1 小时新增数、图片目录已用/配额、当日与本月审图调用数/配额、当前 `serviceMode` 与 `powDifficulty`。
- `GET /admin/api/v1/posts`：按 `status`（`PENDING_REVIEW`、`FOLDED_BY_REPORTS`、`PUBLISHED`、`RESOLVED` 等）分页查看完整记录与举报原因统计（管理端查看图片走受保护 `/admin/api/v1/images/{id}`，允许审核未公开图片）。
- `POST /admin/api/v1/posts/{id}/action`：JSON `{ action: "APPROVE" | "REJECT" | "REMOVE" | "RESTORE", reasonCode }`。
- `GET / POST / DELETE /admin/api/v1/blocked-words`：敏感词表实时增删与热生效。
- `GET / POST / DELETE /admin/api/v1/bans`：按来源摘要或指定帖子的关联来源临时封禁/解封（默认可选 `1h`、`24h`、`7d`），避免管理页面直接长期展示明文学生 IP。
- `GET / PUT /admin/api/v1/settings`：热切换 `serviceMode`、`powDifficulty`、`reportFoldThreshold`、`maxPostsPerHour`、`imageModDailyCap`、`imageModMonthlyCap`。
- `GET /admin/api/v1/audit-logs`：分页查看脱敏管理操作记录。

### 3. 统一错误响应与固定错误码

错误响应格式统一为 `{ "error": { "code": "<ERROR_CODE>", "message": "<短中文提示>" }, "retryAfterSeconds": <可选> }`，严禁返回堆栈、SQL 错误原文或上游 SDK 原始报文。

固定错误码枚举：`INVALID_REQUEST`、`VALIDATION_FAILED`、`POW_INVALID`、`POW_EXPIRED`、`RATE_LIMITED`、`SOURCE_BANNED`、`CONTENT_BLOCKED`、`IMAGE_TOO_LARGE`、`IMAGE_INVALID`、`IMAGE_LIMIT_EXCEEDED`、`STORAGE_QUOTA_EXCEEDED`、`IMAGES_DISABLED`、`SERVICE_READ_ONLY`、`POST_NOT_FOUND`、`POST_EXPIRED`、`INVALID_MANAGE_TOKEN`、`ALREADY_REPORTED`、`INTERNAL_ERROR`。

## 九、Android 客户端 `:feature:lost-found` 模块设计

### 1. Gradle 依赖与边界

- 在 [settings.gradle.kts](../../settings.gradle.kts) 新增 `include(":feature:lost-found")`。
- **不列入** [build.gradle.kts](../../build.gradle.kts) 的 `editionModules`，直接作为共享源码模块供 `publicOss` 与 `privateFull` 共用。
- 允许的内部直接依赖：`:core:plugin-api`、`:core:plugin-ui`、`:core:designsystem`、`:core:platform`；外部依赖仅复用版本目录已有 `okhttp`、`kotlinx-serialization-json`、`kotlinx-coroutines-android` 与 Compose / Material 3。严禁依赖 `:app`、任何兄弟 `:feature:*`、`:core:account`、`:core:account-api` 或 `:core:upc-auth`，确保 `checkModuleBoundaries` 直接通过。
- 服务端基础地址默认固定为 `https://lostfound.upcpocket.cn`，仅在 `BuildConfig.DEBUG` 下支持通过本地配置覆写为开发测试地址；Release 构建禁止使用明文 HTTP 或任意外部覆盖。

### 2. 插件注册、入口与首页固定

- 插件标识：`PluginId.parse("lostfound")`，版本 `"1.0.0"`，稳定路由 `PluginRouteId.parse("lostfound.home")`，入口 `UiEntryId.parse("lostfound.home")`。
- 服务目录贡献：`UiSurface.SERVICE_DIRECTORY`、`UiCategory.GENERAL`（「常用工具」）、标题「失物招领」、副标题「寻物与拾物信息（保留 7 天）」、关键词 `失物招领 寻物 拾物 丢东西 捡到 校园卡`。
- **默认不占首页**：不加入 [UiPrefsStore.kt](../../app/src/main/java/com/upcpocket/app/data/prefs/UiPrefsStore.kt) 的 `DEFAULT_PINNED_SERVICES`；用户在「服务」页点图钉即可固定到首页「常用服务」。
- 宿主装配：在 [AppGraph.kt](../../app/src/main/java/com/upcpocket/app/core/AppGraph.kt) 注册 `LostFoundPlugin`，并注入 `preferredCampus`（`TANGDAOWAN` / `GUZHENKOU` / `ALL`）作为默认筛选校区与发布页初始校区。
- **筛选标签顺带优化**：[ServicesScreen.kt](../../app/src/main/java/com/upcpocket/app/ui/services/ServicesScreen.kt) 目前顶部筛选胶囊仅包含「全部 / 学习与空间 / 校园生活 / 校务与成长 / 官方网页」，「常用工具」仅在「全部」与搜索结果中出现。加入失物招领后「常用工具」下已有「小石子」与「失物招领」两项，实施阶段可一并评估补上「常用工具」筛选胶囊。

### 3. 页面结构与交互

- **主列表页（`lostfound.home`）**：
  - 顶部栏：标题、切换「我发布的」入口、发布按钮（FAB 或胶囊主按钮，兼容悬浮留白）。
  - 筛选区：类型分段（「全部 / 寻物 / 招领」）、校区切换（「全部 / 唐岛湾 / 古镇口」，由常用校区初始化）、物品分类横向筛选胶囊与关键词搜索栏。
  - 状态展示：严格区分「加载中骨架屏」「有效空列表」「离线/网络失败（支持重试）」「只读维护提示」「限流提示」。下拉刷新与触底游标分页加载。
  - 列表卡片：类型徽标、标题、校区 + 物品分类、地点摘要、相对时间（含剩余保留天数如「剩 5 天」）、首张缩略图；不在列表直接暴露完整联系方式。
- **详情页 / 底部面板**：
  - 展示完整说明、可全屏缩放预览的图片（最多 3 张）、遗失/拾获地点、联系方式（提供「一键复制」按钮，避免误触拨号）与招领暂存/领取地点。
  - 右上角提供「举报」入口（弹出固定原因选择框，静默完成 PoW 提交并反馈成功或已折叠状态）。
  - 若当前设备持有对应 `manageToken`，底部显示「已找回 / 已归还」与「删除」两个带二次确认的操作按钮。
- **发布页**：
  - 类型（寻物 / 招领）、校区、物品分类、标题、遗失/拾获地点、选填描述与大致时间。
  - 联系/领取动态校验：切至「寻物」时联系方式必填；切至「招领」时「联系方式」与「暂存/领取地点」至少填一项，并给予简短提示。
  - 图片选取：复用 [CustomBackgroundStore.kt](../../app/src/main/java/com/upcpocket/app/data/prefs/CustomBackgroundStore.kt) 的无权限思路，调用系统 `PickMultipleVisualMedia(3)` 照片选择器，零相册/存储权限；支持用户直接选取手机 `10–25 MB` 高像素 JPEG/PNG/HEIC 原图。选中后在后台线程通过 Android 12+（API 31+）系统 `ImageDecoder` 解码时直接下采样至最长边 `≤ 1440 px`（避免原图整张进内存导致 OOM，并自动按 EXIF 旋转扶正），随后使用系统内置 `Bitmap.CompressFormat.WEBP_LOSSY`（必要时回退 JPEG）执行多档质量自适应压缩（如 `82 → 74 → 66` 阶梯压控，目标 `≤ 600 KiB`、硬上限 `≤ 1.5 MiB`）。常规 `10 MB` 手机实拍可压至约 `200–500 KiB` 且文字依然清晰，无需引入额外压缩库，不增加 APK 体积或第三方许可面，支持预览与移除。若 `meta.imagesAllowed == false`（服务端切至 `TEXT_ONLY` 或磁盘满），禁用选图并显示清晰原因。
  - 隐私提示：表单底部固定短提示「内容将公开展示并在 7 天后自动删除，请勿填写身份证、银行卡等敏感信息」。
  - 提交阶段：先静默拉取挑战并完成 PoW 计算，再单请求 `multipart/form-data` 提交；若返回 `PENDING_REVIEW`，明确提示「信息已提交，正在审核中，可在『我发布的』查看进度」。

### 4. 图片加载与有界缓存

- 为避免引入新的第三方图片加载库（如 Coil/Glide）、增大 APK 体积及额外许可核验负担，模块内封装轻量加载器：`OkHttp` 请求 + 内存 `LruCache`（按可用堆有界限制，如 `16 MiB`）+ `cacheDir/lost-found-images/` 私有磁盘缓存（上限 `32 MiB`，按 LRU 与 7 天过期自动清理）。
- 使用 `ImageDecoder` / `BitmapFactory` 按目标显示尺寸采样解码，严禁加载原始大图进主内存；离页取消未完成的图片请求。

### 5. 外观适配、本机存储与诊断边界

- **四套外观兼容**：沿用 `core:designsystem` 通用控件（`LodyGlassScaffold`、`CampusTopAppBar`、`GlassCard`、`CampusSegmentedTabs`、`CampusFilterChip`、`GlassOutlinedTextField`、`CampusButton`），完整兼容「石油大学」「Material 3」「液态玻璃」「晶透玻璃」及深浅色模式。
- **本机管理凭证存储**：保存在 `noBackupFilesDir/lost-found/my-posts-v1.json`，读写使用临时文件原子替换并做损坏回退保护；不包含任何账号标识或明文图片。
- **诊断边界**：若接入诊断埋点，仅允许记录固定模块、固定动作（列表/详情/发布/举报/删除/标记解决）与固定结果枚举、HTTP 状态码与耗时；严禁记录标题、描述、地点、联系方式、图片路径、搜索关键词、请求/响应正文或 `manageToken`。

## 十、分阶段实施计划与验收边界

| 阶段 | 交付范围 | 最小必要验证 |
| --- | --- | --- |
| **阶段一：Go 后端与管理台** | `services/lost-found/` 独立工程、SQLite WAL 迁移、PoW/限流/磁盘配额、图片校验与去 EXIF 重编码、`ImageModerator` 抽象（`noop` + `aliyun_green` / `tencent_ims` 适配）、7 天硬删除定时任务、嵌入式响应式管理页、Container/systemd 部署资产 | `go test ./...` 覆盖：必填校验、招领二选一、7 天过期过滤与物理删图、PoW 校验/防重放、敏感词与举报折叠阈值、图片魔数/解压炸弹拒绝、审图预算硬熔断、匿名 `manageToken` 权限隔离、应急模式切换 |
| **阶段二：服务器部署与联调** | 在阿里云轻量服务器配置子域名 DNS、Caddy/Nginx HTTPS、防火墙规则、环境变量密钥、日志轮转与可选云审图/Webhook；验证证书自动续期与备份恢复流程 | `curl` 实测 HTTPS/TLS、未经认证访问管理端拒绝、上传带 EXIF 样本后回查确认剥离、单次图片与磁盘配额限流验证、管理端切换应急模式即时生效 |
| **阶段三：Android 客户端接入** | `:feature:lost-found` 模块、`AppGraph` 装配、可选 `ServicesScreen`「常用工具」筛选胶囊、同步更新 `ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md`、`docs/m5/README.md` 与 `ADR 012` | `checkModuleBoundaries`、`:feature:lost-found:testDebugUnitTest`（表单校验、PoW 计算、序列化与固定错误映射、`manageToken` 存储与过期清理）、`:app:lintPublicOssDebug` 与 `:app:assemblePublicOssDebug` |
| **阶段四：2.2.4 真机冒烟验收** | 签名 Release 覆盖安装冒烟，按实际风险核对公网真实服务联调与离线降级路径 | 真机确认：服务页按需进入与固定到首页、发布寻物与纯领取地点招领、选图压缩与预览、举报达阈值自动折叠、本机「我发布的」标记已归还/删除、四套外观及深浅色展示、管理台手机端审核与一键只读止损 |

### 已确认细节与启动前项

1. **子域名名称**：已确定采用 `lostfound.upcpocket.cn`。
2. **第三方审图初期模式**：已确定上线初期启用 `noop`（敏感词拦截 + 举报自动折叠 + Webhook 人工提醒）观察真实发帖量，保留 `aliyun_green` 与 `tencent_ims` 适配器按需热切。
3. **启动条件**：确认保持 Go 模块化单体栈后，即可启动阶段一 `services/lost-found/` 开发（若更偏好 Python FastAPI 或 Kotlin Ktor 等其他技术栈，可在编码前调整）。

> 本设计不涉及学校 CAS 登录或任何校内受保护接口；以上单测、本地构建与真实服务端联调结论在实施时须分开记录。
