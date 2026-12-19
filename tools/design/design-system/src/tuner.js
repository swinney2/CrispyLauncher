// Every value that shapes the look: key, label, lowest, highest, start, unit, the launcher constant it feeds, and how to get from slider to constant.
const GROUPS = [
  ['Rows', 'games', [
    ['H', 'Height', 4, 40, 14, '%', 'H', .01], ['SO', 'Softness', 0, 100, 100, '%', 'SO', .01], ['BR', 'Brightness', 5, 120, 47, '%', 'BR', .01], ['CO', 'Color', 0, 150, 68, '%', 'CO', .01],
    ['SP', 'Light on the selection', 0, 150, 66, '%', 'SP', .01], ['SW', 'Width of that light', 4, 40, 15, '%', 'ROW_SPOT_WIDTH', .01], ['SI', 'Light toward the sides', 0, 120, 56, '%', 'SI', .01],
    ['SG', 'Blending between colors', 15, 80, 37, '%', 'SG', .01], ['WA', 'Wave', 0, 100, 24, '%', 'WA', .01], ['DR', 'Drift', 0, 100, 38, '%', 'DR', .01], ['BM', 'Beam from above', 0, 80, 15, '%', 'BM', .01], ['Y', 'Position on the screen', 60, 85, 77, '%', 'ROW_Y', .01]]],
  ['Tabs and header', 'tabs', [
    ['sH', 'Height', 2, 20, 6.5, '%', 'SMALL_HEIGHT', .01], ['sBR', 'Brightness', 5, 120, 43, '%', 'SMALL_BRIGHTNESS', .01], ['sSP', 'Light on the selection', 0, 250, 80, '%', 'SMALL_SPOT', .01],
    ['sSW', 'Width of that light', 3, 30, 10, '%', 'SMALL_SPOT_WIDTH', .01], ['sSI', 'Light toward the sides', 0, 100, 14, '%', 'SMALL_SIDES', .01], ['dim', 'Row behind', 10, 100, 55, '%', 'ROW_WHEN_LEFT', .01]]],
  ['Menus', 'gamemenu', [
    ['menu', 'Behind the menu', ['Clear screen', 'Solid panel'], 0, 'MENU_PANEL'],
    ['mH', 'Height', 2, 25, 7.5, '%', 'MENU_HEIGHT', .01], ['mBR', 'Brightness', 5, 120, 50, '%', 'MENU_BRIGHTNESS', .01], ['mSP', 'Light on the selection', 0, 250, 50, '%', 'MENU_SPOT', .01],
    ['mSW', 'Width of that light', 4, 40, 13, '%', 'MENU_SPOT_WIDTH', .01], ['mSI', 'Light toward the sides', 0, 120, 25, '%', 'MENU_SIDES', .01], ['mR', 'Reach past the actions', 0, 100, 40, '%', 'MENU_REACH', .01], ['mK', 'Size of the game or app', 80, 230, 175, '%', 'MENU_ITEM_SIZE', .01]]],
  ['Details', 'details', [
    ['aH', 'Height', 3, 35, 12, '%', 'ACTION_HEIGHT', .01], ['aBR', 'Brightness', 5, 120, 45, '%', 'ACTION_BRIGHTNESS', .01], ['aSP', 'Light on the selection', 0, 250, 80, '%', 'ACTION_SPOT', .01],
    ['aSW', 'Width of that light', 4, 40, 15, '%', 'ACTION_SPOT_WIDTH', .01], ['aSI', 'Light toward the sides', 0, 120, 50, '%', 'ACTION_SIDES', .01], ['dK', 'Size of the art', 120, 240, 202, '%', 'DETAILS_ART_SIZE', .01]]],
  ['Icons', 'apps', [
    ['AU', 'Glow', 0, 150, 48, '%', 'AU', .01], ['IC', 'Brightness of side icons', 0, 100, 62, '%', 'IC', .01], ['K0', 'Selected icon', 60, 140, 100, '%', 'SCALE_CENTER', .01], ['K1', 'Next to it', 40, 130, 86, '%', 'SCALE_NEAR', .01], ['K2', 'Outer icons', 30, 120, 74, '%', 'SCALE_FAR', .01],
    ['FI', 'Filled icons', 50, 120, 74, '%', 'FILLED_ICON_SIZE', .01], ['GA', 'Spacing', 80, 130, 100, '%', 'TILE_SPACING', .01]]],
  ['Art', 'playing', [
    ['cK', 'Size', 60, 140, 100, '%', 'CARD_SIZE', .01], ['ME', 'Melt, selected', 0, 100, 22, '%', 'CARD_MELT', .01], ['MS', 'Melt, sides', 0, 100, 34, '%', 'CARD_MELT_SIDES', .01], ['RI', 'Wavy edges', 0, 150, 45, '%', 'CARD_RIPPLE', .01],
    ['BD', 'Color spilling out', 0, 150, 50, '%', 'CARD_BLEED', .01], ['RE', 'How far it spills', 5, 100, 36, '%', 'CARD_BLEED_REACH', .01], ['cI', 'Brightness of side art', 0, 100, 62, '%', 'CARD_SIDE_LIGHT', .01]]],
  ['Text', 'tabs', [
    ['tT', 'Title size', 28, 64, 42, '', 'TITLE_SIZE', .1], ['tS', 'Line under the title', 20, 100, 72, '%', 'SUBTITLE_ALPHA', .01], ['tQ', 'Words not selected', 20, 100, 60, '%', 'QUIET_ALPHA', .01], ['tB', 'Selected word size', 100, 150, 100, '%', 'FOCUS_TEXT_SCALE', .01]]],
  ['Fonts', 'details', [
    ['fT', 'Titles', 'font', 'Inter', 'TITLE_FONT'], ['fM', 'Tabs and menus', 'font', 'Inter', 'MENU_FONT'], ['fB', 'Small text and numbers', 'font', 'Inter', 'BODY_FONT']]],
  ['Motion', 'games', [
    ['ms', 'Sliding', 150, 1600, 700, ' ms', 'SLIDE_MS', 1], ['mt', 'Light moving to a new place', 150, 1600, 700, ' ms', 'LIGHT_TRAVEL_MS', 1], ['mr', 'Color trailing behind', 0, 600, 90, ' ms', 'LIGHT_TRAIL_MS', 1],
    ['mf', 'Text fading', 60, 900, 280, ' ms', 'TEXT_FADE_MS', 1], ['mw', 'Drift speed', 0, 300, 100, '%', 'DRIFT_SPEED', .01]]],
];
const isChoice = d => Array.isArray(d[2]), isFont = d => d[2] === 'font', start = d => isChoice(d) || isFont(d) ? d[3] : d[4], DEFS = GROUPS.flatMap(g => g[2]);
const START = Object.fromEntries(DEFS.map(d => [d[0], start(d)]));
const PRESETS = { 'Launcher now': {}, ribbon1: { H: 13, BR: 35, CO: 75, SP: 77, SI: 33, WA: 49, DR: 38, AU: 47, IC: 20, SG: 41.8 } };
const recall = (k, other) => { try { return JSON.parse(localStorage['oneLight.' + k]) ?? other; } catch { return other; } };
const keep = (k, v) => { try { localStorage['oneLight.' + k] = JSON.stringify(v); } catch {} };
const clean = v => Object.fromEntries(DEFS.map(d => { const n = v?.[d[0]]; if (isFont(d)) return [d[0], typeof n === 'string' ? n : d[3]]; const ok = typeof n === 'number' && isFinite(n); return [d[0], !ok ? start(d) : isChoice(d) ? (n ? 1 : 0) : Math.max(d[2], Math.min(d[3], n))]; }));
// Fonts come from Google Fonts, plus any font file opened here (kept in this browser only).
const FONTS = ['Inter', 'Cal Sans', 'Asap', 'Doppio One'], PAIRS = { Inter: ['Inter', 'Inter', 'Inter'], 'Cal Sans + Asap': ['Cal Sans', 'Asap', 'Asap'], 'Doppio One + Asap': ['Doppio One', 'Asap', 'Asap'] };
const webFonts = new Promise(done => { const l = document.createElement('link'); l.rel = 'stylesheet'; l.href = 'https://fonts.googleapis.com/css2?family=Asap:wght@400;700&family=Cal+Sans&family=Doppio+One&display=swap'; l.onload = l.onerror = done; document.head.append(l); });
const store = (mode, f) => new Promise((ok, no) => { const o = indexedDB.open('oneLight', 1); o.onupgradeneeded = () => o.result.createObjectStore('fonts'); o.onerror = () => no(o.error); o.onsuccess = () => { const q = f(o.result.transaction('fonts', mode).objectStore('fonts')); q.onsuccess = () => ok(q.result); q.onerror = () => no(q.error); }; });
async function addFont({ name, data }) {
  const base = name.replace(/\.\w+$/, ''), bold = /bold|black|heavy/i.test(base), family = base.replace(/[-_ ]*(regular|bold|medium|book)$/i, '').replace(/([a-z])([A-Z])/g, '$1 $2').replace(/[-_]+/g, ' ').trim() || base;
  document.fonts.add(await new FontFace(family, data, { weight: bold ? '700' : '400' }).load()); if (!FONTS.includes(family)) FONTS.push(family); return family;
}
function oops(title, text) { $('#oops b').textContent = title; $('#oops p').textContent = text; $('#oops').showModal(); }
async function checkFont(f) { await webFonts; const got = f === 'Inter' ? [1] : await document.fonts.load(`40px "${f}"`).catch(() => []); if (!got.length) oops(`${f} couldn't load`, FONTS.indexOf(f) > 0 && FONTS.indexOf(f) < 4 ? 'Google Fonts could not be reached.' : 'Its font file is not in this browser.'); }

let mine = clean(recall('now')), T = mine, group = 0, looks = recall('looks', {});

function buildTuner() {
  $('#sliders').replaceChildren(...GROUPS[group][2].map(d => {
    const [k, label] = d, row = document.createElement('div'); row.className = 'set'; row.dataset.key = k;
    row.innerHTML = isFont(d) ? `<label for="r_${k}">${label}</label><button class="undo" aria-label="Reset ${label}">↺</button><span></span><select id="r_${k}"></select>` : isChoice(d)
      ? `<span>${label}</span><div class="seg">${d[2].map((t, i) => `<button data-v="${i}">${t}</button>`).join('')}</div>`
      : `<label for="r_${k}">${label}</label><button class="undo" aria-label="Reset ${label}">↺</button><output></output><input id="r_${k}" type="range" min="${d[2]}" max="${d[3]}" step="${d[3] > 250 ? 10 : d[3] <= 35 ? .5 : 1}">`;
    return row;
  }));
  if (GROUPS[group][0] === 'Fonts') {
    const p = document.createElement('div'); p.className = 'pairs'; p.innerHTML = Object.keys(PAIRS).map(n => `<button data-pair="${n}">${n}</button>`).join(''); $('#sliders').prepend(p);
    const add = document.createElement('label'); add.className = 'add'; add.innerHTML = 'Add font file<input id="fontfile" type="file" accept=".ttf,.otf,.woff,.woff2" multiple>'; $('#sliders').append(add);
  }
  showValues();
}
function showValues() {
  for (const b of $('#groups').children) { const g = GROUPS[b.dataset.g]; b.setAttribute('aria-pressed', +b.dataset.g === group); b.classList.toggle('changed', g[2].some(d => mine[d[0]] !== start(d))); }
  for (const b of document.querySelectorAll('[data-pair]')) b.setAttribute('aria-pressed', PAIRS[b.dataset.pair].join() === [T.fT, T.fM, T.fB].join());
  for (const row of $('#sliders').querySelectorAll('.set')) {
    row.hidden = T.menu === 1 && ['mSI', 'mR', 'mK'].includes(row.dataset.key); // only the clear screen has these
    const d = DEFS.find(d => d[0] === row.dataset.key), v = T[d[0]]; row.classList.toggle('changed', mine[d[0]] !== start(d));
    if (isFont(d)) { const s = row.querySelector('select'); s.replaceChildren(...[...new Set([...FONTS, v])].map(f => { const o = new Option(f, f); o.style.fontFamily = `"${f}"`; return o; })); s.value = v; s.style.fontFamily = `"${v}", Inter`; }
    else if (isChoice(d)) for (const b of row.querySelectorAll('button')) b.setAttribute('aria-pressed', +b.dataset.v === v);
    else { const r = row.querySelector('input'); r.value = v; r.style.setProperty('--p', (v - d[2]) / (d[3] - d[2]) * 100 + '%'); row.querySelector('output').textContent = v + d[5]; }
  }
  $('#mine').setAttribute('aria-pressed', T === mine); $('#orig').setAttribute('aria-pressed', T !== mine);
  document.documentElement.style.setProperty('--fade', T.mf + 'ms'); document.documentElement.style.setProperty('--slide', T.ms + 'ms');
}
function change(k, v) { T = mine; mine[k] = v; keep('now', mine); showValues(); paint(); }
function load(v) { mine = clean(v); T = mine; keep('now', mine); showValues(); paint(); }
function listLooks(now = '') {
  const pick = $('#looks'); pick.replaceChildren(new Option('Looks', ''), ...Object.keys(PRESETS).map(n => new Option(n, 'p:' + n)), ...Object.keys(looks).map(n => new Option(n, 'l:' + n)));
  pick.value = now; $('#drop').hidden = !now.startsWith('l:');
}
const look = v => v.startsWith('p:') ? PRESETS[v.slice(2)] : looks[v.slice(2)];

function exportText() {
  const num = d => isFont(d) ? mine[d[0]] : isChoice(d) ? String(mine[d[0]]) : String(+(mine[d[0]] * d[7]).toFixed(4)), frag = ['H', 'SO', 'BR', 'CO', 'SP', 'SI', 'WA', 'DR', 'AU', 'BM', 'IC'];
  const f = k => num(DEFS.find(d => d[0] === k)).replace(/^0\./, '.').replace(/^(\d+)$/, '$1.');
  const changed = DEFS.filter(d => mine[d[0]] !== start(d));
  const out = ['CrispyLauncher one-light settings', changed.length ? 'Changed: ' + changed.map(d => `${GROUPS.find(g => g[2].includes(d))[0]} > ${d[1]}`).join(', ') : 'Nothing changed from the start', '',
    '== res/raw/ribbon.frag', `const float ${frag.map(k => `${k}=${f(k)}`).join(',')};`, `const float SG=${f('SG')};`, '(a new DR also goes in RibbonMath.SWAY_PER_SECOND)', '', '== RibbonMath.java', `ROW_Y = ${num(DEFS.find(d => d[0] === 'Y'))}f`, '', '== CarouselMath.java',
    ...['K0', 'K1', 'K2'].map(k => { const d = DEFS.find(d => d[0] === k); return `${d[6]} = ${num(d)}f`; }), '', '== one light, not in the launcher yet'];
  const done = [...frag, 'SG', 'Y', 'K0', 'K1', 'K2'];
  for (const [name, , list] of GROUPS) { const rest = list.filter(d => !done.includes(d[0])); if (rest.length) out.push(`// ${name}`, ...rest.map(d => isFont(d) ? `${d[4]} = ${mine[d[0]]}` : isChoice(d) ? `${d[4]} = ${mine[d[0]] ? 'true' : 'false'}` : `${d[6]} = ${num(d)}`)); }
  return out.join('\n') + '\n\n== sliders\n' + JSON.stringify(mine) + '\n';
}
function wireTuner() {
  $('#groups').innerHTML = GROUPS.map(([n], i) => `<button data-g="${i}">${n}</button>`).join('');
  buildTuner(); listLooks();
  store('readonly', s => s.getAll()).then(async l => { for (const f of l) await addFont(f).catch(() => {}); showValues(); }).catch(() => {});
  $('#groups').onclick = e => { const g = e.target.dataset.g; if (g == null) return; group = +g; buildTuner(); const to = GROUPS[group][1]; if (to === 'tabs') { if (S.name !== 'home') jump('games'); S.zone = 'tabs'; paint(); } else jump(to); };
  $('#sliders').addEventListener('input', async e => {
    const t = e.target; if (t.matches('input[type=range]')) change(t.closest('.set').dataset.key, +t.value);
    else if (t.matches('select')) { change(t.closest('.set').dataset.key, t.value); checkFont(t.value); }
    else if (t.id === 'fontfile') for (const f of t.files) {
      const font = { name: f.name, data: await f.arrayBuffer() };
      try { await addFont(font); showValues(); } catch { oops(`${f.name} couldn't be added`, 'It is not a font this browser can read.'); continue; }
      store('readwrite', s => s.put(font, f.name)).catch(() => oops(`${f.name} couldn't be saved`, 'It works until the page closes.'));
    }
  });
  $('#sliders').addEventListener('click', e => {
    const b = e.target.closest('button'); if (!b) return;
    if (b.dataset.pair) { const p = PAIRS[b.dataset.pair]; mine = { ...mine, fT: p[0], fM: p[1], fB: p[2] }; load(mine); new Set(p).forEach(checkFont); return; }
    const k = b.closest('.set').dataset.key;
    if (b.dataset.v != null) { change(k, +b.dataset.v); if (S.name !== 'menu') jump('gamemenu'); } else change(k, START[k]);
  });
  // after a drag the arrow keys belong to the TV again
  $('#sliders').addEventListener('pointerup', e => e.target.matches('input[type=range]') && setTimeout(() => e.target.blur()));
  $('#mine').onclick = () => { T = mine; showValues(); paint(); }; $('#orig').onclick = () => { T = { ...START }; showValues(); paint(); };
  $('#reset').onclick = () => { load({}); listLooks(); };
  $('#looks').onchange = e => { const v = e.target.value; if (v) load(look(v)); listLooks(v); e.target.blur(); };
  $('#save').onclick = () => { $('#name').value = ''; $('#naming').showModal(); };
  $('#naming form').onsubmit = () => { const n = $('#name').value.trim(); if (!n) return; looks[n] = { ...mine }; keep('looks', looks); listLooks('l:' + n); };
  $('#drop').onclick = () => { delete looks[$('#looks').value.slice(2)]; keep('looks', looks); listLooks(); };
  $('#export').onclick = () => { $('#code').textContent = exportText(); $('#copy').textContent = 'Copy'; $('#out').showModal(); };
  $('#close').onclick = () => $('#out').close();
  $('#copy').onclick = async () => {
    try { await navigator.clipboard.writeText($('#code').textContent); } catch { const s = getSelection(); s.selectAllChildren($('#code')); document.execCommand('copy'); s.removeAllRanges(); }
    $('#copy').textContent = 'Copied';
  };
  $('#file').onclick = () => { const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([$('#code').textContent], { type: 'text/plain' })); a.download = 'one-light-settings.txt'; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1000); };
}
