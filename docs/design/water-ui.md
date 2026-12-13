# Water: Rank Zero's look (2026-12-13)

Evren asked for a new direction on 2026-12-13: "clear water bubbles animations, and sleek kind
things", because the Halo look (gradient boxes with glowing cyan-to-violet edges) still felt
awkward. This file is the design direction. Every Android UI change follows it and keeps it
current. The tokens live in `core/designsystem` (`theme/Color.kt`, `theme/Motion.kt`,
`component/Glass.kt`).

## Research, in short

What feels premium:
- **Apple Liquid Glass (WWDC25).** Glass is a separate layer for controls, floating above
  content. It shows itself by how it bends and concentrates light (lensing, a bright rim,
  specular highlights), not by thick frosting. Colour is used sparingly in controls so content
  leads. Controls morph and flow out of each other instead of popping in.
- **Material 3 Expressive motion.** Physics springs, split into *spatial* springs (position and
  size, may overshoot a little) and *effects* springs (alpha and colour, never overshoot).
  Expressive spatial values: fast stiffness 800 / damping 0.6, default 380 / 0.8, slow
  200 / 0.8. Effects use damping 1.
- **Glass done well (NN/g, Axess Lab).** It works when text sits on a fill that is opaque enough
  for 4.5:1 contrast, the glass is used for a few layers rather than everything, and edges
  separate the layers. It looks cheap when every box is glass with a coloured glow, text floats
  over busy backgrounds, or blur stands in for hierarchy.

What made Halo feel awkward: every panel had the same glowing coloured outline (no hierarchy,
visual noise), the cyan-to-violet gradients were loud, the scan-line reveal and block cursor
read as a terminal, and the glows were costly to draw (`dropShadow` per panel).

Android constraints: real backdrop blur needs Android 12 (`RenderEffect`) and refraction shaders
need Android 13 (AGSL). The app supports Android 8, and live blur costs frames on mid-range
phones. Rank Zero's background is its own calm gradient, so **glass is drawn, not blurred**: a
translucent fill, a rim lit from above and a specular highlight, all cached draw calls that look
the same on every Android version and in the screenshot tests.

## Principles

1. **Deep, clear water.** Dark deep-water backdrop with light falling from the surface above.
   Dark keeps the System voice, the OLED-friendly palette and the app icon; the light makes it
   clear rather than black.
2. **Glass for layers, not for everything.** Panels are clear glass: no coloured outline and no
   glow. Only the one panel that matters most on a screen (`emphasis`) catches more light.
3. **Bubbles are the motif.** Round things (the tab bubble, rings, exercise discs, stepper
   buttons, label dots, switch thumbs) are clear bubbles: a bright rim and a small highlight.
4. **One accent: aqua into azure.** Aqua for action and progress; azure only as aqua's deeper
   end in gradients. Rank colours stay as they are (game meaning).
5. **Calm motion that answers touch.** Things rise into place, squish when pressed and wobble
   back once. Nothing loops on everyday screens; celebrations may release a short rise of
   bubbles that ends by itself.
6. **Legible first.** Text sits on fills dark enough for 4.5:1 (body) and 3:1 (large) contrast.
   The primary button uses dark text on bright water.

## Colour

| Token | Value | Use |
|-------|-------|-----|
| `Void` | `#02070F` | Deepest water: bottom of every screen, system bars. |
| `Abyss` | `#05111F` | Solid backgrounds behind sheets. |
| `Panel` / `PanelHigh` | `#0A1B2E` / `#0F2438` | Solid surfaces (dock base, fields). |
| `Line` / `Hairline` | `#1B3550` / `#23405C` | Dividers, neutral outlines. |
| `Track` | `#12283D` | Empty part of bars and rings. |
| `Cyan` (aqua) | `#4FE0EE` | The accent: progress, selected, links. |
| `SoftCyan` (foam) | `#9BE9F2` | Panel labels and secondary text on glass. |
| `Azure` | `#3F86F5` | Deep end of aqua gradients only. |
| `ButtonStart` / `ButtonEnd` | `#5BE7F2` / `#3A8BF2` | The primary droplet button. |
| `OnWater` | `#03192B` | Text and icons on the droplet. |
| `TextPrimary` / `TextMuted` / `TextFaint` | `#EAF6FF` / `#8CA3BA` / `#5A7389` | Text. |
| `Success` / `Warning` / `Danger` | `#45E6B0` / `#FFC857` / `#FF5C7A` | States. |

Glass (all white or aqua over the backdrop, so it adapts to what is behind it):
- **Fill:** white 7% at the top to 2.5% at the bottom, plus a faint diagonal sheen from the top
  left (white 4%, gone by 45%).
- **Rim (1dp):** white 34% at the top, 7% by a third, 3% by two thirds, aqua 20% at the bottom
  (light enters from above and gathers at the lower edge, like a drop).
- **Emphasis:** a brighter rim (white 50% and aqua 42%), a faint aqua light inside the top, and
  the screen's single soft aqua shadow.
- **Bubble:** a translucent body (aqua 16% to azure 10%), a rim (white 60% at the top to aqua
  45% at the bottom), a highlight band across the top (white 32% fading out) and a glint of
  aqua light along the bottom inside.

## Type and spacing

- System font (Roboto/Roboto Flex): no font files, so no extra APK size. Big numbers and names
  are SemiBold rather than Bold, and display text has less tracking (0.5sp instead of 1.5sp).
- Spaced caps stay only for small panel labels (11sp, 1.2sp tracking), in foam.
- Panels: 24dp corners, 20dp padding, 16dp between panels, 12dp inside. Pills fully rounded,
  52dp minimum height for buttons.

## Motion (`theme/Motion.kt`)

| Name | Spring | Use |
|------|--------|-----|
| `WaterMotion.rise` | damping 0.8, stiffness 200 | Panels and notices rising into place (16dp up, from 97% scale). |
| `WaterMotion.settle` | damping 0.8, stiffness 380 | Position and size changes: bubbles, selections. |
| `WaterMotion.wobble` | damping 0.55, stiffness 800 | Release after a press: one small wobble back. |
| `WaterMotion.press` | damping 1, stiffness 1600 | Squish on press (scale 0.96), no overshoot. |
| `WaterMotion.fade` | damping 1, stiffness 1600 | Alpha and colour. |

- Progress fills keep a 900 ms ease-out (overshoot would misstate progress).
- The tab bubble follows the finger with an exponential glide, stretches 28% along its travel
  and flattens 8% (it keeps its volume), then settles.
- Screens opened on top: fade in and rise a fourteenth of the screen (spring damping 0.85,
  stiffness 500); the screen beneath fades and eases back to 97%. Back reverses it.
- What stays still: text and icons inside a surface, the backdrop, the dock itself.
- The phone's remove-animations setting makes every transition instant. Celebration bubbles
  check `loopsAllowed()` and end on their own within about 4 s.

## Performance rules

- Glass and bubbles are `drawBehind`/`drawWithCache` calls with brushes built once per size: no
  blur, no `RenderEffect`, no shaders, so Android 8 to 16 draw them the same.
- At most one `dropShadow` per screen for the emphasised panel, plus the dock's static shadow.
  Moving things (the tab bubble) never carry a shadow, since a moving shadow is re-rendered every
  frame.
- No infinite loops on everyday screens; bounded celebration effects run in the draw phase only.
- Record any new cost in `docs/android-optimisation/PLAN.md`.

## Rollout

1. Design system and tab dock: colours, glass panels, droplet and glass buttons, bubble tab,
   bars, rings, badges, chips, switch, stepper, backdrop, rise-in. This changes every screen at once.
2. Per-screen details (#101): screens opened on top rise in and sink away on Back, with the
   screen beneath easing back to 97%; level-up, title and rank-up notices release a short rise
   of bubbles (`RisingBubbles`); the rank-up badge surfaces with a bubble's swell; chat bubbles,
   title pills and medallions, the share card, the send button and the rest timer use glass,
   bubbles and droplets (`Modifier.droplet`).
