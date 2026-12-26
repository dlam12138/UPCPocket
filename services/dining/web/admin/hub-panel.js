(function () {
  "use strict";

  const MODE_OPTIONS = [
    ["NORMAL", "正常模式"],
    ["PRE_REVIEW_ALL", "全量先审"],
    ["TEXT_ONLY", "仅纯文字"],
    ["READ_ONLY", "全站只读"],
  ];

  let root = null;
  let sdk = null;
  let currentTab = "PENDING_REVIEW";
  let currentSettings = null;

  async function mount(container, injectedSdk) {
    root = container;
    sdk = injectedSdk;
    currentTab = "PENDING_REVIEW";
    sdk.clearEl(root);

    const canMod = sdk.hasScope("MODERATOR");
    const canAdmin = sdk.hasScope("MODULE_ADMIN");

    const wrap = sdk.el("div", "stack");

    // Overview card
    const ovCard = sdk.el("section", "card stack");
    const ovHead = sdk.el("div", "row-between");
    ovHead.appendChild(sdk.el("h2", "", "运行概览"));
    const refreshBtn = sdk.el("button", "btn btn-secondary btn-sm", "刷新");
    refreshBtn.type = "button";
    refreshBtn.addEventListener("click", () => refreshAll());
    ovHead.appendChild(refreshBtn);
    ovCard.appendChild(ovHead);

    const statsGrid = sdk.el("div", "hub-stats");
    ovCard.appendChild(statsGrid);

    const modeRow = sdk.el("div", "inline-row");
    modeRow.appendChild(sdk.el("span", "muted", "一键应急模式："));
    const modeButtons = [];
    for (const [mode, label] of MODE_OPTIONS) {
      const btn = sdk.el("button", "hub-chip", label);
      btn.type = "button";
      btn.dataset.mode = mode;
      btn.disabled = !canAdmin;
      btn.addEventListener("click", async () => {
        if (!currentSettings) return;
        try {
          const next = Object.assign({}, currentSettings, { serviceMode: mode });
          await sdk.api("/settings", {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(next),
          });
          sdk.toast("已切换为 " + label);
          await loadOverview();
        } catch (err) {
          sdk.toast(err.message, true);
        }
      });
      modeButtons.push(btn);
      modeRow.appendChild(btn);
    }
    ovCard.appendChild(modeRow);
    wrap.appendChild(ovCard);

    // Tabs
    const tabs = sdk.el("div", "hub-tabs");
    const tabDefs = [
      ["PENDING_REVIEW", "待审评价"],
      ["FOLDED_BY_REPORTS", "被举报折叠"],
      ["PUBLISHED", "已发布"],
      ["CATALOG", "目录与档口"],
      ["USERS", "用户治理"],
      ["WORDS", "敏感词"],
      ["BANS", "来源封禁"],
      ["SETTINGS", "参数与日志"],
    ];
    const tabBtns = [];
    const content = sdk.el("section", "stack");
    for (const [id, label] of tabDefs) {
      const b = sdk.el("button", id === currentTab ? "hub-tab active" : "hub-tab", label);
      b.type = "button";
      b.dataset.tab = id;
      b.addEventListener("click", () => {
        currentTab = id;
        tabBtns.forEach((x) => x.classList.toggle("active", x.dataset.tab === currentTab));
        loadTab();
      });
      tabBtns.push(b);
      tabs.appendChild(b);
    }
    wrap.appendChild(tabs);
    wrap.appendChild(content);
    root.appendChild(wrap);

    async function loadOverview() {
      const data = await sdk.api("/overview");
      currentSettings = data.settings;
      sdk.clearEl(statsGrid);
      const items = [
        ["档口数", data.stallCount],
        ["注册用户", data.userCount],
        ["已发布评价", data.publishedReviews],
        ["待审评价", data.pendingReviews],
        ["举报折叠", data.foldedReviews],
        ["近 1 小时新增", data.lastHourReviews],
        ["今日 SMTP", data.smtpUsedToday + " / " + data.settings.smtpDailyCap],
        ["审图日/月", data.imageModUsedToday + "/" + data.settings.imageModDailyCap + " · " + data.imageModUsedMonth + "/" + data.settings.imageModMonthlyCap],
        ["封面图占用", sdk.fmtBytes(data.catalogDiskBytes) + " / " + sdk.fmtBytes(data.catalogDiskQuota)],
        ["评价图占用", sdk.fmtBytes(data.reviewDiskBytes) + " / " + sdk.fmtBytes(data.reviewDiskQuota)],
      ];
      for (const [k, v] of items) {
        const box = sdk.el("div", "metric-box");
        box.appendChild(sdk.el("div", "metric-label", k));
        box.appendChild(sdk.el("div", "metric-value", v));
        statsGrid.appendChild(box);
      }
      modeButtons.forEach((b) => b.classList.toggle("active", b.dataset.mode === data.settings.serviceMode));
    }

    async function loadReviews(status) {
      sdk.clearEl(content);
      content.appendChild(sdk.el("div", "muted", "加载中…"));
      const data = await sdk.api("/reviews?status=" + encodeURIComponent(status));
      sdk.clearEl(content);
      const items = data.items || [];
      if (items.length === 0) {
        content.appendChild(sdk.el("div", "card muted", "暂无记录。"));
        return;
      }
      for (const r of items) {
        const card = sdk.el("article", "item-card");
        const head = sdk.el("div", "row-between");
        head.appendChild(sdk.el("strong", "", (r.stallName || r.stallId) + " · " + r.authorNickname));
        head.appendChild(sdk.el("span", "badge", r.status + " · 举报 " + r.reportCount + " · 赞 " + r.likeCount));
        card.appendChild(head);
        card.appendChild(sdk.el("div", "muted", "口味 " + r.tasteScore + " / 性价比 " + r.valueScore + " / 速度 " + r.speedScore + " · " + sdk.fmtTime(r.createdAt)));
        card.appendChild(sdk.el("div", "", r.content));
        if (r.images && r.images.length > 0) {
          const row = sdk.el("div", "thumb-row");
          for (const img of r.images) {
            const elImg = document.createElement("img");
            elImg.src = sdk.imageUrl("/review-images/" + encodeURIComponent(img.id) + "?size=thumb");
            elImg.alt = "评价图片";
            elImg.loading = "lazy";
            row.appendChild(elImg);
          }
          card.appendChild(row);
        }
        if (canMod) {
          const acts = sdk.el("div", "inline-row");
          const actBtn = (label, cls, action) => {
            const b = sdk.el("button", cls, label);
            b.type = "button";
            b.addEventListener("click", async () => {
              if (action === "REMOVE" && !(await sdk.confirm("确认下架该评价并删除关联图片？"))) return;
              try {
                await sdk.api("/reviews/" + encodeURIComponent(r.id) + "/action", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ action }),
                });
                sdk.toast("操作已生效");
                await refreshAll();
              } catch (err) {
                sdk.toast(err.message, true);
              }
            });
            acts.appendChild(b);
          };
          if (status !== "PUBLISHED") actBtn("通过/恢复", "btn btn-primary btn-sm", "APPROVE");
          if (status === "PENDING_REVIEW") actBtn("驳回", "btn btn-secondary btn-sm", "REJECT");
          actBtn("下架删图", "btn btn-danger btn-sm", "REMOVE");
          card.appendChild(acts);
        }
        content.appendChild(card);
      }
    }

    async function loadCatalog() {
      sdk.clearEl(content);
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h2", "", "档口目录与封面图"));
      if (canMod) {
        const form = sdk.el("form", "inline-row");
        const fileIn = document.createElement("input");
        fileIn.type = "file"; fileIn.accept = "image/jpeg,image/png,image/webp"; fileIn.required = true;
        const uploadBtn = sdk.el("button", "btn btn-primary btn-sm", "上传封面图");
        uploadBtn.type = "submit";
        const resultText = sdk.el("div", "muted hidden", "");
        form.appendChild(fileIn); form.appendChild(uploadBtn);
        form.addEventListener("submit", async (e) => {
          e.preventDefault();
          if (!fileIn.files || !fileIn.files[0]) return;
          const fd = new FormData();
          fd.append("photo", fileIn.files[0]);
          try {
            const res = await sdk.api("/catalog/photos", { method: "POST", body: fd });
            resultText.textContent = "已上传封面图，photoId = " + (res.id || res.photoId || "");
            resultText.classList.remove("hidden");
            fileIn.value = "";
            sdk.toast("封面图已上传");
          } catch (err) {
            sdk.toast(err.message, true);
          }
        });
        card.appendChild(form);
        card.appendChild(resultText);
      }
      const data = await sdk.api("/catalog");
      const stalls = data.stalls || [];
      if (stalls.length === 0) card.appendChild(sdk.el("div", "muted", "暂无档口记录。"));
      for (const s of stalls) {
        const row = sdk.el("div", "item-card");
        const head = sdk.el("div", "row-between");
        head.appendChild(sdk.el("strong", "", (s.code ? s.code + " " : "") + (s.shortName || s.id)));
        head.appendChild(sdk.el("span", "badge", s.status + " · " + s.category + " · 评 " + (s.reviewCount || 0)));
        row.appendChild(head);
        if (s.coverPhotoId) {
          const thumb = document.createElement("img");
          thumb.src = sdk.imageUrl("/catalog/photos/" + encodeURIComponent(s.coverPhotoId));
          thumb.alt = s.shortName || "封面";
          thumb.loading = "lazy";
          thumb.style.width = "120px";
          thumb.style.height = "72px";
          thumb.style.objectFit = "cover";
          thumb.style.borderRadius = "8px";
          row.appendChild(thumb);
        }
        if (s.fullName || s.subtitle) row.appendChild(sdk.el("div", "muted", s.fullName || s.subtitle));
        if (canMod) {
          const form = sdk.el("div", "inline-row");
          const statusSel = sdk.el("select", "");
          for (const st of ["OPEN", "CLOSED", "EMPTY"]) {
            const opt = sdk.el("option", "", st); opt.value = st;
            if (st === s.status) opt.selected = true;
            statusSel.appendChild(opt);
          }
          const photoIn = sdk.el("input", "");
          photoIn.placeholder = "coverPhotoId";
          photoIn.value = s.coverPhotoId || "";
          const save = sdk.el("button", "btn btn-secondary btn-sm", "保存档口");
          save.type = "button";
          save.addEventListener("click", async () => {
            try {
              const payload = Object.assign({}, s, { status: statusSel.value, coverPhotoId: photoIn.value.trim() });
              await sdk.api("/stalls/" + encodeURIComponent(s.id), {
                method: "PUT",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(payload),
              });
              sdk.toast("档口已更新");
              await loadCatalog();
            } catch (err) {
              sdk.toast(err.message, true);
            }
          });
          form.appendChild(statusSel); form.appendChild(photoIn); form.appendChild(save);
          row.appendChild(form);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadUsers() {
      sdk.clearEl(content);
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h2", "", "用户状态治理（零明文邮箱）"));
      const data = await sdk.api("/users");
      const items = data.items || [];
      if (items.length === 0) card.appendChild(sdk.el("div", "muted", "暂无注册用户。"));
      for (const u of items) {
        const row = sdk.el("div", "item-card");
        const head = sdk.el("div", "row-between");
        head.appendChild(sdk.el("strong", "", u.nickname + " (" + u.id.slice(0, 8) + ")"));
        head.appendChild(sdk.el("span", "badge", u.status));
        row.appendChild(head);
        row.appendChild(sdk.el("div", "muted", "注册：" + sdk.fmtTime(u.createdAt) + (u.muteUntil ? " · 禁言至 " + sdk.fmtTime(u.muteUntil) : "")));
        if (canMod) {
          const acts = sdk.el("div", "inline-row");
          const setStatus = async (status, muteHours) => {
            try {
              await sdk.api("/users/" + encodeURIComponent(u.id) + "/status", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ status, muteHours: muteHours || 0 }),
              });
              sdk.toast("用户状态已更新");
              await loadUsers();
            } catch (err) {
              sdk.toast(err.message, true);
            }
          };
          const b1 = sdk.el("button", "btn btn-secondary btn-sm", "恢复正常"); b1.type = "button"; b1.addEventListener("click", () => setStatus("ACTIVE", 0));
          const b2 = sdk.el("button", "btn btn-secondary btn-sm", "禁言 24h"); b2.type = "button"; b2.addEventListener("click", () => setStatus("MUTED", 24));
          const b3 = sdk.el("button", "btn btn-danger btn-sm", "封禁"); b3.type = "button"; b3.addEventListener("click", async () => { if (await sdk.confirm("确认封禁该用户？")) await setStatus("BANNED", 0); });
          acts.appendChild(b1); acts.appendChild(b2); acts.appendChild(b3);
          row.appendChild(acts);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadWords() {
      sdk.clearEl(content);
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h2", "", "敏感词表（实时热生效）"));
      if (canMod) {
        const form = sdk.el("form", "inline-row");
        const wordIn = sdk.el("input", ""); wordIn.placeholder = "输入词条"; wordIn.required = true;
        const sevSel = sdk.el("select", "");
        const o1 = sdk.el("option", "", "直接拦截"); o1.value = "BLOCK";
        const o2 = sdk.el("option", "", "转人工待审"); o2.value = "REVIEW";
        sevSel.appendChild(o1); sevSel.appendChild(o2);
        const noteIn = sdk.el("input", ""); noteIn.placeholder = "备注（选填）";
        const addBtn = sdk.el("button", "btn btn-primary btn-sm", "添加"); addBtn.type = "submit";
        form.appendChild(wordIn); form.appendChild(sevSel); form.appendChild(noteIn); form.appendChild(addBtn);
        form.addEventListener("submit", async (e) => {
          e.preventDefault();
          try {
            await sdk.api("/blocked-words", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ word: wordIn.value, severity: sevSel.value, note: noteIn.value }),
            });
            wordIn.value = ""; noteIn.value = "";
            sdk.toast("已添加");
            await loadWords();
          } catch (err) {
            sdk.toast(err.message, true);
          }
        });
        card.appendChild(form);
      }
      const data = await sdk.api("/blocked-words");
      for (const w of (data.items || [])) {
        const row = sdk.el("div", "audit-row");
        row.appendChild(sdk.el("strong", "", w.word));
        row.appendChild(sdk.el("span", "badge", w.severity));
        if (w.note) row.appendChild(sdk.el("span", "muted", w.note));
        if (canMod) {
          const del = sdk.el("button", "btn btn-secondary btn-sm", "删除"); del.type = "button";
          del.addEventListener("click", async () => {
            try { await sdk.api("/blocked-words/" + encodeURIComponent(w.id), { method: "DELETE" }); sdk.toast("已删除"); await loadWords(); }
            catch (err) { sdk.toast(err.message, true); }
          });
          row.appendChild(del);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadBans() {
      sdk.clearEl(content);
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h2", "", "有效来源封禁（HMAC 摘要）"));
      const data = await sdk.api("/bans");
      const items = data.items || [];
      if (items.length === 0) card.appendChild(sdk.el("div", "muted", "暂无有效封禁。"));
      for (const b of items) {
        const row = sdk.el("div", "audit-row");
        row.appendChild(sdk.el("span", "badge", b.scope));
        row.appendChild(sdk.el("strong", "", b.targetHash.slice(0, 12)));
        row.appendChild(sdk.el("span", "muted", "到期：" + sdk.fmtTime(b.expiresAt)));
        if (b.reason) row.appendChild(sdk.el("span", "", b.reason));
        if (canMod) {
          const del = sdk.el("button", "btn btn-secondary btn-sm", "解封"); del.type = "button";
          del.addEventListener("click", async () => {
            try { await sdk.api("/bans/" + encodeURIComponent(b.targetHash), { method: "DELETE" }); sdk.toast("已解封"); await loadBans(); }
            catch (err) { sdk.toast(err.message, true); }
          });
          row.appendChild(del);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadSettings() {
      sdk.clearEl(content);
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h2", "", "运行参数"));
      const st = await sdk.api("/settings");
      currentSettings = st;
      const form = sdk.el("form", "form-grid");
      const mkNum = (label, val, min, max) => {
        const lbl = sdk.el("label", "", label);
        const inp = sdk.el("input", "");
        inp.type = "number"; inp.min = String(min); inp.max = String(max); inp.value = String(val); inp.disabled = !canAdmin;
        lbl.appendChild(inp);
        form.appendChild(lbl);
        return inp;
      };
      const powIn = mkNum("PoW 难度（8–26）", st.powDifficulty, 8, 26);
      const smtpIn = mkNum("SMTP 日发信硬上限", st.smtpDailyCap, 0, 100000);
      const foldIn = mkNum("举报折叠阈值", st.reportFoldThreshold, 1, 20);
      const dailyIn = mkNum("审图日配额", st.imageModDailyCap, 0, 100000);
      const monthIn = mkNum("审图月配额", st.imageModMonthlyCap, 0, 1000000);
      if (canAdmin) {
        const save = sdk.el("button", "btn btn-primary", "保存参数"); save.type = "submit";
        form.appendChild(save);
        form.addEventListener("submit", async (e) => {
          e.preventDefault();
          try {
            const next = Object.assign({}, currentSettings, {
              powDifficulty: Number(powIn.value),
              smtpDailyCap: Number(smtpIn.value),
              reportFoldThreshold: Number(foldIn.value),
              imageModDailyCap: Number(dailyIn.value),
              imageModMonthlyCap: Number(monthIn.value),
            });
            await sdk.api("/settings", {
              method: "PUT",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify(next),
            });
            sdk.toast("参数已保存");
            await loadOverview();
          } catch (err) {
            sdk.toast(err.message, true);
          }
        });
      }
      card.appendChild(form);
      card.appendChild(sdk.el("h3", "", "最近操作审计"));
      const logs = await sdk.api("/audit-logs");
      for (const l of (logs.items || [])) {
        const row = sdk.el("div", "audit-row");
        row.appendChild(sdk.el("span", "muted", sdk.fmtTime(l.createdAt)));
        row.appendChild(sdk.el("span", "badge", l.action));
        row.appendChild(sdk.el("span", "", (l.targetType || "") + ":" + (l.targetId || "")));
        row.appendChild(sdk.el("span", "muted", l.result || ""));
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadTab() {
      try {
        if (currentTab === "CATALOG") await loadCatalog();
        else if (currentTab === "USERS") await loadUsers();
        else if (currentTab === "WORDS") await loadWords();
        else if (currentTab === "BANS") await loadBans();
        else if (currentTab === "SETTINGS") await loadSettings();
        else await loadReviews(currentTab);
      } catch (err) {
        sdk.clearEl(content);
        content.appendChild(sdk.el("div", "card error", err.message));
      }
    }

    async function refreshAll() {
      await loadOverview();
      await loadTab();
    }

    await refreshAll();
  }

  function unmount() {
    root = null;
    sdk = null;
  }

  window.HubModules.register("dining", { mount, unmount });
})();
