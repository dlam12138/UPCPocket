# 安全应急与密钥失陷处置手册（Runbook）

本文面向 UPC Pocket 维护者，覆盖发布签名、更新清单双签、独立社区服务、`admin-hub` 管理中台、敏感图片误传与用户设备丢失等高风险场景的应急处置步骤。私密漏洞报告入口见 [SECURITY.md](../SECURITY.md)。

> [!IMPORTANT]
> 本手册不替代生产环境核查。处置过程中严禁将私钥、明文邮箱、会话令牌、数据库文件或未脱敏业务数据上传至公开 Issue、日志或仓库。

## 1. Release APK 签名私钥泄露

影响：极高。攻击者若同时控制分发渠道与签名私钥，可伪造同包名覆盖安装包（[ADR 004](adr/004-release-identity-and-update-trust.md)）。

1. **立即冻结发布**：停止上传或推广任何新 APK，在 GitHub 公告与置顶通知中说明核查状态。
2. **禁止静默换签**：按既定信任原则，不允许通过更新脚本静默替换应用签名或引导用户「卸载清数据换签名」。
3. **排查与取证**：核查 GitHub Releases 资产的 SHA-256、签名证书指纹、发布流水线访问记录与本机 `keystore.properties` 暴露面。
4. **规划新包名或密钥轮换**：若确认私钥泄露，应生成全新的离线发布密钥；如需保留原数据，评估 Android 签名密钥轮换（Key Rotation）与受影响版本声明，并在发布记录中披露受影响范围与新证书指纹。
5. **事后加固**：私钥仅离线保管并做加密冷备，不在 CI、网盘或聊天工具存放明文。

## 2. 更新清单签名私钥泄露（ECDSA P-256 / ML-DSA-65）

影响：高。自 `versionCode >= 101` 起，客户端对 `update-next.json` 原始 UTF-8 字节并行强制校验 **ECDSA P-256** 与 **FIPS 204 ML-DSA-65** 混合双签（[更新机制](updates/README.md)）。

- **单一算法私钥泄露**：双签机制可阻止仅持有一把私钥的伪造清单通过验签；仍须立即停止使用泄露密钥，并行轮换两把密钥。
- **双签私钥均泄露**：
  1. 暂停所有更新发布并核对 `dlam12138/UPCPocket` Releases 中的 `update-next.json`、`update-next.sig`、`update-next.mldsa.sig` 与 `SHA256SUMS.txt`；若发现异常资产，立即下架并保留取证哈希。
  2. 在离线环境重新生成新的 P-256 与 ML-DSA-65 密钥对，更新仓库 `docs/updates/` 下的公钥并发布新版本客户端（若怀疑分发源遭篡改，通过多渠道公示 APK SHA-256 与证书指纹）。
  3. 仅通过环境变量 `UPCPOCKET_UPDATE_PRIVATE_KEY` 与 `UPCPOCKET_UPDATE_PQ_PRIVATE_KEY` 在发布机注入新私钥。

## 3. 社区服务密钥或 SQLite 数据库泄露

适用范围：`services/lost-found/`、`services/dining/` 与 `services/course-eval/`。三者与学校统一认证（CAS）及校方试点 `backend/` 物理隔离；食堂与课程评价数据库中仅保存邮箱的单向 `HMAC-SHA256` 摘要，不存明文邮箱。

1. **止血降级**：立即通过 `admin-hub` 将受影响模块切换至 `READ_ONLY` 维护模式，必要时在边缘代理层临时阻断写入路由。
2. **吊销活跃会话**：
   - 在 `dining` SQLite 库中清空 `user_sessions` 表，强制全部社区账号重新登录。
   - 重启 `course-eval` 服务，清空进程内最长 `15s` 的 `HTTPVerifier` 令牌自省缓存。
3. **密钥轮换与影响说明**：
   - `EMAIL_HASH_SECRET`：轮换会导致已有邮箱摘要无法与新登录匹配，需提前公告并规划重注或数据迁移。
   - `OTP_HASH_SECRET` / `POW_SIGNING_SECRET` / `IP_HASH_SECRET`：可独立轮换；轮换后清空 `email_otp_codes`，已有 PoW 挑战与来源封禁摘要按新密钥重新计算。
   - `COMMUNITY_AUTH_SECRET`：须同步更新 `dining` 与 `course-eval` 的环境变量并依次重启，期间验证回环 `/internal/*` 返回正常。
4. **取证与恢复**：保存只读数据库快照（限受控离线目录），排查异常来源摘要、主机 SSH/文件权限（`.env` 须为 `600`）与系统日志，确认修复后恢复 `NORMAL` 模式。

## 4. `admin-hub` 管理员账号或 TOTP 泄露

1. **立即禁用账号**：由另一名活跃 `SUPER_ADMIN` 在 `admin-hub` 中禁用或重置受影响管理员，并立即撤销其会话。若仅余最后一名 `SUPER_ADMIN`，通过受控服务器命令行重置口令并轮换 TOTP。
2. **核查审计时间线**：审查 `admin-hub` 与各下游模块（`lost-found`、`dining`、`course-eval`）的 `admin_audit_logs`，排查 `hub:<actor>` 发起的异常下架、封禁、词库修改、配置变更或 `serviceMode` 切换。
3. **轮换内部鉴权密钥**：若怀疑服务器权限受损，轮换 `ADMIN_HUB_SECRET`（按模块独立密钥），同步更新 `admin-hub` 与对应下游服务并重启。
4. **确认暴露面封禁**：从公网验证 `lostfound.upcpocket.cn`、`dining.upcpocket.cn` 与 `eval.upcpocket.cn` 的 `/admin*` 与 `/internal*` 路径均返回 `404`。

## 5. 用户误传敏感隐私图片

1. **立即下架删图**：在 `admin-hub` 定位对应失物招领帖子或食堂评价并执行 `REMOVE`（失物招领同时物理删除展示图与缩略图，食堂评价撤下并删除关联图片文件）。
2. **响应与缓存边界**：
   - 用户上传图片接口返回 `Cache-Control: no-store`（失物招领同时省略 `Last-Modified`）。
   - 新版 Android 客户端对失物招领图片与食堂评价图仅使用短时（`5` 分钟）内存缓存，不写入磁盘，并在删帖、标记完成、折叠、编辑删图、退出与刷新时主动剔除缓存；旧版预览留下的磁盘图片会在首次加载时清理。
   - **明确告知边界**：服务端删除与客户端缓存剔除无法收回他人已经截图、下载或通过第三方保存的副本。
3. **必要时升级模式**：若出现批量恶意隐私投放，可将对应服务切至 `TEXT_ONLY` 或 `PRE_REVIEW_ALL` 并结合来源封禁控制扩散。

## 6. 终端用户手机丢失（解锁状态）或疑似 Root / 私有文件泄露

面向用户的应急指引：

1. **社区账号**：在另一台设备登录社区账号（或使用「找回密码」重置密码，服务端将自动吊销该账号全部会话），或在已登录设备使用「退出全部设备」（`POST /api/v1/auth/logout-all`）。如无法访问原设备且需要彻底删除公开评价数据，可在确认后执行密码确认注销。
2. **学校账号（CAS）**：立即通过学校官方渠道修改 CAS 统一身份认证密码，并检查校园卡、图书馆、教务等官方记录。
3. **失物招领管理凭证**：`my-posts-v2.enc` 使用独立 Android Keystore AES-256-GCM 密钥加密且 7 天自动过期；如疑似帖子管理凭证泄露且需要立即撤下信息，联系维护者从 `admin-hub` 人工核验后下架删图。
4. **本地个人数据**：如保存有小石子外部模型 API Key，前往对应模型服务商控制台立即吊销并重建 Key。
