// Packs src/ and the launcher's own icons, colors and font into one page: one-light.html
// Reads the repo, never writes to it. Run: node build.mjs
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join, basename } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url)), main = join(here, '../../../launcher/app/src/main');
const read = (...p) => readFileSync(join(...p), 'utf8').replace(/\r\n/g, '\n');
const b64 = (...p) => readFileSync(join(...p)).toString('base64');

function icon(name) {
  return [...read(main, `res/drawable/${name}.xml`).matchAll(/<path\b([\s\S]*?)\/>/g)].map(([, body]) => {
    const at = k => body.match(new RegExp(`android:${k}="([^"]*)"`))?.[1], solid = c => c && !/transparent|#00/.test(c);
    return `<path d="${at('pathData')}" fill="${solid(at('fillColor')) ? '#fff' : 'none'}"`
      + (/evenOdd/.test(at('fillType') ?? '') ? ' fill-rule="evenodd"' : '')
      + (solid(at('strokeColor')) ? ` stroke="#fff" stroke-width="${at('strokeWidth')}" stroke-linecap="round" stroke-linejoin="round"` : '') + '/>';
  }).join('');
}

const consoles = [...read(main, 'java/com/crispy/launcher/games/ConsolePlatform.java').matchAll(
  /\b([A-Z0-9]+)\(\s*"[^"]*",\s*"([^"]*)",\s*"([^"]*)",\s*R\.drawable\.(\w+),\s*0x\w+,\s*0xFF(\w{6}),\s*([\d_]+),/g)]
  .map(([, id, name, , i, color, year]) => ({ id, name, color: '#' + color, year: +year.replace(/_/g, ''), icon: icon(i) }))
  .sort((a, b) => a.year - b.year);
const names = ['ic_ribbon_scan', 'ic_brand_nuvio', 'ic_brand_youtube', 'ic_brand_spotify', 'ic_brand_audible', 'ic_crispy_artwork', 'ic_crispy_hide',
  'ic_crispy_wifi', 'ic_crispy_search', 'ic_crispy_settings', 'ic_crispy_back', 'ic_crispy_play', 'ic_crispy_info', 'ic_crispy_star_outline', 'ic_crispy_reorder'];
const pics = d => Object.fromEntries(readdirSync(join(here, 'src', d)).filter(f => f.endsWith('.jpg'))
  .map(f => [basename(f, '.jpg'), 'data:image/jpeg;base64,' + b64(here, 'src', d, f)]));
const data = {
  frag: read(here, 'src/light.frag'), consoles,
  icons: Object.fromEntries(names.map(n => [n.replace(/^ic_(crispy_|brand_|ribbon_)/, ''), icon(n)])),
  art: pics('art'), now: pics('now'),
};
const font = n => 'data:font/ttf;base64,' + b64(main, `res/font/${n}.ttf`);
writeFileSync(join(here, 'one-light.html'), read(here, 'src/template.html')
  .replace('/*COPY*/', () => read(here, 'src/copy.html'))
  .replace('/*APP*/', () => read(here, 'src/app.js').replace('/*TUNER*/', () => read(here, 'src/tuner.js')))
  .replace('/*DATA*/', () => JSON.stringify(data).replace(/</g, '\\u003c'))
  .replace('/*REGULAR*/', () => font('inter_regular')).replace('/*BOLD*/', () => font('inter_bold')));
console.log(consoles.length, 'consoles,', Object.keys(data.art).length, 'pictures');
