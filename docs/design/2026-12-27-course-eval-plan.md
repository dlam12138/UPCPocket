# UPC Pocket 课程评价 Go 后端与统一社区账号设计计划

日期：2026-12-27。状态：**阶段一、阶段二及线上部署已完成（`https://eval.upcpocket.cn` 已上线并完成 ECDSA TLS、Nginx `/admin`·`/internal` `404` 封禁、`dining` v2 滚动升级与 `admin-hub` 回环接入验收）；阶段三 Android 客户端（`:core:community-auth` 与 `:feature:course-eval`）待开发**。

依据：[架构](../../ARCHITECTURE.md)、[内部契约](../../API.md)、[开发规范](../../AGENTS.md)、[隐私与数据说明](../PRIVACY.md)、[中文技术文档规范](../DOC-STYLE.md)、[ADR 001](../adr/001-module-and-plugin-boundaries.md)、[ADR 003](../adr/003-data-ownership-and-schema-compatibility.md)、[ADR 011](../adr/011-public-source-closed-interfaces.md)、[ADR 012](../adr/012-lost-and-found-community-service.md)、[ADR 013](../adr/013-dining-review-service-and-email-auth.md)、[ADR 014](../adr/014-unified-admin-hub-and-rbac.md)、[食堂评价设计计划](2026-12-26-dining-review-plan.md)与[统一管理中台计划](2026-12-26-admin-hub-plan.md)。

## 一、元信息与核心决策

本方案说明如何将私仓 `dlam12138/xiaoshizi`（原 React + Supabase/PostgreSQL + Redis/Express）的教师与课程评价能力改造为独立的 Go 模块化单体服务 `services/course-eval/`，接入现有统一管理中台 `admin-hub`，并与 `services/dining/` 共享同一个校园邮箱轻账号，最终通过共享源码插件 `:feature:course-eval` 集成到 UPC Pocket Android 客户端。本阶段仅产出设计文档，不改动业务源码、不构建 APK、不触发学校认证，也不执行部署或发布。

以下五项产品与架构决策已于 2026-12-27 确认：

1. **共用一个社区账号**：食堂评价与课程评价共用同一个校园邮箱轻账号（与学校 CAS 统一认证及 `:core:account` 彻底隔离）。
2. **文字评论默认关闭、预留平滑开启**：首期默认 `comments_enabled = false`，仅开放六维结构化评分；但数据库字段、双层敏感词过滤管道、API 元数据与客户端表单均按可热开启设计，后续在 `admin-hub` 切换开关即可生效，无需数据库迁移或客户端发版。
3. **不包含积分与每日签到**：完整移除 `user_profiles.points`、`point_rules`、`point_transactions` 与每日签到逻辑，聚焦选课查评与真实课堂反馈。
4. **目录数据仅放后端**：来自 `xiaoshizi` `data/upc/release/` 的 `17` 个教学单位、`1,555` 位教师、`1,342` 门课程与 `2,946` 条开课关系仅通过离线 `import-seed` 导入服务器 SQLite，不打入 APK，也不提交至公开 `UPCPocket` 主仓。
5. **域名与许可**：使用独立子域名 `eval.upcpocket.cn`（回环监听 `127.0.0.1:8082`），管理面统一收归 `https://admin.upcpocket.cn`；在 `UPCPocket` 主仓全新重写的 Go 与 Kotlin 代码沿用 `AGPL-3.0-only`。

**命名避让**：App 内 AI 助手已使用名称「小石子」（`:feature:campus-assistant`），本模块在客户端界面统一命名为「**课程评价**」（副标题「教师与课堂六维反馈」），避免服务目录混淆。

## 二、系统边界、合规红线与继承的不变量

### 1. 物理隔离与安全边界

- **独立进程与独立存储**：`services/course-eval/` 独立于根 [settings.gradle.kts](../../settings.gradle.kts)，使用独立 SQLite 数据库、独立回环端口（`127.0.0.1:8082`）、独立 `ADMIN_HUB_SECRET`、`COMMUNITY_AUTH_SECRET` 及风控 HMAC 密钥；独立于 [backend/README.md](../../backend/README.md)（校方账密托管试点工程）、[services/lost-found/README.md](../../services/lost-found/README.md) 与 [services/dining/README.md](../../services/dining/README.md)。
- **与学校账号零耦合**：Android 侧 `:core:community-auth` 与 `:feature:course-eval` 位于共享源码（`publicOss` 与 `privateFull` 共用，不列入 [build.gradle.kts](../../build.gradle.kts) 的 `editionModules`），严禁依赖 `:core:account`、`:core:account-api` 或 `:core:upc-auth`，不读取学号、明文密码、CAS 会话或任何校内闭源接口。更换或删除学校账号不影响社区账号登录态。
- **全局强制 HTTPS**：遵循 [AndroidManifest.xml](../../app/src/main/AndroidManifest.xml) 与 [network_security_config.xml](../../app/src/main/res/xml/network_security_config.xml) 中的禁明文策略。Release 仅连接 `https://eval.upcpocket.cn` 与既有 `https://dining.upcpocket.cn`。
- **实施阶段必同步文档**：进入编码与发布准备时，须同步更新 [隐私与数据说明](../PRIVACY.md)、[架构](../../ARCHITECTURE.md)、[内部契约](../../API.md)、[M5 入口映射](../m5/README.md)，并新增 `docs/adr/015-course-eval-and-unified-community-auth.md`。

### 2. 从原 `xiaoshizi` 完整继承的合规不变量

| 不变量 | 规则细节 | 保护目标 |
| --- | --- | --- |
| **六维评分制（`rating_version = 2`）** | 固定六项维度：`attendanceStrictness`（考勤宽松度）、`gradingLeniency`（给分宽松度）、`effortMatters`（努力回报）、`workloadDifficulty`（作业轻松度）、`approachability`（师生亲和力）、`teachingQuality`（教学质量）；新提交一律为 `[4.0, 5.0]` 且最多一位小数（均必填），拒收 `4.15` 等越界或精度异常值（不静默四舍五入） | 与原站口径严格一致，防极端情绪打分 |
| **5 位独立评价者门槛** | 教师汇总及「教师 × 课程 × 学期」统计均须满足 `COUNT(DISTINCT user_id) >= 5`（`min_independent_reviews = 5`，后台可热调）；不足时所有公开均分字段一律返回 `NULL` / `ratingPublic = false`，前端显示「样本不足」，禁止伪造默认分 | 防少数样本误导及反推个体 |
| **去排行榜化** | 公开检索仅按「教师姓名（中文排序）+ 唯一 ID」稳定排序，评分仅作展示数据，不提供高分榜/低分榜或按评分排序参数 | 降低恶意刷分与舆情对抗 |
| **公开投影去标识化** | 对外评价固定投影作者名为 `匿名石大学子`，不返回 `userId`、`email` 或 `email_hash`；时间粗化为按周分桶（`createdWeek`，ISO 周起始日 `YYYY-MM-DD`） | 防止通过昵称或精确时间戳反推评价者身份 |
| **先审后发与风控标记** | 所有新提交及修改重提一律进入 `PENDING_REVIEW`；单账号 `60 s` 冷却、`10 次 / 24 h`；自动标记 `offering_burst`（60 分钟内 `≥ 5` 名不同账号评同一开课）与 `repeat_pending_pattern` 供人工复核 | 阻断集中灌水与恶意刷评 |
| **资料纠错防覆盖（`correction_pins`）** | 管理员采纳教师、课程或开课纠错时，同步记录不可变 `data_corrections`（含 `source_basis`）并写入 `correction_pins`；后续离线重导新学期数据时禁止静默覆盖已锁定字段或恢复已确认移除的关系 | 保障公开目录数据治理闭环 |
| **只追加审计日志** | `admin_audit_logs` 通过 SQLite `BEFORE UPDATE / DELETE` 触发器禁止篡改或删除，仅存脱敏操作摘要（不含邮箱、正文或学号） | 满足管理行为可追溯要求 |

### 3. 公开边界与数据许可

`xiaoshizi` `data/upc/release/` 中的 `colleges.json`、`terms.json`、`teachers.json`、`courses.json`、`course-offerings.json` 与 `import-batches.json` 不含用户账号、评价或个人联系方式。本方案不在 APK 内置该目录，也不将其复制到公开 `UPCPocket` 仓库；部署时由维护者在服务器离线运行 `import-seed` 导入 SQLite。全新编写的 `services/course-eval/` 与 `:feature:course-eval` 代码按 `UPCPocket` 现行 `AGPL-3.0-only` 许可提交。

## 三、统一社区账号架构（食堂评价与课程评价共用）

### 1. 阶段一权威认证源与回环自省设计

`services/dining/`（`127.0.0.1:8081`）已在线运行，接通阿里云 DirectMail `465` 隐式 TLS、PoW 防重放、Argon2id 口令与零明文 `email_hash`。为以最小改动实现单账号共用，阶段一由 `services/dining/` 承担**统一社区账号权威源（Auth Authority）**，后续业务膨胀时再平滑拆分为独立的 `services/community-auth/`。

`services/dining/` 需做三项向后兼容的最小增量：

1. **SQLite 迁移 v2：补充 `account_kind` 字段（零明文邮箱不变）**：
   - 在 `users` 表新增 `account_kind TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (account_kind IN ('STUDENT', 'STAFF', 'UNKNOWN'))`。
   - 新注册用户按验证通过的校邮域名自动写入：`@s.upc.edu.cn` → `STUDENT`，`@upc.edu.cn` → `STAFF`。
   - 既有存量账号（默认为 `UNKNOWN`）在下次登录或重置密码时输入邮箱即可自动回填 `account_kind`（校验 `email_hash` 匹配后更新，仍不落盘明文邮箱）。
2. **仅本机回环自省接口 `POST /internal/auth/v1/introspect`**：
   - 复用 [services/common/hubcontract/types.go](../../services/common/hubcontract/types.go) 同目录的 `services/common/hubauth` HMAC-SHA256 签名中间件（含 `±60 s` 时间窗、Nonce 防重放与请求体摘要），使用**独立于管理中台**的共享密钥 `COMMUNITY_AUTH_SECRET`。
   - Nginx 显式对公网 `/internal/*` 返回 `404`。
   - 请求体 `{ "token": "<bearer>" }`；响应体仅返回最小身份视图 `{ "active": true, "user": { "id": "...", "nickname": "...", "status": "ACTIVE|MUTED|BANNED", "muteUntil": 0, "accountKind": "STUDENT|STAFF|UNKNOWN", "expiresAt": 0 } }`（令牌无效或已吊销返回 `{ "active": false }`），严禁返回 `email_hash` 或 `password_hash`。
   - `course-eval` 侧将自省封装为 `AuthVerifier` 接口（带 `≤ 30 s` 短时有界内存缓存与失败即拒绝 fail-closed 策略），未来迁移到独立 `services/community-auth/` 仅需切换 `AUTH_INTROSPECT_URL`。
3. **统一自助注销 `DELETE /api/v1/auth/me`**：
   - 要求携带有效 Bearer Token 并校验当前口令（防误触/偷令牌删号）。
   - 删除顺序：先通过回环 HMAC 调用下游 `POST http://127.0.0.1:8082/internal/users/{id}/purge` 清理该用户在课程评价中的账号关联数据（撤回/匿名化评价、清除点赞与未完成工单，保留已落账的目录纠错证据并置空关联），再清理食堂评价数据并吊销全部会话、删除 `users` 记录。任一下游失败则返回 `503` 且保留可重试状态。

### 2. 域角色准入矩阵

| 社区账号 `accountKind` | 食堂评价（`dining`） | 课程评价（`course-eval`） |
| --- | --- | --- |
| `STUDENT`（`@s.upc.edu.cn`） | 浏览、发评、点赞、收藏、举报 | 浏览、提交/修改/撤回评价、点赞、举报、提交纠错工单 |
| `STAFF`（`@upc.edu.cn`） | 浏览、发评、点赞、收藏、举报 | 浏览、举报、提交资料纠错工单；**禁止提交/修改/点赞课程评价**（返回 `403 STUDENT_ACCOUNT_REQUIRED`） |
| `UNKNOWN`（历史旧号未回填） | 正常使用 | 提示重新登录一次以核验校邮类型（返回 `403 ACCOUNT_KIND_REVERIFY_REQUIRED`），不暴露任何明文邮箱 |

说明：课程评价公开投影本身不含昵称与邮箱，因此在食堂评价中修改昵称不影响课程评价的匿名性。

### 3. Android 共享模块 `:core:community-auth`

- 在 [settings.gradle.kts](../../settings.gradle.kts) 新增共享核心模块 `:core:community-auth`（不列入 `editionModules`）。
- 依赖方向：仅依赖 `:core:platform`、`:core:designsystem` 及版本目录既有 `okhttp`、`kotlinx-serialization-json`、`kotlinx-coroutines-android`，完全满足 `checkModuleBoundaries`（禁止依赖 `:app`、`:feature:*`、`:core:account*` 或 `:core:upc-auth`）。
- 核心组件：
  - `CommunityAuthStore`：使用独立 Keystore alias `upcpocket.community-auth.v1`（AES-256-GCM）将令牌与最小非敏元数据写入 `noBackupFilesDir/community/session-v1.enc`。首次加载若新文件不存在且存在既有 [DiningStores.kt](../../feature/dining/src/main/kotlin/com/upcpocket/app/dining/DiningStores.kt) 写入的 `noBackupFilesDir/dining/session-v1.enc`（alias `upcpocket.dining-auth.v1`），执行一次无感解密迁移并安全删除旧文件，老用户无需重新登录。
  - `CommunityAuthRepository`：由 [AppGraph.kt](../../app/src/main/java/com/upcpocket/app/core/AppGraph.kt) 单例装配，向 `:feature:dining` 与 `:feature:course-eval` 同时暴露 `StateFlow<CommunityAuthState>` 及登录、校邮 OTP 注册、重置口令、改昵称、退出、注销方法；登录态一处变更，两侧界面实时同步。
  - `CommunityAuthSheet`：统一登录/注册/找回密码底部面板，文案明确说明「此校园邮箱账号用于食堂评价与课程评价共用，与学校统一认证密码相互独立」。

## 四、部署拓扑、目录结构与同机资源预算

```mermaid
flowchart LR
    A["Android 客户端 (:core:community-auth + :feature:course-eval)"] -->|"HTTPS / TLS 1.2+"| N["Nginx 反向代理"]
    W["管理员浏览器"] -->|"HTTPS / RBAC 会话"| H["admin-hub (127.0.0.1:8090)"]
    N -->|"eval.upcpocket.cn /api/v1/* (封禁 /admin* /internal*)"| E["services/course-eval (127.0.0.1:8082)"]
    N -->|"dining.upcpocket.cn /api/v1/* (封禁 /admin* /internal*)"| D["services/dining (127.0.0.1:8081)"]
    H -->|"回环 HMAC (ADMIN_HUB_SECRET)"| E
    H -->|"回环 HMAC (ADMIN_HUB_SECRET)"| D
    E -->|"回环 HMAC (COMMUNITY_AUTH_SECRET)"| D
    D -->|"账户注销清理 /internal/users/{id}/purge"| E
    E --> DB[("SQLite WAL + 内存只读目录快照")]
    D --> DDB[("Dining SQLite WAL")]
```

### 1. 服务目录规划

独立于根 Gradle 工程，不打入 APK：

```text
services/common/                   # 既有零外部依赖共享包（可按需沉淀 ip/pow/ratelimit 工具）
services/course-eval/
├── go.mod
├── go.sum
├── .env.example
├── README.md
├── cmd/server/main.go             # 服务启动与 gen-secret / import-seed / version 子命令
├── internal/
│   ├── config/                    # 环境变量与密钥强制校验（含 COMMUNITY_AUTH_SECRET / ADMIN_HUB_SECRET）
│   ├── domain/                    # 实体、六维 4.0–5.0 精确校验、枚举与固定错误码
│   ├── catalog/                   # 不可变内存目录快照（< 2 MiB）、中文名排序分页与 ETag
│   ├── store/                     # SQLite WAL 双池（1 写 4 读）、迁移、5 人门槛重算、纠错钉死与只追加审计
│   ├── authclient/                # AuthVerifier 接口 + 回环 HMAC 自省客户端（短缓存 fail-closed）
│   ├── moderation/                # 文本归一化 + 两档 Aho-Corasick 敏感词库（为文字评论开启预置）
│   ├── security/                  # IP/子网 HMAC 摘要、有界令牌桶限流与内部回环鉴权
│   ├── notify/                    # 异步节流 Webhook 告警（不含正文、邮箱与身份）
│   └── httpapi/                   # /api/v1/*、/internal/users/{id}/purge、/admin/api/v1/*
├── web/hubpanel/hub-panel.js      # go:embed 注入 admin-hub 的模块管理面板（零内联 HTML）
└── deploy/
    ├── course-eval.service.example
    └── nginx-eval.conf.example
```

### 2. 四服务同机资源预算（2 vCPU / 2 GiB / 40 GiB ESSD）

彻底摒弃原 `xiaoshizi` 依赖的 PostgreSQL、Redis 与 Node.js 代理；`1,555` 位教师与 `2,946` 条开课关系全量常驻内存快照不足 `2 MiB`。

| 服务 | 监听地址 | `GOMEMLIMIT` | systemd `MemoryMax` | 典型 RSS | 存储 |
| --- | --- | --- | --- | --- | --- |
| `services/lost-found` | `127.0.0.1:8080` | `384MiB` | `512M` | `~25–40 MiB` | 独立 SQLite + 图片目录 |
| `services/dining` | `127.0.0.1:8081` | `384MiB` | `512M` | `~25–40 MiB` | 独立 SQLite + 封面/评价图 |
| `services/course-eval` | `127.0.0.1:8082` | `256MiB` | `384M` | `~20–35 MiB` | 独立 SQLite（无图片存储） |
| `services/admin-hub` | `127.0.0.1:8090` | `192MiB` | `256M` | `~15–25 MiB` | 独立 SQLite（4 张管理表） |
| **合计** | 仅回环监听 | — | — | **`~85–140 MiB`** | 每日 `VACUUM INTO` 独立保留 3 份 |

## 五、SQLite WAL 表结构、内存快照与离线种子导入

`services/course-eval/` **不建立** `users`、`email_otp_codes`、`user_sessions`、`user_profiles`、`point_rules` 与 `point_transactions` 表；评价与点赞只记录来源认证源颁发的不可变 `user_id`（UUID）。所有时间戳统一采用 UTC Unix 秒整数。

| 表名 | 主要字段 | 关键约束与索引 | 说明 |
| --- | --- | --- | --- |
| `colleges` | `id` (PK)、`code` (UNIQUE)、`name` (UNIQUE)、`aliases_json`、`campus`、`created_at` | `UNIQUE(code)`、`UNIQUE(name)` | 17 个教学单位 |
| `terms` | `id` (PK)、`code` (UNIQUE)、`year_term` (UNIQUE)、`is_current`、`created_at` | 部分唯一索引保证最多 1 个当前学期 | 学期字典（`2026-2027-1` 初始 `is_current=0`，待校历确认后后台开启） |
| `courses` | `id` (PK)、`code` (可空 UNIQUE)、`name`、`college_id` (FK)、`created_at` | 有 `code` 按 `code` 唯一；无 `code` 按部分唯一索引 `(name, college_id)` | 支持同名不同课程号版本 |
| `teachers` | `id` (PK)、`source_id` (UNIQUE)、`name`、`title` (可空)、`college_id` (FK)、`campus` (可空)、`identity_kind`（`official_profile`/`timetable_unit_name`）、`tags_json`、`review_count`、`independent_reviewer_count`、`rating_public`、`overall_score`、`avg_attendance`、`avg_grading`、`avg_effort`、`avg_workload`、`avg_approachability`、`avg_teaching`、`rating_version`、`updated_at` | `idx_teachers_college(college_id)` | 均分列全部可空，未满 5 人强制置 `NULL` |
| `course_offerings` | `id` (PK)、`teacher_id` (FK)、`course_id` (FK)、`term_id` (FK)、`source_id`、`created_at` | `UNIQUE(teacher_id, course_id, term_id)` | 教师—课程—学期开课关系 |
| `import_batches` | `id` (PK)、`dataset`、`source`、`checksum`、`summary_json`、`imported_at` | 主键唯一 | 幂等导入审计 |
| `reviews` | `id` (UUID PK)、`teacher_id` (FK)、`course_id` (FK)、`term_id` (FK)、`user_id` (可空：注销匿名化时置空或删除)、`attendance_strictness`、`grading_leniency`、`effort_matters`、`workload_difficulty`、`approachability`、`teaching_quality`、`comment` (可空 TEXT，默认未开放)、`comment_visible` (INTEGER DEFAULT 0)、`status`（`PENDING_REVIEW`/`APPROVED`/`REJECTED`/`WITHDRAWN`/`FOLDED_BY_REPORTS`/`REMOVED`）、`reject_reason`、`risk_flags_json`、`risk_reason`、`like_count`、`report_count`、`rating_version`、`is_historical_migrated`、`created_at`、`updated_at`、`reviewed_at`、`reviewed_by` | 部分唯一索引 `UNIQUE(teacher_id, course_id, term_id, user_id) WHERE user_id IS NOT NULL AND status IN ('PENDING_REVIEW','APPROVED','FOLDED_BY_REPORTS')` | 允许驳回或撤回后重提，同时防止同一用户对同一开课刷多条有效评价；评分区间与一位小数由 Go 校验 + SQLite `CHECK` 双保险 |
| `review_likes` | `review_id` (FK CASCADE)、`user_id`、`created_at` | `PRIMARY KEY(review_id, user_id)` | 点赞去重，事务维护 `like_count` |
| `review_reports` | `id` (PK)、`review_id` (FK CASCADE)、`reporter_user_id`、`reporter_ip_hash`、`reason_code`、`detail_note`、`created_at` | `UNIQUE(review_id, reporter_user_id)`、`UNIQUE(review_id, reporter_ip_hash)` | 双维度去重，达阈值自动折叠并重算均分 |
| `offering_rating_stats` | `teacher_id`、`course_id`、`term_id`、`review_count`、`independent_reviewer_count`、`rating_public`、`overall_score` 及六维均分、`updated_at` | `PRIMARY KEY(teacher_id, course_id, term_id)` | 每次审核/折叠/撤回/删除事务内全量重算该教师与开课统计 |
| `review_rate_limits` | `user_id` (PK)、`window_started_at`、`window_count`、`day_bucket`、`day_count`、`last_submitted_at` | 主键唯一 | 服务端单写事务执行 `60 s` 冷却与 `10 次 / 天` 限额 |
| `governance_requests` | `id` (UUID PK)、`request_type`、`requester_user_id`、`requester_kind`、`target_teacher_id`、`target_course_id`、`target_offering_id`、`target_review_id`、`statement`、`evidence_summary`、`status`、`resolution`、`created_at`、`updated_at`、`resolved_at` | `idx_gov_status(status, created_at)` | 资料纠错、开课纠错、评价举报与撤回申请 |
| `governance_events` | `id` (PK)、`request_id` (FK CASCADE)、`actor_type`、`actor_id`、`action`、`from_status`、`to_status`、`note`、`created_at` | `idx_gov_events_req(request_id)` | 工单流转事件 |
| `data_corrections` | `id` (PK)、`request_id` (FK SET NULL UNIQUE)、`actor_hub_user`、`target_type`、`target_id`、`action`、`before_json`、`after_json`、`source_basis`、`created_at` | `UNIQUE(request_id)` | 已采纳纠错不可变台账（注销用户不删除证据，仅置空 `request_id`） |
| `correction_pins` | `target_table`、`target_id`、`field_name`、`request_id` (FK SET NULL)、`corrected_value_json`、`applied_at` | `PRIMARY KEY(target_table, target_id, field_name)` | 阻止后续 `import-seed` 覆盖人工已纠错字段 |
| `blocked_words` | `id` (PK)、`word_normalized` (UNIQUE)、`severity`（`BLOCK`/`REVIEW`）、`note`、`created_at` | `UNIQUE(word_normalized)` | 热增删敏感词表，配合内置词库生效 |
| `source_bans` | `target_hash` (PK)、`scope`（`IP`/`SUBNET`）、`reason`、`expires_at`、`created_at` | `idx_bans_exp(expires_at)` | 临时来源封禁 |
| `system_settings` | `key` (PK)、`value`、`updated_at` | 主键唯一 | 热配置开关（见第六节） |
| `admin_audit_logs` | `id` (PK)、`actor`、`action`、`target_type`、`target_id`、`result`、`created_at` | 触发器禁止 `UPDATE` / `DELETE` | 只追加脱敏审计（保留至少 30 天） |

**内存只读目录快照**：服务启动及每次 `import-seed`、审核状态变更或纠错写回提交后，原子构建并替换不可变快照（含学院表、当前学期、按中文拼音/区域序排好的教师列表及开课关联、公开统计），配合 `ETag` 实现微秒级检索与分页，无需 Redis。

**离线 `import-seed` 规则**：解析 `xiaoshizi/data/upc/release/` 中的 6 个 JSON 文件（校验 `manifest.json` 计数与关联完整性），单事务幂等 upsert，跳过所有命中 `correction_pins` 的字段及已确认移除的开课关系，不覆盖已产生的真实评分聚合。

## 六、文字评论平滑开启预留、审核状态机与风控

### 1. 热生效开关（`system_settings`）

| 键名 | 默认值 | 说明 |
| --- | --- | --- |
| `service_mode` | `NORMAL` | `NORMAL` / `READ_ONLY`（一键应急止损） |
| `comments_enabled` | `false` | 是否允许新提交或修改时附带文字评论 |
| `public_comments_visible` | `false` | 公开列表是否下发历史/已过审的 `comment`（允许紧急关闭显示而不删库） |
| `comment_max_length` | `500` | 文字评论开启时的最大字符数（服务端硬钳制 `50–2000`） |
| `min_independent_reviews` | `5` | 公开评分所需的独立评价者人数门槛 |
| `report_fold_threshold` | `3` | 不同来源举报自动折叠阈值 |
| `review_rate_seconds` | `60` | 单账号提交冷却秒数 |
| `review_daily_limit` | `10` | 单账号 24 小时最大提交次数 |
| `offering_burst_window_minutes` | `60` | 同一开课突发集中评价检测窗口 |
| `offering_burst_unique_users` | `5` | 窗口内触发 `offering_burst` 风险标记的独立用户数 |

**平滑开启文字评论的路径**：`reviews.comment` 字段、两档 Aho-Corasick 敏感词引擎（复用 `konsheng/Sensitive-lexicon` MIT + `blocked_words` 热词表）与管理台审核展示从第一天即接线完备。首期 `comments_enabled = false` 时，携带非空 `comment` 的写请求一律返回 `403 COMMENTS_DISABLED`，且客户端不展示输入框；未来决定开放时，只需在 `admin-hub` 将 `comments_enabled` 与 `public_comments_visible` 改为 `true`，已发布的客户端读取 `/api/v1/meta` 后自动展现评论输入与展示区域，无需迁移表结构或重新发版。

### 2. 评价生命周期状态机

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW: 学生提交（全部先审后发，写入风控标记）
    PENDING_REVIEW --> APPROVED: 管理员审核通过（事务重算 5 人阈值统计）
    PENDING_REVIEW --> REJECTED: 管理员驳回（填写脱敏原因）
    PENDING_REVIEW --> WITHDRAWN: 作者主动撤回
    REJECTED --> PENDING_REVIEW: 作者修改后重提
    APPROVED --> FOLDED_BY_REPORTS: 不同来源举报达阈值（默认 3，移出公开统计）
    FOLDED_BY_REPORTS --> APPROVED: 管理员核实恢复（重算统计）
    FOLDED_BY_REPORTS --> REMOVED: 管理员确认违规下架
    APPROVED --> WITHDRAWN: 作者主动撤回（重算统计）
    APPROVED --> REMOVED: 管理员违规下架（重算统计）
```

### 3. 多级限流

| 接口类别 | 单 IP / 单账号默认限制 | `/24`（IPv6 `/64`）网段 | 额外保护 |
| --- | --- | --- | --- |
| 公开检索 / 详情 / 评价列表 | `60 次 / min` | `300 次 / min` | 内存快照 + `ETag` 304 协商缓存 |
| 提交 / 修改评价 | `1 次 / 60 s`、`10 次 / 24 h`（按账号） | `40 次 / h` | 强制 `STUDENT` 账号 + 单写事务频控 + 突发风险标记 |
| 点赞 / 取消点赞 | `30 次 / min`（按账号） | `120 次 / min` | 主键去重幂等写入 |
| 举报 / 纠错工单 | `10 次 / h`（按账号 / IP） | `30 次 / h` | 举报双维度去重 |

## 七、HTTP API 与 `admin-hub` 接入契约草案

### 1. 公开只读接口（免登录）

| 方法与路径 | 查询/请求要点 | 响应要点 | 说明 |
| --- | --- | --- | --- |
| `GET /healthz` | 无 | `{ ok, catalogLoaded, teacherCount, offeringCount }` | 探活与快照状态 |
| `GET /api/v1/meta` | 无 | `serviceMode`、`ratingVersion`（`2`）、`minIndependentReviews`、`commentsEnabled`、`publicCommentsVisible`、`commentMaxLength`、`colleges[]`、`terms[]` | 支持 `ETag`；前端据此动态控制文字评论 UI |
| `GET /api/v1/teachers` | `query`、`collegeId`、`onlyThisTerm`、`courseOnly`、`page`、`pageSize`（最大 `50`） | `{ items[], total }`（仅按姓名+ID 排序；未达 5 人字段为 `null`） | 内存快照检索 |
| `GET /api/v1/teachers/{id}` | 路径教师 ID（参数化，防路径遍历） | 教师公开信息、开课列表及分课程 `offeringRatingStats` | 不返回个人联系方式 |
| `GET /api/v1/teachers/{id}/reviews` | `courseId?`、`termId?`、`page`、`pageSize`（最大 `30`） | `{ items[], total }`（`authorNickname` 固定 `匿名石大学子`、`createdWeek` 周分桶、`comment` 受 `publicCommentsVisible` 门控；带有效令牌附带 `likedByMe`） | 仅返回 `APPROVED` 评价 |

### 2. 登录态业务接口（统一社区账号 Bearer Token）

| 方法与路径 | 准入要求 | 关键行为 |
| --- | --- | --- |
| `POST /api/v1/reviews` | `ACTIVE` 且 `STUDENT` | 校检 `X-Rating-Version: 2`（防旧客户端）、六维 `4.0–5.0` 一位小数、评论开关与敏感词，进入 `PENDING_REVIEW` |
| `PUT /api/v1/reviews/{id}` | 本人且 `STUDENT` | 允许修改 `PENDING_REVIEW` 或 `REJECTED` 评价，重提后回到 `PENDING_REVIEW` |
| `POST /api/v1/reviews/{id}/withdraw` | 本人 | 撤回评价并在事务内重算统计与刷新快照 |
| `GET /api/v1/me/reviews` | 已登录 | 查看本人全部评价状态（含待审、驳回原因、已撤回、已折叠） |
| `PUT / DELETE /api/v1/reviews/{id}/like` | `ACTIVE` 且 `STUDENT` | 幂等点赞/取消，返回 `{ liked, likeCount }` |
| `POST /api/v1/reviews/{id}/reports` | 已登录 | 双维度去重举报；达阈值自动折叠并触发异步脱敏告警 |
| `POST /api/v1/governance/requests` | 已登录（含 `STAFF`） | 提交教师/课程/开课纠错或评价撤回请求 |
| `GET /api/v1/me/governance/requests` | 已登录 | 查看本人提交工单的处理进度 |
| `POST /api/v1/governance/requests/{id}/withdraw` | 本人 | 撤回未结案工单 |

### 3. 回环内部接口（Nginx 全部拦截返回 `404`）

- **`services/dining`**：`POST /internal/auth/v1/introspect`（校验 `COMMUNITY_AUTH_SECRET` 的 `hubauth` HMAC 签名）。
- **`services/course-eval`**：`POST /internal/users/{id}/purge`（校验 `COMMUNITY_AUTH_SECRET` 的 `hubauth` HMAC 签名；供 `DELETE /api/v1/auth/me` 注销级联清理）。

### 4. `admin-hub` 注册与 RBAC 策略

在 `services/admin-hub/deploy/modules.json` 注册 `id: "course-eval"`、`baseUrl: "http://127.0.0.1:8082"`、`secretEnv: "HUB_SECRET_COURSE_EVAL"`、`summaryPath: "/admin/api/v1/hub-summary"`、`panelPath: "/admin/hub-panel.js"`（操作人审计记 `hub:<username>`）：

- `VIEWER`：`GET /overview`、`GET /reviews`、`GET /governance`、`GET /corrections`、`GET /import-batches`、`GET /blocked-words`、`GET /bans`、`GET /settings`、`GET /audit-logs`。
- `MODERATOR`：含 `VIEWER` + `POST /reviews/{id}/action`（`APPROVE`/`REJECT`/`REMOVE`/`RESTORE`）+ `POST /governance/{id}/process` + `POST /governance/{id}/apply-correction`（必填 `sourceBasis`，自动写 `correction_pins` 并刷新快照）+ `POST/DELETE /blocked-words`、`bans`。
- `MODULE_ADMIN`：含 `MODERATOR` + `PUT /settings`（热调 `comments_enabled`、`public_comments_visible`、`comment_max_length`、`service_mode`、`min_independent_reviews` 与频控参数）。

### 5. 统一错误响应与固定错误码

沿用食堂评价错误信封 `{ "error": { "code": "...", "message": "..." }, "retryAfterSeconds": <可选> }`，核心错误码包括：

`INVALID_REQUEST`、`VALIDATION_FAILED`、`AUTH_REQUIRED`、`USER_MUTED`、`USER_BANNED`、`STUDENT_ACCOUNT_REQUIRED`、`ACCOUNT_KIND_REVERIFY_REQUIRED`、`RATING_VERSION_MISMATCH`、`COMMENTS_DISABLED`、`CONTENT_BLOCKED`、`DUPLICATE_OFFERING_REVIEW`、`RATE_LIMITED`、`SOURCE_BANNED`、`SERVICE_READ_ONLY`、`TEACHER_NOT_FOUND`、`OFFERING_NOT_FOUND`、`REVIEW_NOT_FOUND`、`FORBIDDEN`、`ALREADY_REPORTED`、`AUTH_SERVICE_UNAVAILABLE`、`INTERNAL_ERROR`。

## 八、Android 客户端 `:core:community-auth` 与 `:feature:course-eval` 设计

### 1. 模块依赖与插件契约

- 新增共享模块 `:core:community-auth` 与 `:feature:course-eval`（均不列入 `editionModules`）。
- `:feature:course-eval` 允许依赖：`:core:plugin-api`、`:core:plugin-ui`、`:core:designsystem`、`:core:platform`、`:core:community-auth` 与既有 `okhttp` / `kotlinx-serialization-json` / `kotlinx-coroutines-android`。严禁依赖 `:app`、其他 `:feature:*`、`:core:account*` 或 `:core:upc-auth`。
- 插件契约：
  - `PluginDescriptor(id = PluginId.parse("courseeval"), version = "1.0.0")`；
  - 稳定路由 `PluginRouteId.parse("courseeval.home")`；
  - 仅贡献服务目录入口（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.STUDY`、`title = "课程评价"`、`subtitle = "教师与课堂六维反馈"`），支持图钉固定到首页，**不新增底部 Tab**。
- **跨模块一键直达**：参照既有 `DirectoryCampusMap` 模式，通过宿主暴露极薄的 `CourseEvalRequests`（传递预填 `query` 关键词）。在课表课程详情、公开培养方案课程详情与校园通讯录教师名录提供「查课程评价」按钮，点击后带参跳转 `courseeval.home`，全程保持 feature 之间零互依赖。

### 2. 核心界面与交互

1. **检索首页**：搜索框（支持「全部 / 仅搜课程」切换）、学院筛选胶囊、「仅看本学期」开关、稳定按姓名排序的教师列表卡片（显示身份徽标、学院与开课概览；未满 5 人明确显示「样本不足 · N/5」）。
2. **教师详情页**：官方师资 vs 课表来源身份提示、原生 Compose `Canvas` 六维雷达图（零重图表库；样本不足时不画假满格数据）、按课程/学期展开的开课统计、已通过的匿名周分桶反馈列表与点赞、举报及「资料纠错」入口。
3. **六维评分 Sheet**：选择该教师对应课程与学期、6 项 `4.0–5.0`（0.1 步进）滑杆或精确步进控件；**仅当 `meta.commentsEnabled == true` 时渲染文字评论输入框**并动态展示剩余字数上限；提交后明确提示「已提交，等待审核」。
4. **我的评价与纠错进度**：查看待审/通过/驳回原因/已撤回/已折叠记录，支持驳回后修改重提与撤回。
5. **共享账号状态**：右上角入口复用 `CommunityAuthSheet`，显示当前校园邮箱账号状态并提示与食堂评价共用。当 `STAFF` 或 `UNKNOWN` 账号尝试写课程评价时给出清晰中文指引，不静默失败。

### 3. 本地缓存与隐私诊断边界

- 目录与元数据缓存：`noBackupFilesDir/course-eval/meta-cache-v1.json`（含 `ETag`，仅缓存公开字典与用户主动检索过的近期页快照，设体积与条数上限）。
- 受 `LocalPluginPageActive` 门控：App 启动、首页渲染与相邻 Tab 预加载不主动请求 `eval.upcpocket.cn`。
- 诊断日志仅允许记录固定动作枚举、HTTP 状态码与耗时，严禁记录令牌、邮箱、评价内容或搜索关键词。

## 九、分阶段实施路线与最小必要验收边界

| 阶段 | 交付内容 | 最小必要验证 |
| --- | --- | --- |
| **阶段一：统一认证扩展与 Go 后端** | `services/dining` v2 迁移（`account_kind` + 回环 `/internal/auth/v1/introspect` + `DELETE /api/v1/auth/me`）；新建 `services/course-eval/`（表结构、内存快照、`import-seed`、六维 `4.0–5.0`、5 人门槛、`correction_pins`、评论热开关与两档敏感词、回环注销清理） | `go test -v ./...`、`go vet ./...` 覆盖：`account_kind` 判定与回填、回环 HMAC 验签与重放拒绝、`4.15` 精确拒收、5 人门槛、突发标记、`comments_enabled` 开关切换、重导不覆盖 `correction_pins`、注销级联清理与审计触发器防篡改 |
| **阶段二：`admin-hub` 接入** | `modules.json` 增配 `course-eval` 策略、开发 `web/hubpanel/hub-panel.js`（审核队列、纠错写回、评论开关与参数、只追加审计） | `admin-hub` 与 `course-eval` RBAC 合约测试（`VIEWER`/`MODERATOR`/`MODULE_ADMIN` 越权拦截） |
| **阶段三：Android 客户端接入** | 新建 `:core:community-auth`（含食堂旧会话无感迁移）、改造 `:feature:dining` 接入共享仓库、新建 `:feature:course-eval` 与宿主 `CourseEvalRequests` 窄桥接、同步 `ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md`、`docs/m5/README.md` 与 `ADR 015` | `checkModuleBoundaries`、`:core:community-auth:testDebugUnitTest`、`:feature:dining:testDebugUnitTest`、`:feature:course-eval:testDebugUnitTest`、`:app:testPublicOssDebugUnitTest`（相关用例）与 `:app:lintPublicOssDebug` |
| **阶段四：上线部署与真机冒烟** | `eval.upcpocket.cn` 解析与 TLS、Nginx 封禁 `/admin*` 与 `/internal*`、滚动升级 `services/dining`、离线导入 `2026-2027-1` 种子、注册进 `admin-hub`、构建签名 Release 预览包实测 | 实测公网 `/admin` 与 `/internal` 返回 `404`、同一校邮账号在食堂与课程评价间无缝共享、`STAFF` 账号拦截、评课提交→`admin-hub` 过审→5 人门槛逻辑、评论开关热切换与注销清理闭环 |

> **当前验证边界说明**：`services/course-eval/`（`https://eval.upcpocket.cn`，ECDSA TLS 有效期至 `2027-03-27`）与 `services/dining/`（v2 `account_kind` 迁移 + 回环自省 + `DELETE /api/v1/auth/me`）已完成本地 Go 全量单测、真实 `2026-2027-1` 公开目录导种（`17` 学院 / `1,555` 教师 / `1,342` 课程 / `2,946` 开课关系）、公网 HTTPS 与封禁回归（`eval /admin`、`eval /internal`、`dining /internal` 均返回 `404`）、回环 HMAC 自省与 `hub-summary` 核验（同机总已用内存由 `452 MiB` 升至 `489 MiB`，剩余可用 `1,187 MiB`）。阶段三 Android 客户端（`:core:community-auth` 含旧食堂会话一次性迁移、`:feature:dining` 接入、`:feature:course-eval` 插件与原生六维雷达图、课表/培养方案/教师名录「查课程评价」窄桥接及 [ADR 015](../adr/015-course-eval-and-unified-community-auth.md)）已通过 `checkModuleBoundaries`、`:core:community-auth` / `:feature:dining` / `:feature:course-eval` 单测、定向 `:app:testPublicOssDebugUnitTest` 及 `:app:assemblePublicOssDebug`。尚未完成真实浏览器 `admin-hub` 三模块面板验收、真实学生邮箱端到端评课与注销联调，以及阶段四签名 Release 预览包真机冒烟。

## 十、已确认的下一阶段优化清单（2026-12-27 已实现并部署服务端 v1.1）

1. **多学期导种修复与授课记录折叠（已完成）**：
   - 已修复 [seed.go](../../services/course-eval/internal/store/seed.go) 中导入含 `is_current = true` 的新学期时先清空旧学期 `is_current` 且 `ON CONFLICT` 更新 `is_current`，避免触发 [migrations.go](../../services/course-eval/internal/store/migrations.go) 中 `terms_single_current_idx` 唯一约束冲突；
   - `courses` 导种已增加按 `code` 回退复用已有 `course.id` 的兜底并重映射开课关系，同时新增 `POST /admin/api/v1/catalog/reload` 热重载接口；
   - 客户端 [CourseEvalScreen.kt](../../feature/course-eval/src/main/kotlin/com/upcpocket/app/courseeval/CourseEvalScreen.kt)「授课记录」已按规范化课程名折叠多学期及「课名不变、编号变更」的同名课程，展示跨学期汇总、编号提示与学期筛选胶囊（后端 `/api/v1/teachers/{id}/reviews` 支持 `courseName` 跨编号筛选）。
2. **纯评分直发、文字评价先审后发（已完成）**：
   - 无文字评论且未命中风控标记（`risk_flags` 为空）的纯六维打分提交后直接 `APPROVED`，即时重算聚合分与刷新内存快照；
   - 携带非空文字评论，或触发突发刷评/高频风控标记的提交仍进入 `PENDING_REVIEW` 人工复核；
   - `system_settings` 新增 `auto_approve_score_only` 开关（默认 `true`，`admin-hub` 可一键切回全量先审后发）；保留 `5` 名独立学生公开门槛与举报自动折叠机制，并放开已公开纯评分的本人修改与重算。
3. **考核方式字段（已完成：可选 + 有就公开）**：
   - 评价界面新增**可选**两步选择：「过程化考核」或「有期末考试 → 闭卷 / 开卷 / 半开卷」；
   - 服务端已通过 SQLite `v2` 迁移为 `reviews` 新增可空 `assessment_mode` 列（向后兼容旧记录）并在线上 `eval.upcpocket.cn` 完成平滑升级（`schema_migrations = [1, 2]`）；
   - 每条匿名反馈卡片展示考核方式标签；授课记录卡片**只要有已公开评价就直接展示考核方式众数分布**（不受 `5` 人评分隐藏门槛限制）。
