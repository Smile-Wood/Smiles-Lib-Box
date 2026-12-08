// InfoBar v3 校验：Edge headless + CDP 真跑一遍，抓帧 + 断言。
// 覆盖：固定宽度 / 无横向平移 / 上下刷新 / 新 change 语义 / showText / 溢出计数 / HUD 宽度约束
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
  await sleep(1400);

  /* 行内容快照：图标资源序列 + 文字 + 溢出计数 + 宽度 */
  const row = () => ev(`(() => {
    const t = document.getElementById('track');
    const icons = [...t.querySelectorAll('.icon')].map(e => e.dataset.res);
    const txtEl = t.querySelector('.txt');
    const chip = t.querySelector('.chip');
    const b = document.getElementById('bar').getBoundingClientRect();
    return {
      icons,
      text: txtEl ? (txtEl.querySelector('.t:not(.t-out)') || {}).textContent : null,
      textW: txtEl ? Math.round(txtEl.getBoundingClientRect().width) : 0,
      chip: chip ? chip.textContent : null,
      hidden: InfoBar.chipHidden || 0,
      barW: Math.round(b.width),
      overflow: Math.round(t.scrollWidth - t.clientWidth)
    };
  })()`);

  console.log('\n=== 1. 宽度锁死 ===');
  await ev(`CONFIG.width = 240; InfoBar.show(['⭐','🔥','💎','🍎'])`);
  await sleep(420);
  const r1 = await row();
  check('宽度等于配置值 240', r1.barW === 240, `barW=${r1.barW}`);

  await ev(`CONFIG.width = 380; applyStyle()`);
  await sleep(260);
  check('改宽度立刻生效', (await row()).barW === 380);

  await ev(`CONFIG.width = 240; applyStyle()`);
  await sleep(260);
  const widthStable = await ev(`(() => {
    InfoBar.show(20);
    InfoBar.showText(0, '一段很长很长很长很长很长很长很长的文字');
    return Math.round(document.getElementById('bar').getBoundingClientRect().width);
  })()`);
  check('内容再多也不撑宽', widthStable === 240, `barW=${widthStable}`);
  await shot('s_01_fixed_width');

  console.log('\n=== 2. 锚点头 + 异向保留 1~3 个 + 溢出计数 ===');
  await ev(`CONFIG.width = 240; CONFIG.keepMax = 3;
            InfoBar.show(['⭐','1','2','3','4','5']); InfoBar.clearText(true)`);
  await sleep(420);
  await ev(`InfoBar.showText(0, '123')`);
  await sleep(520);
  const r2 = await row();
  const keep2 = r2.icons.length - 1;
  check('第一位是锚点图标', r2.icons[0] === '⭐', JSON.stringify(r2.icons));
  check('锚点后紧跟文字', r2.text === '123', r2.text);
  check('出现溢出计数', !!r2.chip, r2.chip);
  check('计数 = 总数 − 1(锚点) − k', r2.chip === '…+' + (6 - 1 - keep2),
    `chip=${r2.chip} keep=${keep2}`);
  check('保留图标数 1..3', keep2 >= 1 && keep2 <= 3, `keep=${keep2}`);
  await shot('s_02_anchor_head');

  console.log('\n=== 3. 锚点不在首位 → 左侧全折进计数 ===');
  await ev(`InfoBar.clearText(true); InfoBar.showText(3, 'X')`);
  await sleep(520);
  const r3 = await row();
  const keep3 = r3.icons.length - 1;
  check('锚点图标成为行首', r3.icons[0] === '3', JSON.stringify(r3.icons));
  check('文字紧跟锚点', r3.text === 'X', r3.text);

  // 关键：计数只有一个，且恒定贴右端（不在左端另起一个）
  const sides = await ev(`(() => {
    const t = document.getElementById('track');
    const kids = [...t.children];
    const chips = [...t.querySelectorAll('.chip')];
    return {
      chipCount: chips.length,
      chipText: chips[0] ? chips[0].textContent : null,
      chipIsLast: chips.length ? kids[kids.length - 1] === chips[0] : null,
      firstIsChip: chips.length ? kids[0] === chips[0] : null,
      icons: [...t.querySelectorAll('.icon')].map(e => e.dataset.res)
    };
  })()`);
  check('只有一个溢出计数', sides.chipCount === 1, JSON.stringify(sides));
  check('计数贴右端', sides.chipIsLast === true, JSON.stringify(sides));
  check('左端不出现计数', sides.firstIsChip === false, JSON.stringify(sides));
  check('计数 = 总数 − 锚点 − 可见尾部',
    sides.chipText === '…+' + (6 - 1 - (sides.icons.length - 1)),
    `chip=${sides.chipText} shown=${sides.icons.length}`);
  await shot('s_03_anchor_middle');

  console.log('\n=== 4. 取消横向平移动画，改纵向刷新 ===');
  await ev(`InfoBar.clearText(true); InfoBar.show(['⭐','🔥','💎','🍎'])`);
  await sleep(420);
  const anim = await ev(`(() => {
    const cs = getComputedStyle(document.querySelector('#track .icon'));
    // 关键是没有「位置类」过渡：transition-property 无关紧要，时长/位移才是重点
    return {
      dur: cs.transitionDuration,
      trans: cs.transitionProperty,
      hasTransformTrans: cs.transitionDuration !== '0s' && /transform/.test(cs.transitionProperty)
    };
  })()`);
  check('静态图标不做位置过渡（不滑）',
    anim.hasTransformTrans === false, JSON.stringify(anim));

  await ev(`InfoBar.show(['🔥','💎','🍎','⚡'])`);
  await sleep(60);
  const anim2 = await ev(`(() => {
    const one = document.querySelector('#track .icon');
    return { anim: getComputedStyle(one).animationName, hasPop: one.classList.contains('pop') };
  })()`);
  check('刷新时走纵向 pop', anim2.hasPop === true && anim2.anim.indexOf('ibPop') >= 0, JSON.stringify(anim2));

  // 所有元素同时开始，不许逐个错峰
  const delays = await ev(`[...document.querySelectorAll('#track .icon.pop, #track .chip.pop')]
    .map(e => getComputedStyle(e).animationDelay)`);
  check('所有元素同时入场（无错峰延迟）',
    Array.isArray(delays) && delays.length > 0 && delays.every(d => d === '0s'),
    JSON.stringify(delays));

  const popAnim = await ev(`(() => {
    for (const sheet of document.styleSheets) {
      for (const rule of sheet.cssRules) {
        if (rule.type === CSSRule.KEYFRAMES_RULE && rule.name === 'ibPop') {
          return [...rule.cssRules].map(r => r.style.transform || '').join(' | ');
        }
      }
    }
    return null;
  })()`);
  check('pop 只动 Y/缩放（无 X 位移）',
    !!popAnim && popAnim.indexOf('translateX') < 0 && !/translate\(/.test(popAnim), popAnim);
  await shot('s_04_vertical_pop');

  console.log('\n=== 5. change(old,new) 纯换图标：无动画 + 顶到最前 ===');
  await ev(`InfoBar.show(['⭐','🔥','💎','🍎']); InfoBar.clearText(true)`);
  await sleep(460);
  const before = (await row()).icons;
  await ev(`InfoBar.change('💎','⚡')`);
  await sleep(60);
  const r5 = await row();
  const noPop = await ev(`document.querySelectorAll('#track .icon.pop').length`);
  check('新资源顶到最前', r5.icons[0] === '⚡', `${JSON.stringify(before)} → ${JSON.stringify(r5.icons)}`);
  check('旧资源已移除', r5.icons.indexOf('💎') < 0, JSON.stringify(r5.icons));
  check('纯换图标不重播动画', noPop === 0, `popCount=${noPop}`);
  check('列表长度不变', r5.icons.length === 4, `len=${r5.icons.length}`);
  await shot('s_05_change_plain');

  console.log('\n=== 6. change(old,new,text) 换图标 + 挂文字：有动画 ===');
  await ev(`InfoBar.show(['⭐','🔥','💎','🍎']); InfoBar.clearText(true)`);
  await sleep(460);
  await ev(`InfoBar.change('🍎','⚡','123')`);
  await sleep(120);
  const r6 = await row();
  const r6pop = await ev(`document.querySelectorAll('#track .icon.pop').length`);
  check('换成的新资源在首位', r6.icons[0] === '⚡', JSON.stringify(r6.icons));
  check('文字已挂上', r6.text === '123', r6.text);
  check('有纵向 pop 动画', r6pop > 0, `popCount=${r6pop}`);
  await shot('s_06_change_text');

  console.log('\n=== 7. 旧图标本就在首位 + 带文字 → 图标不重播 ===');
  await ev(`InfoBar.show(['⭐','🔥','💎','🍎']); InfoBar.clearText(true)`);
  await sleep(460);
  await ev(`InfoBar.change('⭐','💎','12345')`);
  await sleep(140);
  const r7 = await row();
  const r7pop = await ev(`document.querySelectorAll('#track .icon.pop').length`);
  check('新资源在首位', r7.icons[0] === '💎', JSON.stringify(r7.icons));
  check('文字 12345 已显示', r7.text === '12345', r7.text);
  check('图标本身不重播动画', r7pop === 0, `popCount=${r7pop}`);
  await shot('s_07_change_first_noanim');

  console.log('\n=== 8. 同一锚点 showText → 原地换字 ===');
  await ev(`InfoBar.show(4); InfoBar.clearText(true)`);
  await sleep(460);
  await ev(`CONFIG.dwellMs = 4000; InfoBar.showText(0, '旧内容')`);
  await sleep(460);
  await ev(`InfoBar.showText(0, '新内容')`);
  await sleep(120);
  const swap = await ev(`(() => {
    const el = document.querySelector('#track .txt');
    return [...el.querySelectorAll('.t')].map(s => ({ t: s.textContent, c: s.className }));
  })()`);
  check('同一文字槽内新旧两层', Array.isArray(swap) && swap.length === 2, JSON.stringify(swap));
  await sleep(460);
  check('换字后只剩新内容', (await row()).text === '新内容');
  check('始终只有一个文字节点', (await ev(`document.querySelectorAll('#track .txt').length`)) === 1);

  console.log('\n=== 9. 到时间自动复原 ===');
  await ev(`CONFIG.dwellMs = 700; InfoBar.showText(0, '自动消失')`);
  await sleep(300);
  const during = await ev(`document.querySelectorAll('#track .txt').length`);
  await sleep(1100);
  const after = await ev(`document.querySelectorAll('#track .txt').length`);
  check('停留期间有文字', during === 1, `during=${during}`);
  check('到时间后文字移除', after === 0, `after=${after}`);
  await shot('s_08_auto_restore');

  console.log('\n=== 10. 大量图标：计数随宽度收缩 ===');
  await ev(`CONFIG.width = 240; CONFIG.keepMax = 3; InfoBar.clearText(true); InfoBar.show(30)`);
  await sleep(520);
  const many1 = await row();
  check('30 个图标出现计数', !!many1.chip, many1.chip);
  check('不溢出（靠折叠而非裁剪）', many1.overflow <= 0, `overflow=${many1.overflow}`);

  await ev(`CONFIG.width = 340; applyStyle()`);
  await sleep(460);
  const many2 = await row();
  check('加宽后露出更多图标', many2.icons.length > many1.icons.length,
    `${many1.icons.length} → ${many2.icons.length}`);
  check('加宽后计数变小', many2.hidden < many1.hidden, `${many1.hidden} → ${many2.hidden}`);
  await shot('s_09_many_wide');

  console.log('\n=== 11. 右锚点镜像 ===');
  await ev(`CONFIG.width = 260; CONFIG.anchor = 'right'; applyStyle();
            InfoBar.clearText(true); InfoBar.show(20)`);
  await sleep(520);
  const rightInfo = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    const kids = [...document.getElementById('track').children];
    const last = kids[kids.length - 1];
    return {
      gap: Math.round(s.right - b.right),
      chipIsLast: last ? last.classList.contains('chip') : null,
      firstRes: kids[0] ? kids[0].dataset.res : null
    };
  })()`);
  check('吸附右侧', rightInfo.gap <= 6, `rightGap=${rightInfo.gap}`);
  check('镜像后计数在视觉最左（DOM 尾部）', rightInfo.chipIsLast === true, JSON.stringify(rightInfo));
  await shot('s_10_right_mirror');

  console.log('\n=== 12. HUD 宽度约束 ===');
  await ev(`CONFIG.anchor = 'left'; CONFIG.width = 240; CONFIG.reserve = 0; applyStyle()`);
  await sleep(320);
  const hud1 = await ev(`(() => {
    const s = document.getElementById('stage').getBoundingClientRect();
    const h = document.getElementById('hotbar').getBoundingClientRect();
    return { room: Math.round(h.left - s.left), ok: InfoBar.syncGuide() };
  })()`);
  check('测得边缘→HUD 距离', hud1.room > 0, `room=${hud1.room}px`);
  check('240 宽度在预算内', hud1.ok === true, JSON.stringify(hud1));

  await ev(`CONFIG.width = 420; applyStyle()`);
  await sleep(320);
  const hud2 = await ev(`(() => ({
    room: InfoBar.hudRoom(),
    ok: InfoBar.syncGuide(),
    warn: document.getElementById('warn').classList.contains('on')
  }))()`);
  check('超宽时预算校验失败', hud2.ok === false,
    `width=420 room=${hud2.room} ok=${hud2.ok}`);
  check('超宽时给出告警', hud2.warn === true);
  await shot('s_11_hud_over');

  await ev(`CONFIG.reserve = 40; CONFIG.width = 240; applyStyle()`);
  await sleep(320);
  const hud3 = await ev(`(() => ({ room: InfoBar.hudRoom(), ok: InfoBar.syncGuide() }))()`);
  check('额外预留会吃掉可用空间', hud3.room < hud1.room, `${hud1.room} → ${hud3.room}`);
  await ev(`CONFIG.reserve = 0; CONFIG.width = 240; applyStyle()`);

  console.log('\n=== 13. 空态与越界保护 ===');
  await ev(`InfoBar.show(0)`);
  await sleep(220);
  check('空列表不崩', (await ev(`InfoBar.items.length`)) === 0);
  await ev(`InfoBar.showText(0, '无图标')`);
  await sleep(160);
  check('无图标时 showText 不产生文字', (await ev(`document.querySelectorAll('#track .txt').length`)) === 0);
  await ev(`InfoBar.show(2); InfoBar.change('不存在','X')`);
  await sleep(160);
  check('change 找不到资源时不动列表', (await ev(`InfoBar.items.length`)) === 2);

  console.log('\n=== 14. 入场 / 退场 ===');
  await ev(`InfoBar.delete()`);
  await sleep(380);
  const outY = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    return Math.round(s.bottom - b.bottom);
  })()`);
  check('delete 后沉出舞台', outY < 0, `bottomGap=${outY}px`);
  check('visible=false', (await ev('InfoBar.visible')) === false);
  check('delete 时清掉文字', (await ev(`document.querySelectorAll('#track .txt').length`)) === 0);

  await ev(`CONFIG.dwellMs = 3000; InfoBar.show(4); InfoBar.showText(0,'回来了')`);
  await sleep(760);
  const back = await ev(`(() => {
    const b = document.getElementById('bar').getBoundingClientRect();
    const s = document.getElementById('stage').getBoundingClientRect();
    const v = document.querySelector('.version').getBoundingClientRect();
    const hb = document.getElementById('hotbar').getBoundingClientRect();
    return { gap: Math.round(s.bottom - b.bottom),
             overlapsVersion: b.bottom > v.top,
             overlapsHotbar: b.bottom > hb.top && b.right > hb.left && b.left < hb.right };
  })()`);
  check('重新入场归位', back.gap > 5, `bottomGap=${back.gap}`);
  check('不压版本号', back.overlapsVersion === false, JSON.stringify(back));
  check('不压原版快捷栏', back.overlapsHotbar === false, JSON.stringify(back));
  await shot('s_12_final');

  console.log(`\n${fail === 0 ? '== 全部通过 ==' : '== 有失败项 =='}  ${pass} passed / ${fail} failed`);
  ws.close(); proc.kill(); await sleep(300);
  process.exit(fail === 0 ? 0 : 1);
})().catch(e => { console.error(e); process.exit(1); });
