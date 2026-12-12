# App icon concepts (2026-12-11)

## Final: XP Ring (2026-12-12)

Evren asked for "a good app icon ... a perfect app icon", with research first, and left the choice to Claude. This replaces the S3 Monogram.

![Final icon](icon-final.webp)

**The idea:** a bold S (S rank, the top of the F to S ladder) inside an XP ring. The ring has filled most of the way round, and its glowing head is still moving. It tells the app's story in one mark: everyone starts at zero and climbs to S. The ring is the same idea as the in-app rank badge, whose edge fills with XP.

**What the research said, and how the icon follows it:**
- **One bold symbol, no text, a strong silhouette at small sizes.** The S is thick (7.6 of 108 units) and the ring is 6 units wide. The old monogram's thin ring (1.8) and fine S faded out at 24 px.
- **Depth with restraint.** Gradients, soft light and glass are in, but with analogous colours rather than clashing ones. The app's violet to cyan is used along the ring, the S goes from white to cyan, the head glows, and a soft light sits behind the S.
- **Dark-first, and standing out in its category.** Fitness icons are mostly orange, green and red, so indigo with neon cyan and violet is easy to find on a home screen.
- **Android adaptive icon rules.** The layers are 108 dp and everything sits inside the 66 dp safe zone (ring outer radius 31), so no mask cuts it. There is a monochrome layer for themed icons (Android 13+): ring, head and S in one colour.
- **Google Play.** The listing icon is a 512 px full-bleed square without rounded corners or a shadow, because Play adds those itself.
- **The status bar** now has its own icon, `ic_notification`: the monochrome mark cropped to fill 24 dp.
- **Less noise.** The old background's grid became noise at small sizes, so it is gone. The background is now deep indigo lit from above, with a faint cyan glow low on the right.

Files:
- The launcher drawables in `android/app/src/main/res/drawable/` are the source of truth:
  - `ic_launcher_background.xml`, `ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml`;
  - `ic_notification.xml` for the status bar.
- `node build.js` writes `../mark.svg`, `../icon-background.svg` and `../app-icon-512.png` from the same numbers.
- `node render.js final` makes the sheet above; convert it to WebP.
- The splash screen, the boot screen and the Sign-in mark all use the launcher layers, so they change with it.

**Why not the other round 3 concepts** (sheet below, with the replaced monogram first):
- **R2 Rank Tile:** a tile inside the launcher's own tile looked nested and busy.
- **R3 Glass S:** the boldest, but on its own it says nothing about rank or progress.

![Round 3 concepts](icon-concepts-round3.webp)

Re-render that sheet with `node render.js round3` (the old monogram is kept as `monogram-2026-12-11.svg` for it).

Sources:
- [Android: adaptive icons](https://developer.android.com/develop/ui/views/launch/icon_design_adaptive)
- [Google Play icon design specifications](https://developer.android.com/google-play/resources/icon-design-specifications)
- [ManyPixels: icon design trends 2026](https://www.manypixels.co/blog/post/the-key-trends-in-icon-design-in-2022)
- [AppTweak: app icon design tips](https://www.apptweak.com/en/aso-blog/how-to-design-an-app-icon)
- [Apple HIG: app icons](https://developer-rno.apple.com/design/human-interface-guidelines/foundations/app-icons)

## Earlier final: S3 Monogram (Evren's pick, 2026-12-11; replaced 2026-12-12)

A flowing S in a fine ring. Its likeness to well-known S-in-circle icons was raised and accepted at the time.

## Round 2: an S at the centre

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
