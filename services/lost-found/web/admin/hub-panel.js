(function () {
  "use strict";

  const MODE_OPTIONS = [
    ["NORMAL", "正常（先发后审）"],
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
      ["PENDING_REVIEW", "待审"],
      ["FOLDED_BY_REPORTS", "被举报折叠"],
      ["PUBLISHED", "已发布"],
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
      const ov = await sdk.api("/overview");
      currentSettings = ov.settings;
      sdk.clearEl(statsGrid);
      const cards = [
        ["已发布", ov.publishedCount],
        ["待审", ov.pendingCount],
        ["被举报折叠", ov.foldedCount],
        ["近 1 小时新增", ov.postsLastHour + "/" + ov.settings.maxPostsPerHour],
        ["图片占用", sdk.fmtBytes(ov.diskUsedBytes) + " / " + sdk.fmtBytes(ov.settings.diskQuotaBytes)],
        ["审图后端/日用", ov.moderationBackend + " (" + ov.dailyModUsed + "/" + ov.settings.imageModDailyCap + ")"],
      ];
      for (const [k, v] of cards) {
        const box = sdk.el("div", "metric-box");
        box.appendChild(sdk.el("div", "metric-label", k));
        box.appendChild(sdk.el("div", "metric-value", v));
        statsGrid.appendChild(box);
      }
      modeButtons.forEach((b) => b.classList.toggle("active", b.dataset.mode === ov.settings.serviceMode));
    }

    async function loadPosts(status) {
      sdk.clearEl(content);
      content.appendChild(sdk.el("div", "muted", "加载中…"));
      const data = await sdk.api("/posts?status=" + encodeURIComponent(status) + "&limit=30");
      sdk.clearEl(content);
      const items = data.items || [];
      if (items.length === 0) {
        content.appendChild(sdk.el("div", "card muted", "当前队列暂无记录。"));
        return;
      }
      for (const item of items) {
        const card = sdk.el("article", "item-card");
        const meta = sdk.el("div", "inline-row");
        meta.appendChild(sdk.el("span", "badge", item.type === "FOUND" ? "招领" : "寻物"));
        meta.appendChild(sdk.el("span", "badge", item.campus === "GUZHENKOU" ? "古镇口" : "唐岛湾"));
        meta.appendChild(sdk.el("span", "badge", item.category));
        if (item.moderationReason) meta.appendChild(sdk.el("span", "badge badge-warn", item.moderationReason));
        if (item.reportCount > 0) meta.appendChild(sdk.el("span", "badge badge-danger", "举报 " + item.reportCount));
        meta.appendChild(sdk.el("span", "muted", "来源 " + item.ipHashPrefix + " · " + sdk.fmtTime(item.createdAt)));
        card.appendChild(meta);
        card.appendChild(sdk.el("h3", "", item.title));
        if (item.description) card.appendChild(sdk.el("p", "", item.description));
        if (item.location) card.appendChild(sdk.el("p", "muted", "地点：" + item.location));
        if (item.contact) card.appendChild(sdk.el("p", "muted", "联系：" + item.contact));
        if (item.images && item.images.length > 0) {
          const row = sdk.el("div", "thumb-row");
          for (const img of item.images) {
            const elImg = document.createElement("img");
            elImg.src = sdk.imageUrl("/images/" + encodeURIComponent(img.id) + "?size=thumb");
            elImg.alt = "帖子图片";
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
              if (action === "REMOVE" && !(await sdk.confirm("确认下架并立即删除关联图片？"))) return;
              try {
                await sdk.api("/posts/" + encodeURIComponent(item.id) + "/action", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ action }),
                });
                sdk.toast("操作成功");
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
          const banBtn = sdk.el("button", "btn btn-secondary btn-sm", "封禁来源 24h");
          banBtn.type = "button";
          banBtn.addEventListener("click", async () => {
            if (!(await sdk.confirm("封禁该发帖来源 IP 摘要 24 小时？"))) return;
            try {
              await sdk.api("/bans", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ postId: item.id, scope: "IP", durationHours: 24, reason: "管理台封禁" }),
              });
              sdk.toast("已添加封禁");
            } catch (err) {
              sdk.toast(err.message, true);
            }
          });
          acts.appendChild(banBtn);
          card.appendChild(acts);
        }
        content.appendChild(card);
      }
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
            sdk.toast("词条已添加");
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
        row.appendChild(sdk.el("strong", "", w.wordNormalized));
        row.appendChild(sdk.el("span", "badge", w.severity));
        if (w.note) row.appendChild(sdk.el("span", "muted", w.note));
        if (canMod) {
          const del = sdk.el("button", "btn btn-secondary btn-sm", "删除");
          del.type = "button";
          del.addEventListener("click", async () => {
            try {
              await sdk.api("/blocked-words/" + encodeURIComponent(w.id), { method: "DELETE" });
              sdk.toast("已删除");
              await loadWords();
            } catch (err) {
              sdk.toast(err.message, true);
            }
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
          const del = sdk.el("button", "btn btn-secondary btn-sm", "解封");
          del.type = "button";
          del.addEventListener("click", async () => {
            try {
              await sdk.api("/bans/" + encodeURIComponent(b.targetHash), { method: "DELETE" });
              sdk.toast("已解封");
              await loadBans();
            } catch (err) {
              sdk.toast(err.message, true);
            }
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
      const foldIn = mkNum("举报折叠阈值", st.reportFoldThreshold, 1, 20);
      const hourIn = mkNum("每小时新增上限", st.maxPostsPerHour, 1, 1000);
      const dailyIn = mkNum("审图日配额", st.imageModDailyCap, 0, 100000);
      const monthIn = mkNum("审图月配额", st.imageModMonthlyCap, 0, 1000000);
      if (canAdmin) {
        const save = sdk.el("button", "btn btn-primary", "保存参数");
        save.type = "submit";
        form.appendChild(save);
        form.addEventListener("submit", async (e) => {
          e.preventDefault();
          try {
            const next = Object.assign({}, currentSettings, {
              powDifficulty: Number(powIn.value),
              reportFoldThreshold: Number(foldIn.value),
              maxPostsPerHour: Number(hourIn.value),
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
      const logs = await sdk.api("/audit-logs?limit=50");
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
        if (currentTab === "WORDS") await loadWords();
        else if (currentTab === "BANS") await loadBans();
        else if (currentTab === "SETTINGS") await loadSettings();
        else await loadPosts(currentTab);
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

  window.HubModules.register("lost-found", { mount, unmount });
})();
