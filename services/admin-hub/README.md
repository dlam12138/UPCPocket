# UPC Pocket 统一管理中台（`services/admin-hub`）

本服务是独立于业务进程的 Go `1.26.0` 统一管理网关与 RBAC 控制台（建议监听 `127.0.0.1:8090`，由边缘代理 [services/pqc-edge](../pqc-edge/README.md) 或反向代理终止混合抗量子 TLS 1.3 并转发至 `https://admin.upcpocket.cn`）。业务服务（`lost-found`、`dining`、`course-eval` 及未来模块）继续保持物理隔离，通过本机回环 HMAC-SHA256 签名请求接入，详见[设计计划](../../docs/design/2026-12-26-admin-hub-plan.md)与 [ADR 014](../../docs/adr/014-unified-admin-hub-and-rbac.md)。

## 常用命令

```bash
admin-hub-server version
admin-hub-server gen-secret
admin-hub-server bootstrap --data-dir /var/lib/upcpocket-admin-hub --username admin --output-file /root/admin-hub-initial-superadmin.txt
admin-hub-server reset-superadmin --data-dir /var/lib/upcpocket-admin-hub --username admin --output-file /root/admin-hub-reset.txt
admin-hub-server reset-totp --data-dir /var/lib/upcpocket-admin-hub --username <username>
admin-hub-server serve
```

## TOTP 双因素认证（2FA）与退出可靠性

支持为管理员账号绑定并强制校验 TOTP 动态口令。绑定阶段由服务端本地生成二维码 PNG（`github.com/skip2/go-qrcode`，MIT 协议），通过 `data:image/png;base64,...` 随 `Cache-Control: no-store` 响应返回前端，不经任何第三方二维码接口；兼容 Microsoft Authenticator / Google Authenticator 扫码，并保留 Base32 手动输入与复制兜底（提示绑定后清理系统剪贴板）。可通过环境变量 `ADMIN_HUB_TOTP_KEY` 配置独立加密主密钥；未显式设置时自动由 `IP_HASH_SECRET` 派生（生产环境建议单独配置）。若管理员遗失动态口令设备，可在服务器通过 `admin-hub-server reset-totp` 子命令重置对应账号的 2FA 绑定。

`POST /hub/api/v1/logout` 校验数据库会话读取与撤销结果，失败时返回 `500`、保留会话 Cookie 并记入审计 `REVOKE_FAILED`；前端仅在服务端确认撤销或返回会话已失效后跳回登录页，并在登录态变化、关闭弹窗与页面离开时清空二维码、密钥、恢复码与口令输入。

## 新增一个未来模块（无需改动 `admin-hub` 代码）

1. 在新 Go 服务引入 `services/common`（`replace github.com/dlam12138/UPCPocket/services/common => ../common`），用 `hubauth.NewVerifier(secret, maxBody)` 校验 `/admin/*` 的 `X-Admin-Hub-*` HMAC 头与回环来源。
2. 暴露 `GET /admin/api/v1/hub-summary`，返回 `hubcontract.Summary` JSON。
3. 内嵌并暴露 `GET /admin/hub-panel.js`，调用 `window.HubModules.register('<module-id>', { mount(el, sdk), unmount() })`；图片统一经 `sdk.imageUrl(...)` 读取以保持严格同源 CSP。
4. 在 `modules.json` 增加该模块条目与默认拒绝路由策略表，在 `.env` 配置独立的 `HUB_SECRET_<MODULE>`，重启 `admin-hub`。
