// Final icon (S3 Monogram, picked by Evren 2026-12-11), rendered from docs/brand/mark.svg
// so the preview matches what ships (the launcher drawables mirror mark.svg).
const fs = require('fs'), path = require('path');
const mark = fs.readFileSync(path.join(__dirname, '..', 'mark.svg'), 'utf8').replace(/<svg[^>]*>|<\/svg>/g, '');
const S = 'M65.5,40.5 C62,33.5 46.5,33 43.5,41.5 C40.5,51 67.5,51.5 66,64.5 C64.5,76 45.5,76.5 41.5,67.5';
module.exports = {
 final: { name:'Rank Zero icon', idea:'Monogram: a flowing S in a fine ring', fg: mark,
  mono:`<circle cx="54" cy="54" r="30" fill="none" stroke="currentColor" stroke-width="2" opacity="0.8"/><path d="${S}" fill="none" stroke="currentColor" stroke-width="6.5" stroke-linecap="round"/>` },
};
