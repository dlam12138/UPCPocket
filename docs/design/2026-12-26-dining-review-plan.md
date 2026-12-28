# UPC Pocket 2.2.4 食堂评价架构与安全设计计划

日期：2026-12-26。状态：**Go 后端（Go `1.26.0`）已上线 `https://dining.upcpocket.cn`，接通阿里云 DirectMail `465` TLS 与 v2 统一社区认证并接入 `admin-hub`（公网 `/admin` 与 `/internal` 已封禁返回 `404`），Android `:core:community-auth` 与 `:feature:dining` 已接入并通过本地单测；待 `2.2.4` 真机冒烟验收**。

依据：[架构](../../ARCHITECTURE.md)、[内部契约](../../API.md)、[开发规范](../../AGENTS.md)、[隐私与数据说明](../PRIVACY.md)、[中文技术文档规范](../DOC-STYLE.md)、[ADR 001](../adr/001-module-and-plugin-boundaries.md)、[ADR 003](../adr/003-data-ownership-and-schema-compatibility.md)、[ADR 011](../adr/011-public-source-closed-interfaces.md)、[ADR 012](../adr/012-lost-and-found-community-service.md)、[2.2.4 失物招领设计计划](2026-12-25-lost-and-found-plan.md)、[PR #92 交接说明](../../handoff/2026-12-25-dining-floorplan-ui/README.md)与 [PR #93 交接说明](../../handoff/2026-12-25-zhushan-dining-apple-ui/README.md)。

## 一、元信息与背景

本方案为 UPC Pocket `2.2.4` 拟引入的「食堂评价」功能定义独立 Go 后端、校园邮箱验证码认证与 SMTP 防滥用机制、PR #93 珠山餐厅 2F / 3F 种子数据及后端托管封面图方案、薄审核与纵深防御、HTTP API 契约，以及 `:feature:dining` 客户端与宿主底栏开关集成方案。本阶段仅产出设计文档，不改动业务源码、不构建 APK、不触发学校认证，也不涉及部署或发布操作。

以下核心产品与技术决策已确认：

- **后端技术栈与部署载体**：复用 [services/lost-found](../../services/lost-found/README.md) 的 Go 模块化单体栈（当前 `go.mod` 为 Go `1.26.0` + `modernc.org/sqlite` WAL 双池 + `go:embed` 管理台），新增独立目录 `services/dining/`（不纳入根 Android Gradle 构建），与失物招领共同部署在同一台阿里云轻量应用服务器（华北 1 青岛，Debian 12，2 vCPU / 2 GiB 内存 / 40 GiB ESSD）上，使用独立子域名 `dining.upcpocket.cn`、独立端口、独立 SQLite 数据库与独立密钥。
- **校园邮箱验证码注册（零学校账号耦合）**：浏览平面图、档口列表、菜品与已发布评价无需登录；发布、编辑、删除评价以及点赞、举报和云端收藏同步要求登录。账号体系采用独立注册，通过学校邮箱（`@s.upc.edu.cn` 与 `@upc.edu.cn`）接收 6 位验证码校验在校身份（需配置 SMTP），与 `core:account` 及学校 CAS 认证彻底隔离。
- **独立底栏入口与设置开关**：底栏默认开启「食堂」Tab（默认顺序为「首页 / 课表 / 服务 / 食堂 / 专注」），并在「设置 → 应用」提供「底栏显示食堂评价」开关。关闭开关后底栏恢复 4 项，同时保留「服务 → 校园生活 → 食堂评价」入口（以二级页方式打开）。
- **UI 蓝本与首期范围**：Android 客户端采用 PR #93 竖向重构交互原型（`handoff/2026-12-25-zhushan-dining-apple-ui/zhushan-dining-guide-apple.html`）作为主要蓝本，落地「真实地形 / 列表图览」双视图与三段式 Bottom Sheet。首期预置珠山餐厅 2F（`17` 个展示单元 / `20` 个编号档口 / `34` 道参考菜品，全部 `OPEN`，含顶排称重自选长台与隔断民族餐厅）与 3F（`23` 个展示单元 / `25` 个编号档口 / `23` 道参考菜品，其中 `19` 个 `OPEN`、`1` 个 `CLOSED`、`3` 个 `EMPTY`），合计 `40` 个展示单元、`57` 道参考菜品与 `40` 张已去除 EXIF 的实拍封面图（解码后合计约 `1.69 MiB`）。数据模型预留多校区、多食堂与多楼层扩展能力。
- **封面图后端托管**：PR #93 的 `40` 张档口实拍封面图由后端目录接口（`/api/v1/catalog/photos/{id}`）托管，客户端按有界磁盘缓存读取；不打入 APK，以保持安装包体积精简并支持后续后台直接更换门店图。
- **评价能力与真实评分口径**：支持三维评分（`口味口碑` / `性价比` / `出餐速度`，1–5 整数星）、文字短评（`5–500` 字）、选填人均消费与推荐菜，以及选填 `0–3` 张实拍图（客户端无权限选取与自适应压缩，服务端重编码剥离 EXIF / GPS）。档口初始综合分、各维度均分与评价数一律从真实 `0` 开始（界面显示「暂无评价」），严禁将 PR #93 原型中的演示评分与虚构评论数作为真实数据预置。

## 二、系统边界、隐私与合规前提

1. **三方物理与进程隔离**：本服务独立于仓库既有校方账密托管试点工程 [backend/README.md](../../backend/README.md)（Spring Boot + PostgreSQL），也独立于公开匿名社区服务 [services/lost-found](../../services/lost-found/README.md)。`services/dining/` 使用独立目录、独立 Go 进程（监听 `127.0.0.1:8081`）、独立 SQLite 数据库、独立图片存储目录、独立管理员凭据与独立加密密钥，不共用数据库、端口或签名密钥。
2. **共享源码与学校账号零耦合**：Android 客户端模块 `:feature:dining` 位于共享源码（`publicOss` 与 `privateFull` 共用，不列入 [build.gradle.kts](../../build.gradle.kts) 的 `editionModules`），严禁依赖 `:core:account`、`:core:account-api` 或 `:core:upc-auth`，不读取学号、密码、CAS 会话或任何校内闭源接口。更换、改密或删除学校账号不会清除食堂评价登录态或本机收藏；App 启动、首页渲染与 Pager 相邻页预加载不发起任何主动网络请求，严格受 `LocalPluginPageActive` 门控。
3. **全局强制 HTTPS**：继续遵守 [AndroidManifest.xml](../../app/src/main/AndroidManifest.xml) 与 [network_security_config.xml](../../app/src/main/res/xml/network_security_config.xml) 中的 `usesCleartextTraffic="false"` 与 `cleartextTrafficPermitted="false"` 约束。Release 构建仅允许连接 `https://dining.upcpocket.cn`，不降低 TLS 策略，服务端亦不返回明文 HTTP 图片地址。
4. **学校邮箱零明文存储**：服务端仅使用学校邮箱完成一次性校验与登录检索，**数据库不写入明文邮箱**。`users` 表与 `email_otp_codes` 表只保存基于服务端独立密钥计算的 `email_hash = HMAC-SHA256(EMAIL_HASH_SECRET, normalized_email)`；验证码仅存 `SHA-256(code)` 摘要；来源 IP 仅以独立密钥计算的 `HMAC-SHA256` 摘要用于限流、举报去重与临时封禁。服务端日志、管理后台与审计记录严禁输出明文邮箱、验证码、口令或会话令牌。
5. **实施阶段必同步文档清单**：进入编码与 `2.2.4` 发布准备时，须同步更新以下仓库资料：
   - [隐私与数据说明](../PRIVACY.md)：披露独立自建食堂评价后端（`dining.upcpocket.cn`）、校园邮箱仅存单向 HMAC 摘要不存明文、评价公开范围、图片去 EXIF 处理、独立 Keystore 会话存储及与学校统一账号彻底隔离的边界。
   - [架构](../../ARCHITECTURE.md)：登记 `:feature:dining` 模块与独立服务目录 `services/dining/`，更新宿主底栏 4/5 栏可切换机制与数据所有权表。
   - [内部契约](../../API.md)：登记插件 ID `dining`、路由 `dining.home`、底栏贡献顺序及服务目录入口契约。
   - [M5 入口映射](../m5/README.md)：记录默认底栏「食堂」入口、关闭开关后的「服务 → 校园生活 → 食堂评价」回退路径。
   - 新增架构决策记录 `docs/adr/013-dining-review-service-and-email-auth.md`（递增于 [ADR 012](../adr/012-lost-and-found-community-service.md) 之后）：记录独立食堂评价服务引入、邮箱零明文哈希认证、SMTP 成本防护与可开关底栏设计取舍。

## 三、部署拓扑与独立 Go 服务目录

面向现有 2 vCPU / 2 GiB 内存 / 40 GiB ESSD 的阿里云轻量应用服务器，且需与 `services/lost-found/` 同机共存，服务继续遵循极低内存常驻与强资源硬上限原则。

```mermaid
flowchart LR
    A["Android 客户端 (:feature:dining)"] -->|"HTTPS / TLS 1.2+"| B["反向代理 (Caddy)"]
    W["管理员手机或桌面浏览器"] -->|"HTTPS / 管理端强认证"| B
    B -->|"仅本机回环 127.0.0.1:8081"| C["Go 单二进制服务 (services/dining)"]
    C --> D[("SQLite (WAL 双池)")]
    C --> E["封面图目录 (256 MiB) + 评价图目录 (4 GiB)"]
    C -->|"TLS 465 / 587 (受日配额熔断)"| S["SMTP 邮件服务"]
    C -->|"可选同步调用 (受预算阀约束)"| F["第三方审图 API"]
    C -->|"异步节流告警"| G["管理员 Webhook"]
```

### 1. 目录结构规划

独立于根 [settings.gradle.kts](../../settings.gradle.kts)，不打入 APK：

```text
services/dining/
├── go.mod
├── go.sum
├── Dockerfile
├── docker-compose.yml
├── .env.example
├── README.md
├── cmd/
│   └── server/main.go             # 服务启动与 gen-secret / hash-password / import-seed 子命令
├── internal/
│   ├── config/                    # 环境变量加载、SMTP 与多级配额强制校验
│   ├── domain/                    # 实体、枚举、邮箱规范化、评分/表单校验与固定错误码
│   ├── catalog/                   # 目录查询、layout_json 校验、ETag 与封面图元数据
│   ├── store/                     # SQLite WAL 单写四读池、迁移、事务评分聚合与清理任务
│   ├── security/                  # HMAC 摘要、PoW 防重放、LRU 令牌桶、Argon2id 与双会话体系
│   ├── mailer/                    # net/smtp TLS 邮件发送抽象（smtp / noop）与日配额熔断
│   ├── media/                     # 魔数检测、解压炸弹预检、有界并发重编码去 EXIF 与双目录配额
│   ├── moderation/                # Aho-Corasick 内置两档敏感词、热词表与 ImageModerator 抽象
│   ├── notify/                    # 异步节流 Webhook 告警（不含邮箱、验证码与评价全文）
│   └── httpapi/                   # 公开目录/认证/评价 API、管理 API 与 embed 静态管理页
├── scripts/
│   └── import_zhushan_seed.py     # 离线从 PR #93 HTML 提取 40 单元/57 菜品/40 封面图种子包
├── deploy/
│   ├── Caddyfile.example
│   └── dining.service.example
└── web/
    └── admin/                     # go:embed 内置响应式管理台（审核/目录/用户/配额/应急）
```

### 2. 同机共存与资源硬配额

| 配额项 | 建议默认上限 | 说明 |
| --- | --- | --- |
| 监听地址 | `127.0.0.1:8081` | 与 `services/lost-found/`（`127.0.0.1:8080`）分离，仅由 Caddy 对外暴露 HTTPS |
| Go 内存软上限 | `GOMEMLIMIT=384MiB`（可调至 `512MiB`） | 容器内存硬上限设为 `512m`（峰值留余量至 `768m`），CPU 上限 `1.0`；两个 Go 服务典型常驻内存合计约 `50–80 MiB` |
| SQLite 连接池 | 写池 `MaxOpenConns=1` / 读池 `MaxOpenConns=4` | 开启 `WAL`、`busy_timeout=5000`、`foreign_keys=ON`、`synchronous=NORMAL` |
| 封面图目录配额 | `256 MiB` | 存放目录与档口实拍封面图（首期 `40` 张合计约 `1.69 MiB`），独立于用户评价图 |
| 评价图目录配额 | `4 GiB` | 达上限时仅拒绝带图评价，保留纯文字评价、目录浏览与认证功能 |
| 备份与日志轮转 | 每日 `VACUUM INTO` 保留最近 `3` 份 | 独立于失物招领数据目录（`/var/lib/upcpocket-dining/`）；日志单文件上限 `50 MiB × 3` |

## 四、校园邮箱注册、会话管理与 SMTP 防滥用设计

### 1. 邮箱校验与零明文身份模型

- **域名白名单**：仅允许后缀为 `@s.upc.edu.cn` 与 `@upc.edu.cn` 的邮箱地址（整串转小写并去除首尾空白）。
- **防别名多号**：拒绝本地部分（`@` 之前）含 `+`、`..`、空白、控制字符或首尾为 `.` 的地址；要求本地部分仅由 `[a-z0-9._-]` 组成且长度在 `1–64` 之间，整体长度 `≤ 120`。
- **零明文存储**：服务端校验通过后立即计算 `email_hash = HMAC-SHA256(EMAIL_HASH_SECRET, normalized_email)`，仅以 `email_hash` 写入数据库进行唯一性约束、发信频控、登录与密码重置。内存中发送完 SMTP 后不持久化明文邮箱，不记入日志、报错或管理端响应。
- **可选学校域提示**：前端明确告知用户「此账号仅用于食堂评价，与学校统一认证密码相互独立，建议设置独立密码」。

### 2. 一次性验证码（OTP）规则

- **生成与存储**：使用密码学安全随机源生成 `6` 位数字验证码，数据库表 `email_otp_codes` 仅保存 `SHA-256(otp_salt + ":" + code)`（或带独立 `OTP_HASH_SECRET` 的 HMAC-SHA256），不保存明文验证码。
- **有效期与重试上限**：验证码有效期 `10 min`（`600 s`），用途分为 `REGISTER` 与 `RESET_PASSWORD`；同一用途重发会立即覆盖并作废旧验证码。单条验证码最多允许验证失败 `5` 次，达到上限后立即销毁。
- **防账号枚举**：`POST /api/v1/auth/send-code` 在 `REGISTER` 与 `RESET_PASSWORD` 场景下，只要格式与限流/PoW 通过均返回统一成功提示「如符合条件，验证码已发送」（对已注册邮箱在 `REGISTER` 场景或未注册邮箱在 `RESET_PASSWORD` 场景不透出存在状态，也不消耗额外 SMTP 额度发送误导性回执；注册最终提交或登录错误返回统一文案）。实际产品权衡若需明确提示「邮箱已注册」，应在上线前单独评估防枚举取舍并在管理配置中开关控制。

### 3. 口令与可吊销会话令牌

- **口令规则与哈希**：用户口令长度 `8–72` 字符，使用 `Argon2id` 加随机盐哈希存储（沿用 [services/lost-found](../../services/lost-found/go.mod) 的 `golang.org/x/crypto` 实现，并发与内存参数结合 2 GiB 主机调优，防止登录洪峰打满内存）。
- **不透明会话令牌**：登录或注册成功时，服务端生成 `32` 字节安全随机值并 Base64URL 编码作为 Bearer Token，数据库 `user_sessions` 仅存 `SHA-256(token)`。默认滚动有效期 `30` 天，单用户最多保留 `5` 个活跃设备会话（超出自动淘汰最旧会话）。
- **即时吊销**：用户主动登出、修改/重置密码、或管理员执行封号时，服务端立即删除或标记撤销对应会话记录，确保令牌立刻失效。
- **Android 加密存储**：客户端使用独立 Android Keystore alias `upcpocket.dining-auth.v1`（AES-256-GCM，随机 IV）加密保存会话令牌与最小非敏元数据（用户 ID、昵称、校区/状态与过期时间），写入 `noBackupFilesDir/dining/session-v1.enc`（排除系统云备份，不随学校账号清理删除）。

### 4. SMTP 适配与发信防滥用（Cost-Bomb Guard）

- **零额外依赖邮件模块**：`internal/mailer` 基于 Go 标准库 `net/smtp` 与 `crypto/tls` 实现通用 SMTP 适配，支持 `465` 隐式 TLS 与 `587` STARTTLS，兼容阿里云邮件推送、企业邮箱等服务；提供 `noop` 模式供本地开发与单元测试使用（生产配置 `APP_ENV=production` 时严禁启用明文打印验证码）。
- **强制前置验证与多级限流**：调用 `POST /api/v1/auth/send-code` 必须携带有效一次性 PoW 证明，并按如下顺序执行：
  1. 来源 IP / `/24` 网段封禁与全局 `READ_ONLY` 模式检查；
  2. 单 `email_hash` 冷却与上限：`1 次 / 60 s`、`5 次 / 24 h`；
  3. 单 `ip_hash` 限制：`5 次 / h`、`15 次 / 24 h`；
  4. 单 `/24`（IPv6 `/64`）网段限制：`30 次 / h`（预留校园统一出口 NAT 余量）；
  5. **全站日发信硬配额**：`daily_quotas` 表按 `smtp:YYYY-MM-DD` 原子递增，默认上限 `300 封 / 天`（管理后台可热调），达到 `80%` 触发 Webhook 告警，达到 `100%` 立即熔断并返回 `SMTP_QUOTA_EXCEEDED`。

## 五、领域模型、PR #93 种子数据与 SQLite WAL 表结构

### 1. PR #93 种子数据核对与离线导入

经核对 [zhushan-dining-guide-apple.html](../../handoff/2026-12-25-zhushan-dining-apple-ui/zhushan-dining-guide-apple.html)，实际数据规模如下：

| 楼层 | 拓扑类型 | 展示单元数 | 编号覆盖 | 参考菜品数 | 营业状态分布 | 内嵌实拍图 |
| --- | --- | ---: | --- | ---: | --- | --- |
| 珠山餐厅 `2F` | `self`（顶排整段称重自选长台 + 左侧大厅 + 民族餐厅独立隔墙区） | `17` | 自选区、`2-1~2-19`（含三联/双联窗合并） | `34` | `OPEN` `17` | `17` 张（含于总计） |
| 珠山餐厅 `3F` | `row4`（顶排单行 4 格 + 真实 L 型过道与右侧长列） | `23` | `3-1~3-25`（含双联窗合并） | `23` | `OPEN` `19`、`CLOSED` `1`、`EMPTY` `3` | `23` 张（含于总计） |
| **合计** | `2` 个楼层 | **`40`** | `45` 个物理窗口映射 | **`57`** | `OPEN` `36`、`CLOSED` `1`、`EMPTY` `3` | **`40` 张 JPEG，解码合计约 `1.69 MiB`** |

- **离线导入脚本** `scripts/import_zhushan_seed.py`：解析 PR #93 HTML 中的 `FLOORS` 与内嵌 JPEG，输出规范化 `seed.json` 与独立去 EXIF 图片目录，供服务端 `import-seed` 子命令幂等导入。
- **真实评分口径**：导入时严格丢弃原型 JS 中的演示评分（`score`）与虚构评论数（`reviews`），所有档口初始 `review_count = 0`、`avg_score = NULL`。

### 2. 核心表结构（SQLite WAL）

所有时间戳统一采用 UTC Unix 秒整数。

| 表名 | 主要字段 | 关键索引与约束 | 说明 |
| --- | --- | --- | --- |
| `campuses` | `id` (PK)、`name`、`sort_order`、`enabled` | 主键唯一 | 首期预置 `TANGDAOWAN` / `GUZHENKOU` |
| `canteens` | `id` (PK)、`campus_id` (FK)、`name`、`subtitle`、`sort_order`、`enabled` | `idx_canteens_campus(campus_id, sort_order)` | 首期预置 `zhushan`（珠山餐厅），后续可扩展其他食堂 |
| `floors` | `id` (PK)、`canteen_id` (FK)、`code`（如 `2F`）、`title`、`subtitle`、`top_type`（`self`/`row4`）、`layout_json`、`sort_order`、`enabled` | `UNIQUE(canteen_id, code)` | `layout_json` 描述分区、隔墙/门洞、过道提示与设施锚点 |
| `stalls` | `id` (PK)、`floor_id` (FK)、`section_id`、`group_index`、`is_top`、`code`、`short_name`、`full_name`、`zone`、`category`、`status`（`OPEN`/`CLOSED`/`EMPTY`）、`span_hint`（`normal`/`mid`/`tall`）、`ref_price`、`summary`、`cover_photo_id` (FK 可空)、`sort_order`、`avg_score`、`avg_taste`、`avg_value`、`avg_speed`、`review_count`、`updated_at` | `idx_stalls_floor(floor_id, is_top, sort_order)` | 评分聚合列仅在评价发布/修改/审核/折叠/删除事务内重算，确保严格一致 |
| `stall_dishes` | `id` (INTEGER PK)、`stall_id` (FK ON DELETE CASCADE)、`name`、`price_text`、`note`、`sort_order` | `idx_dishes_stall(stall_id, sort_order)` | 招牌菜与参考价目录 |
| `catalog_photos` | `id` (UUID PK)、`sha256`、`width`、`height`、`size_bytes`、`storage_rel_path`、`created_at` | `idx_catalog_photos_sha(sha256)` | 后端托管的档口封面图元数据，支持后台替换 |
| `users` | `id` (UUID PK)、`email_hash` (UNIQUE)、`password_hash`、`nickname`、`status`（`ACTIVE`/`MUTED`/`BANNED`）、`mute_until`、`created_at`、`updated_at` | `UNIQUE(email_hash)` | 零明文邮箱；仅存 HMAC 摘要与 Argon2id 口令哈希 |
| `email_otp_codes` | `email_hash`、`purpose`（`REGISTER`/`RESET_PASSWORD`）、`code_hash`、`attempts`、`expires_at`、`created_at` | `PRIMARY KEY(email_hash, purpose)` | 重发自动覆盖旧记录；验证成功或错满 `5` 次立即删除 |
| `user_sessions` | `token_hash` (PK)、`user_id` (FK ON DELETE CASCADE)、`device_label`、`expires_at`、`created_at`、`last_used_at` | `idx_sessions_user(user_id, last_used_at)`；`idx_sessions_exp(expires_at)` | 可吊销不透明会话令牌，最多保留 `5` 台活跃设备 |
| `reviews` | `id` (UUID PK)、`stall_id` (FK)、`user_id` (FK)、`taste_score`、`value_score`、`speed_score`、`overall_score`（后端计算均值）、`content`、`spent_yuan`（可空）、`recommended_dish`（可空）、`status`（`PUBLISHED`/`PENDING_REVIEW`/`FOLDED_BY_REPORTS`/`REJECTED`/`REMOVED`）、`moderation_reason`、`like_count`、`report_count`、`created_at`、`updated_at` | `UNIQUE(stall_id, user_id)`；`idx_reviews_stall_pub(stall_id, status, created_at DESC, id)`；`idx_reviews_stall_hot(stall_id, status, like_count DESC, created_at DESC)` | 每位用户对同一档口保留 1 条可编辑评价（防止单人刷分）；删除后可重新发布 |
| `review_images` | `id` (UUID PK)、`review_id` (FK ON DELETE CASCADE)、`sort_order`、`sha256`、`mime_type`、`width`、`height`、`size_bytes`、`thumb_size_bytes`、`storage_rel_path`、`thumb_rel_path`、`moderation_state`、`moderation_provider`、`created_at` | `idx_rev_img_review(review_id, sort_order)`；`idx_rev_img_sha(sha256)` | 用户实拍图（最多 `3` 张）；拒绝或下架立即删磁盘文件 |
| `review_likes` | `review_id` (FK ON DELETE CASCADE)、`user_id` (FK ON DELETE CASCADE)、`created_at` | `PRIMARY KEY(review_id, user_id)` | 登录态点赞去重，事务同步 `reviews.like_count` |
| `user_favorites` | `user_id` (FK ON DELETE CASCADE)、`stall_id` (FK ON DELETE CASCADE)、`created_at` | `PRIMARY KEY(user_id, stall_id)` | 云端收藏同步；未登录状态由客户端本地保存 |
| `review_reports` | `id` (INTEGER PK)、`review_id` (FK ON DELETE CASCADE)、`reporter_user_id`、`reporter_ip_hash`、`reason_code`、`detail_note`、`created_at` | `UNIQUE(review_id, reporter_user_id)`；`UNIQUE(review_id, reporter_ip_hash)` | 双维度去重（同账号与同来源 IP 均仅计 1 次），达阈值自动折叠 |
| `image_moderation_cache` | `sha256` (PK)、`decision`、`label`、`provider`、`expires_at` | `idx_img_mod_exp(expires_at)` | 短期（`7` 天）复用同图审核结论 |
| `blocked_words` | `id` (INTEGER PK)、`word_normalized` (UNIQUE)、`severity`（`BLOCK`/`REVIEW`）、`note`、`created_at` | `UNIQUE(word_normalized)` | 管理台热增删敏感词表 |
| `source_bans` | `target_hash` (PK)、`scope`（`IP`/`SUBNET`）、`reason`、`expires_at`、`created_at` | `idx_bans_exp(expires_at)` | 临时来源封禁 |
| `daily_quotas` | `quota_key` (PK，如 `smtp:2026-12-26`、`imgmod:2026-12-26`、`imgmod_m:2026-12`)、`used_count`、`updated_at` | 主键唯一 | 统一承载 SMTP 发信与第三方审图日/月原子硬配额 |
| `system_settings` | `key` (PK)、`value`、`updated_at` | 主键唯一 | 热生效参数（`service_mode`、`pow_difficulty`、`smtp_daily_cap`、`report_fold_threshold`、`image_mod_daily_cap`、`image_mod_monthly_cap`） |
| `admin_audit_logs` | `id` (INTEGER PK)、`action`、`target_type`、`target_id`、`result`、`created_at` | `idx_audit_time(created_at DESC)` | 脱敏管理审计（保留 `30` 天，不含邮箱、评价正文或图片） |

说明：为避免伪造或删改引发统计偏差，每次评价状态在 `PUBLISHED` 与非 `PUBLISHED` 间切换、评分修改或删除时，均在同一 SQLite 写事务内重算所属 `stalls` 行的 `avg_score`、`avg_taste`、`avg_value`、`avg_speed` 与 `review_count`。

## 六、薄审核、图片安全与公开源码抗攻击纵深防御

鉴于客户端源码公开，**客户端不内置任何被假设为不可提取的签名密钥**。一切鉴权、防刷、容量与账单熔断均由服务端强制执行，完整复用 [2.2.4 失物招领设计计划](2026-12-25-lost-and-found-plan.md) 中已验证的防御体系并针对邮箱认证补充 SMTP 熔断。

### 1. 评价审核与流转状态机

```mermaid
stateDiagram-v2
    [*] --> PUBLISHED: 正常模式 + 过词库 + 审图 Pass/noop
    [*] --> PENDING_REVIEW: 全量先审模式 / 命中灰词 / 审图 Review 或超配额降级
    [*] --> REJECTED: 命中直拦词 / 审图 Block
    PENDING_REVIEW --> PUBLISHED: 管理员审核通过（纳入均分）
    PENDING_REVIEW --> REJECTED: 管理员拒绝并删图
    PUBLISHED --> FOLDED_BY_REPORTS: 不同来源举报达阈值（默认 3，移出均分）
    FOLDED_BY_REPORTS --> PUBLISHED: 管理员核实恢复（重新纳入均分）
    FOLDED_BY_REPORTS --> REMOVED: 管理员确认违规并删图
    PUBLISHED --> REMOVED: 作者主动删除或管理员下架
    PENDING_REVIEW --> REMOVED: 作者撤回删除
    FOLDED_BY_REPORTS --> REMOVED: 作者主动删除
```

说明：只有 `PUBLISHED` 状态评价公开可见并计入档口均分；一旦折叠、拒绝或下架，其图片接口立即返回 `404`，且管理员拒绝/下架时立即物理删除对应评价图片。

### 2. 多级限流与纵深防御清单

| 接口类别 | 单 IP / 单账号默认限制 | `/24` 网段默认限制 | 额外防护 |
| --- | --- | --- | --- |
| 目录浏览 / 评价列表 / 图片 | `60 次 / min` | `300 次 / min` | `GET /api/v1/catalog` 支持 `ETag` 304 协商缓存 |
| 获取 PoW 挑战 | `10 次 / min` | `40 次 / min` | 短时效 HMAC 签名 + 单次 `nonce` 内存防重放 |
| 发送邮箱验证码 | `1 次 / 60 s`、`5 次 / 24 h`（按邮箱摘要）；`5 次 / h`（按 IP） | `30 次 / h` | 强制 PoW + 全站日发信硬配额 `300 封 / 天` |
| 登录 / 注册 / 重置密码 | `10 次 / 15 min`（按 IP） | `40 次 / 15 min` | Argon2id 并发有界 + 验证码错 `5` 次即销毁 |
| 发布或修改评价 | `5 次 / h`、`15 次 / 天`（按用户） | `40 次 / h` | 强制登录 + 每档口每用户仅限 1 条有效评价 |
| 点赞 / 收藏 | `30 次 / min`（按用户） | `120 次 / min` | 主键去重幂等写入 |
| 举报评价 | `10 次 / h`（按用户 / IP） | `30 次 / h` | 同用户与同 IP 均去重，达阈值（默认 `3`）自动折叠 |

- **反向代理加固**：Caddy 强制 TLS 1.2+，配置 `20 MiB` 请求体上限与严格 Header / Body 读写超时（防 Slowloris）。
- **单请求原子传图与解压炸弹防护**：`POST /api/v1/stalls/{id}/reviews` 采用 `multipart/form-data` 同请求原子提交表单与 `0–3` 张图片（单张原始接收上限 `5 MiB`）。魔数校验仅接受 JPEG / PNG / WebP，`image.DecodeConfig` 预检单边 `≤ 6000 px`、总像素 `≤ 25 MP`、并发解码信号量上限 `2`。重编码输出展示图（最长边 `≤ 1440 px`）与缩略图（最长边 `≤ 360 px`），彻底剥离 EXIF、拍摄时间与 GPS；任一步骤失败立即清理临时文件。图片响应固定携带 `X-Content-Type-Options: nosniff` 与 `Content-Security-Policy: default-src 'none'`。
- **敏感词与第三方审图**：复用 `konsheng/Sensitive-lexicon`（MIT）两档内置 Aho-Corasick 词库 + SQLite 热词表；保留 `ImageModerator` 抽象（初期默认 `noop`，支持按需热切 `tencent_ims` / `aliyun_green`，结合 `SHA-256` 短期缓存与日/月原子硬配额熔断）。
- **管理端与应急模式**：独立强口令（Argon2id）+ `HttpOnly; SameSite=Strict; Secure` Cookie + CSRF Token + 登录防爆破锁定；支持 4 档一键应急模式热切换（`NORMAL` / `PRE_REVIEW_ALL` / `TEXT_ONLY` / `READ_ONLY`）与脱敏异步 Webhook 告警（待审积压、自动折叠、SMTP / 审图 / 磁盘接近 `80%`）。

## 七、HTTP API 契约草案

公开接口响应默认带 `Cache-Control: no-store`（目录 `ETag` 与不可变图片接口除外）；管理端全部强制 `Cache-Control: no-store` 与 `X-Frame-Options: DENY`。

### 1. 公开只读接口（免登录）

| 方法与路径 | 请求要点 | 响应要点 | 说明 |
| --- | --- | --- | --- |
| `GET /api/v1/meta` | 无 | `serviceMode`、`imagesAllowed`、`maxImages`、`powDifficulty`、`allowedEmailDomains`、`smtpAvailable` | 进页时读取运行状态与动态能力 |
| `GET /api/v1/challenge` | 无 | `challengeId`、`nonce`、`difficulty`、`issuedAt`、`expiresAt`、`signature` | 获取一次性 PoW 挑战 |
| `GET /api/v1/catalog` | 可选 `campus`、`canteenId`；支持 `If-None-Match` | 校区、食堂、楼层（含 `layout`）、档口（含真实聚合评分与 `coverPhotoUrl`）、招牌菜 | 支持 `304 Not Modified`，无评价档口返回 `reviewCount: 0, avgScore: null` |
| `GET /api/v1/stalls/{id}` | 路径档口 ID | 档口详情、招牌菜、三维均分、评分分布 | 供详情面板精准刷新 |
| `GET /api/v1/stalls/{id}/reviews` | 查询参数：`sort=latest\|hot`、`cursor`、`limit`（默认 `20`，最大 `30`） | `items[]`（作者昵称、三维星、正文、人均、推荐菜、图片、点赞数、当前登录用户是否已赞/是否本人）、`nextCursor` | 仅返回 `PUBLISHED` 评价；携带有效 Bearer Token 时额外计算 `likedByMe` / `isMine` |
| `GET /api/v1/catalog/photos/{id}` | 路径 UUID | 二进制图片流 + 安全响应头 + `Cache-Control: public, max-age=86400` | 后端托管的档口封面图 |
| `GET /api/v1/review-images/{id}` | 查询参数：`size=thumb\|full` | 二进制图片流 + 安全响应头 + `Cache-Control: private, max-age=3600` | 仅当所属评价为 `PUBLISHED` 时输出，否则 `404` |

### 2. 独立轻账号认证接口

| 方法与路径 | 请求要点 | 响应要点 | 说明 |
| --- | --- | --- | --- |
| `POST /api/v1/auth/send-code` | Header 含 PoW 证明；JSON `{ email, purpose: "REGISTER" \| "RESET_PASSWORD" }` | `{ accepted: true, cooldownSeconds: 60 }` | 严格校验校邮后缀、PoW、限流与日发信硬配额 |
| `POST /api/v1/auth/register` | JSON `{ email, code, nickname, password, deviceLabel }` | `{ token, expiresAt, user }` | 校验 OTP 后建号并签发会话；昵称需通过敏感词检查（`2–16` 字） |
| `POST /api/v1/auth/login` | JSON `{ email, password, deviceLabel }` | `{ token, expiresAt, user }` | 校验邮箱摘要与 Argon2id 口令 |
| `POST /api/v1/auth/reset-password` | JSON `{ email, code, newPassword }` | `{ reset: true }` | 校验 OTP 后重置口令并吊销该用户全部既有会话 |
| `POST /api/v1/auth/logout` | Header `Authorization: Bearer <token>` | `{ loggedOut: true }` | 立即吊销当前会话 |
| `GET /api/v1/auth/me` | Header `Authorization: Bearer <token>` | `{ id, nickname, status, muteUntil, createdAt }` | 不返回邮箱或邮箱摘要 |
| `PATCH /api/v1/auth/profile` | Header `Authorization: Bearer <token>`；JSON `{ nickname }` | 更新后用户信息 | 昵称须过敏感词校验 |

### 3. 登录态评价与互动接口（Bearer Token）

| 方法与路径 | 请求要点 | 响应要点 | 说明 |
| --- | --- | --- | --- |
| `POST /api/v1/stalls/{id}/reviews` | `multipart/form-data`：Part `payload`（三维星 `1–5`、正文 `5–500` 字、选填人均与推荐菜）+ Part `images`（`0–3` 张） | 评价对象（含 `status` 与最新档口聚合评分） | 原子写入；命中 `PENDING_REVIEW` 明确提示「已提交，等待审核」 |
| `PUT /api/v1/reviews/{id}` | 同上 `multipart/form-data`（支持保留既有图片 ID 或替换为新图） | 更新后评价对象与最新聚合评分 | 仅本人可改；编辑后重新过词库与审图 |
| `DELETE /api/v1/reviews/{id}` | 路径 UUID | `{ deleted: true, stallSummary }` | 仅本人可删；立即删图并事务重算均分 |
| `GET /api/v1/me/reviews` | 查询参数：`cursor`、`limit` | 含待审/已折叠状态在内的本人历史评价 | 便于跟踪审核结果 |
| `POST / DELETE /api/v1/reviews/{id}/like` | 路径 UUID | `{ liked, likeCount }` | 幂等点赞/取消 |
| `GET /api/v1/me/favorites` | 无 | `{ stallIds: [...] }` | 登录后拉取云端收藏并合并本机收藏 |
| `PUT / DELETE /api/v1/me/favorites/{stallId}` | 路径档口 ID | `{ favorited: true\|false }` | 幂等收藏/取消 |
| `POST /api/v1/reviews/{id}/reports` | JSON `{ reasonCode, note? }` | `{ accepted, folded }` | 双维度去重；达阈值自动折叠并重算均分 |

### 4. 管理端接口（`/admin` 与 `/admin/api/v1/*`）

- `GET /admin`：`go:embed` 内置响应式管理页（适配手机浏览器快速操作）。
- `POST /admin/api/v1/login` / `POST /admin/api/v1/logout` / `GET /admin/api/v1/session`。
- `GET /admin/api/v1/overview`：展示档口数、评价数、待审与折叠数、近 1 小时新增、今日 SMTP 发信量/上限、当日与本月审图量/上限、封面图与评价图磁盘占用/配额、当前 `serviceMode` 与 `powDifficulty`。
- `GET /admin/api/v1/reviews` 与 `POST /admin/api/v1/reviews/{id}/action`（`APPROVE` / `REJECT` / `REMOVE` / `RESTORE`）；管理端读图走受保护 `/admin/api/v1/review-images/{id}`。
- **目录维护接口**：`POST / PUT /api/v1/admin/canteens`、`floors`、`stalls`、`dishes` 以及 `POST /admin/api/v1/catalog/photos`（直接更换封面图、调整营业/空窗状态或新增食堂/楼层，客户端经 `ETag` 自动更新而无需发版）。
- **用户治理接口**：`GET /admin/api/v1/users`、`POST /admin/api/v1/users/{id}/status`（设置 `ACTIVE` / `MUTED` + 截止时刻 / `BANNED`，封禁立即吊销全部会话；界面仅展示用户 ID、昵称与统计，不展示明文邮箱或摘要原文）。
- `GET / POST / DELETE /admin/api/v1/blocked-words`、`bans`、`GET / PUT /admin/api/v1/settings`、`GET /admin/api/v1/audit-logs`。

### 5. 统一错误响应与固定错误码

错误响应格式为 `{ "error": { "code": "<ERROR_CODE>", "message": "<短中文提示>" }, "retryAfterSeconds": <可选> }`，严禁返回堆栈、SQL 错误原文或 SMTP/云 SDK 内部报文。

固定错误码枚举：`INVALID_REQUEST`、`VALIDATION_FAILED`、`EMAIL_DOMAIN_NOT_ALLOWED`、`OTP_INVALID`、`OTP_EXPIRED`、`OTP_ATTEMPTS_EXCEEDED`、`SMTP_QUOTA_EXCEEDED`、`SMTP_UNAVAILABLE`、`AUTH_REQUIRED`、`INVALID_CREDENTIALS`、`USER_MUTED`、`USER_BANNED`、`NICKNAME_BLOCKED`、`POW_INVALID`、`POW_EXPIRED`、`RATE_LIMITED`、`SOURCE_BANNED`、`CONTENT_BLOCKED`、`DUPLICATE_REVIEW`、`IMAGE_TOO_LARGE`、`IMAGE_INVALID`、`IMAGE_LIMIT_EXCEEDED`、`STORAGE_QUOTA_EXCEEDED`、`IMAGES_DISABLED`、`SERVICE_READ_ONLY`、`STALL_NOT_FOUND`、`REVIEW_NOT_FOUND`、`FORBIDDEN`、`ALREADY_REPORTED`、`INTERNAL_ERROR`。

## 八、Android 客户端 `:feature:dining` 与宿主底栏开关设计

### 1. 模块边界与插件契约

- 在 [settings.gradle.kts](../../settings.gradle.kts) 新增 `include(":feature:dining")`，**不列入** [build.gradle.kts](../../build.gradle.kts) 的 `editionModules`（共享源码供 `publicOss` 与 `privateFull` 共用）。
- 允许的内部直接依赖：`:core:plugin-api`、`:core:plugin-ui`、`:core:designsystem`、`:core:platform`；外部依赖仅复用版本目录已有 `okhttp`、`kotlinx-serialization-json`、`kotlinx-coroutines-android` 与 Compose / Material 3。严禁依赖 `:app`、兄弟 `:feature:*`、`:core:account`、`:core:account-api` 或 `:core:upc-auth`。
- 基础地址固定为 `https://dining.upcpocket.cn`（仅 `BuildConfig.DEBUG` 允许覆写测试地址）。
- 插件契约（依据 [PluginUi.kt](../../core/plugin-ui/src/main/kotlin/com/upcpocket/app/plugin/ui/PluginUi.kt)）：
  - `PluginDescriptor(id = PluginId.parse("dining"), version = "1.0.0")`；
  - 稳定路由 `PluginRouteId.parse("dining.home")`；
  - 贡献 `PluginBottomNav(entryId = UiEntryId.parse("dining.tab"), pluginId = pluginId, order = 8, label = "食堂", icon = UiIcon.DINING, route = ROUTE)`（需在 `UiIcon` 枚举新增 `DINING` 并在宿主映射餐具图标；`order = 8` 位于服务 `6` 与专注 `10` 之间）；
  - 贡献 `PluginEntry(entryId = UiEntryId.parse("dining.home"), pluginId = pluginId, surface = UiSurface.SERVICE_DIRECTORY, order = 18, category = UiCategory.LIFE, title = "食堂评价", subtitle = "珠山餐厅导览、菜单与同学食评", ...)`（不加入首页默认固定列表）。

### 2. 宿主底栏开关与路由联动

- **偏好持久化**：在 [UiPrefsStore.kt](../../app/src/main/java/com/upcpocket/app/data/prefs/UiPrefsStore.kt) 新增 `diningBottomTabEnabled: Boolean = true`（键 `dining_bottom_tab_enabled`），缺键默认开启，不随学校账号清理删除。
- **设置页入口**：在 [SettingsScreen.kt](../../app/src/main/java/com/upcpocket/app/ui/settings/SettingsScreen.kt)「应用」分组（紧邻「日程待办位置」卡片）新增「底栏显示食堂评价」开关；偏好尚未读完（`null`）时保持禁用态，避免闪烁。
- **动态底栏与二级页回退**：在 [AppNav.kt](../../app/src/main/java/com/upcpocket/app/ui/nav/AppNav.kt) 中，仅当 `diningBottomTabEnabled == true` 时将 `dining.tab` 纳入 `destinations`（默认 5 项：「首页 / 课表 / 服务 / 食堂 / 专注」），此时从服务页点击「食堂评价」直接切换 Pager Tab；关闭开关后过滤 `dining.tab`（底栏恢复 4 项），此时 `dining.home` 仍通过 `NavHost` 注册为普通二级页（带返回键，可通过「服务 → 校园生活 → 食堂评价」进入）。
- **状态保护与适配**：关闭开关时若 Pager 索引越界，安全钳制至「首页」索引，避免崩溃；页面在底栏模式隐藏返回键并应用 `LocalDockClearance`，二级页模式显示返回键且底部余量为 `0 dp`；全程受 `LocalPluginPageActive` 门控，避免相邻 Tab 预加载抢跑请求。兼容 `UPC`、`MATERIAL3`、`COMMA_GLASS`、`LODY_GLASS` 四套外观及平板 `AdaptiveNavigationRail`（5 项在 `360 dp` 手机胶囊宽度下每项约 `64 dp`，保持现有纯图标 Tab 视觉，无文字挤占）。

### 3. 页面结构与原生 Compose 交互（基于 PR #93）

- **顶部栏与工具区**：食堂/楼层分段切换（`珠山 2F / 3F`，预留扩展选择器）、跨楼层搜索栏、「只看收藏」筛选胶囊、「真实地形 / 列表图览」双视图切换按钮，以及右上角账号状态按钮（未登录显示「登录」，已登录显示昵称与「我的评价」菜单）。
- **真实地形视图**：竖向滚动分栏——顶部英雄区（2F 称重自选长台 / 3F 严格单行 4 格）；下方左侧使用原生 `Canvas` 绘制大厅餐桌、客梯/楼梯/洗手间设施以及 2F 民族餐厅 CAD 风格斜线实体隔墙、承重柱节点与双开门开启弧线，右侧同步锁定宽大档口卡片（`50–70 dp` 起步，合并连档高度加权、分类色条、收藏暖金星标、暂闭/空窗态）。
- **列表图览视图**：按分类（全部 / 米饭 / 面粉 / 饮品 / 清真 / 自选等）筛选，展示档口后端实拍缩略图、均价、真实综合评分或「暂无评价」占位。
- **三段式详情 Bottom Sheet**：支持点击标题条切换、拖拽与上滑无缝展开（切窗保持当前展开高度），包含后端托管实拍封面、招牌菜与参考价、三维评分条、按「最新 / 最热」游标分页的真实评价列表（图片大图预览、点赞、举报、本人编辑/删除）、左右切窗按钮。
- **评价发布与认证弹窗**：未登录点击「写评价」或「点赞」自动弹出独立轻账号登录/注册面板（含学校邮箱 OTP 倒计时与找回密码）；选图复用 [CustomBackgroundStore.kt](../../app/src/main/java/com/upcpocket/app/data/prefs/CustomBackgroundStore.kt) 的无权限思路，调用系统 `PickMultipleVisualMedia(3)` 与 `ImageDecoder` 下采样（`≤ 1440 px`）+ `WEBP_LOSSY` 阶梯压缩，目标 `≤ 600 KiB`；提交表单底端显式提示「评价将公开展示，请勿包含个人隐私或敏感信息」。

### 4. 本机存储、缓存与诊断边界

- **独立 Keystore 会话**：`noBackupFilesDir/dining/session-v1.enc`（alias `upcpocket.dining-auth.v1`，AES-256-GCM），与学校账号彻底隔离。
- **本机收藏与目录缓存**：未登录收藏存于 `noBackupFilesDir/dining/local-favorites-v1.json`，登录后与服务端 `user_favorites` 合并去重；目录元数据缓存于 `noBackupFilesDir/dining/catalog-cache-v1.json`（含 `ETag`），保证弱网/离线时仍可浏览平面图与菜品结构。
- **有界图片缓存**：`cacheDir/dining-images/` 上限 `32 MiB`（LRU 滚动淘汰），配合有界内存 `LruCache`（如 `16 MiB`），离页取消未完成图片请求；不引入 Coil/Glide 等第三方图片库。
- **诊断边界**：仅允许记录固定模块、动作、结果枚举、HTTP 状态码与耗时；严禁记录邮箱、邮箱摘要、验证码、口令、会话令牌、搜索词、评价正文或图片路径。

## 九、分阶段实施计划与验收边界

| 阶段 | 交付范围 | 最小必要验证 |
| --- | --- | --- |
| **阶段一：Go 后端与管理台** | `services/dining/` 独立工程、SQLite WAL 迁移、`import_zhushan_seed.py` 提取 PR #93 种子（`40` 单元 / `57` 菜品 / `40` 封面图，零演示评分）、邮箱 OTP 与 SMTP 熔断、PoW/限流/敏感词/去 EXIF 重编码、`ImageModerator` 抽象（默认 `noop`）、嵌入式响应式管理台及部署样例 | `go test -v ./...`、`go vet ./...` 覆盖：校邮白名单与零明文验证、OTP 过期/5 次销毁/SMTP 日配额熔断、每档口单评与事务评分聚合、点赞/举报自动折叠、图片魔数/解压炸弹拒绝、封面图托管与管理台权限/应急模式 |
| **阶段二：服务器部署与联调** | 配置 `dining.upcpocket.cn` DNS、Caddy HTTPS、独立 `.env` 密钥与 SMTP 服务，确认与 `services/lost-found/` 同机资源平稳并完成种子导入 | 实测 HTTPS/TLS、真实校邮收信、注册登录、带 EXIF 图片上传后回查剥离、管理台审核/换图/封号与一键只读止损 |
| **阶段三：Android 客户端接入** | `:feature:dining` 模块、宿主 `UiPrefsStore` 底栏开关与 `SettingsScreen` / `AppNav` 集成、同步 `ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md`、`docs/m5/README.md` 与 `ADR 013` | `checkModuleBoundaries`、`:feature:dining:testDebugUnitTest`、`:app:testPublicOssDebugUnitTest`（含 4/5 栏切换与关闭后二级页回退测试）、`:app:lintPublicOssDebug` 与 `:app:assemblePublicOssDebug` |
| **阶段四：预览包真机冒烟** | 构建签名 Release 预览包（`2.2.4` 预览线）并覆盖安装 | 真机核对：四套外观下 5 栏 / 4 栏开关切换、PR #93 珠山 2F / 3F 地形图与隔墙渲染、后端封面图加载与离线目录缓存、校邮注册发评与传图、点赞/举报与后台审核闭环 |

> **验证边界说明**：本方案当前仅为设计文档，未编写任何 `services/dining/` 或 `:feature:dining` 代码、未构建 APK、未触发学校 CAS 登录，也未向真实校邮发送测试邮件。后续各阶段的本地单测、真实服务端联调与真机验收将分开记录。
