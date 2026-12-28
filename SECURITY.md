# 安全策略（Security Policy）

## 支持的版本

UPC Pocket 目前仅对新版独立包名（`com.upcpocket.next`）的最新正式发布版本提供安全维护与更新支持：

| 版本线路 | 包名（`applicationId`） | 支持状态 |
| --- | --- | --- |
| [最新正式版](https://github.com/dlam12138/UPCPocket/releases/latest) | `com.upcpocket.next` | 支持安全修复与版本更新 |
| 更早的新版独立包 | `com.upcpocket.next` | 建议升级至最新正式版 |
| `2.0.3` 及更早旧线路 | 旧包名线路 | 仅保留历史分发，不再提供新功能或安全修复 |

## 报告安全漏洞

**请勿在公开 Issue、Pull Request 或讨论区中披露未修复的安全漏洞。**

如发现可能影响用户账号安全、本地数据保护、应用内更新验签流程、Intent/Provider 权限边界、隐私脱敏，或独立自建社区服务与管理中台（`lostfound.upcpocket.cn`、`dining.upcpocket.cn`、`eval.upcpocket.cn`、`admin.upcpocket.cn` 及 `services/pqc-edge/`）安全的问题，请通过以下方式私下报告：

- 优先使用 GitHub 的 **[Private Vulnerability Reporting（私密漏洞报告）](https://github.com/dlam12138/UPCPocket/security/advisories/new)** 提交完整细节。

报告时请尽量包含：

1. 受影响的版本号（`versionName` / `versionCode`）与 Android 系统版本；
2. 漏洞位置（模块、组件、文件或接口路径）与影响范围；
3. 最小复现步骤或概念验证说明（请使用脱敏或合成示例，切勿附带真实凭据或他人数据）；
4. 如有修复建议或缓解思路，欢迎一并提供。

维护者会在合理时间内（通常 7 日内）确认收到并评估影响，修复并发布更新后再协调公开说明。

## 隐私与敏感信息保护提醒

提交任何安全报告或普通问题反馈时，**严禁附带以下内容**：

- 真实学号、学校统一身份认证（CAS）密码、Cookie、Session Token 或个人微信订单/支付凭据；
- 未脱敏的校园卡流水、成绩、课表、图书馆预约记录或个人联系方式；
- 任何发布签名私钥、更新清单私钥（含 ML-DSA-65 种子）、管理台 TOTP 密钥、社区会话令牌、真实邮箱或本机 `keystore.properties`。

## 相关安全与隐私文档

- 数据归属、本地加密存储、会话清理与诊断导出脱敏边界：[docs/PRIVACY.md](docs/PRIVACY.md)
- 安全应急与密钥失陷处置手册：[docs/SECURITY-RUNBOOK.md](docs/SECURITY-RUNBOOK.md)
- 应用内更新 ECDSA P-256 + ML-DSA-65 混合抗量子双签信任链与固定来源约束：[docs/updates/README.md](docs/updates/README.md)
- 账号边界与清理协议设计记录：[ADR 002](docs/adr/002-account-generation-and-business-sessions.md)
- 边缘网关与管理台：[services/pqc-edge/README.md](services/pqc-edge/README.md) · [services/admin-hub/README.md](services/admin-hub/README.md)
