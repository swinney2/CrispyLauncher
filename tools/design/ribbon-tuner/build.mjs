// Packs src/ and the launcher's own shader, colors, icons and font into one page: ribbon-tuner.html
// Reads the repo, never writes to it. Run: node build.mjs
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join, basename, extname } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const main = join(here, '../../../launcher/app/src/main');
const java = join(main, 'java/com/crispy/launcher');
const read = (...p) => readFileSync(join(...p), 'utf8').replace(/\r\n/g, '\n');
const find = (text, re, what) => {
  const m = text.match(re);
  if (!m) throw new Error(`Could not find ${what}. The launcher code has changed.`);
  return m[1];
};

const math = read(java, 'home/RibbonMath.java');
const carousel = read(java, 'home/CarouselMath.java');
const num = (text, name) => parseFloat(find(text, new RegExp(`\\b${name} = ([\\d._]+)`), name).replace(/_/g, ''));
const dimens = read(main, 'res/values/crispy_tokens.xml');
const dp = name => parseFloat(find(dimens, new RegExp(`name="${name}">([\\d.]+)dp`), name));

// Same arithmetic as CarouselMath.computeCenterCardWidth and RibbonMath.slotOffsetsPercent, on a 960 dp wide screen.
const scales = [...['SCALE_CENTER', 'SCALE_NEAR', 'SCALE_FAR', 'SCALE_OUT'].map(n => num(carousel, n)), num(math, 'SCALE_SLOT_4')];
const gap = dp('crispy_space_md');
const cardW = (960 - 2 * dp('crispy_safe_margin_horizontal') - 4 * gap - 4 * dp('crispy_focus_stroke_width'))
  / (scales[0] + 2 * scales[1] + 2 * scales[2]);
const cardH = Math.min(144, Math.max(108, cardW * 0.62));
const offsets = [0];
for (let i = 1; i < 5; i++) offsets[i] = offsets[i - 1] + (cardW * (scales[i - 1] + scales[i]) / 2 + gap) / 9.6;

function iconPaths(name) {
  const xml = read(main, `res/drawable/${name}.xml`);
  return [...xml.matchAll(/<path\b([\s\S]*?)\/>/g)].map(([, body]) => {
    const at = k => body.match(new RegExp(`android:${k}="([^"]*)"`))?.[1];
    const solid = c => c && !/transparent|#00/i.test(c);
    return `<path d="${at('pathData')}" fill="${solid(at('fillColor')) ? '#fff' : 'none'}"`
      + (solid(at('strokeColor')) ? ` stroke="#fff" stroke-width="${at('strokeWidth')}" stroke-linecap="round" stroke-linejoin="round"` : '')
      + '/>';
  }).join('');
}

const platforms = read(java, 'games/ConsolePlatform.java');
const consoles = [...platforms.matchAll(
  /\b([A-Z0-9]+)\(\s*"[^"]*",\s*"([^"]*)",\s*"([^"]*)",\s*R\.drawable\.(\w+),\s*0x\w+,\s*0xFF(\w{6}),\s*([\d_]+),/g)]
  .map(([, id, name, label, icon, color, released]) =>
    ({ id, name, label, color: '#' + color.toLowerCase(), released: +released.replace(/_/g, ''), icon: iconPaths(icon) }))
  .sort((a, b) => a.released - b.released);
if (consoles.length < 5) throw new Error('Could not read the consoles. ConsolePlatform.java has changed.');
consoles.push({ id: 'SCAN', name: 'Scan for games', label: 'Scan for games',
  color: '#' + find(math, /SCAN_TILE_COLOR = 0xFF(\w{6})/, 'SCAN_TILE_COLOR').toLowerCase(), icon: iconPaths('ic_ribbon_scan') });

const data = {
  ribbon: read(main, 'res/raw/ribbon.frag'),
  cards: read(here, 'src/cards.frag'),
  scales, offsets, gap, corner: dp('crispy_radius_card'),
  card: [cardW / 19.2, cardH / 19.2, dp('crispy_radius_card') / 9.6],
  app: { rowY: num(math, 'ROW_Y'), follow: num(math, 'LIGHT_FOLLOW_SECONDS'),
    slide: num(read(java, 'home/CarouselSlide.java'), 'RIBBON_SLIDE_NANOS') / 1e6 },
  consoles,
  games: readdirSync(join(here, 'src/art')).filter(f => extname(f) === '.jpg').map(f => ({
    name: basename(f, '.jpg'), src: 'data:image/jpeg;base64,' + readFileSync(join(here, 'src/art', f)).toString('base64') })),
};
const font = n => 'data:font/ttf;base64,' + readFileSync(join(main, `res/font/${n}.ttf`)).toString('base64');
const page = read(here, 'src/template.html')
  .replace('/*DATA*/', () => JSON.stringify(data).replace(/</g, '\\u003c'))
  .replace('/*REGULAR*/', () => font('inter_regular')).replace('/*BOLD*/', () => font('inter_bold'));
writeFileSync(join(here, 'ribbon-tuner.html'), page);
console.log(`ribbon-tuner.html: ${consoles.length} tiles, ${data.games.length} games, ${(page.length / 1e6).toFixed(1)} MB`);
console.log('slot offsets %', offsets.map(x => x.toFixed(2)).join(' '), '| card', data.card.map(x => x.toFixed(2)).join(' '));
