# 统一管理中台（`admin-hub`）架构与实施计划

- 日期：2026-12-26
- 状态：阶段一至阶段三已全部完成（`https://admin.upcpocket.cn` 已上线并接入 `lost-found`、`dining`、`course-eval` 三模块，完成 HTTPS RBAC 与回环代理验收，旧公网 `/admin*` 已封禁返回 `404`；`preview.12` 已新增 TOTP 2FA 双因素认证，公网边缘前置已升级为 [services/pqc-edge](../../services/pqc-edge/README.md) 抗量子 TLS 1.3；待人工浏览器首次登录改密验收）
- 关联决策：[ADR 014](../adr/014-unified-admin-hub-and-rbac.md)、[ADR 012](../adr/012-lost-and-found-community-service.md)、[ADR 013](../adr/013-dining-review-service-and-email-auth.md)

## 背景与目标

`services/lost-found/`、`services/dining/` 与 `services/course-eval/` 均为独立的 Go `1.26.0` + SQLite WAL 社区服务，各自内嵌管理后台。为避免未来继续新增社区服务时管理入口分散、账号口令重复维护以及公网暴露多个 `/admin` 面，本项目引入独立的统一管理中台 `services/admin-hub/`（Go `1.26.0`），在保持各业务服务物理隔离的前提下提供单一入口（`https://admin.upcpocket.cn`）、多管理员按模块分权（RBAC）、TOTP 双因素认证（2FA）、总览聚合看板和集中审计日志。

## 总体拓扑

- **公网入口（[services/pqc-edge](../../services/pqc-edge/README.md) / Nginx）**：
  - `https://admin.upcpocket.cn` 终止混合抗量子 TLS 1.3（优先 `X25519MLKEM768`）并反向代理至 `127.0.0.1:8090`（`admin-hub.service`）。
  - `https://lostfound.upcpocket.cn`、`https://dining.upcpocket.cn` 与 `https://eval.upcpocket.cn` 仅保留面向客户端的 `/api/v1/*` 与 `/healthz`，公网 `/admin*`（及 `/internal*`）返回 `404`。
- **回环内网通信**：`admin-hub` 仅允许配置 `http://127.0.0.1:<port>` 或 `http://[::1]:<port>` 上游地址，每个下游使用独立的 32 字节以上 HMAC-SHA256 共享密钥（`ADMIN_HUB_SECRET`），绝不跨模块复用。
- **App 客户端零改动**：公开业务 API 路径、响应格式和数据库均不发生迁移或停机变更。

## 模块与公共契约

1. `services/common/`（零外部依赖，仅标准库）：
   - `hubcontract`：定义 `Role`（`SUPER_ADMIN` / `MEMBER`）、`Scope`（`NONE` / `VIEWER` / `MODERATOR` / `MODULE_ADMIN`）及总览摘要结构 `Summary`。
   - `hubauth`：定义 `X-Admin-Hub-*` 请求头、`CanonicalString` HMAC-SHA256 签名与回环验签中间件（含 `±60 s` 时间窗、Nonce 防重放及请求体 SHA-256 校验并还原 `r.Body`）。
2. `services/admin-hub/`：
   - SQLite WAL 持久化 4 张表：`admin_users`、`admin_module_grants`、`admin_sessions`（仅保存令牌 `SHA-256` 摘要）与 `hub_audit_logs`。
   - 启动时通过 `modules.json` 载入模块清单与默认拒绝路由策略表；未匹配策略的接口一律返回 `403`。
   - 内嵌响应式中文管理壳（零外部资源、禁止 `innerHTML`），动态按需加载各模块 `hub-panel.js`。
3. 业务服务最小增量适配（`services/lost-found/`、`services/dining/`）：
   - 新增 `ADMIN_HUB_SECRET` 与 `ADMIN_LOCAL_LOGIN_ENABLED`（默认 `true` 兼容独立运行；设为 `false` 时强制要求配置 `ADMIN_HUB_SECRET`）。
   - 新增 `GET /admin/api/v1/hub-summary` 与 `GET /admin/hub-panel.js`（食堂服务另补 `GET /admin/api/v1/catalog/photos/{id}` 保证同源加载封面图）。
   - 在各自审计日志中写入 `hub:<username>` 操作人标记。

## 权限矩阵（RBAC）

| 级别 | 定位 | 失物招领 | 食堂评价 |
| --- | --- | --- | --- |
| `NONE` | 无权限 | 侧栏、总览与 API 全部不可见（`403`） | 侧栏、总览与 API 全部不可见（`403`） |
| `VIEWER` | 只读巡检 | 概览、帖子、图片、敏感词、封禁、参数与审计只读 | 概览、评价、目录、用户、图片、敏感词、封禁、参数与审计只读 |
| `MODERATOR` | 审核运营 | 含 `VIEWER` + 帖子审核/下架删图 + 敏感词与来源封禁 | 含 `VIEWER` + 评价审核/下架删图 + 档口/菜品/封面图维护 + 用户禁言/封禁 + 敏感词与来源封禁 |
| `MODULE_ADMIN` | 模块负责 | 含 `MODERATOR` + 修改运行参数与应急模式 | 含 `MODERATOR` + 修改运行参数、SMTP 日上限与应急模式 |

`SUPER_ADMIN` 隐式拥有全部已注册模块与未来新模块的 `MODULE_ADMIN` 权限，并可创建/禁用/重置其他管理员、分配模块权限、强制下线会话及查看全局审计日志；系统事务级禁止禁用或降级最后一个活跃 `SUPER_ADMIN`。

## 阶段三上线步骤（已完成，留档）

1. 在域名解析添加 `admin.upcpocket.cn` 的 `A` 记录指向 `47.105.44.98`。
2. 为 `lost-found` 与 `dining` 分别生成独立 32 字节密钥，写入各自 `.env` 并滚动重启（暂保持 `ADMIN_LOCAL_LOGIN_ENABLED=true`）。
3. 部署 `admin-hub.service`（系统用户 `adminhub`、`MemoryMax=256M`），配置 `modules.json`、签发 TLS 证书并启用 Nginx 反代至 `127.0.0.1:8090`。
4. 执行 `admin-hub-server bootstrap` 生成初始超管口令并写入 `0600` 文件；登录完成强制改密、新建协管与越权拦截验收。
5. 验收通过后，将两个业务服务的 `ADMIN_LOCAL_LOGIN_ENABLED` 改为 `false` 并重启，同时在 Nginx 中对两个业务域名的 `/admin*` 返回 `404`。
