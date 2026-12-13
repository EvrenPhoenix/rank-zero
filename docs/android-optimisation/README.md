# Android optimisation: the shared plan

This folder is where every coding agent (Claude Code, Codex or any other) plans and tracks
performance work on the Rank Zero Android app. It is a **living plan**: it should always say
what the app costs today, what has been done, what is next and why.

## How to use it

1. **Before any Android work, read [`PLAN.md`](PLAN.md).** It lists the current baseline,
   the open opportunities in priority order and the decisions already made, so you neither
   undo a deliberate trade-off nor repeat a finished item.
2. **Update it as part of the change, in the same PR**, not as a separate chore:
   - you fixed an item: move it to *Done* with the PR number and the measured result;
   - you measured something: update *Baseline* (date, build, number, how);
   - you noticed a cost (a new loop, a heavy dependency, work on the main thread, a big
     asset): add it to *Opportunities* with area, impact and effort;
   - you chose a trade-off: add one line to *Decisions*.
   Even a pure UI or feature PR touches this when it changes a cost (for example a new
   animation, a new library or a new background job).
3. **Measure before and after** wherever possible ([`MEASURE.md`](MEASURE.md) says how, both
   in a cloud container without a phone and on a real device). Write the numbers down, even
   rough ones; "should be faster" is not a result.
4. **Never change how the app looks or behaves for the sake of speed** without the owner's
   OK. Screenshots (`ScreenshotTest`) and unit tests must stay green; a visual change needs
   re-recorded shots and a reason in *Decisions*.

## What is in here

| File | What it holds |
|------|---------------|
| [`PLAN.md`](PLAN.md) | The living plan: baseline, opportunities, done, next, decisions. |
| [`MEASURE.md`](MEASURE.md) | How to measure each area, with commands. |

## Areas we track

Startup (cold and warm, baseline profiles, lazy init) · rendering and jank (recomposition,
overdraw, animation cost) · memory and leaks · battery and background work · network and
sync · APK/AAB size (R8, resource shrinking) · low-end devices and older Android versions
(minSdk 26).

The app's design rules still apply (CLAUDE.md, "Android app"): effects stay in the draw phase,
looping animations check `loopsAllowed()`, nothing waits on the network, and the phone's
remove-animations setting is respected.
