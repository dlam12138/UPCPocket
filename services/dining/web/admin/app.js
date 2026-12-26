(function () {
  "use strict";

  const state = {
    csrfToken: "",
    activeTab: "PENDING_REVIEW",
    settings: null,
  };

  const $ = (id) => document.getElementById(id);

  function showToast(msg, isErr) {
    const el = $("globalAlert");
    el.textContent = msg;
    el.className = isErr ? "toast err" : "toast";
    el.classList.remove("hidden");
    setTimeout(() => el.classList.add("hidden"), 3500);
  }

  function clearEl(el) {
    while (el.firstChild) el.removeChild(el.firstChild);
  }

  function makeEl(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function fmtBytes(n) {
    if (n < 1024) return n + " B";
    if (n < 1024 * 1024) return (n / 1024).toFixed(1) + " KiB";
    if (n < 1024 * 1024 * 1024) return (n / (1024 * 1024)).toFixed(1) + " MiB";
    return (n / (1024 * 1024 * 1024)).toFixed(2) + " GiB";
  }

  function fmtTime(sec) {
    if (!sec) return "-";
    return new Date(sec * 1000).toLocaleString("zh-CN", { hour12: false });
  }

  async function api(path, opts) {
    const options = Object.assign({ credentials: "same-origin", headers: {} }, opts || {});
    if (options.method && options.method !== "GET" && state.csrfToken) {
      options.headers["X-CSRF-Token"] = state.csrfToken;
    }
    const resp = await fetch(path, options);
    if (resp.status === 401 && path !== "/admin/api/v1/login") {
      showLogin();
      throw new Error("未登录");
    }
    const data = await resp.json().catch(() => ({}));
    if (!resp.ok) {
      const msg = (data.error && data.error.message) || "请求失败";
      throw new Error(msg);
    }
    return data;
  }

  function showLogin() {
    $("loginView").classList.remove("hidden");
    $("appView").classList.add("hidden");
    $("logoutBtn").classList.add("hidden");
  }

  function showApp() {
    $("loginView").classList.add("hidden");
    $("appView").classList.remove("hidden");
    $("logoutBtn").classList.remove("hidden");
  }

  async function loadOverview() {
    const data = await api("/admin/api/v1/overview");
    state.settings = data.settings;
    const grid = $("statsGrid");
    clearEl(grid);
    const items = [
      ["档口数", data.stallCount],
      ["注册用户", data.userCount],
      ["已发布评价", data.publishedReviews],
      ["待审评价", data.pendingReviews],
      ["举报折叠", data.foldedReviews],
      ["近 1 小时新增", data.lastHourReviews],
      ["今日 SMTP", data.smtpUsedToday + " / " + data.settings.smtpDailyCap],
      ["审图日/月", data.imageModUsedToday + "/" + data.settings.imageModDailyCap + " · " + data.imageModUsedMonth + "/" + data.settings.imageModMonthlyCap],
      ["封面图占用", fmtBytes(data.catalogDiskBytes) + " / " + fmtBytes(data.catalogDiskQuota)],
      ["评价图占用", fmtBytes(data.reviewDiskBytes) + " / " + fmtBytes(data.reviewDiskQuota)],
    ];
    for (const [k, v] of items) {
      const box = makeEl("div", "stat");
      box.appendChild(makeEl("div", "stat-label", k));
      box.appendChild(makeEl("div", "stat-value", v));
      grid.appendChild(box);
    }
    document.querySelectorAll("#modeButtons .chip").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.mode === data.settings.serviceMode);
    });
  }

  async function loadReviews(status) {
    const panel = $("reviewsPanel");
    clearEl(panel);
    const data = await api("/admin/api/v1/reviews?status=" + encodeURIComponent(status));
    if (!data.items || data.items.length === 0) {
      panel.appendChild(makeEl("div", "card muted", "暂无记录。"));
      return;
    }
    for (const r of data.items) {
      const card = makeEl("div", "item-card");
      const head = makeEl("div", "row-between");
      head.appendChild(makeEl("strong", "", (r.stallName || r.stallId) + " · " + r.authorNickname));
      head.appendChild(makeEl("span", "badge", r.status + " · 举报 " + r.reportCount + " · 赞 " + r.likeCount));
      card.appendChild(head);
      card.appendChild(makeEl("div", "muted", "口味 " + r.tasteScore + " / 性价比 " + r.valueScore + " / 速度 " + r.speedScore + " · " + fmtTime(r.createdAt)));
      card.appendChild(makeEl("div", "", r.content));
      if (r.images && r.images.length > 0) {
        const row = makeEl("div", "thumb-row");
        for (const img of r.images) {
          const el = document.createElement("img");
          el.src = img.thumbUrl;
          el.alt = "评价图片";
          row.appendChild(el);
        }
        card.appendChild(row);
      }
      const actions = makeEl("div", "chip-row");
      const addAct = (label, act, cls) => {
        const b = makeEl("button", "btn " + cls, label);
        b.type = "button";
        b.onclick = async () => {
          try {
            await api("/admin/api/v1/reviews/" + r.id + "/action", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ action: act }),
            });
            showToast("操作成功");
            await refreshAll();
          } catch (err) {
            showToast(err.message, true);
          }
        };
        actions.appendChild(b);
      };
      if (status === "PENDING_REVIEW") {
        addAct("通过", "APPROVE", "btn-ok");
        addAct("拒绝并删图", "REJECT", "btn-danger");
      } else if (status === "FOLDED_BY_REPORTS") {
        addAct("恢复发布", "RESTORE", "btn-ok");
        addAct("下架并删图", "REMOVE", "btn-danger");
      } else {
        addAct("下架并删图", "REMOVE", "btn-danger");
      }
      card.appendChild(actions);
      panel.appendChild(card);
    }
  }

  async function loadCatalog() {
    const list = $("catalogList");
    clearEl(list);
    const data = await api("/admin/api/v1/catalog");
    for (const st of data.stalls || []) {
      const card = makeEl("div", "item-card");
      const row = makeEl("div", "row-between");
      row.appendChild(makeEl("strong", "", st.code + " · " + st.shortName + " (" + st.id + ")"));
      row.appendChild(makeEl("span", "badge", st.status + " · 均分 " + (st.avgScore ? st.avgScore.toFixed(2) : "暂无") + " (" + st.reviewCount + ")"));
      card.appendChild(row);
      const ctrl = makeEl("div", "chip-row");
      for (const nextStatus of ["OPEN", "CLOSED", "EMPTY"]) {
        if (nextStatus === st.status) continue;
        const b = makeEl("button", "btn btn-ghost-dark", "设为 " + nextStatus);
        b.type = "button";
        b.onclick = async () => {
          try {
            const payload = Object.assign({}, st, { status: nextStatus });
            delete payload.dishes;
            delete payload.coverPhotoUrl;
            delete payload.avgScore;
            delete payload.avgTaste;
            delete payload.avgValue;
            delete payload.avgSpeed;
            delete payload.reviewCount;
            delete payload.updatedAt;
            await api("/admin/api/v1/stalls/" + encodeURIComponent(st.id), {
              method: "PUT",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify(payload),
            });
            showToast("已更新档口状态");
            await loadCatalog();
          } catch (err) {
            showToast(err.message, true);
          }
        };
        ctrl.appendChild(b);
      }
      card.appendChild(ctrl);
      list.appendChild(card);
    }
  }

  async function loadUsers() {
    const list = $("usersList");
    clearEl(list);
    const data = await api("/admin/api/v1/users");
    if (!data.items || data.items.length === 0) {
      list.appendChild(makeEl("div", "muted", "暂无注册用户。"));
      return;
    }
    for (const u of data.items) {
      const card = makeEl("div", "item-card");
      const row = makeEl("div", "row-between");
      row.appendChild(makeEl("strong", "", u.nickname + " · 评价 " + u.reviewCount));
      row.appendChild(makeEl("span", "badge", u.status));
      card.appendChild(row);
      card.appendChild(makeEl("div", "muted", "ID: " + u.id + " · 注册于 " + fmtTime(u.createdAt)));
      const actions = makeEl("div", "chip-row");
      const setStatus = (label, status, hours, cls) => {
        const b = makeEl("button", "btn " + cls, label);
        b.type = "button";
        b.onclick = async () => {
          try {
            await api("/admin/api/v1/users/" + u.id + "/status", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ status, muteHours: hours }),
            });
            showToast("已更新用户状态");
            await loadUsers();
          } catch (err) {
            showToast(err.message, true);
          }
        };
        actions.appendChild(b);
      };
      setStatus("恢复正常", "ACTIVE", 0, "btn-ok");
      setStatus("禁言 24h", "MUTED", 24, "btn-warn");
      setStatus("封禁并吊销会话", "BANNED", 0, "btn-danger");
      card.appendChild(actions);
      list.appendChild(card);
    }
  }

  async function loadWords() {
    const list = $("wordsList");
    clearEl(list);
    const data = await api("/admin/api/v1/blocked-words");
    for (const w of data.items || []) {
      const row = makeEl("div", "row-between item-card");
      row.appendChild(makeEl("span", "", w.word + " [" + w.severity + "] " + (w.note || "")));
      const del = makeEl("button", "btn btn-danger", "删除");
      del.type = "button";
      del.onclick = async () => {
        await api("/admin/api/v1/blocked-words/" + w.id, { method: "DELETE" });
        await loadWords();
      };
      row.appendChild(del);
      list.appendChild(row);
    }
  }

  async function loadBans() {
    const list = $("bansList");
    clearEl(list);
    const data = await api("/admin/api/v1/bans");
    if (!data.items || data.items.length === 0) {
      list.appendChild(makeEl("div", "muted", "当前无生效来源封禁。"));
      return;
    }
    for (const b of data.items) {
      const row = makeEl("div", "row-between item-card");
      row.appendChild(makeEl("span", "", b.scope + " · " + b.targetHash.slice(0, 12) + "… · 过期 " + fmtTime(b.expiresAt)));
      const del = makeEl("button", "btn btn-danger", "解封");
      del.type = "button";
      del.onclick = async () => {
        await api("/admin/api/v1/bans/" + b.targetHash, { method: "DELETE" });
        await loadBans();
      };
      row.appendChild(del);
      list.appendChild(row);
    }
  }

  async function loadSettingsAndLogs() {
    const st = await api("/admin/api/v1/settings");
    state.settings = st;
    $("cfgPow").value = st.powDifficulty;
    $("cfgSmtpCap").value = st.smtpDailyCap;
    $("cfgFold").value = st.reportFoldThreshold;
    $("cfgDailyCap").value = st.imageModDailyCap;
    $("cfgMonthlyCap").value = st.imageModMonthlyCap;

    const logs = await api("/admin/api/v1/audit-logs");
    const list = $("auditList");
    clearEl(list);
    for (const a of logs.items || []) {
      list.appendChild(makeEl("div", "muted", fmtTime(a.createdAt) + " · " + a.action + " · " + a.targetType + ":" + a.targetId + " → " + a.result));
    }
  }

  function switchTab(tab) {
    state.activeTab = tab;
    document.querySelectorAll(".tab").forEach((el) => el.classList.toggle("active", el.dataset.tab === tab));
    $("reviewsPanel").classList.toggle("hidden", !["PENDING_REVIEW", "FOLDED_BY_REPORTS", "PUBLISHED"].includes(tab));
    $("catalogPanel").classList.toggle("hidden", tab !== "CATALOG");
    $("usersPanel").classList.toggle("hidden", tab !== "USERS");
    $("wordsPanel").classList.toggle("hidden", tab !== "WORDS");
    $("bansPanel").classList.toggle("hidden", tab !== "BANS");
    $("settingsPanel").classList.toggle("hidden", tab !== "SETTINGS");
    refreshTab();
  }

  async function refreshTab() {
    const tab = state.activeTab;
    try {
      if (["PENDING_REVIEW", "FOLDED_BY_REPORTS", "PUBLISHED"].includes(tab)) {
        await loadReviews(tab);
      } else if (tab === "CATALOG") {
        await loadCatalog();
      } else if (tab === "USERS") {
        await loadUsers();
      } else if (tab === "WORDS") {
        await loadWords();
      } else if (tab === "BANS") {
        await loadBans();
      } else if (tab === "SETTINGS") {
        await loadSettingsAndLogs();
      }
    } catch (err) {
      if (err.message !== "未登录") showToast(err.message, true);
    }
  }

  async function refreshAll() {
    await loadOverview();
    await refreshTab();
  }

  $("loginForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    $("loginError").classList.add("hidden");
    try {
      const data = await api("/admin/api/v1/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          username: $("loginUser").value.trim(),
          password: $("loginPass").value,
        }),
      });
      state.csrfToken = data.csrfToken;
      $("loginPass").value = "";
      showApp();
      await refreshAll();
    } catch (err) {
      $("loginError").textContent = err.message;
      $("loginError").classList.remove("hidden");
    }
  });

  $("logoutBtn").addEventListener("click", async () => {
    try { await api("/admin/api/v1/logout", { method: "POST" }); } catch (_) {}
    state.csrfToken = "";
    showLogin();
  });

  $("refreshBtn").addEventListener("click", () => refreshAll().catch((e) => showToast(e.message, true)));

  document.querySelectorAll(".tab").forEach((el) => {
    el.addEventListener("click", () => switchTab(el.dataset.tab));
  });

  document.querySelectorAll("#modeButtons .chip").forEach((btn) => {
    btn.addEventListener("click", async () => {
      if (!state.settings) return;
      try {
        const next = Object.assign({}, state.settings, { serviceMode: btn.dataset.mode });
        await api("/admin/api/v1/settings", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(next),
        });
        showToast("已切换模式：" + btn.dataset.mode);
        await loadOverview();
      } catch (err) {
        showToast(err.message, true);
      }
    });
  });

  $("wordForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await api("/admin/api/v1/blocked-words", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          word: $("wordInput").value.trim(),
          severity: $("wordSeverity").value,
          note: $("wordNote").value.trim(),
        }),
      });
      $("wordInput").value = "";
      $("wordNote").value = "";
      showToast("已添加敏感词");
      await loadWords();
    } catch (err) {
      showToast(err.message, true);
    }
  });

  $("settingsForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      const payload = {
        serviceMode: (state.settings && state.settings.serviceMode) || "NORMAL",
        powDifficulty: Number($("cfgPow").value),
        smtpDailyCap: Number($("cfgSmtpCap").value),
        reportFoldThreshold: Number($("cfgFold").value),
        imageModDailyCap: Number($("cfgDailyCap").value),
        imageModMonthlyCap: Number($("cfgMonthlyCap").value),
      };
      await api("/admin/api/v1/settings", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      showToast("参数已保存");
      await loadOverview();
      await loadSettingsAndLogs();
    } catch (err) {
      showToast(err.message, true);
    }
  });

  $("photoUploadForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const f = $("photoFileInput").files[0];
    if (!f) return;
    const fd = new FormData();
    fd.append("photo", f);
    try {
      const data = await api("/admin/api/v1/catalog/photos", { method: "POST", body: fd });
      const res = $("uploadedPhotoResult");
      res.textContent = "上传成功：coverPhotoId=" + data.id + " (" + data.url + ")";
      res.classList.remove("hidden");
      showToast("封面图已就绪");
    } catch (err) {
      showToast(err.message, true);
    }
  });

  (async function init() {
    try {
      const sess = await api("/admin/api/v1/session");
      state.csrfToken = sess.csrfToken;
      showApp();
      await refreshAll();
    } catch (_) {
      showLogin();
    }
  })();
})();
