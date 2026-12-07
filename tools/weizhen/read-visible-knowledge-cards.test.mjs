import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'

const src = readFileSync(new URL('../../feature/weizhen/src/main/assets/weizhen-visible-knowledge.js', import.meta.url), 'utf8')
const read = (document, location) => vm.runInNewContext(src, {document, location})
const url={origin:'https://ai-smart-course-student-pro.zhihuishu.com',pathname:'/singleCourse/knowledgeStudy/123/456'}
const module={id:'knowledgeItem-5',getClientRects:()=>[{}]}
const row=(id,text,title='模拟知识点',shown=true)=>({id,innerText:text,getClientRects:()=>shown?[{}]:[],
  closest:()=>module,querySelector:()=>({innerText:title,getClientRects:()=>[{}]})})
const doc=(cards,modules=[module])=>({querySelectorAll:s=>s.includes('knowledgeItem-')?modules:cards})
test('distinguishes learning progress from mastery and ignores completed/hidden cards',()=>{
  const out=read(doc([row('knowledgeId-2','掌握度 100% 学习进度 0%'),row('knowledgeId-3','学习进度 100%'),
    row('knowledgeId-4','学习进度 38%',undefined,false)]),url)
  assert.equal(out.visible,2)
  assert.equal(out.pending,1)
})
test('rejects other origins and routes',()=>{
  assert.equal(read(doc([]),{...url,origin:'https://example.com'}).reason,'unexpected-page')
  assert.equal(read(doc([]),{...url,pathname:'/singleCourse/another/123/456'}).reason,'unexpected-page')
})
test('loading or absent data does not become a successful empty result',()=>{
  assert.equal(read(doc([]),url).reason,'waiting-or-empty')
})
test('missing status, duplicate IDs, or contradictory progress fail closed',()=>{
  const one=row('knowledgeId-2','学习进度 1%')
  for(const rows of [[row('knowledgeId-2','掌握度 60%')],[one,one],[row('knowledgeId-2','学习进度 0% 学习进度 100%')]])
    assert.equal(read(doc(rows),url).reason,'ambiguous-card')
})
