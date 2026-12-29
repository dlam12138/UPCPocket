# UPC Pocket 课程评价服务（Go 模块化单体）

本工程位于 `services/course-eval/`（Go `1.26.0`），独立于根 Android Gradle 构建，不打入 APK。设计详见 [2026-12-27-course-eval-plan.md](../../docs/design/2026-12-27-course-eval-plan.md)，生产部署见 [DEPLOY-RUNBOOK.md](deploy/DEPLOY-RUNBOOK.md)。

- **统一社区账号**：不独立建用户表；通过回环 HMAC 自省（`POST /internal/auth/v1/introspect`）复用 `services/dining/` 的校园邮箱账号（仅 `STUDENT` / `@s.upc.edu.cn` 可提交/修改/点赞评价，`STAFF` 可提交资料纠错与举报）。新增回环 HMAC 接口 `POST /internal/auth/v1/revoke`（按 `TOKEN` 哈希或 `USER` ID 立即失效认证缓存，且以撤销代次阻止在途自省回填）。
- **注销清理** 先升级本服务，再升级食堂服务。回环清理接口提交事务后返回 `purged=true` 和 `userId`。事务撤回评价、去除评论和用户关联，并删除本人点赞、举报、纠错请求和评价限流记录。保留纠错成果和只追加的注销审计记录。数据库迁移 v4 利用该记录阻止在途请求重新写入已注销用户的数据。重复提交清理不会恢复已清理内容。
- **核心不变量**：六维 `4.0–5.0`（精确 0.1 步进、`X-Rating-Version: 2`）；教师及「教师 × 课程 × 学期」均需 `≥ 5` 位独立评价者才公开均分；公开检索严格按姓名+ID 排序（去排行榜）；匿名投影 `匿名石大学子` + 按周分桶；`correction_pins` 保护人工纠错不被重导覆盖；`admin_audit_logs` 触发器防篡改只追加。
- **v1.1 审核、考核方式与导种增强**：无文字评论且未命中风控标记的纯六维打分默认免审直发并放开已公开纯评分的本人修改重算（受后台 `auto_approve_score_only` 总开关控制，可一键切回全量先审后发）；新增可选「考核方式」（`assessment_mode`：过程化考核 / 期末闭卷·开卷·半开卷，有已公开评价即展示众数分布）；`import-seed` 修复多学期 `is_current` 切换与按 `code` 回退复用，并暴露 `POST /admin/api/v1/catalog/reload` 热重载。
- **防刷与风控（preview.12）**：写操作默认启用 PoW 工作量证明（`X-PoW-Token` / `X-PoW-Solution`），并结合新账号与同网段极端分反刷风控。
- **文字评论预留热开启**：默认 `comments_enabled=false`、`public_comments_visible=false`；敏感词库（复用 [konsheng/Sensitive-lexicon](https://github.com/konsheng/Sensitive-lexicon)，MIT License，见 [NOTICE](third_party/sensitive-lexicon/NOTICE.md)）已接线，后续在 [admin-hub](../admin-hub/README.md) 打开开关即可生效。
- **无积分 / 无签到 / 仅后端目录**：公开目录通过 `import-seed` 离线导入服务器 SQLite，常驻 `< 2 MiB` 不可变内存快照 + `ETag`。公网 `/admin` 与 `/internal` 在边缘代理（[services/pqc-edge](../pqc-edge/README.md) / Nginx）返回 `404`。

## 常用命令

```powershell
go test -v ./...
go vet ./...
go run ./cmd/server import-seed --dir <release-json-dir> --data-dir ./data
go run ./cmd/server gen-secret
```
