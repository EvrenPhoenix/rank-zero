// Final icon ("XP Ring", 2026-12-12), rendered from docs/brand/mark.svg and icon-background.svg
// (written by build.js, which mirrors the launcher drawables), so the preview matches what ships.
const fs = require('fs'), path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, '..', f), 'utf8').replace(/<svg[^>]*>|<\/svg>/g, '');
module.exports = {
 final: { name: 'Rank Zero icon', idea: 'XP Ring: a bold S (S rank) inside an XP ring nearly full, its head still glowing',
  fg: read('icon-background.svg') + read('mark.svg'), mono: require('./build.js').mono },
};
