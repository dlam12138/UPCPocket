(() => {
// Read-only DOM probe for the observed Zhihuishu student knowledgeStudy screen.
// Never navigates, opens a card, accesses browser storage, or makes a request.
function readVisibleKnowledgeCards(doc, location) {
  const unsupported = (reason) => ({ok:false, reason})
  if (location.origin !== 'https://ai-smart-course-student-pro.zhihuishu.com' ||
      !/^\/singleCourse\/knowledgeStudy\/\d+\/\d+\/?$/.test(location.pathname))
    return unsupported('unexpected-page')
  const visible = (e) => e && e.getClientRects().length > 0
  const visibleElements = (selector) => [...doc.querySelectorAll(selector)].filter(visible)
  const modules = visibleElements('[id^="knowledgeItem-"]')
  const cards = visibleElements('[id^="knowledgeId-"]')
  if (!modules.length || !cards.length) return unsupported('waiting-or-empty')
  const moduleIds = new Set(modules.map(e => e.id))
  const seen = new Set()
  let pending = 0
  for (const el of cards) {
    const moduleId = el.closest('[id^="knowledgeItem-"]')?.id
    const titleEl = el.querySelector('.item-top-left')
    const title = visible(titleEl) ? titleEl.innerText.trim() : ''
    // The same card also shows 掌握度; this must not be mistaken for 学习进度.
    const matches = [...el.innerText.matchAll(/学习进度\s*(\d+(?:\.\d+)?)\s*%/g)]
    const progress = matches.length === 1 ? Number(matches[0][1]) : NaN
    if (!/^knowledgeId-\d+$/.test(el.id) || !moduleIds.has(moduleId) || seen.has(el.id) ||
        !title || title.length > 500 || !Number.isFinite(progress) || progress < 0 || progress > 100)
      return unsupported('ambiguous-card')
    seen.add(el.id)
    if (progress < 100) pending++
  }
  // Page observation only: never infer full course coverage or write the cache from this alone.
  return {ok:true, visible:seen.size, pending}
}

return readVisibleKnowledgeCards(document, location);
})()
