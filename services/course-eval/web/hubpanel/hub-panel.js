(function () {
  "use strict";

  const MODE_OPTIONS = [
    ["NORMAL", "正常模式"],
    ["READ_ONLY", "全站只读"],
  ];

  const ASSESSMENT_LABELS = {
    PROCESS_ONLY: "过程化考核",
    FINAL_CLOSED: "期末闭卷",
    FINAL_OPEN: "期末开卷",
    FINAL_SEMI_OPEN: "期末半开卷",
  };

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
    ovHead.appendChild(sdk.el("h2", "", "课程评价概览"));
    const refreshBtn = sdk.el("button", "btn btn-secondary btn-sm", "刷新");
    refreshBtn.type = "button";
    refreshBtn.addEventListener("click", () => refreshAll());
    ovHead.appendChild(refreshBtn);
    ovCard.appendChild(ovHead);

    const statsGrid = sdk.el("div", "hub-stats");
    ovCard.appendChild(statsGrid);

    const modeRow = sdk.el("div", "inline-row");
    modeRow.appendChild(sdk.el("span", "muted", "服务模式："));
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
      ["FOLDED_BY_REPORTS", "举报折叠"],
      ["APPROVED", "已通过"],
      ["GOVERNANCE", "治理工单"],
      ["BATCHES", "目录批次"],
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
        ["学院", data.collegeCount],
        ["教师", data.teacherCount],
        ["课程", data.courseCount],
        ["开课关系", data.offeringCount],
        ["已通过评价", data.approvedReviews],
        ["待审评价", data.pendingReviews],
        ["举报折叠", data.foldedReviews],
        ["待处理工单", data.pendingGovernance],
        ["近 1 小时新增", data.lastHourReviews],
        ["文字评论", data.settings.commentsEnabled ? "已开启" : "已关闭"],
      ];
      for (const [k, v] of items) {
        const box = sdk.el("div", "metric-box");
        box.appendChild(sdk.el("div", "metric-label", k));
        box.appendChild(sdk.el("div", "metric-value", String(v)));
        statsGrid.appendChild(box);
      }
      modeButtons.forEach((b) => {
        b.classList.toggle("active", b.dataset.mode === data.settings.serviceMode);
      });
    }

    async function loadReviews(status) {
      sdk.clearEl(content);
      const data = await sdk.api("/reviews?status=" + encodeURIComponent(status));
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h3", "", "评价列表（共 " + data.total + " 条）"));
      if (!data.items || data.items.length === 0) {
        card.appendChild(sdk.el("div", "muted", "暂无记录。"));
        content.appendChild(card);
        return;
      }
      for (const r of data.items) {
        const row = sdk.el("div", "review-item stack");
        const head = sdk.el("div", "row-between");
        head.appendChild(sdk.el("strong", "", (r.teacherName || r.teacherId) + " · " + (r.courseName || r.courseId) + " (" + r.yearTerm + ")"));
        head.appendChild(sdk.el("span", "badge", r.status));
        row.appendChild(head);
        const d = r.dimensions || {};
        row.appendChild(
          sdk.el(
            "div",
            "muted",
            "考勤 " + d.attendanceStrictness + " / 给分 " + d.gradingLeniency + " / 回报 " + d.effortMatters +
              " / 作业 " + d.workloadDifficulty + " / 亲和 " + d.approachability + " / 教学 " + d.teachingQuality
          )
        );
        if (r.assessmentMode) {
          row.appendChild(sdk.el("span", "badge", ASSESSMENT_LABELS[r.assessmentMode] || r.assessmentMode));
        }
        if (r.comment) row.appendChild(sdk.el("div", "", r.comment));
        if (r.riskReason) row.appendChild(sdk.el("div", "error", "风控提示：" + r.riskReason));
        if (canMod) {
          const acts = sdk.el("div", "inline-row");
          const mkBtn = (label, action, cls) => {
            const btn = sdk.el("button", cls || "btn btn-secondary btn-sm", label);
            btn.type = "button";
            btn.addEventListener("click", async () => {
              try {
                await sdk.api("/reviews/" + encodeURIComponent(r.id) + "/action", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ action: action, reason: "" }),
                });
                sdk.toast("操作已完成");
                await refreshAll();
              } catch (err) {
                sdk.toast(err.message, true);
              }
            });
            return btn;
          };
          if (status === "PENDING_REVIEW") {
            acts.appendChild(mkBtn("通过", "APPROVE", "btn btn-primary btn-sm"));
            acts.appendChild(mkBtn("驳回", "REJECT"));
          } else if (status === "FOLDED_BY_REPORTS") {
            acts.appendChild(mkBtn("恢复公开", "RESTORE", "btn btn-primary btn-sm"));
            acts.appendChild(mkBtn("下架", "REMOVE"));
          } else {
            acts.appendChild(mkBtn("下架", "REMOVE"));
          }
          row.appendChild(acts);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadGovernance() {
      sdk.clearEl(content);
      const data = await sdk.api("/governance?status=ALL");
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h3", "", "资料纠错与举报工单"));
      const items = data.items || [];
      if (items.length === 0) {
        card.appendChild(sdk.el("div", "muted", "暂无工单。"));
      }
      for (const g of items) {
        const row = sdk.el("div", "review-item stack");
        const head = sdk.el("div", "row-between");
        head.appendChild(sdk.el("strong", "", g.requestType + " · " + g.requesterKind));
        head.appendChild(sdk.el("span", "badge", g.status));
        row.appendChild(head);
        row.appendChild(sdk.el("div", "", g.statement));
        if (g.evidenceSummary) row.appendChild(sdk.el("div", "muted", "依据：" + g.evidenceSummary));
        if (canMod && g.status !== "completed" && g.status !== "rejected" && g.status !== "withdrawn") {
          const acts = sdk.el("div", "inline-row");
          for (const [st, lbl] of [["in_review", "处理中"], ["rejected", "驳回"], ["completed", "标记完成"]]) {
            const btn = sdk.el("button", "btn btn-secondary btn-sm", lbl);
            btn.type = "button";
            btn.addEventListener("click", async () => {
              try {
                await sdk.api("/governance/" + encodeURIComponent(g.id) + "/process", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ status: st, resolution: lbl }),
                });
                sdk.toast("工单已更新");
                await refreshAll();
              } catch (err) {
                sdk.toast(err.message, true);
              }
            });
            acts.appendChild(btn);
          }
          row.appendChild(acts);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadBatches() {
      sdk.clearEl(content);
      const data = await sdk.api("/import-batches");
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h3", "", "目录导入批次"));
      for (const b of (data.items || [])) {
        const row = sdk.el("div", "audit-row");
        row.appendChild(sdk.el("span", "muted", sdk.fmtTime(b.importedAt)));
        row.appendChild(sdk.el("span", "badge", b.dataset));
        row.appendChild(sdk.el("span", "", b.source));
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadWords() {
      sdk.clearEl(content);
      const data = await sdk.api("/blocked-words");
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h3", "", "敏感词热词表（供开启文字评论时生效）"));
      if (canMod) {
        const form = sdk.el("div", "inline-row");
        const input = sdk.el("input", "input");
        input.placeholder = "新增词条";
        const sel = sdk.el("select", "input");
        for (const [v, t] of [["BLOCK", "直拦"], ["REVIEW", "待审"]]) {
          const opt = sdk.el("option", "", t);
          opt.value = v;
          sel.appendChild(opt);
        }
        const addBtn = sdk.el("button", "btn btn-primary btn-sm", "添加");
        addBtn.type = "button";
        addBtn.addEventListener("click", async () => {
          if (!input.value.trim()) return;
          try {
            await sdk.api("/blocked-words", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ word: input.value.trim(), severity: sel.value, note: "" }),
            });
            input.value = "";
            sdk.toast("已添加");
            await loadWords();
          } catch (err) {
            sdk.toast(err.message, true);
          }
        });
        form.appendChild(input);
        form.appendChild(sel);
        form.appendChild(addBtn);
        card.appendChild(form);
      }
      for (const w of (data.items || [])) {
        const row = sdk.el("div", "row-between");
        row.appendChild(sdk.el("span", "", w.wordNormalized + " [" + w.severity + "]"));
        if (canMod) {
          const del = sdk.el("button", "btn btn-secondary btn-sm", "删除");
          del.type = "button";
          del.addEventListener("click", async () => {
            await sdk.api("/blocked-words/" + encodeURIComponent(w.id), { method: "DELETE" });
            await loadWords();
          });
          row.appendChild(del);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadBans() {
      sdk.clearEl(content);
      const data = await sdk.api("/bans");
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h3", "", "来源封禁"));
      const items = data.items || [];
      if (items.length === 0) card.appendChild(sdk.el("div", "muted", "当前无封禁项。"));
      for (const b of items) {
        const row = sdk.el("div", "row-between");
        row.appendChild(sdk.el("span", "", b.scope + " · " + b.targetHash.slice(0, 12) + "… (" + b.reason + ")"));
        if (canMod) {
          const del = sdk.el("button", "btn btn-secondary btn-sm", "解除");
          del.type = "button";
          del.addEventListener("click", async () => {
            await sdk.api("/bans/" + encodeURIComponent(b.targetHash), { method: "DELETE" });
            await loadBans();
          });
          row.appendChild(del);
        }
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadSettings() {
      sdk.clearEl(content);
      const st = await sdk.api("/settings");
      currentSettings = st;
      const card = sdk.el("div", "card stack");
      card.appendChild(sdk.el("h3", "", "运行参数（热生效）"));
      const form = sdk.el("div", "stack");

      const makeCheck = (label, key) => {
        const lbl = sdk.el("label", "inline-row");
        const cb = document.createElement("input");
        cb.type = "checkbox";
        cb.checked = !!st[key];
        cb.disabled = !canAdmin;
        lbl.appendChild(cb);
        lbl.appendChild(sdk.el("span", "", label));
        form.appendChild(lbl);
        return cb;
      };
      const makeNum = (label, key) => {
        const row = sdk.el("label", "row-between");
        row.appendChild(sdk.el("span", "", label));
        const inp = sdk.el("input", "input");
        inp.type = "number";
        inp.value = String(st[key]);
        inp.disabled = !canAdmin;
        row.appendChild(inp);
        form.appendChild(row);
        return inp;
      };

      const cbComments = makeCheck("允许提交文字评论（commentsEnabled）", "commentsEnabled");
      const cbPublicComments = makeCheck("公开显示已过审文字评论（publicCommentsVisible）", "publicCommentsVisible");
      const cbAutoScore = makeCheck("纯六维评分（无文字且无风控）免审直发（autoApproveScoreOnly）", "autoApproveScoreOnly");
      const cbPowRequired = makeCheck("写操作启用工作量证明 PoW 防刷（powRequired）", "powRequired");
      const inpPowDiff = makeNum("PoW 难度（10–24）", "powDifficulty");
      const inpNewAcctHours = makeNum("新账号强制人审小时数（0–720）", "newAccountReviewHours");
      const inpMaxLen = makeNum("评论最大字数", "commentMaxLength");
      const inpMinInd = makeNum("公开评分最少独立人数", "minIndependentReviews");
      const inpFold = makeNum("举报自动折叠阈值", "reportFoldThreshold");
      const inpCooldown = makeNum("提交冷却秒数", "reviewRateSeconds");
      const inpDaily = makeNum("每日提交上限", "reviewDailyLimit");

      if (canAdmin) {
        const save = sdk.el("button", "btn btn-primary btn-sm", "保存参数");
        save.type = "button";
        save.addEventListener("click", async () => {
          try {
            const next = Object.assign({}, currentSettings, {
              commentsEnabled: cbComments.checked,
              publicCommentsVisible: cbPublicComments.checked,
              autoApproveScoreOnly: cbAutoScore.checked,
              powRequired: cbPowRequired.checked,
              powDifficulty: parseInt(inpPowDiff.value, 10),
              newAccountReviewHours: parseInt(inpNewAcctHours.value, 10),
              commentMaxLength: parseInt(inpMaxLen.value, 10),
              minIndependentReviews: parseInt(inpMinInd.value, 10),
              reportFoldThreshold: parseInt(inpFold.value, 10),
              reviewRateSeconds: parseInt(inpCooldown.value, 10),
              reviewDailyLimit: parseInt(inpDaily.value, 10),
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
        form.appendChild(save);
      }
      card.appendChild(form);
      card.appendChild(sdk.el("h3", "", "最近操作审计（只追加）"));
      const logs = await sdk.api("/audit-logs");
      for (const l of (logs.items || [])) {
        const row = sdk.el("div", "audit-row");
        row.appendChild(sdk.el("span", "muted", sdk.fmtTime(l.createdAt)));
        row.appendChild(sdk.el("span", "badge", l.action));
        row.appendChild(sdk.el("span", "muted", l.actor));
        row.appendChild(sdk.el("span", "", (l.targetType || "") + ":" + (l.targetId || "")));
        row.appendChild(sdk.el("span", "muted", l.result || ""));
        card.appendChild(row);
      }
      content.appendChild(card);
    }

    async function loadTab() {
      try {
        if (currentTab === "GOVERNANCE") await loadGovernance();
        else if (currentTab === "BATCHES") await loadBatches();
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

  window.HubModules.register("course-eval", { mount, unmount });
})();
