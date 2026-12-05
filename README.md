# Slimeworks

**Slimeworks** is a new, independently written addon for [Rebar](https://github.com/pylonmc/rebar). Its goal is a familiar Slimefun4 / Slimefun Legacy gameplay experience without requiring Slimefun or Slimefun Legacy on a fresh server.

> **Development candidate — not a complete Slimefun replacement or a production-ready GitHub release.** Slimeworks is unofficial and is not endorsed by the original Slimefun developers.

## Current platform

- Minecraft Java / Paper **26.3**, Java **25**
- Upstream Rebar **0.46.1-26.3** (required)
- Slimeworks core version **0.0.1** (candidate, not published)
- No Pylon, Slimefun4, or Slimefun Legacy runtime dependency
- No automatic Legacy item or world conversion

The active source is in [draft PR #2](https://github.com/wickidcow/Rebar_Slimeworks/pull/2); [PR #1](https://github.com/wickidcow/Rebar_Slimeworks/pull/1) is a separate guide foundation proposal. These must be reconciled before merging. The default `main` branch still contains only the original license and README until integration.

## Core milestone

The candidate registers the **Gold Pan** and **Sifted Ore**, plus a click-operated **Enhanced Crafting Table** multiblock (Crafting Table directly above Dispenser). Its 3×3 dispenser interface recognizes the shaped five-Stone-and-one-Bowl Gold Pan recipe. The Gold Pan processes gravel into Flint, Sifted Ore, Clay Ball or Iron Nugget using the published Slimefun4 probabilities. The Slimeworks section of the Rebar guide includes all twenty requested core category pages, with unimplemented content clearly separated.

A pure Java transaction planner checks every input slot, **its exact required ingredient quantity**, and output capacity before any inventory write. Native CI has verified real dispenser processing, an isolated vanilla hopper transfer into a chest, native PDC identity and item quantities across a full server restart, and synthetic player/claim-denial events. These do **not** replace connected-player testing, installed claim-plugin verification, standalone chunk-unload tests, real-client guide/model rendering, or representative load profiling. No performance or duplication-proof guarantee is made.

## Build and testing

Install **JDK 25** and **Gradle 9.1**. Run:

```bash
gradle --no-daemon clean test installationJar
```

Build outputs (side by side): `build/libs/Slimeworks-0.0.1.jar` (standalone, no outer ZIP) and `build/libs/SlimeworksResourcepack.zip` (the Minecraft resource pack). The source's GitHub Actions also checks the plugin descriptor and GPL notices, and starts/stops a clean Paper 26.3 server with Rebar to verify initialization. This is not the same as testing recipes with an actual Minecraft client.

New build runs now provide the plugin JAR directly without an extra download ZIP. See [direct release files](docs/RELEASE-ASSETS.md) for the two-file artifact and release workflow.

The eventual release must contain **exactly two installation assets**: `Slimeworks-0.0.1.jar` (directly installable JAR) and `SlimeworksResourcepack.zip` (separate resource pack). The owner-provided, repaired Slimeworks resource pack is staged at `release-assets/SlimeworksResourcepack.zip` in the active development branch and copied beside every build JAR. Its 565-entry item mapping and credits are inside that ZIP. Third-party artwork licensing remains distinct from the Java source GPL, and connected-client rendering still requires testing.

See [platform compatibility](docs/PLATFORM.md), [implementation and verification checklist](docs/PROGRESS.md), [gameplay baseline](docs/REFERENCE-BASELINE.md), and [resource pack mapping](docs/RESOURCE-PACK.md).

## Licensing

Original source code and project documentation: **GNU GPL v3.0**; see [LICENSE](LICENSE) and [COPYRIGHT.md](COPYRIGHT.md). Third-party art retains its own rights. This repo does not copy Slimefun implementation code.
