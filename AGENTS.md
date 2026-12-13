# AGENTS.md: working on Rank Zero

Instructions for coding agents (Codex and others) in this repository.

- **The project rules are in [`CLAUDE.md`](CLAUDE.md)** and apply to every agent, not only
  Claude: read it first, then [`docs/HANDOFF.md`](docs/HANDOFF.md) for the current state.
  That covers secrets (never commit or paste them), PRs into `main`, the owner's approval rules,
  game wording, the game engine mirror and the Android conventions.
- **Android performance:** before any Android change, read
  [`docs/android-optimisation/PLAN.md`](docs/android-optimisation/PLAN.md), and update it in the
  same PR whenever you measure something, fix an item or add a cost (a new animation, library,
  background job or startup work). How: [`docs/android-optimisation/README.md`](docs/android-optimisation/README.md);
  measuring: [`MEASURE.md`](docs/android-optimisation/MEASURE.md).
