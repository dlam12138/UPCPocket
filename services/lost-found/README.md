# UPC Pocket 失物招领服务（Go 模块化单体）

本工程位于 `services/lost-found/`（Go `1.26.0`），独立于根 Android Gradle 工程，不打入 APK，并与仓库既有 [backend/README.md](../../backend/README.md)（校方账密托管试点工程）彻底物理分离。架构与安全设计详见 [2026-12-25-lost-and-found-plan.md](../../docs/design/2026-12-25-lost-and-found-plan.md)。

## 目录结构

- `cmd/server/`：服务入口与辅助子命令（`gen-secret`、`hash-password`、`version`）。
- `internal/domain/`：枚举、固定错误码与表单校验（寻物联系方式必填，招领联系方式/领取地点至少必填一项）。
- `internal/config/`：环境变量加载与密钥强制校验（缺少必选密钥直接启动失败）。
- `internal/security/`：`manageToken` 摘要校验、可信代理 `X-Forwarded-For` 提取与 HMAC IP 摘要、PoW 挑战与单次 `nonce` 防重放、有界 LRU 令牌桶限流、Argon2id 口令与管理会话。
- `internal/store/`：纯 Go `modernc.org/sqlite` WAL 双池（单写四读）、V1 表结构迁移、游标分页、举报去重自动折叠、7 天自动硬删除与孤儿文件清单。
- `internal/media/`：魔数校验、`image.DecodeConfig` 解压炸弹预检、有界并发解码（默认 `2` 槽位）、JPEG 重编码（展示图最长边 `≤ 1440 px`、缩略图 `≤ 360 px`、剥离全部 EXIF/GPS）与 `4 GiB` 磁盘硬配额。
- `internal/moderation/`：归一化文本处理、基于纯 Go Rune Aho-Corasick 自动机的内置两档基础敏感词库（直拦 `17,695` 词 / 人工待审 `13,375` 词）、管理台 SQLite 热增删词表、`ImageModerator` 抽象与 `noop`（默认）、`tencent_ims`、`aliyun_green` 适配，以及 `SHA-256` 缓存与日/月原子硬配额。
- `internal/notify/`：异步节流 Webhook 告警（支持 `generic`、`feishu`、`dingtalk`、`bark`，不含联系方式或正文）。
- `internal/httpapi/` 与 `web/admin/`：公开 `/api/v1/*` 接口、管理端 `/admin/api/v1/*` 接口及通过 `go:embed` 打入二进制的响应式管理页。

## 内置敏感词库与许可

基础词库复用 [konsheng/Sensitive-lexicon](https://github.com/konsheng/Sensitive-lexicon)（固定提交 `68a595fb24d31bd9f882c081b4252443a69ac57b`，**MIT License**），详见 [NOTICE](third_party/sensitive-lexicon/NOTICE.md) 与 [LICENSE](third_party/sensitive-lexicon/LICENSE)。通过 [import_lexicon.py](scripts/import_lexicon.py) 离线清洗后以 gzip 嵌入二进制，不写入 SQLite 热词表以保持手机管理台简洁可用：

- **直拦（`BLOCK`）**：`暴恐词库`、`涉枪涉爆`、`色情词库`、`色情类型`、`反动词库`、`政治类型`、`贪腐词库`、`补充词库`、`非法网址`。
- **人工待审（`REVIEW`）**：`广告类型` 与 `微信输入法内置词库 26.11.7`（剔除与直拦重叠项）。
- **已排除**：`零时-Tencent`、`网易前端过滤敏感词库`、`GFW 补充词库`、`民生词库`、`其他词库`、`COVID-19 词库`、`新思想启蒙`（实测对「唐岛湾」「手机」「教学楼」「电话」「身份证」「银行卡」「外卖」「qq」等校园失物招领常见表达存在误杀）。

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

1. 复制 `.env.example` 为受保护的 `.env`（`chmod 600`），填入两把独立随机密钥、Argon2id 口令哈希，以及接入 [admin-hub](../admin-hub/README.md) 所需的 `ADMIN_HUB_SECRET` 与 `ADMIN_LOCAL_LOGIN_ENABLED=false`。
2. 方式一（Docker）：执行 `docker compose up -d --build`，容器仅监听 `127.0.0.1:8080`。
3. 方式二（`systemd`）：静态交叉编译 `CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o lost-found-server ./cmd/server`，参考 `deploy/lost-found.service.example` 配置运行用户与数据目录 `/var/lib/upcpocket-lostfound`。
4. 由边缘代理（[services/pqc-edge](../pqc-edge/README.md) 或 Caddy/Nginx，参考 `deploy/Caddyfile.example`）终止 TLS、配置 `20MB` 请求体上限并封禁公网 `/admin*` 前缀返回 `404`；防火墙仅开放 TCP `80`、`443` 及受控 SSH。
5. 管理台统一入口：`https://admin.upcpocket.cn`（通过 `GET /admin/api/v1/hub-summary` 与 `GET /admin/hub-panel.js` 接入，原公网 `/admin` 已封禁返回 `404`），支持手机端快速审核、举报复核、敏感词热增删、来源封禁与四档一键应急模式（`NORMAL` / `PRE_REVIEW_ALL` / `TEXT_ONLY` / `READ_ONLY`）。

## 当前验证边界

- 服务端已上线 `https://lostfound.upcpocket.cn` 并接入 `admin-hub`，公网 `/admin*` 已封禁返回 `404`；公开图片接口 `GET /api/v1/images/{id}` 现返回 `Cache-Control: no-store` 且省略 `Last-Modified`（需随服务升级生效）。Android `:feature:lost-found` 客户端已完成接入并通过本地构建与单测。
- 默认审图模式为 `noop`（敏感词拦截 + 举报自动折叠 + 可选 Webhook 提醒）；`tencent_ims` 实现已通过本地 Mock HTTP 校验请求签名与三态映射，尚未接入真实云凭据实测；`aliyun_green` 当前为显式拒绝并降级转人工待审（fail-closed）的占位实现，待接入官方 SDK 与 RAM 子账号后启用。
- `2.2.4` 真机端到端冒烟与正式发版验收尚待推进。
