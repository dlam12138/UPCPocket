(() => {
  'use strict';

  let csrfToken = '';
  let currentTab = 'PENDING_REVIEW';
  let currentSettings = null;

  const $ = (id) => document.getElementById(id);

  function showToast(msg, isError = false) {
    const el = $('globalAlert');
    el.textContent = msg;
    el.className = isError ? 'toast err' : 'toast';
    setTimeout(() => el.classList.add('hidden'), 3500);
  }

  function formatTime(unixSec) {
    if (!unixSec) return '-';
    return new Date(unixSec * 1000).toLocaleString('zh-CN', { hour12: false });
  }

  function formatBytes(bytes) {
    if (!bytes) return '0 B';
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KiB`;
    if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MiB`;
    return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GiB`;
  }

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  async function api(path, opts = {}) {
    const headers = Object.assign({}, opts.headers || {});
    if (opts.method && opts.method !== 'GET') {
      headers['Content-Type'] = 'application/json';
      if (csrfToken) headers['X-CSRF-Token'] = csrfToken;
    }
    const resp = await fetch(path, {
      credentials: 'same-origin',
      ...opts,
      headers,
    });
    const data = await resp.json().catch(() => ({}));
    if (resp.status === 401 && path !== '/admin/api/v1/login') {
      showLogin();
      throw new Error('登录状态已失效');
    }
    if (!resp.ok) {
      const msg = data?.error?.message || `请求失败 (${resp.status})`;
      throw new Error(msg);
    }
    return data;
  }

  function showLogin() {
    csrfToken = '';
    $('loginView').classList.remove('hidden');
    $('appView').classList.add('hidden');
    $('logoutBtn').classList.add('hidden');
  }

  function showApp() {
    $('loginView').classList.add('hidden');
    $('appView').classList.remove('hidden');
    $('logoutBtn').classList.remove('hidden');
  }

  async function loadOverview() {
    const ov = await api('/admin/api/v1/overview');
    currentSettings = ov.settings;
    const grid = $('statsGrid');
    grid.replaceChildren();
    const cards = [
      ['已发布', ov.publishedCount],
      ['待审', ov.pendingCount],
      ['被举报折叠', ov.foldedCount],
      ['近 1 小时新增', `${ov.postsLastHour}/${ov.settings.maxPostsPerHour}`],
      ['图片占用', `${formatBytes(ov.diskUsedBytes)} / ${formatBytes(ov.settings.diskQuotaBytes)}`],
      ['审图后端/日用', `${ov.moderationBackend} (${ov.dailyModUsed}/${ov.settings.imageModDailyCap})`],
    ];
    for (const [label, value] of cards) {
      const box = el('div', 'stat');
      box.append(el('div', 'stat-value', value), el('div', 'stat-label', label));
      grid.append(box);
    }
    for (const btn of $('modeButtons').querySelectorAll('button[data-mode]')) {
      btn.classList.toggle('active', btn.dataset.mode === ov.settings.serviceMode);
    }
  }

  async function loadPosts(status) {
    const panel = $('postsPanel');
    panel.replaceChildren(el('p', 'muted', '加载中…'));
    const data = await api(`/admin/api/v1/posts?status=${encodeURIComponent(status)}&limit=30`);
    panel.replaceChildren();
    if (!data.items || data.items.length === 0) {
      panel.append(el('div', 'card', '当前队列暂无记录。'));
      return;
    }
    for (const item of data.items) {
      const card = el('article', 'post-card');
      const meta = el('div', 'post-meta');
      meta.append(
        el('span', 'badge', item.type === 'FOUND' ? '招领' : '寻物'),
        el('span', 'badge', item.campus === 'GUZHENKOU' ? '古镇口' : '唐岛湾'),
        el('span', 'badge', item.category),
      );
      if (item.moderationReason) {
        meta.append(el('span', 'badge badge-warn', item.moderationReason));
      }
      if (item.reportCount > 0) {
        meta.append(el('span', 'badge badge-danger', `举报 ${item.reportCount}`));
      }
      meta.append(el('span', '', `来源 ${item.ipHashPrefix} · ${formatTime(item.createdAt)}`));
      card.append(meta, el('h3', 'post-title', item.title));
      if (item.description) card.append(el('p', 'post-body', item.description));
      card.append(el('div', 'muted', `地点：${item.location}  |  联系：${item.contact || '-'}  |  领取：${item.pickupLocation || '-'}`));

      if (item.images && item.images.length > 0) {
        const row = el('div', 'img-row');
        for (const img of item.images) {
          const link = document.createElement('a');
          link.href = img.fullUrl;
          link.target = '_blank';
          link.rel = 'noopener noreferrer';
          const tag = document.createElement('img');
          tag.src = img.thumbUrl;
          tag.alt = '投稿图片';
          link.append(tag);
          row.append(link);
        }
        card.append(row);
      }

      if (item.reports && item.reports.length > 0) {
        const repBox = el('div', 'muted');
        repBox.textContent = '举报明细：' + item.reports.map((r) => `${r.reasonCode}${r.detailNote ? '(' + r.detailNote + ')' : ''}`).join('、');
        card.append(repBox);
      }

      const actions = el('div', 'chip-row');
      const addAction = (label, cls, fn) => {
        const b = el('button', `btn ${cls}`, label);
        b.type = 'button';
        b.addEventListener('click', fn);
        actions.append(b);
      };

      if (status === 'PENDING_REVIEW') {
        addAction('通过', 'btn-ok', () => postAction(item.id, 'APPROVE'));
        addAction('拒绝并删图', 'btn-danger', () => postAction(item.id, 'REJECT'));
      } else if (status === 'FOLDED_BY_REPORTS') {
        addAction('核实恢复', 'btn-ok', () => postAction(item.id, 'RESTORE'));
        addAction('下架并删图', 'btn-danger', () => postAction(item.id, 'REMOVE'));
      } else {
        addAction('下架并删图', 'btn-danger', () => postAction(item.id, 'REMOVE'));
      }
      addAction('封禁来源 24h', 'btn-warn', () => banSource(item.id, 'IP', 24));
      card.append(actions);
      panel.append(card);
    }
  }

  async function postAction(id, action) {
    try {
      await api(`/admin/api/v1/posts/${encodeURIComponent(id)}/action`, {
        method: 'POST',
        body: JSON.stringify({ action, reasonCode: action }),
      });
      showToast('操作已完成');
      await refreshCurrent();
    } catch (err) {
      showToast(err.message, true);
    }
  }

  async function banSource(postId, scope, hours) {
    if (!confirm(`确定封禁该来源 ${hours} 小时？`)) return;
    try {
      await api('/admin/api/v1/bans', {
        method: 'POST',
        body: JSON.stringify({ postId, scope, durationHours: hours, reason: 'ADMIN_ACTION' }),
      });
      showToast('已添加临时封禁');
      await refreshCurrent();
    } catch (err) {
      showToast(err.message, true);
    }
  }

  async function loadWords() {
    const data = await api('/admin/api/v1/blocked-words');
    const list = $('wordsList');
    list.replaceChildren();
    if (!data.items.length) {
      list.append(el('p', 'muted', '暂无敏感词。'));
      return;
    }
    for (const w of data.items) {
      const row = el('div', 'list-item');
      row.append(el('span', '', `${w.wordNormalized}  [${w.severity}]  ${w.note || ''}`));
      const del = el('button', 'btn btn-danger', '删除');
      del.type = 'button';
      del.addEventListener('click', async () => {
        try {
          await api(`/admin/api/v1/blocked-words/${w.id}`, { method: 'DELETE' });
          showToast('已删除词条');
          await loadWords();
        } catch (err) {
          showToast(err.message, true);
        }
      });
      row.append(del);
      list.append(row);
    }
  }

  async function loadBans() {
    const data = await api('/admin/api/v1/bans');
    const list = $('bansList');
    list.replaceChildren();
    if (!data.items.length) {
      list.append(el('p', 'muted', '暂无有效封禁。'));
      return;
    }
    for (const b of data.items) {
      const row = el('div', 'list-item');
      row.append(el('span', '', `${b.targetHash.slice(0, 12)}… [${b.scope}] 至 ${formatTime(b.expiresAt)}`));
      const del = el('button', 'btn btn-ghost', '解封');
      del.type = 'button';
      del.addEventListener('click', async () => {
        try {
          await api(`/admin/api/v1/bans/${encodeURIComponent(b.targetHash)}`, { method: 'DELETE' });
          showToast('已解除封禁');
          await loadBans();
        } catch (err) {
          showToast(err.message, true);
        }
      });
      row.append(del);
      list.append(row);
    }
  }

  async function loadSettingsAndAudit() {
    const s = await api('/admin/api/v1/settings');
    currentSettings = s;
    $('cfgPow').value = s.powDifficulty;
    $('cfgFold').value = s.reportFoldThreshold;
    $('cfgMaxHour').value = s.maxPostsPerHour;
    $('cfgDailyCap').value = s.imageModDailyCap;
    $('cfgMonthlyCap').value = s.imageModMonthlyCap;

    const logs = await api('/admin/api/v1/audit-logs?limit=30');
    const list = $('auditList');
    list.replaceChildren();
    if (!logs.items.length) {
      list.append(el('p', 'muted', '暂无审计记录。'));
      return;
    }
    for (const l of logs.items) {
      list.append(el('div', 'list-item', `${formatTime(l.createdAt)}  |  ${l.action}  |  ${l.targetType}:${l.targetId}  |  ${l.result}`));
    }
  }

  async function refreshCurrent() {
    await loadOverview();
    $('postsPanel').classList.add('hidden');
    $('wordsPanel').classList.add('hidden');
    $('bansPanel').classList.add('hidden');
    $('settingsPanel').classList.add('hidden');

    if (currentTab === 'WORDS') {
      $('wordsPanel').classList.remove('hidden');
      await loadWords();
    } else if (currentTab === 'BANS') {
      $('bansPanel').classList.remove('hidden');
      await loadBans();
    } else if (currentTab === 'SETTINGS') {
      $('settingsPanel').classList.remove('hidden');
      await loadSettingsAndAudit();
    } else {
      $('postsPanel').classList.remove('hidden');
      await loadPosts(currentTab);
    }
  }

  $('loginForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const errEl = $('loginError');
    errEl.classList.add('hidden');
    try {
      const data = await api('/admin/api/v1/login', {
        method: 'POST',
        body: JSON.stringify({
          username: $('loginUser').value.trim(),
          password: $('loginPass').value,
        }),
      });
      $('loginPass').value = '';
      csrfToken = data.csrfToken;
      showApp();
      await refreshCurrent();
    } catch (err) {
      errEl.textContent = err.message;
      errEl.classList.remove('hidden');
    }
  });

  $('logoutBtn').addEventListener('click', async () => {
    try {
      await api('/admin/api/v1/logout', { method: 'POST', body: '{}' });
    } catch (_) {}
    showLogin();
  });

  $('refreshBtn').addEventListener('click', () => refreshCurrent().catch((e) => showToast(e.message, true)));

  for (const btn of $('modeButtons').querySelectorAll('button[data-mode]')) {
    btn.addEventListener('click', async () => {
      if (!currentSettings) return;
      const mode = btn.dataset.mode;
      try {
        await api('/admin/api/v1/settings', {
          method: 'PUT',
          body: JSON.stringify({ ...currentSettings, serviceMode: mode }),
        });
        showToast(`已切换至 ${mode}`);
        await refreshCurrent();
      } catch (err) {
        showToast(err.message, true);
      }
    });
  }

  for (const tab of document.querySelectorAll('.tab[data-tab]')) {
    tab.addEventListener('click', () => {
      for (const t of document.querySelectorAll('.tab[data-tab]')) t.classList.remove('active');
      tab.classList.add('active');
      currentTab = tab.dataset.tab;
      refreshCurrent().catch((e) => showToast(e.message, true));
    });
  }

  $('wordForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      await api('/admin/api/v1/blocked-words', {
        method: 'POST',
        body: JSON.stringify({
          word: $('wordInput').value,
          severity: $('wordSeverity').value,
          note: $('wordNote').value,
        }),
      });
      $('wordInput').value = '';
      $('wordNote').value = '';
      showToast('敏感词已生效');
      await loadWords();
    } catch (err) {
      showToast(err.message, true);
    }
  });

  $('settingsForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    if (!currentSettings) return;
    try {
      await api('/admin/api/v1/settings', {
        method: 'PUT',
        body: JSON.stringify({
          ...currentSettings,
          powDifficulty: Number($('cfgPow').value),
          reportFoldThreshold: Number($('cfgFold').value),
          maxPostsPerHour: Number($('cfgMaxHour').value),
          imageModDailyCap: Number($('cfgDailyCap').value),
          imageModMonthlyCap: Number($('cfgMonthlyCap').value),
        }),
      });
      showToast('参数已保存');
      await refreshCurrent();
    } catch (err) {
      showToast(err.message, true);
    }
  });

  (async () => {
    try {
      const sess = await api('/admin/api/v1/session');
      csrfToken = sess.csrfToken;
      showApp();
      await refreshCurrent();
    } catch (_) {
      showLogin();
    }
  })();
})();
