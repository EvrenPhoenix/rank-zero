# App icon concepts (2026-12-11)

## Final: S3 Monogram (Evren's pick, 2026-12-11)

The shipped icon is a flowing S in a fine ring (`docs/brand/mark.svg`, which the launcher drawables `ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml` mirror). Evren chose it over my S1 recommendation. The note below about its likeness to well-known S-in-circle icons was raised and accepted.

![Final icon](icon-final.webp)

Re-render with `node render.js final`.

## Round 2: an S at the centre (current direction)

After round 1, Evren asked for an icon with an S in the middle and a sleek, classy design. Same preview format as round 1.

![S-centred icon concepts](icon-concepts-s.webp)

| | Concept | Why it fits | At small sizes and when themed |
|---|---|---|---|
| **S1** | **Zero S**: an angular S held inside the angular zero. | Reads as System inside Rank Zero. The cut corners match the app's windows, the S glows like a System readout, and the "Zero" is still in the mark. | Cleanest at every size: a solid outline with one letter. The themed icon is two simple strokes. |
| S2 | **System Sigil**: a bold cut-corner S in a hairline System window with lit corner brackets. | The most "System": it looks like a window that has just materialised. | Strong at launcher size. The hairline frame fades at 24 px, leaving just the S, which still works. A bit busier than S1. |
| S3 | **Monogram**: a flowing S in a fine ring. | The most classic "classy" look, like a luxury monogram. | Very legible. But an S in a circle is close to well-known app icons (the Shazam and Skype marks), so it says less about Rank Zero and risks looking borrowed. |

**Pick: S1, Zero S.** It's sleek, keeps both ideas (S for System, the zero for Rank Zero) and has the cleanest silhouette, so it holds up best on any wallpaper and as a themed icon.

S2 is the runner-up if Evren wants it bolder and more techy.

A shield with an S inside was deliberately left out, because it is too close to a famous superhero emblem.

## Round 1

Evren's feedback: the current icon (a line crossing an O) doesn't look cool. Here are three concepts, rendered at launcher size before any of them is built. **Nothing is built until Evren picks one.**

![Icon concepts](icon-concepts.webp)

Columns, left to right:
- the adaptive icon;
- the home screen with a dark and a light wallpaper (circle and squircle masks);
- the themed (monochrome) icon on light and dark themes;
- small sizes: 36 px, 24 px and the white status-bar glyph.

All three keep the current background (dark navy glow with the System grid) and the violet-to-cyan palette, so the app's look stays the same.

| | Concept | Why it fits the "System" feel | At small sizes and when themed |
|---|---|---|---|
| **A** | **Rank Crest**: a rank crest with a clear zero at its heart. | Literally "Rank" + "Zero": the badge the System gives you, the same cut-corner geometry as the app's windows. The zero glows like a readout. | Strongest silhouette of the three. The shield and zero read even at 24 px, and the monochrome version is just two clean outlines. Risk: shields are common among security and VPN apps; the angular zero inside is what sets it apart. |
| B | **Rift**: a zero that is also a Rift, an opening split by a shard of light. | Uses the game's own word (Rift). The two brackets echo the System window corners, and the light reads as something about to open. | The most original and the most elegant. It reads as an opening or an eye more than a zero, so "Rank Zero" is less literal. Fine in monochrome, but the shard gets thin at 24 px. |
| C | **Ascent**: level-up chevrons rising inside the zero. | Starts at zero and climbs: the progression loop in one mark. | Reads well at launcher size. At 24 px the two chevrons merge a little, and in monochrome the dimmed lower chevron is lost (themed icons are single-colour). |

**Pick: A, Rank Crest.** It fixes the actual complaint: the zero is a clean, uncrossed zero. It says the app's name in one shape and survives every size and the themed icon best.

B is the runner-up if Evren wants something less literal and more mysterious.

Once a concept is picked, building it means:
- update `docs/brand/mark.svg` and `app-icon-512.png`, and the three launcher drawables (`ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`; the background stays);
- check that the glyph sits inside the 66 dp safe zone;
- re-render this sheet for the final version.

Regenerate a sheet with `node render.js round1` or `node render.js round2` (it uses the pre-installed Playwright; the concepts live in `round1.js` and `round2.js`), then convert the PNG to WebP.
