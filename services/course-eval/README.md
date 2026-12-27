# UPC Pocket 课程评价服务（Go 模块化单体）

本工程位于 `services/course-eval/`，独立于根 Android Gradle 构建，不打入 APK。设计详见 [2026-12-27-course-eval-plan.md](../../docs/design/2026-12-27-course-eval-plan.md)。

- **统一社区账号**：不独立建用户表；通过回环 HMAC 自省（`POST /internal/auth/v1/introspect`）复用 `services/dining/` 的校园邮箱账号（仅 `STUDENT` / `@s.upc.edu.cn` 可提交/修改/点赞评价，`STAFF` 可提交资料纠错与举报）。
- **核心不变量**：六维 `4.0–5.0`（精确 0.1 步进、`X-Rating-Version: 2`）；教师及「教师 × 课程 × 学期」均需 `≥ 5` 位独立评价者才公开均分；公开检索严格按姓名+ID 排序（去排行榜）；匿名投影 `匿名石大学子` + 按周分桶；先审后发与突发风险标记；`correction_pins` 保护人工纠错不被重导覆盖；`admin_audit_logs` 触发器防篡改只追加。
- **文字评论预留热开启**：默认 `comments_enabled=false`、`public_comments_visible=false`；敏感词库（复用 [konsheng/Sensitive-lexicon](https://github.com/konsheng/Sensitive-lexicon)，MIT License，见 [NOTICE](third_party/sensitive-lexicon/NOTICE.md)）已接线，后续在 `admin-hub` 打开开关即可生效。
- **无积分 / 无签到 / 仅后端目录**：公开目录通过 `import-seed` 离线导入服务器 SQLite，常驻 `< 2 MiB` 不可变内存快照 + `ETag`。

## 常用命令

```powershell
go test -v ./...
go vet ./...
go run ./cmd/server import-seed --dir <release-json-dir> --data-dir ./data
go run ./cmd/server gen-secret
```
