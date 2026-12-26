# UPC Pocket 统一管理中台（`services/admin-hub`）

本服务是独立于业务进程的 Go 统一管理网关与 RBAC 控制台（建议监听 `127.0.0.1:8090`，由 Nginx 代理至 `https://admin.upcpocket.cn`）。业务服务（`lost-found`、`dining` 及未来模块）继续保持物理隔离，通过本机回环 HMAC-SHA256 签名请求接入，详见[设计计划](../../docs/design/2026-12-26-admin-hub-plan.md)与 [ADR 014](../../docs/adr/014-unified-admin-hub-and-rbac.md)。

## 常用命令

```bash
admin-hub-server version
admin-hub-server gen-secret
admin-hub-server bootstrap --data-dir /var/lib/upcpocket-admin-hub --username admin --output-file /root/admin-hub-initial-superadmin.txt
admin-hub-server reset-superadmin --data-dir /var/lib/upcpocket-admin-hub --username admin --output-file /root/admin-hub-reset.txt
admin-hub-server serve
```

## 新增一个未来模块（无需改动 `admin-hub` 代码）

1. 在新 Go 服务引入 `services/common`（`replace github.com/dlam12138/UPCPocket/services/common => ../common`），用 `hubauth.NewVerifier(secret, maxBody)` 校验 `/admin/*` 的 `X-Admin-Hub-*` HMAC 头与回环来源。
2. 暴露 `GET /admin/api/v1/hub-summary`，返回 `hubcontract.Summary` JSON。
3. 内嵌并暴露 `GET /admin/hub-panel.js`，调用 `window.HubModules.register('<module-id>', { mount(el, sdk), unmount() })`；图片统一经 `sdk.imageUrl(...)` 读取以保持严格同源 CSP。
4. 在 `modules.json` 增加该模块条目与默认拒绝路由策略表，在 `.env` 配置独立的 `HUB_SECRET_<MODULE>`，重启 `admin-hub`。
