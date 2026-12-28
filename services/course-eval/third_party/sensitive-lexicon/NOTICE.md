# Sensitive-lexicon（中文敏感词库）

- 上游仓库：`https://github.com/konsheng/Sensitive-lexicon`
- 固定提交：`68a595fb24d31bd9f882c081b4252443a69ac57b`
- 许可证：MIT License（详见同目录 [LICENSE](LICENSE)）
- 版权声明：`Copyright (c) 2024~2099 Konsheng`

## 复用范围与分级策略

在独立 Go 后端 `services/course-eval/` 中复用由 [import_lexicon.py](../../../lost-found/scripts/import_lexicon.py) 离线清洗并嵌入 gzip 压缩词表（`internal/moderation/lexicon/block.txt.gz`、`review.txt.gz`），运行时使用纯 Go Rune Aho-Corasick 自动机匹配，不打入 Android 客户端 APK，也不写入 SQLite 管理台热词表。

- **直拦词表（`BLOCK`）**：`暴恐词库.txt`、`涉枪涉爆.txt`、`色情词库.txt`、`色情类型.txt`、`反动词库.txt`、`政治类型.txt`、`贪腐词库.txt`、`补充词库.txt`、`非法网址.txt`。
- **人工待审词表（`REVIEW`）**：`广告类型.txt` 与 `微信输入法/微信输入法内置词库26.11.7.txt`（剔除与 `BLOCK` 重叠词条）。
- **排除词表**：`零时-Tencent.txt`、`网易前端过滤敏感词库.txt`、`GFW补充词库.txt`、`民生词库.txt`、`其他词库.txt`、`COVID-19词库.txt`、`新思想启蒙.txt`（实测对「唐岛湾」「手机」「教学楼」「电话」「身份证」「银行卡」「外卖」「qq」等校园失物招领常见表达存在误杀）。

清洗规则与后端 `NormalizeText` 保持一致（全角转半角、ASCII 小写、去除空白/零宽/标点符号），并丢弃单字词条、短纯 ASCII 词条（`BLOCK ≤ 2`、`REVIEW ≤ 3`）及校园安全词白名单碰撞项。
