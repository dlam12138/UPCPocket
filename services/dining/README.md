# UPC Pocket 食堂评价服务（Go 模块化单体）

本工程位于 `services/dining/`，独立于根 Android Gradle 工程，不打入 APK，并与仓库既有 [backend/README.md](../../backend/README.md)（校方账密托管试点工程）及 [services/lost-found](../../services/lost-found/README.md)（失物招领服务）彻底物理隔离。架构与安全设计详见 [2026-12-26-dining-review-plan.md](../../docs/design/2026-12-26-dining-review-plan.md)。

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
- `internal/httpapi/` 与 `web/admin/`：公开目录/认证/评价/互动 API、管理端 `/admin/api/v1/*` 接口与 `go:embed` 内置响应式管理页。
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

## 部署说明（与失物招领同机共存）

1. 复制 `.env.example` 为受保护的 `.env`（`chmod 600`），填入四把独立随机密钥、Argon2id 管理员口令哈希与 SMTP 配置（`MAILER_PROVIDER=smtp`、`SMTP_TLS_MODE=implicit` 或 `starttls`）。
2. 方式一（Docker）：执行 `docker compose up -d --build`，容器仅监听 `127.0.0.1:8081`，与失物招领 `127.0.0.1:8080` 隔离。
3. 方式二（`systemd`）：静态交叉编译 `CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o dining-server ./cmd/server`，参考 `deploy/dining.service.example` 配置 `/etc/upcpocket-dining/.env` 与 `/var/lib/upcpocket-dining`。
4. 参考 `deploy/Caddyfile.example` 配置 `dining.upcpocket.cn` 自动 HTTPS 与 `20MB` 请求体上限。
5. 管理台入口：`https://dining.upcpocket.cn/admin`，支持审核与举报复核、目录/档口/菜品/封面图维护、用户禁言与封禁、敏感词热增删、来源封禁、配额查看与四档应急模式（`NORMAL` / `PRE_REVIEW_ALL` / `TEXT_ONLY` / `READ_ONLY`）。

## 当前验证边界

- 本阶段完成 Go 后端源码、PR #93 离线种子脚本、嵌入式管理台与自动化单测/集成测试。
- 尚未部署至真实阿里云服务器，未配置真实 SMTP 服务与 `dining.upcpocket.cn` 域名，也未接入 Android `:feature:dining` 客户端。
- `aliyun_green` 审图适配器当前为 fail-closed 占位实现（降级为人工待审）；`tencent_ims` 未经真实云凭据实测。
