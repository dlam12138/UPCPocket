# ADR 012：引入独立免登录失物招领社区服务

- 状态：Accepted（服务端已部署至 `https://lostfound.upcpocket.cn` 并接入 `admin-hub`，公网 `/admin*` 已封禁返回 `404`；Android `:feature:lost-found` 已接入，尚未随正式版发布）
- 日期：2026-12-25
- 依据：[架构设计计划](../design/2026-12-25-lost-and-found-plan.md)、[隐私与数据说明](../PRIVACY.md)、[ADR 001](001-module-and-plugin-boundaries.md)、[ADR 003](003-data-ownership-and-schema-compatibility.md) 与 [ADR 011](011-public-source-closed-interfaces.md)。

## 背景与决定

UPC Pocket 在 `2.2.4` 开发中新增「失物招领」功能，允许用户在不登录学校账号的前提下发布寻物启事与失物招领（选填 `0–3` 张图片，招领支持仅填写暂存/领取地点而免留私人联系方式），所有公开信息与图片自创建起仅保留 7 天并自动硬删除。

项目此前没有自建社区后端。为控制攻击面、成本与维护复杂度，决定如下：

1. **物理与边界彻底分离**：新增独立 Go 模块化单体服务 `services/lost-found/`（SQLite WAL + `go:embed` 响应式管理台），部署于备案域名 `lostfound.upcpocket.cn`；不纳入根 Android Gradle 工程，也不与校方账密托管试点 [backend/README.md](../../backend/README.md) 共用进程、数据库、端口或密钥。
2. **共享源码、零账号耦合**：新增 Android 模块 `:feature:lost-found`（不列入 `editionModules`，`publicOss` 与 `privateFull` 共用），不依赖 `:core:account`、`:core:account-api` 或 `:core:upc-auth`，挂在「服务 → 常用工具」（`lostfound.home`），默认不占首页固定位。
3. **零客户端隐藏密钥假设**：源码公开前提下，客户端不内置任何静态签名密钥。所有防刷、频控、PoW 验证、解压炸弹预检、重编码去 EXIF/GPS、磁盘硬配额（`4 GiB`）、7 天过期过滤与管理端认证均由服务端强制执行。
4. **匿名管理闭环与薄审核**：发帖返回一次性高熵 `manageToken`（服务端仅存 SHA-256 哈希，客户端存于 `noBackupFilesDir/lost-found/my-posts-v1.json`），支持提前标记「已找回/已归还」或删除。审核初期采用 `noop`（归一化敏感词拦截 + 不同来源举报达阈值自动折叠 + 可选 Webhook 提醒），保留第三方审图适配器按需热切。

## 备选方案

- **复用校方试点 Spring Boot 工程**：会将公网匿名 UGC 的攻击面引入账密托管服务，且 JVM 常驻内存高于 2 vCPU / 2 GiB 轻量主机预算，故否决。
- **接入统一学校账号**：失物招领需覆盖免登录使用且公开仓库已按 ADR 011 移除校内认证实现，强绑账号会抬高使用门槛并扩大个人数据收集范围，故否决。
- **引入第三方图片加载或压缩库**：`minSdk = 31` 下原生 `ImageDecoder` + `WEBP_LOSSY` 与 `OkHttp` + `LruCache` 已满足需求，避免增加 APK 体积与第三方许可审计负担。

## 影响与验证边界

首次在项目中引入自建公开 UGC 服务端，`PRIVACY.md`、`ARCHITECTURE.md`、`API.md` 与 `docs/m5/README.md` 同步更新说明联网边界。后端已上线 `https://lostfound.upcpocket.cn` 并按 [ADR 014](014-unified-admin-hub-and-rbac.md) 接入统一管理中台（公网 `/admin*` 返回 `404`）；Android 客户端已完成构建与单元/集成测试，`2.2.4` 真机冒烟与正式发布验收尚待推进。

## 安全加固补充决定（2026-12-28）

客户端 `manageToken` 存储升级为独立 Keystore alias `upcpocket.lost-found.v1`（AES-256-GCM）加密文件 `noBackupFilesDir/lost-found/my-posts-v2.enc`，首次读取自动迁移旧明文 `my-posts-v1.json` 且仅在密文原子写入成功后删除旧文件，清空或全部过期后删除文件。公开图片接口改为返回 `Cache-Control: no-store`（省略 `Last-Modified`），客户端取消磁盘图片缓存并仅保留 `5` 分钟内存 LRU（自动清理旧版 `cacheDir/lost-found-images/`），在刷新、删帖、标记完成和折叠后主动剔除内存缓存。

### 复审补充（2026-12-29，S08 / S10）

`LostFoundLocalStore` 不再自动删除无法解密或读取的密文文件，改为返回 `Unreadable` 并保留原文件，由界面提供重试读取或显式确认重置入口；发帖提交区分 `PublishedAndSaved`、`PublishedCredentialSaveFailed`（内存暂存凭证并提供重试保存/即时撤回）、`ResultUnknown`（`POST /api/v1/posts` 网络中断或 `502`/`504`）与 `Rejected`。内存图片缓存引入单调代次（`putIfUnchanged`），清理或剔除时无条件递增代次，拒绝在途请求异步回写。
