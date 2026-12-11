// Round 2 (2026-12-11): S-centred concepts, after Evren asked for "an S in the middle, sleek and classy".
const angS = 'M63,39 L49,39 L44,44 L44,50 L49,54.5 L59,54.5 L64,59 L64,65 L59,70 L45,70';
const bigS = 'M64,40 L49,40 L44,45 L44,50.5 L49,54 L59,54 L64,57.5 L64,63 L59,68 L44,68';
const curS = 'M65.5,40.5 C62,33.5 46.5,33 43.5,41.5 C40.5,51 67.5,51.5 66,64.5 C64.5,76 45.5,76.5 41.5,67.5';
const frame = 'M41,33 L75,33 L75,67 L67,75 L33,75 L33,41 Z';
const glowS = (d, w) => `<path d="${d}" fill="none" stroke="#3DF2FF" stroke-width="${w + 5}" opacity="0.35" filter="url(#gl)"/><path d="${d}" fill="none" stroke="url(#cw)" stroke-width="${w}"/>`;
module.exports = {
 current: require('./round1.js').current,
 zeroS: {
  name:'S1 · Zero S', idea:'An S held inside the angular zero: System inside Rank Zero',
  fg:`<path d="M46,26 L62,26 L72,36 L72,72 L62,82 L46,82 L36,72 L36,36 Z" fill="#0B1030" fill-opacity="0.5" stroke="url(#vc)" stroke-width="4"/>${glowS(angS, 5)}`,
  mono:`<path d="M46,26 L62,26 L72,36 L72,72 L62,82 L46,82 L36,72 L36,36 Z" fill="none" stroke="currentColor" stroke-width="4"/><path d="${angS}" fill="none" stroke="currentColor" stroke-width="5"/>`},
 sigil: {
  name:'S2 · System Sigil', idea:'A bold cut-corner S in a hairline System window',
  fg:`<path d="${frame}" fill="none" stroke="url(#vc)" stroke-width="2" opacity="0.9"/>
      <path d="M33,49 L33,41 L41,33 L49,33 M59,75 L67,75 L75,67 L75,59" fill="none" stroke="#3DF2FF" stroke-width="3.5"/>${glowS(bigS, 6.5)}`,
  mono:`<path d="${frame}" fill="none" stroke="currentColor" stroke-width="2" opacity="0.6"/>
      <path d="M33,49 L33,41 L41,33 L49,33 M59,75 L67,75 L75,67 L75,59" fill="none" stroke="currentColor" stroke-width="3.5"/><path d="${bigS}" fill="none" stroke="currentColor" stroke-width="6.5"/>`},
 monogram: {
  name:'S3 · Monogram', idea:'A flowing S in a fine ring: the classic luxury monogram',
  fg:`<circle cx="54" cy="54" r="30" fill="none" stroke="url(#vc)" stroke-width="1.8" opacity="0.85"/>
      <path d="${curS}" fill="none" stroke="#3DF2FF" stroke-width="11" stroke-linecap="round" opacity="0.35" filter="url(#gl)"/>
      <path d="${curS}" fill="none" stroke="url(#cw)" stroke-width="6.5" stroke-linecap="round"/>`,
  mono:`<circle cx="54" cy="54" r="30" fill="none" stroke="currentColor" stroke-width="1.8" opacity="0.7"/><path d="${curS}" fill="none" stroke="currentColor" stroke-width="6.5" stroke-linecap="round"/>`},
};
