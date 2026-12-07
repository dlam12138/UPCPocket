((request) => {
  const clean = value => String(value || '').trim().replace(/\s+/g, ' ');
  const shown = node => Boolean(node && node.getClientRects().length && getComputedStyle(node).visibility !== 'hidden');
  const hub = location.origin === 'https://hub.polymas.com';
  const isCatalog = hub && /^\/stu-hike\/agent-course-hike\/ai-course-center\/?$/.test(location.pathname);
  const route = hub && location.pathname.match(/^\/stu-hike\/agent-course-full\/([A-Za-z0-9_-]{1,80})\/stu\/(course-home|study)\/?$/);
  const pageLabels = () => (document.body?.innerText || '').split(/\r?\n/).map(clean);
  const showsLogin = (labels) => labels.some(label =>
    /^(登录中心|获取(?:当前)?用户信息失败|请先登录|登录失效)$/.test(label));
  const supported = kind => kind === 'AI智课' || kind === '图谱';
  const catalog = () => [...document.querySelectorAll('.course-card')].filter(shown).map(card => {
    const name = card.querySelector('h4');
    return {
      card, name, title: clean(name?.innerText),
      term: clean(card.querySelector('.course-term')?.innerText),
      kind: clean(card.querySelector('.course-card-footer .type-tag-component')?.innerText)
    };
  });
  switch (request.action) {
    case 'catalogReady': {
      if (!isCatalog) return null;
      if (showsLogin(pageLabels())) return {needsLogin: true};
      return [...document.querySelectorAll('.course-card')].some(shown) ? {ready: true} : null;
    }
    case 'catalog': {
      if (!isCatalog) return null;
      if (showsLogin(pageLabels())) return {needsLogin: true};
      const cards = catalog();
      if (!cards.length) return null;
      const rows = [];
      let emptyCards = 0;
      let missingType = 0;
      let otherType = 0;
      let missingFields = 0;
      for (const {card,title,term,kind} of cards) {
        if (!kind) {
          const cover = card.querySelector('img[alt]');
          const label = title || clean(cover?.getAttribute('alt')) || clean(card.getAttribute?.('aria-label'));
          const hasText = Boolean(clean(card.innerText));
          // Layout filler can share the course-card class without containing a course.
          if (!label && !term && !hasText) {
            emptyCards++;
            continue;
          }
          missingType++;
        }
        else if (!supported(kind)) otherType++;
        else if (!title || !term) missingFields++;
        else rows.push({title,term,kind});
      }
      const total = cards.length - emptyCards;
      if (!total || (!rows.length && (missingType || missingFields))) return null;
      return {total, rows, missingType, otherType, missingFields};
    }
    case 'open': {
      if (!isCatalog) return false;
      const matches = catalog().filter(c => c.kind === request.kind && supported(c.kind) &&
        c.title === request.title && c.term === request.term && shown(c.name));
      if (matches.length !== 1) return false;
      matches[0].name.click();
      return true;
    }
    case 'study': {
      if (!route || route[2] !== 'course-home') return false;
      const items = [...document.querySelectorAll('p')].filter(e => shown(e) && clean(e.innerText) === '我的学习');
      if (items.length !== 1) return false;
      items[0].click();
      return true;
    }
    case 'resources': {
      if (!route || route[2] !== 'study') return null;
      const counts = [...document.querySelectorAll('main .count span')].filter(shown)
        .map(e => clean(e.innerText).match(/^共\s*(\d+)\s*个学习资源$/)).filter(Boolean);
      if (counts.length !== 1) return null;
      const total = Number(counts[0][1]);
      if (total < 1 || total > 2000) return null;
      const files = [...document.querySelectorAll('[role="treeitem"] > .el-tree-node__content .file-name:not(.is-folder)')].filter(shown);
      if (files.length !== total) return null;
      const ids = new Set();
      let pending = 0;
      for (const file of files) {
        const row = file.closest('.el-tree-node__content');
        const key = row?.closest('[role="treeitem"]')?.getAttribute('data-key');
        const boxes = row?.querySelectorAll('input[type=checkbox]');
        if (!key || ids.has(key) || !boxes || boxes.length !== 1 || boxes[0].indeterminate) return null;
        ids.add(key);
        if (!boxes[0].checked) pending++;
      }
      return {courseId: route[1], total, pending};
    }
    default: return null;
  }
})
