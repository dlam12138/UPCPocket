(function () {
  "use strict";

  const SCOPE_RANK = { NONE: 0, VIEWER: 1, MODERATOR: 2, MODULE_ADMIN: 3 };
  const SCOPE_LABEL = {
    NONE: "无权限",
    VIEWER: "只读巡检",
    MODERATOR: "审核运营",
    MODULE_ADMIN: "模块负责",
  };
  const MODE_LABEL = {
    NORMAL: "正常模式",
    PRE_REVIEW_ALL: "全量先审",
    TEXT_ONLY: "仅纯文字",
    READ_ONLY: "全站只读",
    UNREACHABLE: "不可达",
  };

  const registry = new Map();
  const loadedScripts = new Set();
  const state = {
    user: null,
    csrfToken: "",
    modules: [],
    activeView: "overview",
    activeModuleId: "",
    mountedModuleId: "",
    sessionGen: 0,
    totpModalGen: 0,
    loggingOut: false,
    toastTimer: null,
    confirmResolve: null,
  };

  window.HubModules = {
    register(moduleId, def) {
      if (moduleId && def && typeof def.mount === "function") {
        registry.set(moduleId, def);
      }
    },
  };

  const $ = (id) => document.getElementById(id);

  function el(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function clearEl(node) {
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function fmtTime(sec) {
    if (!sec) return "-";
    return new Date(sec * 1000).toLocaleString("zh-CN", { hour12: false });
  }

  function fmtBytes(n) {
    const num = Number(n || 0);
    if (num < 1024) return num + " B";
    if (num < 1024 * 1024) return (num / 1024).toFixed(1) + " KiB";
    if (num < 1024 * 1024 * 1024) return (num / (1024 * 1024)).toFixed(1) + " MiB";
    return (num / (1024 * 1024 * 1024)).toFixed(2) + " GiB";
  }

  function toast(msg, isErr) {
    const node = $("toast");
    node.textContent = String(msg || "");
    node.className = isErr ? "toast err" : "toast";
    if (state.toastTimer) clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => node.classList.add("hidden"), 3500);
  }

  function confirmDialog(message, title) {
    return new Promise((resolve) => {
      state.confirmResolve = resolve;
      $("confirmTitle").textContent = title || "确认操作";
      $("confirmMessage").textContent = String(message || "");
      $("confirmModal").classList.remove("hidden");
    });
  }

  function closeConfirm(result) {
    $("confirmModal").classList.add("hidden");
    const r = state.confirmResolve;
    state.confirmResolve = null;
    if (r) r(result);
  }

  async function hubApi(path, opts) {
    const options = Object.assign({ credentials: "same-origin", headers: {} }, opts || {});
    const method = String(options.method || "GET").toUpperCase();
    if (method !== "GET" && method !== "HEAD" && state.csrfToken) {
      options.headers["X-CSRF-Token"] = state.csrfToken;
    }
    const resp = await fetch(path, options);
    const data = await resp.json().catch(() => ({}));
    if (resp.status === 401 && path !== "/hub/api/v1/login") {
      showLogin();
      const err = new Error("登录已过期，请重新登录");
      err.status = resp.status;
      throw err;
    }
    if (!resp.ok) {
      const msg = (data && data.error && data.error.message) || ("请求失败 (" + resp.status + ")");
      const err = new Error(msg);
      err.code = (data && data.error && data.error.code) || "";
      err.status = resp.status;
      throw err;
    }
    return data;
  }

  function closeTotpModal() {
    state.totpModalGen += 1;
    const modal = $("totpModal");
    if (modal) modal.classList.add("hidden");
    const box = $("totpBody");
    if (!box) return;
    box.querySelectorAll("input").forEach((inp) => { inp.value = ""; });
    box.querySelectorAll("img").forEach((img) => { img.src = ""; });
    clearEl(box);
  }

  function closePwdModal() {
    const modal = $("pwdModal");
    if (modal) modal.classList.add("hidden");
    ["cpOld", "cpNew", "cpConfirm"].forEach((id) => {
      const node = $(id);
      if (node) node.value = "";
    });
  }

  function clearOneTimeSecret() {
    const box = $("oneTimeSecretBox");
    if (!box) return;
    box.textContent = "";
    box.classList.add("hidden");
  }

  function resetSensitiveUi() {
    closeTotpModal();
    closePwdModal();
    clearOneTimeSecret();
    ["fpOld", "fpNew", "fpConfirm"].forEach((id) => {
      const node = $(id);
      if (node) node.value = "";
    });
    const fpErr = $("fpError");
    if (fpErr) {
      fpErr.textContent = "";
      fpErr.classList.add("hidden");
    }
    if (state.confirmResolve) {
      closeConfirm(false);
    }
  }

  function unmountActiveModule() {
    if (!state.mountedModuleId) return;
    const def = registry.get(state.mountedModuleId);
    if (def && typeof def.unmount === "function") {
      try { def.unmount(); } catch (_) {}
    }
    state.mountedModuleId = "";
    clearEl($("moduleMount"));
  }

  function showLogin() {
    state.sessionGen += 1;
    resetSensitiveUi();
    unmountActiveModule();
    state.user = null;
    state.csrfToken = "";
    state.modules = [];
    $("loginPass").value = "";
    $("loginTotp").value = "";
    $("loginTotpWrap").classList.add("hidden");
    $("loginError").textContent = "";
    $("loginError").classList.add("hidden");
    clearEl($("overviewGrid"));
    clearEl($("adminsList"));
    clearEl($("auditList"));
    clearEl($("moduleNav"));
    $("loginView").classList.remove("hidden");
    $("forcePwdView").classList.add("hidden");
    $("hubShell").classList.add("hidden");
  }

  function applySession(data) {
    state.sessionGen += 1;
    resetSensitiveUi();
    state.user = data.user;
    state.csrfToken = data.csrfToken || "";
    state.modules = data.modules || [];

    if (state.user.mustChangePassword) {
      unmountActiveModule();
      $("loginView").classList.add("hidden");
      $("forcePwdView").classList.remove("hidden");
      $("hubShell").classList.add("hidden");
      return;
    }

    $("loginView").classList.add("hidden");
    $("forcePwdView").classList.add("hidden");
    $("hubShell").classList.remove("hidden");

    const roleText = state.user.globalRole === "SUPER_ADMIN" ? "超级管理员" : "协管";
    $("currentUserBadge").textContent = state.user.displayName + "（" + roleText + "）";
    $("superNavGroup").classList.toggle("hidden", state.user.globalRole !== "SUPER_ADMIN");

    renderModuleNav();
    const auditFilter = $("auditModuleFilter");
    clearEl(auditFilter);
    auditFilter.appendChild(el("option", "", "全部模块")).value = "";
    for (const m of state.modules) {
      const opt = el("option", "", m.name);
      opt.value = m.id;
      auditFilter.appendChild(opt);
    }
  }

  function renderModuleNav() {
    const box = $("moduleNav");
    clearEl(box);
    if (state.modules.length === 0) {
      box.appendChild(el("div", "muted nav-label", "暂无已授权模块"));
      return;
    }
    for (const m of state.modules) {
      const btn = el("button", "nav-item", m.name);
      btn.type = "button";
      btn.dataset.view = "module";
      btn.dataset.moduleId = m.id;
      btn.addEventListener("click", () => switchView("module", m.id));
      box.appendChild(btn);
    }
  }

  function closeMobileDrawer() {
    $("sidebar").classList.remove("open");
    $("sidebarBackdrop").classList.add("hidden");
  }

  function updateNavHighlight() {
    document.querySelectorAll(".nav-item").forEach((btn) => {
      const v = btn.dataset.view;
      const mid = btn.dataset.moduleId || "";
      const active = v === state.activeView && (v !== "module" || mid === state.activeModuleId);
      btn.classList.toggle("active", active);
    });
  }

  async function switchView(view, moduleId) {
    closeMobileDrawer();
    if (view !== "module") {
      unmountActiveModule();
    }
    if (view !== "admins") {
      clearOneTimeSecret();
    }
    state.activeView = view;
    state.activeModuleId = view === "module" ? (moduleId || "") : "";
    updateNavHighlight();

    $("overviewView").classList.toggle("hidden", view !== "overview");
    $("moduleView").classList.toggle("hidden", view !== "module");
    $("adminsView").classList.toggle("hidden", view !== "admins");
    $("auditView").classList.toggle("hidden", view !== "audit");

    if (view === "overview") {
      await loadOverview();
    } else if (view === "module") {
      await openModule(moduleId);
    } else if (view === "admins") {
      await loadAdmins();
    } else if (view === "audit") {
      await loadAuditLogs();
    }
  }

  async function loadOverview() {
    const grid = $("overviewGrid");
    clearEl(grid);
    grid.appendChild(el("div", "muted", "正在聚合各模块状态…"));
    try {
      const data = await hubApi("/hub/api/v1/overview");
      clearEl(grid);
      const list = data.modules || [];
      if (list.length === 0) {
        grid.appendChild(el("div", "card muted", "当前账号尚未分配任何业务模块权限，请联系超级管理员授权。"));
        return;
      }
      for (const entry of list) {
        const m = entry.module;
        const s = entry.summary || {};
        const card = el("article", "card module-card");
        card.addEventListener("click", () => switchView("module", m.id));

        const head = el("div", "row-between");
        head.appendChild(el("h2", "", m.name));
        const statusBadge = s.healthy
          ? el("span", "badge badge-ok", MODE_LABEL[s.serviceMode] || s.serviceMode || "正常")
          : el("span", "badge badge-danger", "服务不可达");
        head.appendChild(statusBadge);
        card.appendChild(head);

        card.appendChild(el("p", "muted", m.description || ""));

        const mg = el("div", "metrics-grid");
        const addMetric = (k, v) => {
          const b = el("div", "metric-box");
          b.appendChild(el("div", "metric-label", k));
          b.appendChild(el("div", "metric-value", v));
          mg.appendChild(b);
        };
        if (s.healthy) {
          addMetric("待审核", s.pendingCount || 0);
          addMetric("举报折叠", s.reportedCount || 0);
          addMetric("存储占用", fmtBytes(s.storageUsedBytes) + " / " + fmtBytes(s.storageQuotaBytes));
          addMetric("当前权限", SCOPE_LABEL[m.scope] || m.scope);
          for (const extra of (s.metrics || [])) {
            addMetric(extra.label, extra.value);
          }
        } else {
          addMetric("当前权限", SCOPE_LABEL[m.scope] || m.scope);
          addMetric("状态", "请检查服务进程");
        }
        card.appendChild(mg);
        grid.appendChild(card);
      }
    } catch (err) {
      clearEl(grid);
      grid.appendChild(el("div", "card error", err.message));
    }
  }

  function loadPanelScript(moduleId) {
    if (registry.has(moduleId) && loadedScripts.has(moduleId)) {
      return Promise.resolve();
    }
    return new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = "/hub/modules/" + encodeURIComponent(moduleId) + "/panel.js";
      script.async = true;
      script.onload = () => {
        loadedScripts.add(moduleId);
        resolve();
      };
      script.onerror = () => reject(new Error("加载模块脚本失败"));
      document.head.appendChild(script);
    });
  }

  async function openModule(moduleId) {
    const mod = state.modules.find((m) => m.id === moduleId);
    if (!mod) {
      toast("未授权或模块不存在", true);
      return;
    }
    unmountActiveModule();
    $("moduleTitle").textContent = mod.name;
    $("moduleMeta").textContent = mod.description || "";
    $("moduleScopeBadge").textContent = "权限：" + (SCOPE_LABEL[mod.scope] || mod.scope);
    const mount = $("moduleMount");
    clearEl(mount);
    mount.appendChild(el("div", "card muted", "正在加载模块面板…"));

    try {
      await loadPanelScript(moduleId);
      const def = registry.get(moduleId);
      if (!def) throw new Error("模块未正确注册 HubModules 接口");
      clearEl(mount);
      const sdk = {
        moduleId: mod.id,
        scope: mod.scope,
        role: state.user.globalRole,
        hasScope(minScope) {
          return (SCOPE_RANK[mod.scope] || 0) >= (SCOPE_RANK[minScope] || 99);
        },
        api(subpath, opts) {
          const clean = subpath.startsWith("/") ? subpath : "/" + subpath;
          return hubApi("/hub/api/v1/modules/" + encodeURIComponent(mod.id) + clean, opts);
        },
        imageUrl(subpath) {
          const clean = subpath.startsWith("/") ? subpath : "/" + subpath;
          return "/hub/api/v1/modules/" + encodeURIComponent(mod.id) + clean;
        },
        toast,
        confirm: confirmDialog,
        el,
        clearEl,
        fmtTime,
        fmtBytes,
      };
      state.mountedModuleId = moduleId;
      await def.mount(mount, sdk);
    } catch (err) {
      clearEl(mount);
      mount.appendChild(el("div", "card error", err.message));
    }
  }

  function buildScopeSelect(currentVal) {
    const sel = el("select", "");
    for (const code of ["NONE", "VIEWER", "MODERATOR", "MODULE_ADMIN"]) {
      const opt = el("option", "", SCOPE_LABEL[code]);
      opt.value = code;
      if (code === (currentVal || "NONE")) opt.selected = true;
      sel.appendChild(opt);
    }
    return sel;
  }

  async function loadAdmins() {
    const listBox = $("adminsList");
    clearEl(listBox);
    try {
      const data = await hubApi("/hub/api/v1/admins");
      const modules = data.modules || [];

      const caGrants = $("caGrantsBox");
      clearEl(caGrants);
      for (const m of modules) {
        const lbl = el("label", "", m.name + " 权限");
        const sel = buildScopeSelect("NONE");
        sel.dataset.moduleId = m.id;
        lbl.appendChild(sel);
        caGrants.appendChild(lbl);
      }

      for (const u of (data.items || [])) {
        const card = el("div", "item-card");
        const head = el("div", "row-between");
        const titleBox = el("div", "inline-row");
        titleBox.appendChild(el("strong", "", u.displayName + " (" + u.username + ")"));
        titleBox.appendChild(el("span", "badge", u.globalRole === "SUPER_ADMIN" ? "超级管理员" : "普通管理员"));
        titleBox.appendChild(el("span", u.status === "ACTIVE" ? "badge badge-ok" : "badge badge-danger", u.status === "ACTIVE" ? "启用" : "已禁用"));
        if (u.mustChangePassword) titleBox.appendChild(el("span", "badge badge-warn", "待改密"));
        titleBox.appendChild(el("span", u.totpEnabled ? "badge badge-ok" : "badge", u.totpEnabled ? "2FA 已开启" : "未开 2FA"));
        head.appendChild(titleBox);
        head.appendChild(el("span", "muted", "最近登录：" + fmtTime(u.lastLoginAt)));
        card.appendChild(head);

        const roleRow = el("div", "form-grid");
        const displayIn = el("input", "");
        displayIn.value = u.displayName;
        const displayLbl = el("label", "", "显示名");
        displayLbl.appendChild(displayIn);
        roleRow.appendChild(displayLbl);

        const roleSel = el("select", "");
        const o1 = el("option", "", "普通管理员"); o1.value = "MEMBER";
        const o2 = el("option", "", "超级管理员"); o2.value = "SUPER_ADMIN";
        roleSel.appendChild(o1); roleSel.appendChild(o2);
        roleSel.value = u.globalRole;
        const roleLbl = el("label", "", "全局角色");
        roleLbl.appendChild(roleSel);
        roleRow.appendChild(roleLbl);
        card.appendChild(roleRow);

        const grantSelects = {};
        const gBox = el("div", "grants-grid");
        for (const m of modules) {
          const lbl = el("label", "", m.name);
          const sel = buildScopeSelect((u.grants && u.grants[m.id]) || "NONE");
          grantSelects[m.id] = sel;
          lbl.appendChild(sel);
          gBox.appendChild(lbl);
        }
        card.appendChild(gBox);

        const actions = el("div", "inline-row");
        const saveBtn = el("button", "btn btn-primary btn-sm", "保存权限");
        saveBtn.type = "button";
        saveBtn.addEventListener("click", async () => {
          try {
            const grants = {};
            for (const [mid, sel] of Object.entries(grantSelects)) {
              if (sel.value !== "NONE") grants[mid] = sel.value;
            }
            await hubApi("/hub/api/v1/admins/" + encodeURIComponent(u.id), {
              method: "PATCH",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ displayName: displayIn.value.trim(), globalRole: roleSel.value, grants }),
            });
            toast("已保存 " + u.username + " 的权限");
            loadAdmins();
          } catch (err) {
            toast(err.message, true);
          }
        });
        actions.appendChild(saveBtn);

        const resetBtn = el("button", "btn btn-secondary btn-sm", "重置口令");
        resetBtn.type = "button";
        resetBtn.addEventListener("click", async () => {
          if (!(await confirmDialog("重置 " + u.username + " 的口令并立即下线其所有会话？"))) return;
          try {
            const res = await hubApi("/hub/api/v1/admins/" + encodeURIComponent(u.id) + "/reset-password", { method: "POST" });
            showOneTimeSecret(res.username, res.initialPassword);
            loadAdmins();
          } catch (err) {
            toast(err.message, true);
          }
        });
        actions.appendChild(resetBtn);

        const toggleBtn = el("button", "btn btn-secondary btn-sm", u.status === "ACTIVE" ? "禁用" : "启用");
        toggleBtn.type = "button";
        toggleBtn.addEventListener("click", async () => {
          const next = u.status === "ACTIVE" ? "DISABLED" : "ACTIVE";
          if (next === "DISABLED" && !(await confirmDialog("确认禁用 " + u.username + " 并撤销其全部会话？"))) return;
          try {
            await hubApi("/hub/api/v1/admins/" + encodeURIComponent(u.id), {
              method: "PATCH",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ status: next }),
            });
            toast("状态已更新");
            loadAdmins();
          } catch (err) {
            toast(err.message, true);
          }
        });
        actions.appendChild(toggleBtn);

        const kickBtn = el("button", "btn btn-secondary btn-sm", "踢下线");
        kickBtn.type = "button";
        kickBtn.addEventListener("click", async () => {
          try {
            await hubApi("/hub/api/v1/admins/" + encodeURIComponent(u.id) + "/revoke-sessions", { method: "POST" });
            toast("已下线 " + u.username + " 的全部会话");
          } catch (err) {
            toast(err.message, true);
          }
        });
        actions.appendChild(kickBtn);

        if (u.totpEnabled) {
          const resetTotpBtn = el("button", "btn btn-secondary btn-sm", "重置 2FA");
          resetTotpBtn.type = "button";
          resetTotpBtn.addEventListener("click", async () => {
            if (!(await confirmDialog("重置 " + u.username + " 的两步验证并立即下线其所有会话？"))) return;
            try {
              await hubApi("/hub/api/v1/admins/" + encodeURIComponent(u.id) + "/reset-totp", { method: "POST" });
              toast("已重置 " + u.username + " 的 2FA");
              loadAdmins();
            } catch (err) {
              toast(err.message, true);
            }
          });
          actions.appendChild(resetTotpBtn);
        }

        card.appendChild(actions);
        listBox.appendChild(card);
      }
    } catch (err) {
      listBox.appendChild(el("div", "error", err.message));
    }
  }

  function showOneTimeSecret(username, password) {
    const box = $("oneTimeSecretBox");
    box.classList.remove("hidden");
    box.textContent = "一次性初始/临时口令（仅展示一次，请立即安全转交）：账号 " + username + "  口令 " + password;
  }

  async function loadAuditLogs() {
    const box = $("auditList");
    clearEl(box);
    const params = new URLSearchParams();
    if ($("auditModuleFilter").value) params.set("moduleId", $("auditModuleFilter").value);
    if ($("auditActorFilter").value.trim()) params.set("actor", $("auditActorFilter").value.trim());
    params.set("limit", "100");
    try {
      const data = await hubApi("/hub/api/v1/audit-logs?" + params.toString());
      const items = data.items || [];
      if (items.length === 0) {
        box.appendChild(el("div", "muted", "暂无匹配的审计记录。"));
        return;
      }
      for (const l of items) {
        const row = el("div", "audit-row");
        row.appendChild(el("span", "muted", fmtTime(l.createdAt)));
        row.appendChild(el("strong", "", l.actor));
        row.appendChild(el("span", "badge", l.action));
        if (l.moduleId) row.appendChild(el("span", "badge", l.moduleId));
        row.appendChild(el("span", "", l.target || "-"));
        if (l.detail) row.appendChild(el("span", "muted", l.detail));
        box.appendChild(row);
      }
    } catch (err) {
      box.appendChild(el("div", "error", err.message));
    }
  }

  // Bind UI events
  $("loginForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    $("loginError").classList.add("hidden");
    try {
      const payload = {
        username: $("loginUser").value.trim(),
        password: $("loginPass").value,
      };
      const totpVal = $("loginTotp").value.trim();
      if (totpVal) payload.totpCode = totpVal;
      const data = await hubApi("/hub/api/v1/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      $("loginPass").value = "";
      $("loginTotp").value = "";
      $("loginTotpWrap").classList.add("hidden");
      applySession(data);
      if (!data.user.mustChangePassword) await switchView("overview");
    } catch (err) {
      if (err.code === "TOTP_REQUIRED" || err.code === "INVALID_TOTP") {
        $("loginTotpWrap").classList.remove("hidden");
        $("loginTotp").focus();
      }
      $("loginError").textContent = err.message;
      $("loginError").classList.remove("hidden");
    }
  });

  $("forcePwdForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    $("fpError").classList.add("hidden");
    if ($("fpNew").value !== $("fpConfirm").value) {
      $("fpError").textContent = "两次输入的新口令不一致";
      $("fpError").classList.remove("hidden");
      return;
    }
    try {
      const data = await hubApi("/hub/api/v1/me/password", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ currentPassword: $("fpOld").value, newPassword: $("fpNew").value }),
      });
      $("fpOld").value = ""; $("fpNew").value = ""; $("fpConfirm").value = "";
      applySession(data);
      toast("口令已更新");
      await switchView("overview");
    } catch (err) {
      $("fpError").textContent = err.message;
      $("fpError").classList.remove("hidden");
    }
  });

  async function doLogout() {
    if (state.loggingOut) return;
    state.loggingOut = true;
    const logoutBtn = $("logoutBtn");
    const fpLogoutBtn = $("fpLogoutBtn");
    logoutBtn.disabled = true;
    fpLogoutBtn.disabled = true;
    let shouldRetry = false;
    try {
      const res = await hubApi("/hub/api/v1/logout", { method: "POST" });
      if (!res || res.ok !== true) {
        throw new Error("服务端未确认撤销会话");
      }
      showLogin();
      toast(res.alreadyExpired ? "当前会话已失效，已返回登录页" : "已安全退出");
    } catch (err) {
      if (err && err.status === 401) {
        toast("当前会话已失效，已返回登录页");
      } else {
        const detail = (err && err.message) || "网络异常";
        const msg = "退出未确认：" + detail + "，原会话可能仍有效，请重试";
        toast(msg, true);
        if (!$("forcePwdView").classList.contains("hidden")) {
          $("fpError").textContent = msg;
          $("fpError").classList.remove("hidden");
        }
        shouldRetry = await confirmDialog(
          "服务端退出未确认（" + detail + "）。原会话可能仍有效，是否立即重试退出？",
          "退出未确认",
        );
      }
    } finally {
      logoutBtn.disabled = false;
      fpLogoutBtn.disabled = false;
      state.loggingOut = false;
    }
    if (shouldRetry && state.user) {
      await doLogout();
    }
  }
  $("logoutBtn").addEventListener("click", doLogout);
  $("fpLogoutBtn").addEventListener("click", doLogout);
  window.addEventListener("pagehide", resetSensitiveUi);

  $("openPwdBtn").addEventListener("click", () => $("pwdModal").classList.remove("hidden"));
  $("closePwdModalBtn").addEventListener("click", closePwdModal);
  $("cancelPwdModalBtn").addEventListener("click", closePwdModal);

  async function renderTotpModal() {
    closeTotpModal();
    const modalGen = state.totpModalGen;
    const sessGen = state.sessionGen;
    const isModalCurrent = () =>
      modalGen === state.totpModalGen &&
      sessGen === state.sessionGen &&
      !$("totpModal").classList.contains("hidden") &&
      Boolean(state.user);

    const box = $("totpBody");
    if (!state.user) return;
    if (state.user.totpEnabled) {
      box.appendChild(el("p", "muted", "当前账号已开启 TOTP 两步验证。如需关闭，请验证当前口令与动态验证码（或一次性恢复码）。"));
      const form = el("form", "stack");
      const pwdLbl = el("label", "", "当前口令");
      const pwdIn = document.createElement("input");
      pwdIn.type = "password"; pwdIn.required = true;
      pwdLbl.appendChild(pwdIn);
      const codeLbl = el("label", "", "动态验证码 / 恢复码");
      const codeIn = document.createElement("input");
      codeIn.type = "text"; codeIn.required = true;
      codeLbl.appendChild(codeIn);
      const btn = el("button", "btn btn-danger", "关闭两步验证并下线其他设备");
      btn.type = "submit";
      form.appendChild(pwdLbl); form.appendChild(codeLbl); form.appendChild(btn);
      form.addEventListener("submit", async (e) => {
        e.preventDefault();
        btn.disabled = true;
        try {
          await hubApi("/hub/api/v1/me/totp/disable", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ currentPassword: pwdIn.value, code: codeIn.value.trim() }),
          });
          if (sessGen !== state.sessionGen || !state.user) return;
          state.user.totpEnabled = false;
          toast("已关闭两步验证");
          closeTotpModal();
        } catch (err) {
          if (isModalCurrent()) toast(err.message, true);
        } finally {
          pwdIn.value = "";
          codeIn.value = "";
          btn.disabled = false;
        }
      });
      box.appendChild(form);
    } else {
      box.appendChild(el("p", "muted", "启用 RFC 6238 TOTP 两步验证后，登录时除口令外还需提供验证器 App 的 6 位动态码。"));
      const startBtn = el("button", "btn btn-primary", "生成绑定二维码与密钥");
      startBtn.type = "button";
      const setupArea = el("div", "stack");
      startBtn.addEventListener("click", async () => {
        startBtn.disabled = true;
        try {
          const data = await hubApi("/hub/api/v1/me/totp/setup", { method: "POST" });
          if (!isModalCurrent()) return;
          clearEl(setupArea);
          setupArea.appendChild(el("p", "muted", "请使用 Microsoft Authenticator、Google Authenticator 等验证器扫描下方二维码，或手动输入密钥："));
          if (typeof data.qrPngDataUrl === "string" && data.qrPngDataUrl.startsWith("data:image/png;base64,")) {
            const qrWrap = el("div", "totp-qr-wrap");
            const qrImg = document.createElement("img");
            qrImg.className = "totp-qr";
            qrImg.width = 220;
            qrImg.height = 220;
            qrImg.alt = "两步验证二维码";
            qrImg.src = data.qrPngDataUrl;
            qrWrap.appendChild(qrImg);
            setupArea.appendChild(qrWrap);
          }
          const secretRow = el("div", "secret-box totp-secret-row");
          secretRow.appendChild(el("span", "", "手动密钥：" + data.secret));
          const copyBtn = el("button", "btn btn-secondary btn-sm", "复制密钥");
          copyBtn.type = "button";
          copyBtn.addEventListener("click", async () => {
            if (!navigator.clipboard || typeof navigator.clipboard.writeText !== "function") {
              toast("复制失败，请手动选中复制", true);
              return;
            }
            try {
              await navigator.clipboard.writeText(data.secret);
              toast("已复制密钥，请注意及时清理系统剪贴板历史");
            } catch (_) {
              toast("复制失败，请手动选中复制", true);
            }
          });
          secretRow.appendChild(copyBtn);
          setupArea.appendChild(secretRow);
          setupArea.appendChild(el("p", "muted", "安全提示：若复制密钥，系统剪贴板可能保留历史记录，绑定完成后请及时清理剪贴板。"));
          const details = document.createElement("details");
          details.className = "totp-uri-details";
          details.appendChild(el("summary", "muted", "查看 otpauth URI"));
          details.appendChild(el("div", "totp-uri muted", data.otpauthUri));
          setupArea.appendChild(details);
          const form = el("form", "stack");
          const lbl = el("label", "", "输入验证器显示的 6 位动态码");
          const codeIn = document.createElement("input");
          codeIn.type = "text";
          codeIn.required = true;
          codeIn.placeholder = "000000";
          codeIn.inputMode = "numeric";
          codeIn.autocomplete = "one-time-code";
          codeIn.maxLength = 6;
          lbl.appendChild(codeIn);
          const enableBtn = el("button", "btn btn-primary", "确认启用两步验证");
          enableBtn.type = "submit";
          form.appendChild(lbl); form.appendChild(enableBtn);
          form.addEventListener("submit", async (e) => {
            e.preventDefault();
            enableBtn.disabled = true;
            try {
              const res = await hubApi("/hub/api/v1/me/totp/enable", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ code: codeIn.value.trim() }),
              });
              if (sessGen !== state.sessionGen || !state.user) return;
              state.user.totpEnabled = true;
              if (!isModalCurrent()) {
                toast("两步验证已开启");
                return;
              }
              clearEl(box);
              box.appendChild(el("p", "", "两步验证已启用！请妥善保存以下一次性恢复码（仅展示一次）："));
              box.appendChild(el("div", "secret-box", (res.recoveryCodes || []).join("  ")));
              toast("两步验证已开启");
            } catch (err) {
              if (isModalCurrent()) toast(err.message, true);
            } finally {
              codeIn.value = "";
              enableBtn.disabled = false;
            }
          });
          setupArea.appendChild(form);
        } catch (err) {
          if (isModalCurrent()) toast(err.message, true);
        } finally {
          startBtn.disabled = false;
        }
      });
      box.appendChild(startBtn);
      box.appendChild(setupArea);
    }
    $("totpModal").classList.remove("hidden");
  }
  $("openTotpBtn").addEventListener("click", () => {
    renderTotpModal();
  });
  $("closeTotpModalBtn").addEventListener("click", closeTotpModal);
  $("changePwdForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    if ($("cpNew").value !== $("cpConfirm").value) {
      toast("两次输入的新口令不一致", true);
      return;
    }
    try {
      const data = await hubApi("/hub/api/v1/me/password", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ currentPassword: $("cpOld").value, newPassword: $("cpNew").value }),
      });
      $("cpOld").value = ""; $("cpNew").value = ""; $("cpConfirm").value = "";
      $("pwdModal").classList.add("hidden");
      applySession(data);
      toast("口令已修改");
    } catch (err) {
      toast(err.message, true);
    }
  });

  $("confirmOkBtn").addEventListener("click", () => closeConfirm(true));
  $("confirmCancelBtn").addEventListener("click", () => closeConfirm(false));

  $("menuBtn").addEventListener("click", () => {
    $("sidebar").classList.toggle("open");
    $("sidebarBackdrop").classList.toggle("hidden", !$("sidebar").classList.contains("open"));
  });
  $("sidebarBackdrop").addEventListener("click", closeMobileDrawer);

  document.querySelectorAll(".sidebar .nav-item[data-view]").forEach((btn) => {
    btn.addEventListener("click", () => switchView(btn.dataset.view));
  });
  $("refreshOverviewBtn").addEventListener("click", loadOverview);
  $("refreshAdminsBtn").addEventListener("click", loadAdmins);
  $("refreshAuditBtn").addEventListener("click", loadAuditLogs);

  $("createAdminForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const grants = {};
    $("caGrantsBox").querySelectorAll("select[data-module-id]").forEach((sel) => {
      if (sel.value !== "NONE") grants[sel.dataset.moduleId] = sel.value;
    });
    try {
      const res = await hubApi("/hub/api/v1/admins", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          username: $("caUser").value.trim(),
          displayName: $("caDisplay").value.trim(),
          globalRole: $("caRole").value,
          grants,
        }),
      });
      $("caUser").value = ""; $("caDisplay").value = "";
      showOneTimeSecret(res.user.username, res.initialPassword);
      toast("已创建管理员 " + res.user.username);
      loadAdmins();
    } catch (err) {
      toast(err.message, true);
    }
  });

  // Boot check
  (async function boot() {
    try {
      const data = await hubApi("/hub/api/v1/session");
      applySession(data);
      if (!data.user.mustChangePassword) await switchView("overview");
    } catch (_) {
      showLogin();
    }
  })();
})();
