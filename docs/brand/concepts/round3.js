// Round 3 (2026-12-12): Evren asked for "a good app icon ... a perfect app icon" and left the
// choice to Claude. All keep the S at the centre (Evren's round 2 brief), now read as S rank:
// everyone starts at zero (F), S is the top. Bolder strokes than the shipped monogram, so they
// hold up at 24 px, and a deeper background without the grid (noise at small sizes).
const BG3 = `
<radialGradient id="b3" cx="54" cy="40" r="72" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#2A2370"/><stop offset="0.5" stop-color="#0F1333"/><stop offset="1" stop-color="#05070F"/></radialGradient>
<radialGradient id="b3c" cx="80" cy="88" r="42" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#22D3EE" stop-opacity="0.22"/><stop offset="1" stop-color="#22D3EE" stop-opacity="0"/></radialGradient>`;
const bg = `<defs>${BG3}</defs><rect width="108" height="108" fill="url(#b3)"/><rect width="108" height="108" fill="url(#b3c)"/>`;

// A geometric S: two stacked elliptical bowls, centred on (cx, cy).
const sPath = (cx, cy, rx, ry, a = 35) => {
  const c = Math.cos(a * Math.PI / 180), s = Math.sin(a * Math.PI / 180);
  const f = (n) => n.toFixed(2);
  return `M${f(cx + rx * c)},${f(cy - ry - ry * s)} A${rx},${ry} 0 1,0 ${f(cx)},${f(cy)} A${rx},${ry} 0 1,1 ${f(cx - rx * c)},${f(cy + ry + ry * s)}`;
};
const mix = (a, b, t) => {
  const p = (h, i) => parseInt(h.slice(1 + 2 * i, 3 + 2 * i), 16);
  return '#' + [0, 1, 2].map(i => Math.round(p(a, i) + (p(b, i) - p(a, i)) * t).toString(16).padStart(2, '0')).join('');
};
// An arc drawn as short segments so its colour can run along it (the launcher uses a sweep gradient).
const arc = (cx, cy, r, from, sweep, w, c0, c1, step = 3) => {
  let out = '';
  for (let d = 0; d < sweep; d += step) {
    const a0 = (from + d) * Math.PI / 180, a1 = (from + Math.min(d + step + 0.6, sweep)) * Math.PI / 180;
    const p = (a) => `${(cx + r * Math.cos(a)).toFixed(2)},${(cy + r * Math.sin(a)).toFixed(2)}`;
    out += `<path d="M${p(a0)} A${r},${r} 0 0,1 ${p(a1)}" fill="none" stroke="${mix(c0, c1, d / sweep)}" stroke-width="${w}"/>`;
  }
  return out;
};
const at = (cx, cy, r, deg) => [cx + r * Math.cos(deg * Math.PI / 180), cy + r * Math.sin(deg * Math.PI / 180)];
const sGrad = `<linearGradient id="s3" x1="54" y1="32" x2="54" y2="78" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#7DF4FF"/></linearGradient>`;

const S_A = sPath(54, 54, 9.4, 8.2);
const [hx, hy] = at(54, 54, 28, -90 + 290);
const ringA = {
  name: 'R1 · XP Ring', idea: 'A bold S inside an XP ring that has filled most of the way: the climb from zero to S',
  fg: `${bg}<defs>${sGrad}</defs>
   <circle cx="54" cy="54" r="28" fill="none" stroke="#FFFFFF" stroke-opacity="0.08" stroke-width="5.5"/>
   ${arc(54, 54, 28, -90, 290, 5.5, '#8B5CFF', '#3DF2FF')}
   <circle cx="${hx}" cy="${hy}" r="7.5" fill="#3DF2FF" opacity="0.35" filter="url(#gl)"/>
   <circle cx="${hx}" cy="${hy}" r="3.9" fill="#FFFFFF"/>
   <path d="${S_A}" fill="none" stroke="#3DF2FF" stroke-width="12" opacity="0.3" stroke-linecap="round" filter="url(#gl)"/>
   <path d="${S_A}" fill="none" stroke="url(#s3)" stroke-width="7.4" stroke-linecap="round"/>`,
  mono: `<path d="M54,26 A28,28 0 1,1 ${hx.toFixed(2)},${hy.toFixed(2)}" fill="none" stroke="currentColor" stroke-width="5.5" stroke-linecap="round"/>
   <path d="${S_A}" fill="none" stroke="currentColor" stroke-width="7.4" stroke-linecap="round"/>`,
};

const tile = 'M54,31 H64 A13,13 0 0 1 77,44 V64 A13,13 0 0 1 64,77 H44 A13,13 0 0 1 31,64 V44 A13,13 0 0 1 44,31 Z';
const S_B = sPath(54, 54, 7.6, 6.6);
const tileB = {
  name: 'R2 · Rank Tile', idea: "The app's own rank badge: a glass tile whose edge fills with XP, S rank inside",
  fg: `${bg}<defs>${sGrad}
    <linearGradient id="t3" x1="54" y1="31" x2="54" y2="77" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#262D66"/><stop offset="1" stop-color="#0C1029"/></linearGradient>
    <linearGradient id="e3" x1="77" y1="31" x2="31" y2="77" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#8B5CFF"/><stop offset="1" stop-color="#3DF2FF"/></linearGradient></defs>
   <path d="${tile}" fill="#8B5CFF" opacity="0.35" filter="url(#gl)"/>
   <path d="${tile}" fill="url(#t3)"/>
   <path d="${tile}" fill="none" stroke="#FFFFFF" stroke-opacity="0.1" stroke-width="3.2"/>
   <path d="${tile}" fill="none" stroke="url(#e3)" stroke-width="3.2" stroke-linecap="round" pathLength="100" stroke-dasharray="75 100"/>
   <circle cx="31" cy="54" r="6" fill="#3DF2FF" opacity="0.4" filter="url(#gl)"/><circle cx="31" cy="54" r="2.8" fill="#FFFFFF"/>
   <path d="${S_B}" fill="none" stroke="url(#s3)" stroke-width="6.4" stroke-linecap="round"/>`,
  mono: `<path d="${tile}" fill="none" stroke="currentColor" stroke-width="3.2" stroke-linecap="round" pathLength="100" stroke-dasharray="75 100"/>
   <path d="${S_B}" fill="none" stroke="currentColor" stroke-width="6.4" stroke-linecap="round"/>`,
};

const S_C = sPath(54, 54, 12.5, 10.6);
const glassC = {
  name: 'R3 · Glass S', idea: 'One big glass S, lit from above with a soft neon glow: the boldest silhouette',
  fg: `${bg}<defs>
    <linearGradient id="g3" x1="54" y1="28" x2="54" y2="80" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#5CF6FF"/><stop offset="0.55" stop-color="#6E8CFF"/><stop offset="1" stop-color="#8B5CFF"/></linearGradient>
    <mask id="m3"><path d="${S_C}" fill="none" stroke="#fff" stroke-width="13" stroke-linecap="round"/></mask></defs>
   <path d="${S_C}" fill="none" stroke="#3DF2FF" stroke-width="20" opacity="0.28" stroke-linecap="round" filter="url(#gl)"/>
   <path d="${S_C}" fill="none" stroke="url(#g3)" stroke-width="13" stroke-linecap="round"/>
   <g mask="url(#m3)"><path d="${S_C}" transform="translate(-1.2,-2.2)" fill="none" stroke="#FFFFFF" stroke-opacity="0.55" stroke-width="4" stroke-linecap="round"/></g>`,
  mono: `<path d="${S_C}" fill="none" stroke="currentColor" stroke-width="13" stroke-linecap="round"/>`,
};

// The icon these replaced (S3 Monogram, 2026-12-11), kept here so this sheet can be re-rendered.
const fs = require('fs'), path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, f), 'utf8').replace(/<svg[^>]*>|<\/svg>/g, '');
const curS = 'M65.5,40.5 C62,33.5 46.5,33 43.5,41.5 C40.5,51 67.5,51.5 66,64.5 C64.5,76 45.5,76.5 41.5,67.5';
const current = { name: 'Monogram (shipped until 2026-12-12)', idea: 'A flowing S in a fine ring',
  fg: read('monogram-background-2026-12-11.svg') + read('monogram-2026-12-11.svg'),
  mono: `<circle cx="54" cy="54" r="30" fill="none" stroke="currentColor" stroke-width="2" opacity="0.8"/><path d="${curS}" fill="none" stroke="currentColor" stroke-width="6.5" stroke-linecap="round"/>` };
module.exports = { current, ringA, tileB, glassC };
