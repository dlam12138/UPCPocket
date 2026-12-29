# ADR 014：引入统一管理中台（`admin-hub`）与多管理员按模块分权

- 状态：Accepted（服务端已部署至 `https://admin.upcpocket.cn`，两个子业务公网 `/admin*` 已封禁并返回 `404`）
- 日期：2026-12-26
- 依据：[统一管理中台计划](../design/2026-12-26-admin-hub-plan.md)、[ADR 012](012-lost-and-found-community-service.md) 与 [ADR 013](013-dining-review-service-and-email-auth.md)。

## 背景与决定

随着 `services/lost-found/` 与 `services/dining/` 先后落地，未来仍可能接入更多社区服务。若继续各自暴露公网 `/admin` 与独立账号口令，会放大暴露面并增加运维成本；若强行合并为单一业务单体，则会破坏进程、数据库与配额隔离。决定如下：

1. **业务物理隔离 + 独立管理网关**：新增 `services/admin-hub/`（监听 `127.0.0.1:8090`，计划反代至 `https://admin.upcpocket.cn`），各业务服务继续保留独立进程、Linux 用户、SQLite WAL 数据库和公开域名，面向 App 客户端零改动。
2. **极薄公共契约包**：新增仅依赖 Go 标准库的 `services/common/`，沉淀 `hubcontract`（角色/权限/总览契约）与 `hubauth`（回环来源校验 + 每模块独立 HMAC-SHA256 签名 + 时间窗/Nonce 防重放 + 请求体摘要校验）。未来再新增业务时，按需将其他通用模块迁入 `services/common/`。
3. **两层 RBAC 与默认拒绝转发**：`admin-hub` 支持 `SUPER_ADMIN` 与 `MEMBER` 两类全局角色，以及模块级 `VIEWER` / `MODERATOR` / `MODULE_ADMIN` 三档授权。代理层按 `modules.json` 声明式策略表匹配并默认拒绝未登记路由，下游服务二次验签并校验 `Scope`，形成纵深防御；禁止禁用或降级最后一个活跃 `SUPER_ADMIN`。
4. **插件化面板接入**：每个业务服务内嵌并提供 `GET /admin/api/v1/hub-summary` 与 `GET /admin/hub-panel.js`，后续接入新模块无需修改 `admin-hub` 源码，只需配置 `modules.json` 与独立密钥即可纳入总览、侧栏与分权体系。

## 备选方案

- **将失物招领、食堂评价与未来功能合并为单一 Go 进程**：任一业务发版或异常会牵连全部服务，且 SQLite 写锁竞争增大，故否决。
- **仅做纯前端壳跨域直连各子域名 `/admin`**：需放宽 CORS 与 `SameSite` 策略，暴露面与认证复杂度反而上升，故否决。

## 影响与验证边界

`services/common/`、`services/admin-hub/`、`services/lost-found/` 与 `services/dining/` 的增量适配、`docs/design/2026-12-26-admin-hub-plan.md` 及 `ARCHITECTURE.md` 已同步更新。本地 Go 全量测试、线上 `https://admin.upcpocket.cn` ECDSA TLS 签发、HTTPS RBAC/跨模块越权拦截、双模块总览聚合、旧公网 `/admin*` `404` 封禁以及业务公开 API（含食堂 `smtpAvailable: true`）回归均已通过；待维护者在真实浏览器使用初始超管口令登录完成首次改密与界面验收。

## 安全加固补充决定（2026-12-29，S06 / S07）

`POST /hub/api/v1/logout` 改为直接调用 `VerifySession` 并严格检查 `RevokeSessionByHash` 结果：数据库校验或撤销失败返回 `500`、保留会话 Cookie，并在审计日志记录 `REVOKE_FAILED`；仅撤销确认或确认会话已失效后才清理 Cookie。前端退出失败时不跳回登录页，而是提示重试确认。2FA / 改密 / 一次性口令界面引入会话与弹窗代次守卫，在登录态变更、切离管理员页、关闭弹窗及 `pagehide` 时清理二维码、密钥、恢复码与口令输入，阻止关闭后的异步请求回填敏感 DOM，并提示系统剪贴板留存风险。
