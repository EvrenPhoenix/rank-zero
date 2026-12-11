// Today-screen mockups for the UI shape-language directions (2026-12-11).
// HTML approximations of the real Compose screen, for choosing a direction; not pixel-exact.
// Run: node render.js  -> ui-directions.png (then convert to WebP).
const { chromium } = require('playwright');
const path = require('path');
const RANK = { E: '#9AA5B8', D: '#4ADE80', C: '#3DF2FF', B: '#4D8DFF', A: '#A66BFF', S: '#FFD166' };

// ---- rank badges -------------------------------------------------------------
const hex = (r, cx, cy) => [...Array(6)].map((_, i) => { const a = (60 * i - 90) * Math.PI / 180; return `${cx + r * Math.cos(a)},${cy + r * Math.sin(a)}`; }).join(' ');
const badge = {
  current: (k, s) => `<svg width="${s}" height="${s}" viewBox="0 0 56 56"><polygon points="${hex(25.8, 28, 28)}" fill="${RANK[k]}24" stroke="${RANK[k]}40" stroke-width="6"/><polygon points="${hex(25.8, 28, 28)}" fill="none" stroke="${RANK[k]}" stroke-width="1.5"/><text x="28" y="36" text-anchor="middle" font-family="monospace" font-weight="900" font-size="23" fill="${RANK[k]}">${k}</text></svg>`,
  halo: (k, s, p = 0.62) => { const C = 2 * Math.PI * 24; return `<svg width="${s}" height="${s}" viewBox="0 0 56 56"><defs><radialGradient id="hg${k}"><stop offset="0" stop-color="${RANK[k]}" stop-opacity=".22"/><stop offset="1" stop-color="${RANK[k]}" stop-opacity="0"/></radialGradient></defs><circle cx="28" cy="28" r="27" fill="url(#hg${k})"/><circle cx="28" cy="28" r="24" fill="#0E1530" stroke="${RANK[k]}" stroke-opacity=".25" stroke-width="1.2"/><circle cx="28" cy="28" r="24" fill="none" stroke="${RANK[k]}" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="${C * p} ${C}" transform="rotate(-90 28 28)"/><text x="28" y="35.5" text-anchor="middle" font-family="Inter, 'Helvetica Neue', Arial, sans-serif" font-weight="600" font-size="21" fill="${RANK[k]}">${k}</text></svg>`; },
  glass: (k, s) => `<svg width="${s}" height="${s}" viewBox="0 0 56 56"><defs><linearGradient id="gg${k}" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="${RANK[k]}" stop-opacity=".55"/><stop offset="1" stop-color="${RANK[k]}" stop-opacity=".12"/></linearGradient></defs><rect x="3" y="3" width="50" height="50" rx="16" fill="url(#gg${k})"/><rect x="3.5" y="3.5" width="49" height="49" rx="15.5" fill="none" stroke="#ffffff" stroke-opacity=".22"/><text x="28" y="36" text-anchor="middle" font-family="Inter, 'Helvetica Neue', Arial, sans-serif" font-weight="700" font-size="22" fill="#fff">${k}</text></svg>`,
  line: (k, s) => `<svg width="${s}" height="${s}" viewBox="0 0 56 56"><circle cx="28" cy="28" r="25" fill="none" stroke="${RANK[k]}" stroke-width="1.2"/><circle cx="28" cy="5" r="2.6" fill="${RANK[k]}"/><text x="28" y="35" text-anchor="middle" font-family="Georgia, 'Times New Roman', serif" font-size="22" fill="#E6F1FF">${k}</text></svg>`,
};

// ---- per-direction CSS ---------------------------------------------------------
const cut = (n) => `polygon(${n}px 0, 100% 0, 100% calc(100% - ${n}px), calc(100% - ${n}px) 100%, 0 100%, 0 ${n}px)`;
const css = {
  current: `
    .win{background:linear-gradient(120deg,#3DF2FF,#8B5CFF,#E04BFF99,#3DF2FF);padding:1.5px;clip-path:${cut(18)};filter:drop-shadow(0 0 6px #3DF2FF30)}
    .win>.in{background:linear-gradient(#151E40f0,#0E1530eb);clip-path:${cut(17.4)};padding:18px;position:relative}
    .win>.in:after{content:'';position:absolute;right:5px;top:5px;width:10px;height:10px;border-top:1.5px solid #3DF2FFb3;border-right:1.5px solid #3DF2FFb3}
    .lbl{font:600 11px monospace;letter-spacing:1.5px;color:#3DF2FF;text-transform:uppercase}.lbl:before{content:'';display:inline-block;width:7px;height:7px;background:#3DF2FF;transform:rotate(45deg);margin-right:10px}
    .btn{background:linear-gradient(120deg,#3DF2FF,#8B5CFF);padding:1.5px;clip-path:${cut(12)}}
    .btn>span{display:block;background:linear-gradient(90deg,#0f2a44,#21184a);clip-path:${cut(11.4)};padding:15px;text-align:center;font:600 14px monospace;letter-spacing:1.5px;text-transform:uppercase;color:#E6F1FF}
    .bar{height:6px;background:#223061;clip-path:${cut(3)}}.bar>i{display:block;height:100%;background:linear-gradient(90deg,#8B5CFF,#3DF2FF)}
    .fig{clip-path:${cut(10)};background:#151E40}`,
  halo: `
    .win{border-radius:22px;padding:1px;background:linear-gradient(140deg,#3DF2FF88,#8B5CFF44 40%,#22306100 70%,#8B5CFF66);box-shadow:0 0 24px #3DF2FF14}
    .win>.in{border-radius:21px;background:linear-gradient(#141c3cf2,#0d1430f2);padding:18px}
    .lbl{font:500 11px Inter,'Helvetica Neue',Arial,sans-serif;letter-spacing:1.4px;color:#7fdcf0;text-transform:uppercase}.lbl:before{content:'';display:inline-block;width:6px;height:6px;border-radius:50%;background:#3DF2FF;box-shadow:0 0 8px #3DF2FF;margin-right:9px;vertical-align:1px}
    .btn{border-radius:999px;padding:1px;background:linear-gradient(90deg,#3DF2FF,#8B5CFF);box-shadow:0 6px 22px #3DF2FF33}
    .btn>span{display:block;border-radius:999px;background:linear-gradient(90deg,#2bc6e0,#7a55f0);padding:15px;text-align:center;font:600 15px Inter,'Helvetica Neue',Arial,sans-serif;letter-spacing:.3px;color:#fff}
    .bar{height:6px;border-radius:9px;background:#1b2550}.bar>i{display:block;height:100%;border-radius:9px;background:linear-gradient(90deg,#8B5CFF,#3DF2FF);box-shadow:0 0 10px #3DF2FF88}
    .fig{border-radius:50%;background:radial-gradient(#1b2656,#111938);box-shadow:inset 0 0 0 1px #3DF2FF40}`,
  glass: `
    .win{border-radius:18px;background:linear-gradient(160deg,#ffffff14,#ffffff06);box-shadow:inset 0 1px 0 #ffffff22,0 10px 30px #00000055;backdrop-filter:blur(8px)}
    .win>.in{padding:18px}
    .lbl{font:600 12px Inter,'Helvetica Neue',Arial,sans-serif;color:#aab8d8}
    .btn{border-radius:14px;background:linear-gradient(90deg,#3DF2FF,#8B5CFF)}
    .btn>span{display:block;padding:15px;text-align:center;font:700 15px Inter,'Helvetica Neue',Arial,sans-serif;color:#061020}
    .bar{height:8px;border-radius:9px;background:#ffffff14}.bar>i{display:block;height:100%;border-radius:9px;background:linear-gradient(90deg,#8B5CFF,#3DF2FF)}
    .fig{border-radius:20px;background:#ffffff10}`,
  line: `
    .win{border-radius:14px;border:1px solid #2a3870}
    .win>.in{padding:18px;background:#0b1128}
    .win>.in{border-radius:13px}
    .lbl{font:500 11px Inter,'Helvetica Neue',Arial,sans-serif;letter-spacing:2px;color:#8A9BB8;text-transform:uppercase}
    .btn{border-radius:999px;background:#E6F1FF}
    .btn>span{display:block;padding:15px;text-align:center;font:600 15px Inter,'Helvetica Neue',Arial,sans-serif;color:#0A0F1E}
    .bar{height:3px;border-radius:3px;background:#223061}.bar>i{display:block;height:100%;border-radius:3px;background:#3DF2FF}
    .fig{border-radius:50%;border:1px solid #2a3870}`,
};
const SANS = "Inter,'Helvetica Neue',Arial,sans-serif";
const fontFor = { current: SANS, halo: "Inter,'Helvetica Neue',Arial,sans-serif", glass: "Inter,'Helvetica Neue',Arial,sans-serif", line: "Inter,'Helvetica Neue',Arial,sans-serif" };
const fig = (s) => `<div class="fig" style="width:${s}px;height:${s}px;display:flex;align-items:center;justify-content:center;flex:none"><svg width="${s * .7}" height="${s * .7}" viewBox="0 0 40 40" fill="none" stroke="#3DF2FF" stroke-width="2.2" stroke-linecap="round"><circle cx="9" cy="16" r="3"/><path d="M12 18 L30 22 M30 22 L34 30 M14 20 L12 29 M22 21 L24 29"/></svg></div>`;

const phone = (k) => {
  const f = fontFor[k];
  // The real app sets labels, numbers and buttons in monospace (labelLarge/Medium/Small) and headings/body in sans.
  const m = k === 'current' ? 'monospace' : f;
  const secondary = k === 'line' ? `<div style="margin:6px auto 0;text-align:center;border:1px solid #2a3870;border-radius:999px;padding:10px;color:#cfe0ff;font:500 13px ${f}">Daily check-in</div>`
    : k === 'halo' ? `<div style="margin:6px auto 0;text-align:center;border:1px solid #3DF2FF40;border-radius:999px;padding:10px;color:#9fdcec;font:500 13px ${f}">Daily check-in</div>`
    : k === 'glass' ? `<div style="margin:6px auto 0;text-align:center;background:#ffffff0f;border-radius:14px;padding:10px;color:#cfd8f0;font:600 13px ${f}">Daily check-in</div>`
    : `<div style="text-align:center;color:#8A9BB8;font:600 13px ${m};letter-spacing:1.5px;padding:8px">Daily check-in</div>`;
  const row = (n, sets) => `<div style="display:flex;align-items:center;gap:14px;padding:6px 0">${fig(40)}<div style="flex:1"><div style="color:#E6F1FF;font:500 14px ${f}">${n}</div><div style="color:#55627D;font:11px ${m}">${sets}</div></div></div>`;
  return `<div class="ph ${k}" style="width:360px;height:770px;border-radius:30px;overflow:hidden;position:relative;background:radial-gradient(120% 60% at 50% 0%,#1B1F52,#0A0F1E 55%,#04060C);font-family:${f}">
   ${k === 'current' ? `<div style="position:absolute;inset:0;background-image:linear-gradient(#22306155 1px,transparent 1px),linear-gradient(90deg,#22306155 1px,transparent 1px);background-size:24px 24px"></div>` : ''}
   <style>${css[k].replace(/(^|\})\s*\./g, `$1 .${k} .`)}</style>
   <div style="position:relative;padding:44px 20px 0;display:flex;flex-direction:column;gap:16px">
    <div style="color:#E6F1FF;font:600 ${k === 'current' ? 22 : 24}px ${f}">Good evening, Evren</div>
    <div style="display:flex;align-items:center;gap:14px">${badge[k]('C', 48)}
      <div style="flex:1;display:flex;flex-direction:column;gap:6px"><div style="color:#E6F1FF;font:600 13px ${m}">Rank C · Lv. 7</div><div class="bar"><i style="width:62%"></i></div><div style="color:#8A9BB8;font:11px ${m}">310 / 500 XP</div></div>
      <div style="text-align:center;color:#FFC857;font:600 13px ${f}">🔥<br>5</div></div>
    <div class="win"><div class="in"><div style="display:flex"><span class="lbl" style="flex:1">System</span><span style="color:#55627D;font:11px ${m}">2026-12-11</span></div>
      <div style="color:#E6F1FF;font:500 16px ${f};margin:12px 0">Today's quest is ready, Challenger.</div><div class="bar"><i style="width:34%"></i></div><div style="color:#8A9BB8;font:11px ${m};margin-top:6px">34% done</div></div></div>
    <div class="win"><div class="in"><span class="lbl">Next up</span>
      <div style="display:flex;align-items:center;gap:16px;margin:14px 0">${fig(84)}<div><div style="color:#E6F1FF;font:600 20px ${f}">Push-ups</div><div style="color:#8A9BB8;font:12px ${m};margin-top:4px">3 sets × 8 reps</div><div style="color:#3DF2FF;font:11px ${m};margin-top:4px">1 / 3</div></div></div>
      <div class="btn"><span>${k === 'current' ? 'CONTINUE' : 'Continue'}</span></div></div></div>
    <div style="color:#8A9BB8;font:${k === 'current' ? '600 11px monospace;letter-spacing:1.5px' : `500 12px ${f}`}">${k === 'current' ? '◆ THEN' : 'Then'}</div>
    ${row('Squats', '3 sets × 12 reps')}${row('Plank', '3 sets × 20 s')}
    ${secondary}
   </div></div>`;
};
const strip = (k) => `<div style="display:flex;gap:6px;justify-content:center;margin-top:14px">${Object.keys(RANK).map(r => badge[k](r, 52)).join('')}</div>`;
const titles = { current: ['Current', 'Cut corners, hexagon badge, uppercase mono buttons'], halo: ['1 · Halo', 'Rounded panels with a fine glowing edge, pill buttons, ring badge with XP arc'], glass: ['2 · Glass', 'Frosted cards, solid gradient buttons, soft rounded-square badge'], line: ['3 · Hairline', 'Flat dark, single hairlines, white pill button, ring + serif letter'] };
const col = (k) => `<div style="display:flex;flex-direction:column;align-items:center"><div style="color:#e8ecff;font:600 17px sans-serif;align-self:flex-start">${titles[k][0]}</div><div style="color:#9aa6cc;font:12px sans-serif;margin:4px 0 12px;align-self:flex-start;max-width:360px;min-height:30px">${titles[k][1]}</div>${phone(k)}${strip(k)}</div>`;
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ deviceScaleFactor: 2, viewport: { width: 1560, height: 960 } });
  await p.setContent(`<html><body style="margin:0;background:#05070f;padding:24px;display:flex;gap:28px">${['current', 'halo', 'glass', 'line'].map(col).join('')}</body></html>`);
  await p.screenshot({ path: path.join(__dirname, 'ui-directions.png'), fullPage: true }); await b.close();
})();
