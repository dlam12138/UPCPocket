# UPC Pocket 食堂评价服务（Go 模块化单体）

本工程位于 `services/dining/`（Go `1.26.0`），独立于根 Android Gradle 工程，不打入 APK，并与仓库既有 [backend/README.md](../../backend/README.md)（校方账密托管试点工程）及 [services/lost-found](../../services/lost-found/README.md)（失物招领服务）彻底物理隔离。架构与安全设计详见 [2026-12-26-dining-review-plan.md](../../docs/design/2026-12-26-dining-review-plan.md)。

## 目录结构

- `cmd/server/`：服务入口与辅助子命令（`gen-secret`、`hash-password`、`import-seed`、`version`）。
- `internal/config/`：环境变量加载与强制校验（四把独立随机密钥、Argon2id 管理员口令哈希、SMTP TLS 模式与配额约束）。
- `internal/domain/`：实体、枚举、固定错误码、校园邮箱规范化校验（仅允许 `@s.upc.edu.cn` 与 `@upc.edu.cn`，拒绝 `+` 别名）、昵称/口令/评价/举报与目录参数校验。
- `internal/security/`：邮箱与 OTP 的 HMAC-SHA256 单向摘要、Argon2id 口令哈希（并发受控）、可吊销 Bearer 会话令牌摘要、可信代理 `X-Forwarded-For` 解析、PoW 挑战与单次 `nonce` 防重放、有界 LRU 令牌桶限流与管理会话。
- `internal/mailer/`：基于 Go 标准库 `net/smtp` 与 `crypto/tls` 的通用 SMTP 适配（支持 `465` 隐式 TLS / `587` STARTTLS）、开发态 `noop` 模式以及受 `daily_quotas` 原子保护的发信日配额熔断。
- `internal/store/`：纯 Go `modernc.org/sqlite` WAL 双池（单写四读）、V1 20 表结构迁移、幂等种子导入、事务级档口评分重算、每用户每档口单评部分唯一索引、点赞/收藏/举报双维度去重折叠与定时清理。
- `internal/media/`：魔数校验、`image.DecodeConfig` 解压炸弹预检、有界并发解码（默认 `2` 槽位）、JPEG 重编码去 EXIF/GPS，以及彼此隔离的封面图目录（`256 MiB`）与评价图目录（`4 GiB`）。
- `internal/moderation/`：归一化文本处理、复用 [konsheng/Sensitive-lexicon](https://github.com/konsheng/Sensitive-lexicon)（MIT License，详见 [NOTICE](third_party/sensitive-lexicon/NOTICE.md) 与 [LICENSE](third_party/sensitive-lexicon/LICENSE)）的内置 Aho-Corasick 两档基础词库、SQLite 热词表与 `ImageModerator` 抽象（`noop` / `tencent_ims` / `aliyun_green` 占位）。
- `internal/notify/`：异步节流 Webhook 告警（支持 `generic`、`feishu`、`dingtalk`、`bark`，严禁输出邮箱、验证码、口令或评价全文）。
- `internal/httpapi/` 与 `web/admin/`：公开目录/认证/评价/互动 API（含密码确认的级联注销 `DELETE /api/v1/auth/me`）、供课程评价复用的回环自省接口 `POST /internal/auth/v1/introspect`、统一管理中台适配接口（`GET /admin/api/v1/hub-summary`、`GET /admin/hub-panel.js`、`GET /admin/api/v1/catalog/photos/{id}`）、管理端 `/admin/api/v1/*` 接口与 `go:embed` 内置响应式管理页。
- `scripts/import_zhushan_seed.py`：纯标准库离线脚本，从 PR #93 原型 HTML 提取珠山餐厅 2F / 3F 共 `40` 个展示单元、`57` 道菜品与 `40` 张去 EXIF 封面图，并严格剔除原型演示评分与虚构评论数。

## 本地运行与测试

```powershell
go test -v ./...
go vet ./...
```

离线提取种子并导入临时数据库：

```powershell
python scripts/import_zhushan_seed.py --out seed-out
go run ./cmd/server import-seed --dir seed-out
```

重复执行 `import-seed` 为幂等操作：会更新目录元数据，但不会覆盖已经产生的真实评分聚合结果；新增档口初始 `review_count = 0`、`avg_score = NULL`。

生成部署密钥与管理员口令哈希：

```bash
./dining-server gen-secret
printf '%s\n' 'replace-with-strong-password' | ./dining-server hash-password
```

## 统一社区认证与管理中台接入（v2）

- **退出与全设备撤销（2026-12-28；2026-12-29 跨服务同步）**：`POST /api/v1/auth/logout` 要求携带 Bearer 令牌且不再忽略数据库删除错误；新增 `POST /api/v1/auth/logout-all` 一次吊销当前账号全部会话（在 `READ_ONLY` 维护模式与用户禁言态下仍可用）。退出、全端退出、重置密码及管理端封禁/状态变更提交后，统一通过回环 HMAC `POST /internal/auth/v1/revoke` 通知下游立即失效认证缓存（可选 `COMMUNITY_REVOKE_URLS`，未设置时自动从 `COMMUNITY_PURGE_URLS` 主机推导）；下游失败不阻断本机撤销并返回 `downstreamRevoked: false`（管理端审计记录 `SYNC_DEGRADED`）。用户评价图接口 `GET /api/v1/review-images/{id}` 返回 `Cache-Control: no-store`，公开档口封面图 `GET /api/v1/catalog/photos/{id}` 维持 `public, max-age=86400`。**升级服务端时先升级课程评价再升级食堂服务。**
- **注销部署顺序** 先升级课程评价服务，再升级食堂服务。设置 `COMMUNITY_AUTH_SECRET` 时必须同时配置 `COMMUNITY_PURGE_URLS`，每个地址均应指向回环 HTTP 的 `/internal/users/{id}/purge`，否则启动失败。所有下游须返回 HTTP 200、`purged=true` 和匹配的 `userId`。任一确认失败会保留食堂账号，可重新提交注销。已经完成的下游清理不会回滚。
- **统一社区账号**：通过迁移 v2 为 `users` 新增 `account_kind`（`@s.upc.edu.cn` / `@upc.edu.cn`），配置 `COMMUNITY_AUTH_SECRET` 与回环 `COMMUNITY_PURGE_URLS`（如 `http://127.0.0.1:8082/internal/users/{id}/purge`）后，供 [course-eval](../course-eval/README.md) 经回环 HMAC 自省共享同一轻账号并执行注销级联清理。
- **管理中台收归**：配置 `ADMIN_HUB_SECRET` 并将 `ADMIN_LOCAL_LOGIN_ENABLED` 设为 `false` 后，管理能力统一经 [admin-hub](../admin-hub/README.md)（`https://admin.upcpocket.cn`）分权调用。

## 部署说明（与失物招领同机共存）

1. 复制 `.env.example` 为受保护的 `.env`（`chmod 600`），填入四把独立随机密钥、Argon2id 管理员口令哈希、SMTP 配置（`MAILER_PROVIDER=smtp`、`SMTP_TLS_MODE=implicit` 或 `starttls`），以及 `ADMIN_HUB_SECRET`、`ADMIN_LOCAL_LOGIN_ENABLED=false`、`COMMUNITY_AUTH_SECRET`、`COMMUNITY_PURGE_URLS`。
2. 方式一（Docker）：执行 `docker compose up -d --build`，容器仅监听 `127.0.0.1:8081`，与失物招领 `127.0.0.1:8080` 隔离。
3. 方式二（`systemd`）：静态交叉编译 `CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o dining-server ./cmd/server`，参考 `deploy/dining.service.example` 配置 `/etc/upcpocket-dining/.env` 与 `/var/lib/upcpocket-dining`。
4. 由边缘代理（[services/pqc-edge](../pqc-edge/README.md) 或 Caddy/Nginx，参考 `deploy/Caddyfile.example`）终止 TLS 并限制 `20MB` 请求体上限，同时在公网封禁 `/admin` 与 `/internal` 前缀返回 `404`。
5. 管理台统一入口：`https://admin.upcpocket.cn`（原独立 `/admin` 已从公网封禁），支持审核与举报复核、目录/档口/菜品/封面图维护、用户禁言与封禁、敏感词热增删、来源封禁、配额查看与四档应急模式（`NORMAL` / `PRE_REVIEW_ALL` / `TEXT_ONLY` / `READ_ONLY`）。

## 当前验证边界

- 服务端已上线 `https://dining.upcpocket.cn`，接通阿里云 DirectMail `465` 隐式 TLS，完成 v2 统一社区认证迁移与 `admin-hub` 回环接入；公网 `/admin` 与 `/internal` 已封禁返回 `404`。
- Android 共享认证模块 `:core:community-auth`（含旧食堂会话一次性无感迁移）与 `:feature:dining` 客户端已完成接入与本地单测/编译检查。
- 真实校园邮箱端到端收信注册、带 EXIF 图片实拍上传与 `2.2.4` 真机冒烟验收尚待推进；`aliyun_green` 审图适配器当前为 fail-closed 占位实现（降级为人工待审），`tencent_ims` 未经真实云凭据实测。
