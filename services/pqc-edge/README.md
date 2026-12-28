# UPC Pocket 抗量子 TLS 1.3 边缘代理（`services/pqc-edge`）

本工程位于 `services/pqc-edge/`，使用 Go `1.27` 构建，独立于根 Android Gradle 工程，不打入 APK。服务在公网 `:80` / `:443` 统一终止 HTTPS 连接，并转发至本机回环的 [admin-hub](../admin-hub/README.md)（`127.0.0.1:8090`）、[lost-found](../lost-found/README.md)（`127.0.0.1:8080`）、[dining](../dining/README.md)（`127.0.0.1:8081`）、[course-eval](../course-eval/README.md)（`127.0.0.1:8082`）以及官网静态站点（`upcpocket.cn` / `www.upcpocket.cn`）。

## 目录结构

- `cmd/server/main.go`：服务入口，支持 `version` 与 `-config` 参数，监听 `SIGINT` / `SIGTERM` 平滑退出与 `SIGHUP` 热重载证书。
- `internal/edge/config.go`：JSON 路由配置解析、Host 规范化去重与默认参数填充。
- `internal/edge/certs.go`：`CertStore` 按 SNI 匹配证书，支持 `SIGHUP` 强制重载与每 `60 s` 轮询文件 `mtime` 自动重载；重载失败时保留原有效证书。
- `internal/edge/limiter.go`：有界内存（最多 `16384` 个桶）单 IP 并发上限与令牌桶限流器。
- `internal/edge/server.go`：HTTP ACME HTTP-01 / `308` 跳转处理、TLS 1.3 混合抗量子配置、反向代理、静态文件服务、安全响应头与脱敏访问日志。
- `deploy/routes.json.example`：多子域名路由、封禁前缀与限流规则示例配置。
- `deploy/pqc-edge.service.example`：`systemd` 单元示例。

## 核心能力

- **混合抗量子 TLS 1.3**：最低协议版本为 TLS 1.2，优先协商 `X25519MLKEM768`，依次回退至 `SecP256r1MLKEM768`、`SecP384r1MLKEM1024`、`X25519`、`CurveP256` 与 `CurveP384`；支持 ALPN `h2` / `http/1.1` 与 SNI 证书匹配。
- **三种互斥路由模式**：每个 `host` 必须且只能配置 `upstream`（反向代理，删除客户端传入的 `X-Forwarded-For`、`X-Real-IP` 与 `Forwarded` 并按真实对端 IP 重写，`X-Forwarded-Proto` 固定为 `https`）、`staticDir`（校验路径与符号链接防止逃逸，对 `≥ 1024 B` 的 `.html`、`.css`、`.js`、`.json`、`.svg` 支持 gzip 压缩）或 `redirectTo`（`308` 永久跳转）。
- **纵深防护与默认策略**：
  - `blockedPrefixes`：命中指定前缀时直接返回 `404`（例如业务子域名封禁公网 `/admin` 与 `/internal`）。
  - 限流与并发上限：单 IP 默认最大并发 `30`（`maxConcurrentPerIP`），默认速率 `120 次/分`、`burst 40`（示例配置为 `180 次/分`、`burst 60`），可按路由、路径前缀与 HTTP 方法叠加 `rateRules`。
  - 请求体与超时：反向代理默认请求体上限 `10 MiB`（`maxBodyBytes`），默认响应头读取超时 `25 s`（`readTimeoutSec`）。
  - 安全响应头：统一注入 `Strict-Transport-Security: max-age=31536000; includeSubDomains`、`X-Content-Type-Options: nosniff`、`Referrer-Policy: no-referrer`，开启 `frameDeny` 的路由附加 `X-Frame-Options: DENY`，代理响应移除 `Server` 头。
- **ACME HTTP-01 与未知 Host 拒绝**：`:80` 仅对已配置域名提供 `/.well-known/acme-challenge/`（严格限定在 `acmeWebroot` 内并校验符号链接），其余请求 `308` 跳转 HTTPS；未知 Host 在 HTTP 与 HTTPS 均返回 `421`。
- **脱敏访问日志**：JSON 格式输出 `method`、`host`、`status`、`latencyMs`、`tlsVersion` 与 `tlsCurve`，不记录查询参数、Cookie、认证头或原始来源 IP。

## 常用命令

```bash
go test -v ./...
go vet ./...
CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o pqc-edge-server ./cmd/server
pqc-edge-server version
pqc-edge-server -config /etc/upcpocket-pqc-edge/routes.json
```

## 部署说明

1. 参考 [routes.json.example](deploy/routes.json.example) 创建 `/etc/upcpocket-pqc-edge/routes.json`，核对各域名证书路径、本机回环 `upstream`、`blockedPrefixes`、`maxBodyBytes` 与 `rateRules`。
2. 参考 [pqc-edge.service.example](deploy/pqc-edge.service.example) 安装 `systemd` 单元：设置 `GOMEMLIMIT=128MiB`、`CAP_NET_BIND_SERVICE`、`NoNewPrivileges=true`、`ProtectSystem=strict`、`ProtectHome=true`、`PrivateTmp=true` 与最小 `ReadOnlyPaths`，并通过 `ExecReload=/bin/kill -HUP $MAINPID` 触发证书热重载。
3. 本服务不接管各下游服务的业务鉴权、密钥或数据库；下游服务仍须在自身进程内校验来源、HMAC 签名、PoW 与业务权限。

## 当前验证边界

- 已具备单元测试（`internal/edge/server_test.go`）与部署模板，实际线上证书路径、限流阈值与各子域名路由以目标服务器配置为准。
