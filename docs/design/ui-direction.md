# Obsidian: Rank Zero's look (2026-12-13)

Evren, 2026-12-13: "it's a system … we can't make something like a water park. So adjust the
whole UI to make it serious UI, but very sleek and classy and attractive in a very simple way."
This file is the design direction. Every Android UI change follows it and keeps it current. The
tokens live in `core/designsystem` (`theme/Color.kt`, `theme/Motion.kt`, `theme/Type.kt`,
`component/Surfaces.kt`).

## Where it comes from

| Look | When | Why it was dropped |
|------|------|--------------------|
| Hairline | 2026-12-11 | Thin lines on flat black: read like a finance app. |
| Halo | 2026-12-12 | Gradient boxes with glowing cyan-to-violet edges: felt awkward, too much glow. |
| Water | 2026-12-13 (#101) | Glass, bubbles, droplets and light shafts: playful, "a water park", not a System. |
| **Obsidian** | 2026-12-13 | Current. |

The game's voice is a System that speaks to the Challenger: calm, exact, a little cold, never
cute. The look follows it: dark, precise surfaces, crisp edges, one accent, strong type. It is
our own: no window frames, corner brackets, blue holographic panels or fonts borrowed from any
anime, game or webtoon. Keep the difference from Hairline: surfaces have depth (a faint gradient
and a lit top edge), the primary action is a solid accent, and emphasis can glow a little.

## Principles

1. **Quiet by default, bright where it matters.** One accent (cyan) carries meaning: the primary
   action, progress, the current tab, the selected answer. Everything else is greyscale.
2. **Surfaces, not decoration.** Panels are near-black with a 1dp edge whose top catches a little
   light. No glass, blur, bubbles, sparkles or textures.
3. **Glow only for emphasis.** The one panel that matters most (`emphasis`) gets a lit edge and a
   faint glow; primary buttons a soft halo. Normal panels have none.
4. **Type does the work.** Strong names and numbers, small spaced caps for panel labels, generous
   spacing. Layout and hierarchy make it attractive, not effects.
5. **Motion is purposeful.** Things ease into place quickly and stop; nothing bounces, wobbles or
   loops on everyday screens.

## Colour (`theme/Color.kt`)

| Token | Value | Use |
|-------|-------|-----|
| `Void` | #05070C | Screen background. |
| `Abyss` | #080B12 | Bottom of panels. |
| `Panel` / `PanelHigh` | #0B0F18 / #121826 | Panels; raised things inside them (the tab pill, chat messages). |
| `Line` / `Hairline` | #1B2331 / #283245 | Dividers and panel edges; outlines of quiet controls. |
| `FieldEdge` | #5B677B | A text field's edge at rest (focused: `Cyan`). The edge is what shows where to type, so it keeps 3:1 on every surface (WCAG 1.4.11): 3.5:1 on the backdrop, 3.3:1 on panels, 3.1:1 on `PanelHigh`. Buttons and chips keep `Hairline`: their words say what they are. |
| `Track` | #171E2B | Empty bars and rings. |
| `Cyan` | #5CCDEE | The accent. |
| `ButtonStart` → `ButtonEnd` | #6FD6F4 → #52C4EA | Primary button fill, with dark text `OnAccent` #041019. |
| `SoftCyan` | #8FBCD2 | Panel labels. |
| `Azure` | #3E7BE0 | Second accent in gradients and titles (bars run Azure → Cyan). |
| `TextPrimary` / `TextMuted` / `TextFaint` | #E9EEF6 / #8A95A8 / #758398 | Text. `TextFaint` is the dimmest text allowed: 5.2:1 on the backdrop, 5.0:1 on panels, 4.6:1 on `PanelHigh` (WCAG AA for small text is 4.5:1; it was #576274, 3.1:1, until #106). |
| `Success` / `Warning` / `Danger` | #3FD9A0 / #F2C14E / #F2556F | Done; safety notes and streaks; destructive. |

Rank colours (F to S) are unchanged; they tint rank badges.

## Surfaces (`component/Surfaces.kt`)

- `Modifier.panel(shape, emphasis)`: the panel fill (Panel → Abyss) and a 1dp edge, white 12% at
  the top fading into `Line`. `emphasis` swaps the edge for a cyan one lit from the top-left and
  adds the faint glow. `SystemWindow` is a panel with a label; `solid` puts an opaque base under
  it for windows over content (notices).
- `Modifier.outline(shape)`: 1dp `Hairline` edge. Secondary buttons, unselected chips, steppers,
  the chat composer.
- `Modifier.selectedFill(shape, color)`: 10% accent wash inside a 50% accent edge. Selected chips,
  my chat messages, signals, equipped titles, the share card's Rift tag.
- `Modifier.primaryFill(shape)`: the solid accent fill with a lit top edge and a soft halo.
- Backdrop (`systemBackdrop`): `Void` with a faint cool light from the top centre.

## Shape, type and spacing

- Corners: panels 16dp, buttons and steppers 14dp, chat messages 14dp, chips 12dp, tags 10dp.
  Round only for circles that mean something (avatars, figures, set markers, the tab dock).
  No cut corners.
- System font (no font files). Names and big numbers SemiBold; panel labels 11sp caps with 1.6sp
  tracking after a 4dp accent square.
- Panels: 20dp padding, 16dp between panels. Buttons at least 52dp high.

## Motion (`theme/Motion.kt`, `RzMotion`)

| Name | Spec | Use |
|------|------|-----|
| `enter` | 220 ms, fast-out-slow-in | Panels and notices: fade in and move up 8dp. |
| `press` | 90 ms | A pressed button sinks to 98%. |
| `release` | spring, damping 1, stiffness 900 | Straight back on release. |

- Screens opened on top: fade in and slide up a fourteenth of the screen (critically damped
  spring, stiffness 500); the screen beneath fades and eases back to 97%. Back reverses it.
- Tab dock: pages and the tab pill glide with critically damped springs; the pill stretches 16%
  while travelling and lifts 4% while a finger holds the dock.
- Rank-up: the new badge comes into focus once (600 ms, 80% → 100%). No particle effects.
- Progress fills ease out over 900 ms. The phone's remove-animations setting makes every
  transition instant.

## Dialogs (`component/SystemDialog.kt`)

Every question over a screen (sign out with unsaved training, delete the account, turn on AI,
leave a party or remove someone, report or block, adjust a set) is a `SystemDialog`, never
Material's `AlertDialog` (a 28dp sheet in Material's colours):

- A `solid` System window (16dp corners, the panel edge), 24dp clear of the screen's edges and at
  most 560dp wide. The window lays out its own margins, so the screenshot test draws it as a phone
  does; the platform still dims the screen, and Back or a tap beside the window closes it.
- Title in `titleLarge`; text in muted `bodyMedium`, or primary `bodyLarge` when there is no title
  (the text is then the question). Title, text and extra content (a stepper, a list of reasons
  with chevrons and hairline dividers) scroll when they don't fit; the buttons stay in view.
- The safe choice is an outline; the main one is solid cyan, or a red outline (`Danger` text, 50%
  `Danger` edge) when it deletes, leaves or blocks. They sit side by side at equal widths, the safe
  one first, when both labels fit on one line in half the row; otherwise they stack, the main one
  on top. Without a main action the safe choice spans the row.

## Menus (`component/SystemMenu.kt`)

A short list of choices that opens from a control (hold someone's chat message: Report, Block;
a member's options button: Remove from party) is a `SystemMenu` of `SystemMenuItem`s, never
Material's stock menu (a tinted sheet with a shadow):

- A raised matte panel: `PanelHigh`, a shade lighter than the panels it covers, so it reads as
  above them without a shadow; a crisp 1dp edge lit along the top (`RaisedEdge` in `Surfaces.kt`:
  the light, then `Hairline`, a step brighter than a panel's line); 12dp corners; 168 to 280dp
  wide.
- Rows at least 48dp tall in `titleSmall`, as Settings rows, 16dp from the sides. A choice that
  removes someone is `Danger` red with a red press ripple; the others are primary text with the
  cyan one.
- Material's menu still does the rest: it opens below its control (above when there is no room),
  with its short scale and fade, closes on Back or a tap outside, and takes a screen reader's
  focus.

## System prompts (`feature/intro/`)

The System speaks in one window at a time, centred on the backdrop, `emphasis` on (it is the
only panel on screen). Every line is laid out from the start and types into its place behind a
thin cyan caret, so nothing moves while it speaks; Yes / No are laid out too and fade up 6dp
when the question is complete. A tap anywhere finishes the typing; remove-animations shows
everything at once.

| Prompt | Lines | Timing |
|--------|-------|--------|
| First launch (signed out) | Headline 26sp, then a muted line, a divider, the question in cyan; No (outline) / Yes (primary). | 450 ms of dark, the window eases in, headline 30 ms/char, body 14 ms/char, question 28 ms/char, 240 ms between lines; about 4 s, skippable. |
| Daily | Date in the corner, a muted line, the question as the headline; No / Yes. | The window eases in (220 ms), the question types at 22 ms/char, choices 140 ms later: under a second. |

Answers swap in place (220 ms cross-fade) inside a slot sized for the longest answer. Yes on the
notice: "Accepted." and Begin Awakening. Yes on the daily question: the window fades out over
Home (200 ms). No: a one-line goodbye types in muted text, holds 600 ms, then the app closes.

## Performance rules

- Everything is plain fills, gradients and borders: no blur, `RenderEffect` or shaders, so
  Android 8 to 16 draw it the same.
- `dropShadow` only on the emphasised panel, primary buttons, rank badges, the sign-in mark and
  the dock. Nothing that moves carries a shadow (the tab pill has none).
- No loops on everyday screens; looping animations check `loopsAllowed()`.
- Record any new cost in `docs/android-optimisation/PLAN.md`.
