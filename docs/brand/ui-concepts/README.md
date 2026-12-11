# UI shape language: directions (2026-12-11)

**Picked: 1 · Halo** (Evren, 2026-12-11, after trying Hairline on the phone the same day), built in `android/core/designsystem`:
- `SystemWindow`: 22 dp rounded corners, a deep gradient fill, a fine cyan-to-violet edge and a soft glow (`Modifier.dropShadow`); `emphasis` brightens both.
- `SystemLabel`: spaced caps in soft cyan with a glowing dot.
- `GlowButton`: a cyan-to-violet gradient pill with a soft glow and white text.
- `LineButton`: an outline pill with a faint cyan edge.
- `RankBadge`: a ring like the S icon, with an arc for `progress` (XP into the level, or rank goals met) and a clean letter.
- `EnergyBar`: 6 dp, a violet-to-cyan fill with a glow.
- Exercise figures in Today's lists sit in round discs (`framed = true`).
- The backdrop is an indigo glow from the top.

Earlier pick, replaced: **3 · Hairline** (Evren, 2026-12-11):
- `SystemWindow`: 16 dp rounded corners and a 1 dp hairline; `emphasis` lights the hairline cyan.
- `SystemLabel`: spaced caps, no diamond.
- `GlowButton`: a light pill with dark text.
- `LineButton`: an outline pill.
- Chips: pills. The stepper buttons are circles.
- `RankBadge`: a thin ring with a dot and a serif letter.
- `EnergyBar`: a thin rounded line; short ladders show steps.
- Labels use sans, not monospace.
- The backdrop has no grid.
- The nav icons and the streak flame are softened.

Evren's feedback: the in-app buttons and the rank badge shapes aren't sleek. The cut-corner, edgy shapes feel unattractive. The goal is a sleeker, classier look that matches the S monogram icon (a flowing S in a fine ring).

These are **mockups** of the Today screen (HTML approximations of the real Compose screen) for choosing a direction. They are not pixel-exact. **Nothing in the app changes until Evren picks one.**

![UI directions](ui-directions.webp)

Each column shows the Today screen (greeting, rank/XP readout, System window, the Next up card with its main button, the "Then" list, the check-in button) and all six rank badges (E to S).

| | Direction | Buttons | Rank badge | Panels | Feel |
|---|---|---|---|---|---|
| | Current | Cut-corner plate, uppercase monospace | Hexagon | Cut corners, corner ticks, flowing edge | Angular, "HUD" |
| **1** | **Halo** | Pill with a cyan-to-violet gradient and soft glow | A fine ring, like the icon, with an XP arc around it and a clean letter | 22 dp rounded corners, a fine glowing gradient edge | Sleek and still clearly "System"; matches the S monogram |
| 2 | Glass | Solid gradient, 14 dp rounded corners, dark text | Rounded-square tile with a gradient fill | Frosted translucent cards, no border | Modern and friendly, closer to a typical iOS app |
| 3 | Hairline | White pill with dark text; outline pill for secondary actions | Thin ring with a small dot and a serif letter | Flat dark, single 1 dp hairline | Most restrained and "luxury"; the least game-like |

**Pick: 1, Halo.** It's the same visual language as the S monogram: a fine ring, soft glow and flowing gradient. It keeps the energy of the System look while dropping every sharp corner. The ring badge also shows progress to the next level at a glance.

Glass is the runner-up if Evren wants it softer and more mainstream. Hairline is the classiest, but it reads more like a finance app than a game.

Once a direction is picked, the build is mostly a design-system change in `android/core/designsystem`:
- `GlowButton`: the pill shape.
- `Controls` chips: rounded.
- `SystemWindow`: rounded corners and the new edge, with the corner ticks removed.
- `SystemLabel`: a dot marker instead of a diamond.
- `RankBadge`: the ring, with an optional XP arc.
- Progress bars: rounded.
- Exercise figure frames: circles.
- Button text: sentence case.

Screens use these components, so most of the app updates at once. Then the next test APK.

Re-render with `node render.js` (the pre-installed Playwright), then convert the PNG to WebP.
