import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import test from 'node:test';
import assert from 'node:assert/strict';
const src = readFileSync(new URL('../../feature/weizhen/src/main/assets/weizhen-course-sync.js', import.meta.url), 'utf8');
const node = (innerText, extra={}) => ({innerText, getClientRects:()=>[1], ...extra});
const root = 'https://hub.polymas.com';
const catalogPath = '/stu-hike/agent-course-hike/ai-course-center';
const resourcePath = '/stu-hike/agent-course-full/testCourse/stu/study';
function run(pathname, dom, request, origin=root) {
  const f = vm.runInNewContext(src,{
    location:{origin,pathname}, document:{body:dom.body,querySelectorAll:s=>dom[s]||[]},
    getComputedStyle:()=>({visibility:'visible'})
  });
  return JSON.parse(JSON.stringify(f(request)));
}
const term = '测试学期';
function card(title,kind,clicked=()=>{}) {
  const elements = {
    'h4':node(title,{click:clicked}),
    '.course-term':node(term),
    '.course-card-footer .type-tag-component':node(kind),
  };
  return node('', {querySelector:s=>elements[s]});
}
const results = '[role="treeitem"] > .el-tree-node__content .file-name:not(.is-folder)';
function file(key, checked, indeterminate=false) {
  return node('', {closest:()=>({
    closest:()=>({getAttribute:()=>key}),
    querySelectorAll:()=>[{checked,indeterminate}],
  })});
}
test('detects a ready catalog before reading the account\'s course details', () => {
  const request = {action:'catalogReady'};
  const visible = node('', {querySelector: () => assert.fail('Read a course before account confirmation')});
  const courseCards = {'.course-card':[visible]};
  assert.deepEqual(run(catalogPath,courseCards,request),{ready:true});
  assert.equal(run(catalogPath,{'.course-card':[node('',{getClientRects:()=>[]})]},request),null);
  assert.deepEqual(run(catalogPath,{...courseCards,body:{innerText:'请先登录'}},request),{needsLogin:true});
  assert.equal(run(catalogPath,courseCards,request,'https://example.com'),null);
});
test('groups unscanned cards by reason while retaining both supported catalog types', () => {
  const dom = {'.course-card':[
    card('AI','AI智课'), card('Graph','图谱'), card('skip','其他'), card('untyped',''), card('','图谱')
  ]};
  assert.deepEqual(run(catalogPath,dom,{action:'catalog'}),{
    total:5, missingType:1, otherType:1, missingFields:1,
    rows:[{title:'AI',term,kind:'AI智课'},{title:'Graph',term,kind:'图谱'}]
  });
  assert.equal(run(catalogPath,dom,{action:'catalog'},'https://example.com'),null);
});
test('excludes filler cards but counts real untyped cards', () => {
  const alt = node('',{getAttribute:(name)=>name==='alt'?'封面上的课程名':null});
  const noHeading = node('',{querySelector:(s)=>s==='img[alt]'?alt:undefined});
  const placeholder = node('',{querySelector:()=>undefined});
  const dom = {'.course-card':[card('正常课程','AI智课'),noHeading,placeholder]};
  const result = run(catalogPath,dom,{action:'catalog'});
  assert.equal(result.total,2);
  assert.equal(result.missingType,1);
  assert.equal(run(catalogPath,{'.course-card':[placeholder]},{action:'catalog'}),null);
});

test('opens only a course with a unique full title, term and kind',()=>{
  let clicks=0;
  const c=card('AI','AI智课',()=>clicks++);
  const req={action:'open',title:'AI',term,kind:'AI智课'};
  assert.equal(run(catalogPath,{'.course-card':[c,c]},req),false);
  assert.equal(run(catalogPath,{'.course-card':[c]},req),true);
  assert.equal(clicks,1);
});
test('compares every AI resource against the official count; no clicking',()=>{
  const dom={'main .count span':[node('共 2 个学习资源')],[results]:[file('1',true),file('2',false)]};
  assert.deepEqual(run(resourcePath,dom,{action:'resources'}),{courseId:'testCourse',total:2,pending:1});
  dom[results].pop();
  assert.equal(run(resourcePath,dom,{action:'resources'}),null);
  dom[results].push(file('1',false));
  assert.equal(run(resourcePath,dom,{action:'resources'}),null);
});

test('reads the visible course catalogue and leaves other official pages unread',()=>{
  const catalogReady={action:'catalogReady'};
  const catalog={action:'catalog'};
  const otherPage = {'.course-card':[card('AI','AI智课')]};
  assert.equal(run('/',otherPage,catalogReady),null);
  assert.equal(run('/stu-hike/stu-hike-center/studyTask',otherPage,catalog),null);
  assert.deepEqual(run(catalogPath,{body:{innerText:'登录失效'},'.course-card':[card('AI','AI智课')]},catalog),{needsLogin:true});
  assert.equal(run(catalogPath,{body:{innerText:'正在加载'}},catalog),null);
});
