# 课程评价服务（`eval.upcpocket.cn`）生产上线操作手册

适用服务器：`47.105.44.98`（Debian 12，2 vCPU / 2 GiB 内存 / 40 GiB ESSD），同机已运行 `lost-found`（`127.0.0.1:8080`）、`dining`（`127.0.0.1:8081`）与 `admin-hub`（`127.0.0.1:8090`）。

本手册不含任何真实密钥、口令或目录 JSON。待上传制品应在构建机离线生成并先核对 `SHA256SUMS.txt`。

## 零、前置条件与回滚备份

1. **DNS 解析**：在域名控制台添加 `A` 记录 `eval.upcpocket.cn -> 47.105.44.98`，确认可解析：
   ```bash
   dig +short eval.upcpocket.cn
   ```
2. **上传制品至临时目录 `/tmp/deploy-course-eval/`**（`course-eval-server`、`dining-server`、`seed-2026-2027-1.tar.gz`、`SHA256SUMS.txt`）并校验：
   ```bash
   cd /tmp/deploy-course-eval && sha256sum -c SHA256SUMS.txt
   ```
3. **上线前备份**（用于随时无损回滚）：
   ```bash
   mkdir -p /root/backups/pre-course-eval-$(date +%Y%m%d)
   BK=/root/backups/pre-course-eval-$(date +%Y%m%d)
   cp -a /usr/local/bin/dining-server "$BK/"
   cp -a /etc/upcpocket-dining/.env "$BK/dining.env"
   cp -a /etc/upcpocket-admin-hub/modules.json "$BK/modules.json"
   sqlite3 /var/lib/upcpocket-dining/dining.db "VACUUM INTO '$BK/dining.db';"
   ```

## 一、生成三把独立随机密钥（仅在服务器执行，切勿入库）

```bash
CE_IP_SECRET=$(/tmp/deploy-course-eval/course-eval-server gen-secret)
CE_HUB_SECRET=$(/tmp/deploy-course-eval/course-eval-server gen-secret)
COMMUNITY_AUTH_SECRET=$(/tmp/deploy-course-eval/course-eval-server gen-secret)
```

确认三者互不相同，且均与既有 `dining` / `lost-found` 的 `ADMIN_HUB_SECRET` 独立。

## 二、先加固 `dining` Nginx，再滚动升级 `dining-server`（迁移 v2 + 回环自省）

1. **先在 `dining.upcpocket.cn` 的 Nginx server 块中补齐 `/internal` 封禁**（与现有 `location /admin { return 404; }` 并列）：
   ```nginx
   location /internal {
       return 404;
   }
   ```
   执行 `nginx -t && systemctl reload nginx`，确认 `curl -sI https://dining.upcpocket.cn/internal/auth/v1/introspect` 返回 `404`。
2. **追加统一社区账号变量至 `/etc/upcpocket-dining/.env`（保持 `0600`）**：
   ```dotenv
   COMMUNITY_AUTH_SECRET=<与 course-eval 一致的独立随机密钥>
   COMMUNITY_PURGE_URLS=http://127.0.0.1:8082/internal/users/{id}/purge
   ```
3. **替换二进制并重启 `dining.service`**：
   ```bash
   install -m 0755 /tmp/deploy-course-eval/dining-server /usr/local/bin/dining-server
   systemctl restart dining.service
   systemctl status dining.service --no-pager
   ```
   启动时自动执行幂等迁移 v2（为 `users` 新增 `account_kind` 默认 `UNKNOWN`，存量账号下次登录或重置密码时自动回填）。

## 三、部署 `course-eval.service` 并离线导入公开目录种子

1. **创建系统用户与受控目录**：
   ```bash
   id -u courseeval >/dev/null 2>&1 || useradd --system --home /var/lib/upcpocket-course-eval --shell /usr/sbin/nologin courseeval
   mkdir -p /var/lib/upcpocket-course-eval /etc/upcpocket-course-eval
   chown courseeval:courseeval /var/lib/upcpocket-course-eval
   chmod 0700 /var/lib/upcpocket-course-eval
   ```
2. **安装二进制与 `.env`（`0600`）**：
   ```bash
   install -m 0755 /tmp/deploy-course-eval/course-eval-server /usr/local/bin/course-eval-server
   cat >/etc/upcpocket-course-eval/.env <<EOF
   APP_ENV=production
   LISTEN_ADDR=127.0.0.1:8082
   PUBLIC_BASE_URL=https://eval.upcpocket.cn
   DATA_DIR=/var/lib/upcpocket-course-eval
   TRUSTED_PROXY_CIDRS=127.0.0.1/32,::1/128
   IP_HASH_SECRET=${CE_IP_SECRET}
   ADMIN_HUB_SECRET=${CE_HUB_SECRET}
   COMMUNITY_AUTH_SECRET=${COMMUNITY_AUTH_SECRET}
   AUTH_INTROSPECT_URL=http://127.0.0.1:8081/internal/auth/v1/introspect
   AUTH_CACHE_TTL=15s
   AUTH_TIMEOUT=5s
   EOF
   chown root:courseeval /etc/upcpocket-course-eval/.env
   chmod 0640 /etc/upcpocket-course-eval/.env
   ```
3. **离线导入 `2026-2027-1` 公开目录种子并清理临时种子**：
   ```bash
   tar -xzf /tmp/deploy-course-eval/seed-2026-2027-1.tar.gz -C /tmp/deploy-course-eval/
   sudo -u courseeval /usr/local/bin/course-eval-server import-seed \
     --dir /tmp/deploy-course-eval/seed-2026-2027-1 \
     --data-dir /var/lib/upcpocket-course-eval \
     --source upc-public-directory-2026-2027-1
   rm -rf /tmp/deploy-course-eval/seed-2026-2027-1
   ```
   核对输出包含 `colleges=17 terms=1 teachers=1555 courses=1342 offerings=2946`。
4. **启用 `systemd` 服务并验证本机探活**：
   ```bash
   install -m 0644 course-eval.service.example /etc/systemd/system/course-eval.service
   systemctl daemon-reload && systemctl enable --now course-eval.service
   curl -s http://127.0.0.1:8082/healthz
   ```

## 四、签发 TLS 并启用 `eval.upcpocket.cn` Nginx 反代

1. 签发 ECDSA TLS 证书（`certbot certonly --nginx -d eval.upcpocket.cn --key-type ecdsa` 或复用服务器既有 `acme.sh` 流程）。
2. 参考 [nginx-eval.conf.example](nginx-eval.conf.example) 写入 `/etc/nginx/sites-available/eval.upcpocket.cn` 并软链至 `sites-enabled/`，确认包含：
   - `location /admin { return 404; }`
   - `location /internal { return 404; }`
3. 执行 `nginx -t && systemctl reload nginx`。

## 五、接入统一管理中台 `admin-hub`

1. 向 `/etc/upcpocket-admin-hub/.env` 追加：
   ```dotenv
   HUB_SECRET_COURSE_EVAL=<与 course-eval ADMIN_HUB_SECRET 相同>
   ```
2. 将 [../../admin-hub/deploy/modules.json.example](../../admin-hub/deploy/modules.json.example) 中的 `course-eval` 模块条目合入 `/etc/upcpocket-admin-hub/modules.json`。
3. 重启中台：
   ```bash
   systemctl restart admin-hub.service
   systemctl status admin-hub.service --no-pager
   ```

## 六、上线验收检查表

```bash
curl -s https://eval.upcpocket.cn/healthz
curl -s https://eval.upcpocket.cn/api/v1/meta | head -c 400
curl -s 'https://eval.upcpocket.cn/api/v1/teachers?pageSize=3' | head -c 400
curl -s -o /dev/null -w 'eval /admin=%{http_code}\n' https://eval.upcpocket.cn/admin
curl -s -o /dev/null -w 'eval /internal=%{http_code}\n' https://eval.upcpocket.cn/internal/users/test/purge -X POST
curl -s -o /dev/null -w 'dining /internal=%{http_code}\n' https://dining.upcpocket.cn/internal/auth/v1/introspect -X POST
free -m
```

- 确认 `eval /admin=404`、`eval /internal=404`、`dining /internal=404`；
- 确认 `/api/v1/meta` 返回 `commentsEnabled: false`、`publicCommentsVisible: false`、`ratingVersion: 2`、`minIndependentReviews: 5`；
- 登录 `https://admin.upcpocket.cn` 确认总览出现三张模块卡片（失物招领 / 食堂评价 / 课程评价），并验收 `VIEWER` / `MODERATOR` / `MODULE_ADMIN` 分权；
- 验收完毕后清理 `/tmp/deploy-course-eval/` 临时上传目录。

## 七、快速回滚

```bash
systemctl disable --now course-eval.service
rm -f /etc/nginx/sites-enabled/eval.upcpocket.cn && nginx -t && systemctl reload nginx
cp -a "$BK/modules.json" /etc/upcpocket-admin-hub/modules.json && systemctl restart admin-hub.service
cp -a "$BK/dining-server" /usr/local/bin/dining-server
cp -a "$BK/dining.env" /etc/upcpocket-dining/.env
systemctl restart dining.service
```

注：`dining.db` 的 `account_kind` 列为纯增量可空默认值字段，向后兼容旧版 `dining-server`；仅在异常时才需用 `$BK/dining.db` 恢复数据库。
