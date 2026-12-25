# UPC Pocket 失物招领服务（Go 模块化单体）

本工程位于 `services/lost-found/`，独立于根 Android Gradle 工程，不打入 APK，并与仓库既有 [backend/README.md](../../backend/README.md)（校方账密托管试点工程）彻底物理分离。架构与安全设计详见 [2026-12-25-lost-and-found-plan.md](../../docs/design/2026-12-25-lost-and-found-plan.md)。

## 目录结构

- `cmd/server/`：服务入口与辅助子命令（`gen-secret`、`hash-password`、`version`）。
- `internal/domain/`：枚举、固定错误码与表单校验（寻物联系方式必填，招领联系方式/领取地点至少必填一项）。
- `internal/config/`：环境变量加载与密钥强制校验（缺少必选密钥直接启动失败）。
- `internal/security/`：`manageToken` 摘要校验、可信代理 `X-Forwarded-For` 提取与 HMAC IP 摘要、PoW 挑战与单次 `nonce` 防重放、有界 LRU 令牌桶限流、Argon2id 口令与管理会话。
- `internal/store/`：纯 Go `modernc.org/sqlite` WAL 双池（单写四读）、V1 表结构迁移、游标分页、举报去重自动折叠、7 天自动硬删除与孤儿文件清单。
- `internal/media/`：魔数校验、`image.DecodeConfig` 解压炸弹预检、有界并发解码（默认 `2` 槽位）、JPEG 重编码（展示图最长边 `≤ 1440 px`、缩略图 `≤ 360 px`、剥离全部 EXIF/GPS）与 `4 GiB` 磁盘硬配额。
- `internal/moderation/`：归一化敏感词热匹配、`ImageModerator` 抽象与 `noop`（默认）、`tencent_ims`、`aliyun_green` 适配，以及 `SHA-256` 缓存与日/月原子硬配额。
- `internal/notify/`：异步节流 Webhook 告警（支持 `generic`、`feishu`、`dingtalk`、`bark`，不含联系方式或正文）。
- `internal/httpapi/` 与 `web/admin/`：公开 `/api/v1/*` 接口、管理端 `/admin/api/v1/*` 接口及通过 `go:embed` 打入二进制的响应式管理页。

## 本地运行与测试

```powershell
go test -v ./...
go vet ./...
```

生成部署所需密钥与管理员口令哈希：

```bash
./lost-found-server gen-secret
printf '%s\n' 'replace-with-strong-password' | ./lost-found-server hash-password
```

## 部署说明（Debian 12 / 2 vCPU / 2 GiB）

1. 复制 `.env.example` 为受保护的 `.env`（`chmod 600`），填入两把独立随机密钥与 Argon2id 口令哈希。
2. 方式一（Docker）：执行 `docker compose up -d --build`，容器仅监听 `127.0.0.1:8080`。
3. 方式二（`systemd`）：静态交叉编译 `CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o lost-found-server ./cmd/server`，参考 `deploy/lost-found.service.example` 配置运行用户与数据目录 `/var/lib/upcpocket-lostfound`。
4. 参考 `deploy/Caddyfile.example` 配置 `lostfound.upcpocket.cn` 自动 HTTPS 与 `20MB` 请求体上限；防火墙仅开放 TCP `80`、`443` 及受控 SSH。
5. 管理台入口：`https://lostfound.upcpocket.cn/admin`；支持手机端快速审核、举报复核、敏感词热增删、来源封禁与四档一键应急模式（`NORMAL` / `PRE_REVIEW_ALL` / `TEXT_ONLY` / `READ_ONLY`）。

## 当前验证边界

- 默认审图模式为 `noop`（敏感词拦截 + 举报自动折叠 + 可选 Webhook 提醒）；`tencent_ims` 实现已通过本地 Mock HTTP 校验请求签名与三态映射，尚未接入真实云凭据实测；`aliyun_green` 当前为显式拒绝并降级转人工待审（fail-closed）的占位实现，待接入官方 SDK 与 RAM 子账号后启用。
- 本阶段尚未部署至真实阿里云轻量服务器，也未接入 Android `:feature:lost-found` 客户端。
