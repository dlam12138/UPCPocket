# ADR 015：课程评价插件、统一社区账号与跨模块检索桥接

- 状态：Accepted（开发阶段代码；Go 后端已部署至 `https://eval.upcpocket.cn`，Android 阶段三接入完成，尚未随正式版发布）
- 日期：2026-12-27
- 依据：[架构设计计划](../design/2026-12-27-course-eval-plan.md)、[隐私与数据说明](../PRIVACY.md)、[ADR 001](001-module-and-plugin-boundaries.md)、[ADR 003](003-data-ownership-and-schema-compatibility.md)、[ADR 011](011-public-source-closed-interfaces.md)、[ADR 013](013-dining-review-service-and-email-auth.md) 与 [ADR 014](014-unified-admin-hub-and-rbac.md)。

## 背景与决定

在 `2.2.4` 开发中，项目将小石子课程与教师评价迁移为独立 Go 模块化单体服务 `services/course-eval/`（部署于 `https://eval.upcpocket.cn`），并接入 Android 客户端。决定如下：

1. **提取共享认证模块 `:core:community-auth`**：食堂评价与课程评价共用同一校园邮箱账号（`@s.upc.edu.cn` 学生 / `@upc.edu.cn` 教职工），与学校统一认证（CAS）及 `:core:account*` / `:core:upc-auth` 物理隔离。会话统一迁至 `noBackupFilesDir/community/session-v1.enc`（Keystore alias `upcpocket.community-auth.v1`），首次加载时从旧 `dining/session-v1.enc`（alias `upcpocket.dining-auth.v1`）执行一次性无感迁移并清理旧文件；`CommunityAuthRepository` 持有单一 `StateFlow<CommunityAuthState>` 与内存令牌，并接入密码确认的失败关闭注销接口 `DELETE /api/v1/auth/me`。
2. **新增共享业务插件 `:feature:course-eval`**：不列入 `editionModules`，仅允许依赖 `:core:designsystem`、`:core:plugin-api`、`:core:plugin-ui`、`:core:platform`、`:core:community-auth`。注册 `PluginId("courseeval")` 与路由 `courseeval.home`，仅贡献服务目录入口（`UiSurface.SERVICE_DIRECTORY`、`UiCategory.STUDY`、标题「课程评价」以避免与 AI 助手「小石子」重名、图标 `UiIcon.COURSE_EVAL`），可固定到首页，**不新增底部 Tab**。
3. **默认关闭、可热开关的文字评论与精确六维评分**：客户端提交评价时强制携带 `X-Rating-Version: 2`，内部以 `40..50` 整数刻表示 `4.0–5.0`（0.1 步进）避免浮点误差；仅当服务端 `/api/v1/meta` 返回 `commentsEnabled = true` 时才渲染文字评论输入框与长度计数，默认关闭时不上传 `comment`。雷达图使用纯 Compose `Canvas` 绘制，未满独立评价人数门槛（默认 5 人）时只展示空白网格与诚实门槛提示。
4. **窄宿主桥接实现跨模块一键检索**：参照 `DirectoryCampusMap` 模式，`:feature:course-eval` 暴露 `CourseEvalCapabilities.searchRequests`；宿主 `AppGraph` 按需向 `TimetablePlugin`、`CurriculumPlugin` 与 `DirectoryPlugin` 注入极薄的可选跳转回调，在课表课程详情、公开培养方案课程详情与教师名录提供「查课程评价」，保持 feature 之间零互依赖且插件缺失时自动隐藏。

## 会话与注销补充决定（2026-12-28）

客户端按会话快照隔离个人数据、收藏和编辑操作。旧版混合收藏不自动迁移。服务端先升级课程评价，再升级食堂。启用统一认证时必须配置清理地址，食堂仅在收到匹配账号的明确清理确认后删除本地账号。课程评价在同一事务中清理用户关联并记录 `USER_PURGED`，SQLite 触发器据此阻止已认证的迟到请求重新插入个人数据。跨服务清理可重复调用，部分成功后已完成的清理无法回滚。

同日补充加固（S03 / S05 / P2a）：食堂服务端 `POST /api/v1/auth/logout` 强制要求 Bearer 并校验数据库删除结果，新增 `POST /api/v1/auth/logout-all`（禁言用户及 `READ_ONLY` 维护模式下均允许撤销会话）；客户端改为等待服务端撤销确认、区分 `CurrentSessionExpiredOnly` 与 `ServerRevokeFailed`，并校验本机密文文件删除结果（失败时展示重试清理入口，离线时支持显式「仅退出本机」）。社区认证与注销密码弹窗启用 `FLAG_SECURE` 并在销毁时清空输入。食堂用户评价图接口返回 `Cache-Control: no-store` 且客户端仅做 `5` 分钟内存缓存（封面图维持 `catalog/` 子目录磁盘缓存）。

### 复审补充（2026-12-29，S09 / S10）

课程评价新增回环 HMAC 接口 `POST /internal/auth/v1/revoke` 并在 `HTTPVerifier` 中加入撤销代次校验，防止在途自省请求将已撤销会话重新写入缓存。食堂在退出、全端退出、重置密码及管理端禁言/封禁/状态变更提交后统一通知下游立即失效缓存（`COMMUNITY_REVOKE_URLS` 可选，默认由 `COMMUNITY_PURGE_URLS` 主机推导），下游同步失败不阻断本机撤销并返回 `downstreamRevoked: false`（管理端审计记录 `SYNC_DEGRADED`）；部署建议先升级课程评价再升级食堂。食堂评价图内存缓存同步加入代次守卫，拒绝清理/剔除后的在途回写，不影响公开封面图加载。

## 备选方案

- **为课程评价新建独立账号体系**：增加学生注册与密码心智负担，故合并到 `:core:community-auth`。
- **在 APK 中打包教师/课程公开目录**：增加安装包体积且失去后台纠错即时生效能力，故目录严格仅存后端（`eval.upcpocket.cn`）。
- **新增底部「评课」Tab**：底栏已含「食堂」，继续增加会挤压触控空间，故仅放在服务目录并支持固定首页与跨模块直达。

## 影响与验证边界

`ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md`、`docs/m5/README.md` 与 `docs/adr/README.md` 已同步更新。服务端已部署并通过公网封禁与回环自省校验；Android 阶段三已覆盖 `checkModuleBoundaries` 与定向单测/编译检查；真实学生邮箱端到端评课、评论开关热切换、`admin-hub` 三模块浏览器验收与真机冒烟仍待阶段四验收。
