# ADR 013：引入独立食堂评价服务、校邮零明文认证与可开关底栏

- 状态：Accepted（开发阶段代码，服务端已部署至 `https://dining.upcpocket.cn` 并接通阿里云 DirectMail `465` TLS，Android 客户端已接入且统一社区会话已按 [ADR 015](015-course-eval-and-unified-community-auth.md) 迁至 `:core:community-auth`，尚未随正式版发布）
- 日期：2026-12-26
- 依据：[架构设计计划](../design/2026-12-26-dining-review-plan.md)、[隐私与数据说明](../PRIVACY.md)、[ADR 001](001-module-and-plugin-boundaries.md)、[ADR 003](003-data-ownership-and-schema-compatibility.md)、[ADR 011](011-public-source-closed-interfaces.md) 与 [ADR 012](012-lost-and-found-community-service.md)。

## 背景与决定

UPC Pocket 在 `2.2.4` 开发中新增「食堂评价」功能，面向珠山餐厅 2F / 3F（`40` 个展示单元、`57` 道参考菜品与 `40` 张后端托管封面图）提供竖向地形导览、菜单、真实评分与带图评价。决定如下：

1. **独立 Go 模块化单体与物理隔离**：复用 `services/lost-found/` 的技术栈（当前 `go.mod` 为 Go `1.26.0` + SQLite WAL 双池 + `go:embed` 响应式管理台），新增独立服务目录 `services/dining/`，部署于 `dining.upcpocket.cn`（本机回环 `127.0.0.1:8081`），独立数据库、目录配额（封面图 `256 MiB` / 评价图 `4 GiB`）、管理员口令与密钥；与失物招领及校方账密托管试点 [backend/README.md](../../backend/README.md) 彻底分离。
2. **校园邮箱零明文摘要认证**：浏览目录与评价免登录；发评、点赞、举报与云端收藏同步使用独立轻账号。仅允许 `@s.upc.edu.cn` 与 `@upc.edu.cn`（拒绝 `+` 别名），数据库只保存 `HMAC-SHA256(EMAIL_HASH_SECRET, normalized_email)` 与 OTP 摘要，严禁持久化明文邮箱或验证码；SMTP 接阿里云 DirectMail `465` 隐式 TLS 并锁日配额（线上默认 `180 封/天`），前置 PoW 与多级限流防滥用。
3. **共享源码插件与可开关底栏**：新增共享模块 `:feature:dining`（不列入 `editionModules`），严禁依赖 `:core:account`、`:core:account-api` 或 `:core:upc-auth`；客户端会话使用独立 Keystore alias `upcpocket.dining-auth.v1` 存至 `noBackupFilesDir/dining/session-v1.enc`（注：后续已由 [ADR 015](015-course-eval-and-unified-community-auth.md) 迁至共享 `:core:community-auth` 的 `upcpocket.community-auth.v1` / `noBackupFilesDir/community/session-v1.enc` 并保留一次性自动迁移）。底栏默认开启「食堂」Tab（`order = 8`，5 项导航），同时在「设置 → 应用」提供 `dining_bottom_tab_enabled` 开关；关闭后底栏恢复 4 项，`dining.home` 仍作为二级页从「服务 → 校园生活 → 食堂评价」进入。
4. **真实评分口径与后端托管封面图**：离线脚本严格丢弃 PR #93 原型中的演示评分与虚构评论数，档口初始 `review_count = 0`、`avg_score = NULL`；每用户对同一档口保留 1 条可编辑有效评价（删评后可重发）。40 张去 EXIF 封面图由后端托管并支持后台替换，不打入 APK。

## 备选方案

- **复用学校 CAS 统一账号**：会扩大敏感凭据接触面，且与公开源码按 ADR 011 移除校内认证实现的边界冲突，故否决。
- **将 40 张封面图打入 APK 并保留演示评分**：会增加安装包体积并失去后台动态换图能力，且虚构评分误导真实就餐判断，故否决。
- **硬编码固定 5 项底栏**：部分偏好精简导航的用户只需 4 项底栏，因此保留「设置 → 应用」一键切换与二级页回退路径。

## 影响与验证边界

`ARCHITECTURE.md`、`API.md`、`docs/PRIVACY.md` 与 `docs/m5/README.md` 已同步更新。服务端已通过 Go 全量测试、HTTPS 部署与 DirectMail `465` 鉴权校验；Android `:feature:dining` 与宿主开关已完成本地单测与静态检查；真实校邮端到端收信注册、带 EXIF 图片上传实测与 `2.2.4` 真机冒烟仍待阶段四验收。
