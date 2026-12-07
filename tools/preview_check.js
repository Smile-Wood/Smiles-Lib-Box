// InfoBar v2 动效校验：用 Edge headless + CDP 真跑一遍，抓帧 + 断言状态。
// 用法：node tools/preview_check.js
const http = require('http');
const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');

const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const FILE = path.resolve(__dirname, '..', 'doc', 'PREVIEW_INFO_BAR.html');
const OUT = path.resolve(__dirname, '..', 'doc', '_frames');
const PORT = 9337;

const sleep = ms => new Promise(r => setTimeout(r, ms));
const fetchJson = p => new Promise((res, rej) => {
  http.get({ host: '127.0.0.1', port: PORT, path: p }, r => {
    let d = ''; r.on('data', c => (d += c));
    r.on('end', () => { try { res(JSON.parse(d)); } catch (e) { rej(e); } });
  }).on('error', rej);
});

let pass = 0, fail = 0;
function check(name, ok, detail) {
  if (ok) { pass++; console.log(`  OK   ${name}${detail ? '  [' + detail + ']' : ''}`); }
  else { fail++; console.log(`  FAIL ${name}${detail ? '  [' + detail + ']' : ''}`); }
}

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  const proc = spawn(EDGE, [
    '--headless=new', '--disable-gpu', '--hide-scrollbars',
    `--remote-debugging-port=${PORT}`,
    '--user-data-dir=' + path.join(OUT, '_profile'),
    '--window-size=1400,1000', 'about:blank'
  ], { stdio: 'ignore' });

  let targets = null;
  for (let i = 0; i < 40; i++) {
    try { targets = await fetchJson('/json/list'); if (targets.length) break; } catch (_) {}
    await sleep(250);
  }
  if (!targets || !targets.length) { console.log('无法连接 Edge'); proc.kill(); process.exit(1); }

  const ws = new WebSocket((targets.find(t => t.type === 'page') || targets[0]).webSocketDebuggerUrl);
  let id = 0; const pending = new Map();
  ws.addEventListener('message', evt => {
    const m = JSON.parse(evt.data);
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
  });
  await new Promise(r => ws.addEventListener('open', r));

  const send = (method, params = {}) => new Promise(res => {
    const myId = ++id; pending.set(myId, res);
    ws.send(JSON.stringify({ id: myId, method, params }));
  });
  const ev = async expr => {
    const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true });
    if (r.result && r.result.exceptionDetails) {
      console.log('    JS ERR:', r.result.exceptionDetails.text,
        r.result.exceptionDetails.exception && r.result.exceptionDetails.exception.description || '');
    }
    return r.result && r.result.result ? r.result.result.value : undefined;
  };
  const shot = async name => {
    const r = await send('Page.captureScreenshot', { format: 'png' });
    if (r.result && r.result.data) fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(r.result.data, 'base64'));
  };

  await send('Page.enable');
  await send('Runtime.enable');
  await send('Page.navigate', { url: 'file:///' + FILE.replace(/\\/g, '/') });
  await sleep(1300);

  console.log('\n=== 1. 下进下出 ===');
  check('初始不可见', (await ev('InfoBar.visible')) === false);
  await ev(`InfoBar.show('第一段文字')`);
  await sleep(70);
  const midY = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(b.bottom - s.bottom);
  })()`);
  await sleep(600);
  const endY = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(s.bottom - b.bottom);
  })()`);
  check('入场中仍在舞台下方', midY > 0, `barBottom-stageBottom=${midY}px`);
  check('入场后归位到距底边处', endY > 5 && endY < 32, `bottomGap=${endY}px`);
  await shot('v2_01_enter');

  await ev(`InfoBar.delete()`);
  await sleep(320);
  const outY = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(s.bottom - b.bottom);
  })()`);
  await sleep(420);
  check('delete 向下沉出（距底变负）', outY < 0, `bottomGap=${outY}px`);
  await shot('v2_02_exit');

  console.log('\n=== 2. 文字只保留一段 ===');
  await ev(`InfoBar.reset(); CONFIG.perItemMs = 4000; InfoBar.show('文字A')`);
  await sleep(320);
  await ev(`InfoBar.insert(-1, '文字B')`);
  await sleep(320);
  await ev(`InfoBar.insert(-1, '文字C')`);
  await sleep(360);
  const textCount = await ev(`InfoBar.items.filter(i=>i.kind==='text').length`);
  const slots = await ev(`document.querySelectorAll('#track .item.text').length`);
  check('数据层仅 1 段文字', textCount === 1, `count=${textCount}`);
  check('DOM 仅 1 个文字槽', slots === 1, `slots=${slots}`);
  check('保留最新一段', (await ev(`InfoBar.items.find(i=>i.kind==='text').text`)) === '文字C');
  await shot('v2_03_single_text');

  console.log('\n=== 3. 文字纵向升降 ===');
  await ev(`InfoBar.change(0, '新旧交替')`);
  await sleep(90);
  const spans = await ev(`(() => {
    const el = document.querySelector('#track .item.text');
    return [...el.querySelectorAll('.t')].map(s => s.className);
  })()`);
  check('新旧两层同时存在', Array.isArray(spans) && spans.length === 2, JSON.stringify(spans));
  await sleep(420);
  check('动画后只剩新字', (await ev(`document.querySelectorAll('#track .item.text .t').length`)) === 1);

  console.log('\n=== 4. change 变长后后续项平移 ===');
  await ev(`InfoBar.reset(); CONFIG.perItemMs = 60; InfoBar.show({icon:0},{icon:1},'尾巴')`);
  await sleep(400);
  const before = await ev(`[...document.querySelectorAll('#track .item')].map(e => Math.round(e.getBoundingClientRect().left))`);
  await ev(`InfoBar.change(0, '这是一个明显更长的替换内容')`);
  await sleep(60);
  const during = await ev(`[...document.querySelectorAll('#track .item')].map(e => getComputedStyle(e).transform)`);
  await sleep(420);
  const after = await ev(`[...document.querySelectorAll('#track .item')].map(e => Math.round(e.getBoundingClientRect().left))`);
  const shifted = after.filter((v, i) => before[i] !== undefined && Math.abs(v - before[i]) > 1).length;
  check('有项发生横向位移', shifted >= 1, `before=${JSON.stringify(before)} after=${JSON.stringify(after)}`);
  check('位移带过渡（非瞬移）', during.some(t => t && t !== 'none'), JSON.stringify(during.slice(0, 3)));
  await shot('v2_04_change_shift');

  console.log('\n=== 5. 折叠 …+N ===');
  await ev(`InfoBar.reset(); InfoBar.setCollapse(true); CONFIG.perItemMs = 40;`);
  // 以图标为主：文字槽只有 1 个，靠图标把宽度撑爆才会触发折叠
  await ev(`InfoBar.show([{icon:0},{icon:1},{icon:2},{icon:3},{icon:4},{icon:5},{icon:0},{icon:1},'一段文字'])`);
  await sleep(40 * 9 + 900);
  const chipTxt = await ev(`(document.querySelector('#track .item.chip')||{}).textContent || ''`);
  const barW = await ev(`Math.round(document.getElementById('bar').getBoundingClientRect().width)`);
  const initW = await ev(`CONFIG.initWidth`);
  check('出现 …+N 汇总', /^…\+\d+$/.test(chipTxt), chipTxt || '(无)');
  check('折叠时宽度等于初始宽度', Math.abs(barW - initW) <= 1, `${barW} vs ${initW}`);
  check('文字仍保留', (await ev(`document.querySelectorAll('#track .item.text').length`)) === 1);
  await shot('v2_05_collapse');

  console.log('\n=== 6. 不折叠时随内容变宽 ===');
  await ev(`InfoBar.reset(); InfoBar.setCollapse(false); CONFIG.perItemMs = 60;`);
  await ev(`InfoBar.show({icon:0})`);
  await sleep(320);
  const w1 = await ev(`Math.round(document.getElementById('bar').getBoundingClientRect().width)`);
  // 加图标（不会被文字去重吃掉），并把文字变长
  // 需要超过可用宽度（初始宽度 − 色带 − 内边距 = 222px）才会变宽
  await ev(`InfoBar.insert(-1, {icon:1},{icon:2},{icon:3},{icon:4},{icon:5}, '一段相当长的补充说明文字')`);
  await sleep(600);
  const w2 = await ev(`Math.round(document.getElementById('bar').getBoundingClientRect().width)`);
  check('内容变长后条变宽', w2 > w1, `${w1} → ${w2}`);

  console.log('\n=== 7. 逐条显示 ===');
  await ev(`InfoBar.reset(); CONFIG.perItemMs = 400;`);
  await ev(`InfoBar.show({icon:0},{icon:1},{icon:2},'文字')`);
  await sleep(140);
  const n0 = await ev(`document.querySelectorAll('#track .item.icon').length`);
  await sleep(430);
  const n1 = await ev(`document.querySelectorAll('#track .item.icon').length`);
  await sleep(430);
  const n2 = await ev(`document.querySelectorAll('#track .item.icon').length`);
  check('图标逐条出现 1→2→3', n0 === 1 && n1 === 2 && n2 === 3, `${n0}→${n1}→${n2}`);
  await sleep(500);   // 等最后一条文字 reveal 完成
  const slotCount = await ev(`document.querySelectorAll('#track .item.text').length`);
  check('文字槽始终至多 1 个', slotCount <= 1, `slots=${slotCount}`);
  await shot('v2_06_progressive');

  console.log('\n=== 8. 右锚点 + 右对齐 ===');
  await ev(`InfoBar.reset(); CONFIG.perItemMs = 4000; InfoBar.init('right', 240, 'right'); InfoBar.show('右对齐文字')`);
  await sleep(700);
  const rightInfo = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    const t = document.getElementById('track').getBoundingClientRect();
    const items = [...document.querySelectorAll('#track .item')];
    const lastRight = Math.round(Math.max(...items.map(e => e.getBoundingClientRect().right)));
    return { gap: Math.round(s.right - b.right), rightPad: Math.round(t.right - lastRight) };
  })()`);
  check('吸附右侧', rightInfo.gap <= 6, `rightGap=${rightInfo.gap}`);
  check('内容靠右侧（右侧留白小）', rightInfo.rightPad <= 10, `rightPad=${rightInfo.rightPad}px`);
  await shot('v2_07_right');

  console.log('\n=== 9. 不压版本号 ===');
  await ev(`InfoBar.reset(); InfoBar.init('left', 240, 'left'); InfoBar.show({icon:0},'图标加文字')`);
  await sleep(800);
  const ov = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const v = document.querySelector('.version').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return { barGap: Math.round(s.bottom - b.bottom), verTop: Math.round(s.bottom - v.top), hit: b.bottom > v.top };
  })()`);
  check('条不压版本号', ov.hit === false, JSON.stringify(ov));
  await shot('v2_08_no_overlap');

  console.log(`\n${fail === 0 ? '== 全部通过 ==' : '== 有失败项 =='}  ${pass} passed / ${fail} failed`);
  ws.close(); proc.kill(); await sleep(300);
  process.exit(fail === 0 ? 0 : 1);
})().catch(e => { console.error(e); process.exit(1); });
