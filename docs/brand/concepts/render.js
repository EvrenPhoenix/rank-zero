const { chromium } = require('playwright');
const fs = require('fs');
const BG = fs.readFileSync(require('path').join(__dirname,'..','icon-background.svg'),'utf8').replace(/<svg[^>]*>|<\/svg>/g,'');
const defs = `
<linearGradient id="vc" x1="30" y1="84" x2="78" y2="24" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#8B5CFF"/><stop offset="1" stop-color="#3DF2FF"/></linearGradient>
<linearGradient id="cw" x1="40" y1="78" x2="68" y2="30" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#3DF2FF"/><stop offset="1" stop-color="#FFFFFF"/></linearGradient>
<filter id="gl" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="2.6"/></filter>`;
// each concept: colour glyph (fg) and monochrome glyph (mono, uses currentColor)
const set = process.argv[2] || 'round1';
const C = require('./' + set + '.js');
const icon = (c, size, shape, mono, theme) => {
  const r = shape==='circle' ? '50%' : shape==='squircle' ? '32%' : '22%';
  const inner = mono
    ? `<rect width="108" height="108" fill="${theme.bg}"/><g style="color:${theme.fg}">${c.mono}</g>`
    : `${BG}${c.fg}`;
  return `<div style="width:${size}px;height:${size}px;border-radius:${r};overflow:hidden;flex:none;box-shadow:0 2px 6px rgba(0,0,0,.35)"><svg viewBox="18 18 72 72" width="${size}" height="${size}"><defs>${defs}</defs>${inner}</svg></div>`;
};
const dummy = (col, size, r='50%') => `<div style="width:${size}px;height:${size}px;border-radius:${r};background:${col};opacity:.85;flex:none"></div>`;
const home = (c, wall, shape, mono, theme, label) => `
 <div style="background:${wall};border-radius:14px;padding:14px 12px 10px;width:250px">
  <div style="display:flex;justify-content:space-between;align-items:flex-start">
   ${[0,1,2,3].map(i => i===1
     ? `<div style="text-align:center">${icon(c,52,shape,mono,theme)}<div style="font:11px sans-serif;color:${label};margin-top:5px">Rank Zero</div></div>`
     : `<div style="text-align:center">${dummy(['#E8664A','#4A90E8','#5BBF6A','#F2C14E'][i],52, shape==='circle'?'50%':'32%')}<div style="font:11px sans-serif;color:${label};margin-top:5px">App</div></div>`).join('')}
  </div></div>`;
const DARK = 'linear-gradient(160deg,#1d2b4f,#3b1f4a 55%,#0d1220)';
const LIGHT = 'linear-gradient(160deg,#f4e9dc,#d9e7f5 55%,#eef3e4)';
const TL = {bg:'#DCE4F7', fg:'#1E3366'}, TD = {bg:'#26314F', fg:'#C9D6F7'};
const row = (k) => { const c = C[k]; return `
 <div style="display:flex;gap:16px;align-items:center;padding:14px 0;border-top:1px solid #2a3350">
  <div style="width:150px;color:#e8ecff;font:600 15px sans-serif">${c.name}<div style="font:400 12px sans-serif;color:#9aa6cc;margin-top:6px">${c.idea}</div></div>
  ${icon(c,132,'squircle',false)}
  <div style="display:flex;flex-direction:column;gap:8px">${home(c,DARK,'circle',false,null,'#fff')}${home(c,LIGHT,'squircle',false,null,'#222')}</div>
  <div style="display:flex;flex-direction:column;gap:8px">${home(c,LIGHT,'circle',true,TL,'#222')}${home(c,DARK,'squircle',true,TD,'#fff')}</div>
  <div style="display:flex;flex-direction:column;gap:10px;align-items:center">${icon(c,36,'circle',false)}${icon(c,24,'circle',false)}<div style="color:#fff;width:24px;height:24px"><svg viewBox="18 18 72 72" width="24" height="24">${c.mono}</svg></div></div>
 </div>`; };
const head = `<div style="display:flex;gap:16px;color:#9aa6cc;font:12px sans-serif;padding-bottom:6px">
 <div style="width:150px"></div><div style="width:132px">Adaptive icon</div><div style="width:274px">Home screen: dark / light wallpaper</div><div style="width:274px">Themed icon (monochrome): light / dark</div><div>Small: 36, 24, status bar</div></div>`;
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({deviceScaleFactor:2, viewport:{width:960,height:400}});
  const page = (keys, out) => `<html><body style="margin:0;background:#070a14;padding:18px 20px">${head}${keys.map(row).join('')}</body></html>`;
  await p.setContent(page(Object.keys(C))); await p.screenshot({path:require('path').join(__dirname, set === 'round1' ? 'icon-concepts.png' : 'icon-concepts-' + set + '.png'), fullPage:true});

  await b.close();
})();
