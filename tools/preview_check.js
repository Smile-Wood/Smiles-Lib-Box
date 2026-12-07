// InfoBar showText 校验：用 Edge headless + CDP 真跑一遍，抓帧 + 断言。
// 用法：node tools/preview_check.js
const http = require('http');
const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');

const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const FILE = path.resolve(__dirname, '..', 'doc', 'PREVIEW_INFO_BAR.html');
const OUT = path.resolve(__dirname, '..', 'doc', '_frames');
const PORT = 9351;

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
        (r.result.exceptionDetails.exception && r.result.exceptionDetails.exception.description) || '');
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

  console.log('\n=== 1. 图标常驻 + 条入场 ===');
  check('初始不可见', (await ev('InfoBar.visible')) === false);
  await ev(`InfoBar.show(3)`);
  await sleep(80);
  const midY = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(b.bottom - s.bottom);
  })()`);
  await sleep(520);
  check('3 个图标已就位', (await ev(`document.querySelectorAll('#track .icon').length`)) === 3);
  check('入场自下而上', midY > 0, `midBottomOffset=${midY}px`);
  check('入场后归位', (await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(s.bottom - b.bottom);
  })()`)) > 5);
  check('此时没有文字', (await ev(`document.querySelectorAll('#track .txt').length`)) === 0);
  await shot('s_01_icons_only');

  console.log('\n=== 2. showText 出现在指定图标「之后」 ===');
  await ev(`InfoBar.showText(1, '延迟 32ms')`);
  await sleep(420);
  const order = await ev(`[...document.querySelectorAll('#track > *')].map(e => e.className.replace('icon hl','icon').trim())`);
  const txtIdx = order.findIndex(c => c.includes('txt'));
  check('文字节点存在', txtIdx >= 0, JSON.stringify(order));
  check('位置在图标 1 之后（第 3 个孩子）', txtIdx === 2, `childIndex=${txtIdx}`);
  const txtText = await ev(`document.querySelector('#track .txt .t:not(.t-out)')?.textContent`);
  check('文字内容正确', txtText === '延迟 32ms', txtText);
  await shot('s_02_text_shown');

  console.log('\n=== 3. 后面的图标被推开 / 收回 ===');
  const posOpen = await ev(`[...document.querySelectorAll('#track .icon')].map(e => Math.round(e.getBoundingClientRect().left))`);
  await ev(`InfoBar.clearText(true)`);
  await sleep(350);
  const posClosed = await ev(`[...document.querySelectorAll('#track .icon')].map(e => Math.round(e.getBoundingClientRect().left))`);
  check('收起后第 3 个图标左移回位', posClosed[2] < posOpen[2], `open=${JSON.stringify(posOpen)} closed=${JSON.stringify(posClosed)}`);

  console.log('\n=== 4. 到时间自动复原 ===');
  await ev(`CONFIG.dwellMs = 700; InfoBar.showText(0, '自动消失')`);
  await sleep(300);
  const during = await ev(`document.querySelectorAll('#track .txt').length`);
  await sleep(1000);
  const after = await ev(`document.querySelectorAll('#track .txt').length`);
  check('停留期间文字存在', during === 1, `during=${during}`);
  check('到时间后文字移除', after === 0, `after=${after}`);
  check('复原后高亮清除', (await ev(`document.querySelectorAll('#track .icon.hl').length`)) === 0);
  await shot('s_03_auto_restore');

  console.log('\n=== 5. 同一图标再次调用 → 原地换字 ===');
  await ev(`CONFIG.dwellMs = 4000; InfoBar.showText(1, '旧内容')`);
  await sleep(420);
  await ev(`InfoBar.showText(1, '新内容')`);
  await sleep(110);
  const spans = await ev(`(() => {
    const el = document.querySelector('#track .txt');
    return [...el.querySelectorAll('.t')].map(s => ({ t: s.textContent, c: s.className }));
  })()`);
  check('同一文字槽内出现新旧两层', Array.isArray(spans) && spans.length === 2, JSON.stringify(spans));
  check('没有新增第二个文字节点', (await ev(`document.querySelectorAll('#track .txt').length`)) === 1);
  await sleep(420);
  check('换字后只剩新内容', (await ev(`document.querySelector('#track .txt .t:not(.t-out)')?.textContent`)) === '新内容');

  console.log('\n=== 6. 换到另一个图标 ===');
  await ev(`InfoBar.showText(2, '换到图标 2')`);
  await sleep(480);
  const oneOnly = await ev(`document.querySelectorAll('#track .txt').length`);
  const newOrder = await ev(`[...document.querySelectorAll('#track > *')].map(e => e.className.replace('icon hl','icon').trim())`);
  const idx2 = newOrder.findIndex(c => c.includes('txt'));
  check('始终只有一个文字节点', oneOnly === 1, `count=${oneOnly}`);
  check('新位置在图标 2 之后', idx2 === 3, `childIndex=${idx2}`);

  console.log('\n=== 7. 长文字撑宽条带 ===');
  await ev(`InfoBar.clearText(true)`);
  await sleep(320);
  const w0 = await ev(`Math.round(document.getElementById('bar').getBoundingClientRect().width)`);
  await ev(`InfoBar.showText(0, '一段比较长的说明文字，用来看宽度伸缩效果')`);
  await sleep(480);
  const w1 = await ev(`Math.round(document.getElementById('bar').getBoundingClientRect().width)`);
  check('长文字时条变宽', w1 > w0, `${w0} → ${w1}`);
  await shot('s_04_wide');
  await ev(`InfoBar.clearText(true)`);
  await sleep(420);
  const w2 = await ev(`Math.round(document.getElementById('bar').getBoundingClientRect().width)`);
  check('复原后收回最小宽度', w2 <= w0 + 1, `${w1} → ${w2} (min ${w0})`);

  console.log('\n=== 8. 越界与空态保护 ===');
  await ev(`InfoBar.showText(99, '越界')`);
  await sleep(150);
  check('越界不产生文字', (await ev(`document.querySelectorAll('#track .txt').length`)) === 0);
  await ev(`InfoBar.show(0)`);
  await sleep(250);
  await ev(`InfoBar.showText(0, '无图标时')`);
  await sleep(180);
  check('无图标时不崩且不显示文字', (await ev(`document.querySelectorAll('#track .txt').length`)) === 0);

  console.log('\n=== 9. 右锚点 + 右对齐 ===');
  await ev(`InfoBar.show(3); CONFIG.anchor='right'; CONFIG.align='right'; applyStyle();`);
  await sleep(220);
  await ev(`InfoBar.showText(2, '右对齐')`);
  await sleep(480);
  const rightInfo = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    const t = document.getElementById('track').getBoundingClientRect();
    const kids = [...document.querySelectorAll('#track > *')];
    const lastRight = Math.round(Math.max(...kids.map(e => e.getBoundingClientRect().right)));
    return { gap: Math.round(s.right - b.right), rightPad: Math.round(t.right - lastRight) };
  })()`);
  check('吸附右侧', rightInfo.gap <= 6, `rightGap=${rightInfo.gap}`);
  check('内容靠右', rightInfo.rightPad <= 10, `rightPad=${rightInfo.rightPad}px`);
  await shot('s_05_right');

  console.log('\n=== 10. delete 向下沉出 ===');
  await ev(`CONFIG.anchor='left'; CONFIG.align='left'; applyStyle(); InfoBar.delete()`);
  await sleep(360);
  const outY = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(s.bottom - b.bottom);
  })()`);
  check('delete 后沉出舞台底', outY < 0, `bottomGap=${outY}px`);
  check('visible=false', (await ev('InfoBar.visible')) === false);
  check('delete 时清掉文字', (await ev(`document.querySelectorAll('#track .txt').length`)) === 0);

  console.log('\n=== 11. 不压版本号 ===');
  await ev(`InfoBar.show(3); InfoBar.showText(0, '图标加文字')`);
  await sleep(750);
  const ov = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const v = document.querySelector('.version').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return { barGap: Math.round(s.bottom - b.bottom), verTop: Math.round(s.bottom - v.top), hit: b.bottom > v.top };
  })()`);
  check('条不压版本号', ov.hit === false, JSON.stringify(ov));
  await shot('s_06_final');

  console.log(`\n${fail === 0 ? '== 全部通过 ==' : '== 有失败项 =='}  ${pass} passed / ${fail} failed`);
  ws.close(); proc.kill(); await sleep(300);
  process.exit(fail === 0 ? 0 : 1);
})().catch(e => { console.error(e); process.exit(1); });
