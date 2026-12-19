const $ = s => document.querySelector(s), mix = (a, b, t) => a + (b - a) * t, mod = (a, n) => ((a % n) + n) % n;
const lin = h => [1, 3, 5].map(i => (parseInt(h.slice(i, i + 2), 16) / 255) ** 2.2), SLATE = '#7E8CA3';
const svg = n => `<svg viewBox="0 0 24 24">${DATA.icons[n]}</svg>`;
const clampTo = (v, n) => Math.max(0, Math.min(n - 1, v));

// ---- settings ----
/*TUNER*/
// ---- what is on the TV ----
const MARKS = [], ART = [];
const mark = (id, name, color, icon, sub = '', filled = false) => (MARKS.push(icon), { id, name, sub, mark: MARKS.length - 1, c: [lin(color)], filled });
const card = (name, sub, p) => (ART.push(name), { id: name, name, sub, art: ART.length - 1, c: [], p });
const PLAY = '<path fill="#fff" d="M5 3.600c0-1.300 1.400-2.100 2.500-1.400l12.500 8.300c1 .700 1 2.200 0 2.900L7.500 21.700C6.400 22.400 5 21.600 5 20.300z"/>';
const DOTS = '<g fill="#fff"><circle cx="12" cy="6" r="3.3"/><circle cx="6" cy="12" r="3.3"/><circle cx="18" cy="12" r="3.3"/><circle cx="12" cy="18" r="3.3"/></g>';
const APPS = [mark('nuvio', 'Nuvio', '#3B9EC4', DATA.icons.nuvio, 'Saving Private Ryan · 169 min left', true), mark('youtube', 'YouTube', '#E0322F', DATA.icons.youtube, '', true),
  mark('spotify', 'Spotify', '#1DB954', DATA.icons.spotify, '', true), mark('audible', 'Audible', '#F0921E', DATA.icons.audible),
  mark('playstore', 'Play Store', '#3E7BE0', PLAY, '', true), mark('snes9x', 'Snes9x EX+', '#8E6BD0', DOTS, '', true)];
const COUNTS = { NES: 18, GB: 20, SNES: 34, PSX: 6, N64: 11, GBC: 9, GBA: 14 };
const ALL = DATA.consoles.map(c => mark(c.id, c.name, c.color, c.icon, `${COUNTS[c.id] ?? 0} games`));
const CONSOLES = ALL.filter(c => COUNTS[c.id]);
const SCAN = mark('scan', 'Scan for games', SLATE, DATA.icons.scan), WIFI = mark('wifi', 'Wi-Fi connected', SLATE, DATA.icons.wifi);
const AUTO = mark('auto', 'Auto', SLATE, DATA.icons.artwork), NONE = mark('none', 'None', SLATE, DATA.icons.hide);
const SNES = [card('Chrono Trigger', '1995 · Role-Playing'), card('Donkey Kong Country', '1994 · Platformer'), card('Super Mario RPG', '1996 · Role-Playing'),
  card('Super Mario World', '1991 · Platformer · Last played 5h ago'), card('Super Metroid', '1994 · Action')];
const M64 = card('Super Mario 64', '1996 · Platformer'), CV = card('Castlevania II', '1991 · Platformer'), DK = card('Donkey Kong', '1994 · Platformer');
const WATCH = [card('Futurama', '4 min left', .8), card('Saving Private Ryan', '169 min left', .01), card('Dune', '112 min left', .27),
  card('The Odyssey', '168 min left', .03), card('FROM', '9 min left', .81)];
const HOME = { Apps: APPS, Games: [...CONSOLES, SCAN], Watching: WATCH, Playing: [SNES[3], M64, SNES[0], CV, SNES[4], DK], Favorites: [SNES[0], APPS[0], SNES[4], APPS[2], M64, CONSOLES[2]] };
const TABS = Object.keys(HOME), TABW = { Apps: 4.4, Games: 5.6, Watching: 7.8, Playing: 6, Favorites: 7.3 };
const ROW = () => T.Y * .5625; // row center, % of width from the top

// ---- screens: each one only says what is shown, where, and where the light goes ----
const X = a => [0, 19.9, 37.3, 52.9, 66][a] * T.GA / 100, K = a => [T.K0, T.K1, T.K2, T.K2 * .865][a] / 100;
const OP = (a, art) => a > 2 ? 0 : mix(1, (art ? T.cI : T.IC) / 100, a / 2);
/** The light for small controls (s), menus (m) and big actions (a). Rows use the plain settings. */
const kind = k => ({ h: T[k + 'H'] / 100, br: T[k + 'BR'] / 100, sp: T[k + 'SP'] / 100, sw: T[k + 'SW'], si: T[k + 'SI'] / 100 });
let S;
const st = { tab: 'Games', sel: { Apps: 0, Games: 2, Watching: 1, Playing: 0, Favorites: 1 }, lib: 3 };
const go = (name, more = {}) => { S = { name, zone: 'row', f: 0, ...more }; paint(); };
const tile = (out, it, x, y, k, a, o = {}) => out.sprites.push({ id: (o.key ?? '') + it.id, it, x, y, k: it.filled ? k * T.FI / 100 : k, a, melt: o.melt ?? T.ME / 100, focus: o.focus ?? 0 });
const glow = (out, it, x, w = 1) => it.c.forEach((c, j) => out.stops.push({ x: x + (it.c.length > 1 ? (j - 1) * 6.2 : 0), c, w }));
function row(out, items, sel, y, { dim = 1, key = '' } = {}) {
  const n = items.length, wrap = n >= 5; out.follow = true;
  for (let s = -3; s <= 3; s++) {
    if (!wrap && (sel + s < 0 || sel + s >= n)) continue;
    const it = items[mod(sel + s, n)], a = Math.abs(s), x = 50 + Math.sign(s) * X(a), k = K(a);
    if (!wrap || a * 2 < n || (s > 0 && s * 2 === n)) tile(out, it, x, it.art == null ? y - .816 * k : y, k * (it.art == null ? 1 : T.cK / 100), OP(a, it.art != null) * dim, { key, focus: a ? 0 : 1, melt: (a ? T.MS : T.ME) / 100 });
    else glow(out, it, x);
  }
}
const txt = (out, id, html, x, y, s, o = {}) => out.texts.push({ id, html, x, y, s, o: 1, w: 400, a: 'c', f: o.w === 700 ? 'T' : 'B', ...o }); // f: title, menu or body font
/** A control with words: white and bold with the light behind it when focused, quiet when not. */
function word(out, id, html, x, y, on, o = {}) {
  txt(out, id, html, x, y, (o.s ?? 1.75) * (on ? T.tB / 100 : 1), { w: on || o.active ? 700 : 400, o: on || (o.active && !o.away) ? 1 : o.active ? Math.max(.75, T.tQ / 100) : T.tQ / 100, a: o.a ?? 'c', over: o.over, f: 'M' });
  if (on && !o.still) out.light = { ...out.light, ...kind(o.m ?? 's'), y: y / 56.25, sx: (o.lx ?? x) - 50 };
}
function hero(out, title, sub, y = 17.7) {
  txt(out, 'h' + title, title, 50, y, T.tT / 10 * (title.length > 26 ? .83 : 1), { w: 700 });
  if (sub) txt(out, 's' + title + sub, sub, 50, y + 4.9, 1.75, { o: T.tS / 100 });
}
const base = () => ({ light: { y: T.Y / 100, ...kind(''), sx: 0, fill: 1.2 }, stops: [], sprites: [], texts: [] });
const homeItems = () => HOME[st.tab], item = () => homeItems()[mod(st.sel[st.tab], homeItems().length)];
const bar = (p, y, w = 11) => [`<span style="display:block;width:${w}cqw;height:.28cqw;border-radius:1cqw;background:linear-gradient(90deg,#fff ${p * 100}%,#ffffff40 0)"></span>`, 50, y, 1];

const SCREENS = {
  home() {
    const o = base(), it = item(), z = S.zone;
    row(o, homeItems(), st.sel[st.tab], ROW(), { dim: z === 'row' ? 1 : T.dim / 100 });
    hero(o, it.name, it.sub);
    if (it.p != null) txt(o, 'p' + it.id, ...bar(it.p, 26.2));
    let x = 50 - (Object.values(TABW).reduce((a, b) => a + b) + 16) / 2;
    for (const t of TABS) { word(o, 'tab' + t, t, x + TABW[t] / 2, 34.3, z === 'tabs' && t === st.tab, { active: t === st.tab, away: z === 'top' }); x += TABW[t] + 4; }
    txt(o, 'clock', 'Sat 19 Dec 11:03 AM', 5, 5.1, 1.65, { a: 'l', o: .92 });
    ['search', 'wifi', 'settings'].forEach((n, i) => word(o, 'top' + n, svg(n), 82.5 + i * 5.2, 5, z === 'top' && S.f === i, { s: z === 'top' && S.f === i ? 2.2 : 1.75 }));
    return o;
  },
  library() {
    const o = base(), it = SNES[st.lib], z = S.zone, top = z === 'top', now = it.name[0];
    row(o, SNES, st.lib, ROW(), { dim: z === 'row' ? 1 : T.dim / 100 }); hero(o, it.name, it.sub, 19.7);
    txt(o, 'libname', svg('back') + `<svg viewBox="0 0 24 24" style="width:2.2em;height:2.2em">${DATA.consoles.find(c => c.id === 'SNES').icon}</svg>Super Nintendo`, 6, 5, 2, { a: 'l', w: 700 });
    [['All', 50], ['Favorites', 57.5], ['Recent', 66], ['Scan for games', 79]].forEach(([t, x], i) => word(o, 'f' + t, i === 3 ? svg('scan') + t : t, x, 5, top && S.f === i, { active: !i, away: top }));
    [...'#ABCDEFGHIJKLMNOPQRSTUVWXYZ'].forEach((l, i) => txt(o, 'az' + l, l, 97.1, 8.7 + i * 1.7, l === now ? 1.6 : 1.2, { w: l === now ? 700 : 400, o: l === now ? 1 : 'CDEFKLMPST'.includes(l) ? .65 : .2 }));
    return o;
  },
  details() {
    const o = base(), it = S.it, act = { s: 2, m: 'a' };
    tile(o, it, 27, 22, T.dK / 100, 1, { focus: 1 }); glow(o, it, 27); glow(o, it, 62, .8);
    txt(o, 'h' + it.name, it.name, 53, 12.5, 3.7, { w: 700, a: 'l' }); txt(o, 'd1', '1991 · Platformer · Super Nintendo', 53, 17, 1.7, { a: 'l', o: .72 });
    txt(o, 'd2', 'Mario and Luigi land on Dinosaur Island, where Bowser has taken Princess Toadstool again. With a young dinosaur named Yoshi, they cross seven worlds to bring her home.', 53, 19.6, 1.6, { a: 'l', o: .9, wide: 40 });
    txt(o, 'd3', 'Last played 5h ago', 53, 32, 1.6, { a: 'l', o: .72 });
    word(o, 'dstart', svg('play') + 'Start game', 33, 46.6, S.f === 0, act); word(o, 'dfav', svg('star_outline') + 'Favorite', 67, 46.6, S.f === 1, act);
    return o;
  },
  menu() {
    if (T.menu) return solidMenu();
    const o = base(), it = S.it, top = 30.5 - S.acts.length * 2.45;
    tile(o, it, 27, 28, T.mK / 100, 1, { focus: 1 }); glow(o, it, 27); glow(o, it, 60, .75); glow(o, it, 95, .75 * T.mR / 100);
    txt(o, 'h' + it.name, it.name, 50, S.sub ? top - 4.8 : top - 2.5, 3.2, { w: 700, a: 'l' }); if (S.sub) txt(o, 'ms' + S.sub, S.sub, 50, top - 1.3, 1.65, { a: 'l', o: .72 });
    S.acts.forEach(([ic, t], i) => word(o, 'm' + t, svg(ic) + t, 50, top + 4 + i * 4.9, S.f === i, { a: 'l', lx: 56, s: 1.9, m: 'm' }));
    return o;
  },
  artwork() {
    const o = base();
    row(o, [AUTO, NONE, SNES[3], SNES[1], SNES[2], SNES[4], SNES[0]], S.sel, ROW(), { key: 'a', dim: S.zone === 'row' ? 1 : T.dim / 100 }); hero(o, 'Super Mario World', '69 choices');
    ['Card', 'Backdrop'].forEach((t, i) => word(o, 'p' + t, t, 45.5 + i * 9, 34.3, S.zone === 'tabs' && S.f === i, { active: !i }));
    if (S.sel < 2) txt(o, 'an' + S.sel, S.sel ? 'None' : 'Auto · In use', 50, 50.5, 1.6);
    return o;
  },
  search() {
    const o = base(), items = [SNES[3], M64, SNES[2], DK, SNES[1]], ty = S.zone === 'type', it = items[mod(S.sel, 5)];
    row(o, items, S.sel, ty ? 18.5 : ROW(), { key: 'q' }); if (ty) o.light = { ...o.light, y: .33, br: o.light.br * .77 };
    txt(o, 'q', svg('search') + 'mario' + (ty ? '<span style="width:.07em;height:1.1em;background:#fff;margin-left:-.5em"></span>' : ''), 50, 5.8, ty ? 3.2 : 1.9, { w: ty ? 700 : 400, o: ty ? 1 : .7 });
    if (ty) txt(o, 'qn' + it.name, it.name, 50, 28, 1.75, { w: 700 }); else hero(o, it.name, it.sub);
    o.keys = ty; return o;
  },
  scan() {
    const o = base(), p = Math.min(1, S.p), done = p >= 1, got = CONSOLES.filter((c, i) => p > .06 + i * .13), at = i => 12.5 + i * 12.5;
    CONSOLES.forEach((c, i) => { glow(o, c, at(i)); if (got.includes(c)) tile(o, c, at(i), ROW() - .8, .62, 1, { key: 'sc', focus: 1 }); });
    hero(o, done ? 'Scan complete' : 'Scanning games'); txt(o, 'sfiles', `${Math.round(1480 * p).toLocaleString('en-US')} of 1,480 files`, 50, 22.6, 1.75, { o: .72 });
    txt(o, 'sc', `${Math.round(112 * p)} matched · ${Math.round(3 * p)} need review · ${Math.round(9 * p)} skipped`, 50, 26, 1.6, { o: .6 });
    word(o, 'sbtn', done ? 'Done' : 'Cancel scan', 50, 52.3, true, { still: 1 }); o.light = { ...o.light, fill: done ? 1.2 : p, sp: .2 };
    return o;
  },
  empty() {
    const o = base(), c = ALL.find(c => c.id === 'GENESIS'); tile(o, c, 50, 17, 1.3, .6); glow(o, c, 50);
    hero(o, 'No games yet', '', 30); word(o, 'escan', svg('scan') + 'Scan for games', 50, ROW(), true, { s: 2.1, m: 'a' });
    txt(o, 'ename', svg('back') + 'Sega Genesis', 6, 5, 2, { a: 'l', w: 700 }); return o;
  },
  error() { st.tab = 'Apps'; st.sel.Apps = 1; const o = SCREENS.home(); o.light.br *= .4; o.err = 1; return o; },
  settings() { const o = base(); o.light.br = 0; return o; },
};
/** The menu as a solid panel over the dimmed screen it was opened from. The focused line carries the light. */
function solidMenu() {
  const menu = S, it = S.it, n = S.acts.length; S = menu.back ?? menu.from; const o = SCREENS[S.name](); S = menu;
  const h = n * 4.9 + (S.sub ? 12.4 : 10), top = 28.1 - h / 2, c = it.c[Math.floor(it.c.length / 2)], peak = Math.max(...c), col = c.map(v => Math.round((v / peak) ** (1 / 2.2) * 255)).join(' ');
  o.light.br *= .6; o.keys = false;
  txt(o, 'Mt' + it.name, it.name, 34.5, top + 4.2, 2.4, { w: 700, a: 'l', over: 1 }); if (S.sub) txt(o, 'Ms' + S.sub, S.sub, 34.5, top + 7.3, 1.5, { a: 'l', o: T.tS / 100, over: 1 });
  const y = i => top + (S.sub ? 12.2 : 9.6) + i * 4.9;
  S.acts.forEach(([ic, t], i) => word(o, 'M' + t, svg(ic) + t, 34.5, y(i), S.f === i, { a: 'l', s: 1.8, still: 1, over: 1 }));
  o.panel = { top, h, y: y(S.f), col }; return o;
}
const GAME_ACTS = [['play', 'Start game'], ['info', 'View details'], ['artwork', 'Change artwork'], ['star_outline', 'Add to favorites']];
const APP_ACTS = [['play', 'Open app'], ['star_outline', 'Add to favorites'], ['reorder', 'Move in Apps'], ['hide', 'Hide from launcher'], ['info', 'App info']];
const menuFor = it => go('menu', { it, acts: it.art != null ? GAME_ACTS : APP_ACTS, sub: it.art != null ? it.sub.split(' · Last')[0] : '', back: S });
const home = tab => () => { st.tab = tab; go('home'); };
const JUMP = {
  apps: ['Apps', home('Apps')], games: ['Games', home('Games')], watching: ['Watching', home('Watching')], playing: ['Playing', home('Playing')], favorites: ['Favorites', home('Favorites')],
  library: ['Library', () => go('library')], details: ['Game details', () => go('details', { it: SNES[3] })],
  gamemenu: ['Game menu', () => go('menu', { it: SNES[3], acts: GAME_ACTS, sub: 'Super Nintendo', from: { name: 'library', zone: 'row', f: 0 } })], appmenu: ['App menu', () => { st.tab = 'Apps'; st.sel.Apps = 0; go('menu', { it: APPS[0], acts: APP_ACTS, from: { name: 'home', zone: 'row', f: 0 } }); }],
  artwork: ['Artwork', () => go('artwork', { sel: 2 })], search: ['Search', () => go('search', { zone: 'type', sel: 0 })],
  wifi: ['Wi-Fi', () => go('menu', { it: WIFI, sub: 'Strong signal · Internet connected', acts: [['settings', 'Network settings']], from: { name: 'home', zone: 'top', f: 1 } })],
  scan: ['Scan', () => go('scan', { p: 0, t0: performance.now() })], empty: ['Empty library', () => go('empty')], error: ['Error', () => go('error')], settings: ['Settings', () => go('settings')],
};
let at = 'games', before = false;
function jump(k) {
  at = k; before = false; JUMP[k][1]();
  for (const b of $('#jump').children) b.setAttribute('aria-pressed', b.dataset.j === k);
  $('#cmp').disabled = !DATA.now[k] || k === 'settings'; compare();
}
function compare() { const on = before || S.name === 'settings'; $('#cmp').setAttribute('aria-pressed', before); if (on) $('#now').src = DATA.now[at]; $('#now').classList.toggle('on', on); }

function key(k) {
  const d = k === 'ArrowRight' ? 1 : k === 'ArrowLeft' ? -1 : 0, v = k === 'ArrowDown' ? 1 : k === 'ArrowUp' ? -1 : 0, ok = k === 'Enter', n = S.name, inRow = S.zone === 'row';
  if (k === 'Escape') {
    if (!inRow && n !== 'search') S.zone = 'row'; else if (S.back) S = S.back; else return jump(n === 'library' ? 'games' : st.tab.toLowerCase());
  } else if (n === 'home') {
    const it = item();
    if (inRow) {
      if (d) st.sel[st.tab] += d;
      if (v < 0) S.zone = 'tabs';
      if (k === 'Menu' && st.tab !== 'Games') return menuFor(it);
      if (ok && it === SCAN) return jump('scan');
      if (ok && st.tab === 'Games') return jump('library');
    } else if (S.zone === 'tabs') {
      if (d) { jump(TABS[mod(TABS.indexOf(st.tab) + d, 5)].toLowerCase()); S.zone = 'tabs'; }
      if (v > 0 || ok) S.zone = 'row';
      if (v < 0) { S.zone = 'top'; S.f = 0; }
    } else { S.f = clampTo(S.f + d, 3); if (v > 0) S.zone = 'tabs'; if (ok) return jump(['search', 'wifi', 'settings'][S.f]); }
  } else if (n === 'library') {
    if (inRow) { st.lib = mod(st.lib + d, 5); if (v < 0) { S.zone = 'top'; S.f = 0; } if (k === 'Menu') return menuFor(SNES[st.lib]); }
    else { S.f = clampTo(S.f + d, 4); if (v > 0) S.zone = 'row'; if (ok && S.f === 3) return jump('scan'); }
  } else if (n === 'menu') {
    S.f = mod(S.f + v, S.acts.length); const a = ok && S.acts[S.f][1];
    if (a === 'View details' && S.it === SNES[3]) return go('details', { it: S.it, back: S.back }); if (a === 'Change artwork') return jump('artwork'); if (a === 'Network settings') return jump('settings');
  } else if (n === 'details') S.f = clampTo(S.f + d, 2);
  else if (n === 'artwork') { if (inRow) { S.sel = mod(S.sel + d, 7); if (v < 0) { S.zone = 'tabs'; S.f = 0; } } else { S.f = clampTo(S.f + d, 2); if (v > 0) S.zone = 'row'; } }
  else if (n === 'search') { if (S.zone === 'type') { if (v < 0 || ok) S.zone = 'results'; } else { S.sel += d; if (v < 0) S.zone = 'type'; } }
  else if (ok && n === 'empty') return jump('scan'); else if (ok && n === 'scan') return jump('games'); else if (ok && n === 'error') return jump('apps');
  paint();
}

// ---- words ----
const els = new Map(); let scene;
function paint() {
  scene = SCREENS[S.name](); const seen = new Set();
  for (const t of scene.texts) {
    seen.add(t.id); let e = els.get(t.id); const move = `translate(${t.x}cqw,${t.y}cqw)`;
    if (!e) { e = document.createElement('div'); e.append(document.createElement('i')); $('#text').append(e); els.set(t.id, e); e.style.transform = move; e.className = 't'; e.offsetWidth; }
    e.className = `t ${t.a}${t.over ? ' over' : ''}${t.wide ? ' wrap' : ''}`;
    if (e.html !== t.html) e.firstChild.innerHTML = e.html = t.html;
    Object.assign(e.style, { fontFamily: `"${T['f' + t.f]}", Inter`, fontSize: t.s + 'cqw', fontWeight: t.w, opacity: t.o, width: t.wide ? t.wide + 'cqw' : '', transform: move });
  }
  for (const [id, e] of els) if (!seen.has(id)) { e.style.opacity = 0; els.delete(id); setTimeout(() => e.remove(), T.mf + 40); }
  $('#err strong').style.fontFamily = `"${T.fT}", Inter`;   $('#tv').style.fontFamily = `"${T.fB}", Inter`;
  $('#keys').classList.toggle('on', !!scene.keys); $('#err').classList.toggle('on', !!scene.err); $('#dim').style.opacity = scene.err ? .55 : scene.panel ? .72 : 0; $('#panel').classList.toggle('on', !!scene.panel);
  if (scene.panel) { const p = scene.panel, g = $('#panel i'), a = Math.min(1, T.mBR / 100 + T.mSP / 400); Object.assign($('#panel').style, { top: p.top + 'cqw', height: p.h + 'cqw' }); Object.assign(g.style, { height: T.mH * .85 + 'cqw', transform: `translateY(${p.y - p.top}cqw) translateY(-50%)`, background: `radial-gradient(${40 + T.mSW}% 50% at 35% 50%, rgb(${p.col} / ${a}), rgb(${p.col} / ${a * .35}) 55%, transparent)` }); }
  if (S.name !== 'settings' && !before) $('#now').classList.remove('on');
}
$('#keys').innerHTML = [...'qwertyuiopasdfghjkl,zxcvbnm.-⌫'].map((c, i) => `<b${i === 18 ? ' class="f"' : ''}>${c}</b>`).join('');

// ---- light ----
const cv = $('#tv canvas'), gl = cv.getContext('webgl2', { antialias: false, preserveDrawingBuffer: true }), prog = gl.createProgram();
for (const [type, src] of [[gl.VERTEX_SHADER, '#version 300 es\nvoid main(){gl_Position=vec4(vec2[3](vec2(-1,-1),vec2(3,-1),vec2(-1,3))[gl_VertexID],0,1);}'], [gl.FRAGMENT_SHADER, DATA.frag]]) {
  const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) console.error(gl.getShaderInfoLog(s)); gl.attachShader(prog, s);
}
gl.linkProgram(prog); gl.useProgram(prog);
const locs = {}, U = n => locs[n] ??= gl.getUniformLocation(prog, n), picture = src => new Promise(r => { const i = new Image(); i.onload = () => r(i); i.src = src; });
function filters(target, min) { for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, min], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(target, k, v); }
const c2 = document.createElement('canvas'), g2 = c2.getContext('2d', { willReadFrequently: true });
async function stack(unit, n, w, h, paintOne) {
  const T = gl.TEXTURE_2D_ARRAY, tex = gl.createTexture(), on = () => { gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(T, tex); };
  on(); gl.texStorage3D(T, Math.floor(Math.log2(Math.max(w, h))) + 1, gl.RGBA8, w, h, n); c2.width = w; c2.height = h;
  for (let i = 0; i < n; i++) { g2.fillStyle = '#000'; g2.fillRect(0, 0, w, h); await paintOne(i); on(); gl.texSubImage3D(T, 0, 0, 0, i, w, h, 1, gl.RGBA, gl.UNSIGNED_BYTE, c2); }
  gl.generateMipmap(T); filters(T, gl.LINEAR_MIPMAP_LINEAR);
}
async function textures() {
  const byArt = {}; for (const it of [...SNES, ...WATCH, M64, CV, DK]) byArt[it.art] = it;
  await stack(1, ART.length, 512, 318, async i => {
    const im = await picture(DATA.art[ART[i]]), k = Math.max(512 / im.width, 318 / im.height);
    g2.drawImage(im, (512 - im.width * k) / 2, (318 - im.height * k) / 2, im.width * k, im.height * k); byArt[i].c = threeColors(g2.getImageData(0, 0, 512, 318).data);
  });
  await stack(2, MARKS.length, 384, 384, async i => g2.drawImage(await picture('data:image/svg+xml,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" width="320" height="320" viewBox="0 0 24 24">${MARKS[i]}</svg>`)), 32, 32));
}
/** Three colors of a picture, left to right: the strongest hue of each third, so art never averages out to mud. */
function threeColors(px) {
  const B = 24;
  return [0, 1, 2].map(part => {
    const h = new Float64Array(B), sum = Array.from({ length: B }, () => [0, 0, 0]); let grey = 0, n = 0, tot = 0;
    for (let y = 0; y < 318; y += 5) for (let x = part * 170; x < part * 170 + 170; x += 5) {
      const i = (y * 512 + x) * 4, r = px[i] / 255, g = px[i + 1] / 255, b = px[i + 2] / 255, v = Math.max(r, g, b), d = v - Math.min(r, g, b); n++; grey += g ** 2.2;
      if (d < .02) continue;
      const q = Math.floor(mod(v === r ? (g - b) / d : v === g ? 2 + (b - r) / d : 4 + (r - g) / d, 6) / 6 * B) % B, w = (d / v) ** 2 * v; h[q] += w; tot += w; [r, g, b].forEach((c, j) => sum[q][j] += c ** 2.2 * w);
    }
    const best = h.indexOf(Math.max(...h)), vivid = Math.min(1, tot / n / .03); grey /= n;
    return sum[best].map(c => mix(grey, h[best] ? c / h[best] : grey, vivid));
  });
}
const live = new Map(), light = { y: .77, h: .14, br: 0, sx: 0, sp: .66, sw: 15, si: .56, fill: 1.2 }, W = 128, strip = new Float32Array(W * 4);
let lap = 0, lapTo = 0, lapAt = 0, lapRow = '', swap = 0, time = 0, sway = 0, last = 0;
gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, gl.createTexture()); filters(gl.TEXTURE_2D, gl.LINEAR);
function spring(o, k, to, w, dt) { const V = o.v ??= {}, x = o[k] - to, v = V[k] ?? 0, e = Math.exp(-w * dt), t = (v + w * x) * dt; V[k] = (v - w * t) * e; o[k] = to + (x + t) * e; }
function step(dt) {
  const seen = new Set();
  for (const s of scene.sprites) {
    seen.add(s.id); let o = live.get(s.id);
    if (!o || Math.abs(o.x - s.x) > 62) live.set(s.id, o = { x: s.x, y: s.y, k: s.k * .94, a: 0, melt: s.melt, focus: 0 });
    o.it = s.it; for (const k of ['x', 'y', 'k', 'melt', 'focus']) spring(o, k, s[k], 5950 / T.ms, dt); spring(o, 'a', s.a, 11, dt);
  }
  for (const [id, o] of live) if (!seen.has(id)) { spring(o, 'a', 0, 16, dt); if (o.a < .01) live.delete(id); }
  for (const k of Object.keys(scene.light)) spring(light, k, scene.light[k], 5950 / T.mt, dt);
  const stops = [...scene.stops];
  if (scene.follow) for (const s of scene.sprites) { const o = live.get(s.id); glow({ stops }, o.it, o.x); }
  // The wave travels only when a row scrolls. Another row or screen keeps the wave where it is and melts the colors across.
  const rowNow = S.name === 'home' ? st.tab : S.name, at = S.name === 'home' ? st.sel[st.tab] : S.name === 'library' ? st.lib : 0;
  if (rowNow !== lapRow) swap = lapRow ? 1 : 0;
  else { let d = at - lapAt; if (S.name === 'library') d -= Math.round(d / 5) * 5; lapTo += Math.max(-2, Math.min(2, d)); }
  lapRow = rowNow; lapAt = at; swap *= Math.exp(-dt / .4);
  const ease = 1 - Math.exp(-dt / Math.max(.001, T.mr / 1000, .22 * swap)), blend = scene.follow || S.name === 'scan' ? 2 * (T.SG * .186) ** 2 : 700, sat = T.CO / 100 * 1.15;
  for (let i = 0; i < W; i++) {
    const x = (i + .5) / W * 200 - 50, c = [0, 0, 0]; let near = 1e9, w = 0, str = 0;
    for (const s of stops) near = Math.min(near, (x - s.x) ** 2);
    for (const s of stops) { const g = Math.exp(-((x - s.x) ** 2 - near) / blend); w += g; str += g * s.w; for (let j = 0; j < 3; j++) c[j] += s.c[j] * g; }
    if (!w) continue;
    const l = (.2126 * c[0] + .7152 * c[1] + .0722 * c[2]) / w, k = mix(1, .2 / Math.max(l, .03), .4), out = Math.exp(-(Math.max(0, Math.sqrt(near) - 14) ** 2) / 500) * str / w;
    for (let j = 0; j < 3; j++) strip[i * 4 + j] += (Math.max(0, mix(l * k, c[j] / w * k, sat)) * out - strip[i * 4 + j]) * ease;
  }
  lap += (lapTo - lap) * (1 - Math.exp(-dt / .2)); time = (time + dt * T.mw / 100) % 628.3185307; sway = (sway + dt * T.DR / 100 * T.mw / 100) % 628.3185307;
}
function draw() {
  const w = Math.min(1920, Math.round(cv.clientWidth * devicePixelRatio)), h = Math.round(w * 9 / 16); if (cv.width !== w) { cv.width = w; cv.height = h; } gl.viewport(0, 0, w, h);
  gl.activeTexture(gl.TEXTURE0); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA16F, W, 1, 0, gl.RGBA, gl.FLOAT, strip);
  gl.uniform2f(U('uRes'), w, h);
  for (const [n, v] of Object.entries({ uTime: time, uSway: sway, uLap: lap, uY: light.y, uH: light.h, uBR: light.br, uSX: light.sx, uSP: light.sp, uSW: light.sw, uSI: light.si, uSO: T.SO / 100, uWA: T.WA / 100, uDR: T.DR / 100, uBM: T.BM / 100, uAU: T.AU / 100, uRI: T.RI / 100, uBD: T.BD / 100, uRE: T.RE / 10, uFill: light.fill })) gl.uniform1f(U(n), v);
  gl.uniform1i(U('uStrip'), 0); gl.uniform1i(U('uArt'), 1); gl.uniform1i(U('uMark'), 2);
  const list = [...live.values()].filter(o => o.a > .004).sort((a, b) => a.k - b.k).slice(-12), A = new Float32Array(48), B = new Float32Array(48);
  list.forEach((o, i) => { A.set([o.x, o.y, o.k, o.a], i * 4); B.set(o.it.art != null ? [1, o.it.art, o.melt, o.focus] : [0, o.it.mark, 0, o.focus], i * 4); });
  gl.uniform1i(U('uN'), list.length); gl.uniform4fv(U('uS'), A); gl.uniform4fv(U('uT'), B); gl.drawArrays(gl.TRIANGLES, 0, 3);
}
function frame(now) {
  const dt = Math.min(.05, (now - last) / 1000); last = now;
  if (S.name === 'scan' && S.p < 1 && !S.hold) { S.p = Math.min(1, (now - S.t0) / 14000); paint(); }
  step(dt); draw(); requestAnimationFrame(frame);
}

wireTuner();
$('#jump').innerHTML = Object.entries(JUMP).map(([k, [t]]) => `<button data-j="${k}" aria-pressed="false">${t}</button>`).join('');
document.addEventListener('click', e => {
  const b = e.target.closest('#stage .left button, main button'); if (!b) return;
  if (b.dataset.j) { jump(b.dataset.j); if (!b.closest('#jump')) scrollTo({ top: 0, behavior: 'smooth' }); }
  else if (b.dataset.k) key(b.dataset.k);
  else if (b.id === 'cmp') { before = !before; compare(); }
});
addEventListener('keydown', e => {
  if (e.target.closest('input, select, dialog')) return;
  const k = { Backspace: 'Escape', m: 'Menu' }[e.key] ?? e.key;
  if (!/^(Arrow\w+|Enter|Escape|Menu)$/.test(k) || scrollY > innerHeight / 2 || (k === 'Enter' && e.target.closest('button'))) return;
  e.preventDefault(); key(k);
});
go('home');
textures().then(() => {
  jump(location.hash.slice(1) in JUMP ? location.hash.slice(1) : 'games');
  window.demo = { key, jump, settle(p) { if (p != null) { S.p = p; S.hold = 1; paint(); } for (let i = 0; i < 240; i++) step(1 / 60); draw(); } };
  requestAnimationFrame(t => { last = t; frame(t); });
});
