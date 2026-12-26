<div align="center">

# ⚙️ Slimeworks

**A new industrial adventure for Minecraft, powered by Rebar.**

[![Development](https://img.shields.io/badge/status-early%20development-orange)](https://github.com/wickidcow/Rebar_Slimeworks)
[![Releases](https://img.shields.io/github/v/release/wickidcow/Rebar_Slimeworks?color=57a957)](https://github.com/wickidcow/Rebar_Slimeworks/releases)
[![Issues](https://img.shields.io/github/issues/wickidcow/Rebar_Slimeworks)](https://github.com/wickidcow/Rebar_Slimeworks/issues)

[Downloads](https://github.com/wickidcow/Rebar_Slimeworks/releases) · [Report a bug](https://github.com/wickidcow/Rebar_Slimeworks/issues/new) · [Development](https://github.com/wickidcow/Rebar_Slimeworks/pulls) · [bStats](#bstats)

</div>

## What is Slimeworks?

Slimeworks is an independent Minecraft addon built from the ground up for the Rebar ecosystem. Inspired by the familiar progression of Slimefun, it aims to bring resource processing, custom crafting, machines and automation to modern Minecraft without reusing Slimefun Legacy code.

## What we're building

- 📖 An intuitive in-game guide with familiar progression and recipes.
- ⚒️ Custom materials, tools and crafting stations.
- ⚙️ Machines, resource processing and industrial automation.
- 🎨 A dedicated resource pack for custom item visuals.
- 🚀 Performance-conscious architecture for busy multiplayer servers.

## Getting started

1. Install Rebar and any dependencies listed in the relevant release notes.
2. Download the Slimeworks JAR from [Releases](https://github.com/wickidcow/Rebar_Slimeworks/releases).
3. Place the JAR in your server's `plugins` directory and install the accompanying resource pack when provided.
4. Restart the server and explore Slimeworks through the Rebar guide.

> **Early development:** Features, recipes and compatibility may change. Test on a separate server before deploying to production.

## bStats

The [Slimeworks dashboard](https://bstats.org/plugin/bukkit/Slimeworks/36286) shows how many servers report Slimeworks usage and how many players are online across those servers.

[![Slimeworks server and player counts on bStats](https://bstats.org/signatures/bukkit/Slimeworks.svg)](https://bstats.org/plugin/bukkit/Slimeworks/36286)

To disable bStats for the whole server, set `enabled: false` in `plugins/bStats/config.yml` and restart the server.

## Feedback & contributions

Found a bug or have an idea? Open an [issue](https://github.com/wickidcow/Rebar_Slimeworks/issues). Include your Minecraft version, server software, plugin version and relevant logs when reporting problems.

---

<div align="center">

Developed and maintained by [wickidcow](https://github.com/wickidcow).

**Build. Process. Automate.**

</div>

---

## Developer and testing information

> **Development candidate — not a complete Slimefun replacement or a production-ready GitHub release.** Slimeworks is unofficial and is not endorsed by the original Slimefun developers.

## Current platform

- Minecraft Java / Paper **26.3**, Java **25**
- Upstream Rebar **0.47.0-26.3** (required; the previous 0.46 API is incompatible)
- Slimeworks core version **0.0.1** (candidate, not published)
- No Pylon, Slimefun4, or Slimefun Legacy runtime dependency
- No automatic Legacy item or world conversion
- Electricity is **not active**: internal bounded work-order, exact nine-slot ingredient preflight, machine-bound recovery evidence and tick-budget primitives exist, and Slimeworks now has its own inactive integer SW-EU allocation planner and bounded topology discovery contract. Rebar supplies item/block/guide APIs, not power; the old Rebar energy diagnostics are historical research, not a Core gate. No generators or power-consuming machines are registered, and ingredient snapshots are not yet durably escrowed. An inactive Paper TileState ownership/CAS prototype, unregistered lifecycle guard, and read-only reconciliation audit now test stale-replay rejection, exact before/after input evidence, and restart quarantine. No operator recovery command, automatic refund, live powered machine or crash-atomic inventory transaction is enabled. Existing playable manual Dispenser machines now reject any tile carrying future powered-machine installation or work-claim evidence, before their input/output writes. A test-only pristine-installation withdrawal may clear an exact unused UUID only while its loaded Dispenser is empty, unclaimed and free of foreign PDC; it never releases work items or blocks. Future placement additionally requires default-denied `slimeworks.machine.place` and exactly one enabled server-supplied claim-protection service; the policy has no active machine item or listener. A shared native item-placement identity check is applied to the playable Output Chest, and a dormant powered-machine placement preflight refuses copied models and unsupported carriers. Test-only placement provisioning now requires a fresh server-generated installation UUID on an empty, unclaimed Dispenser before any canonical ingredient claim can attach.
- Cargo Management is **not playable yet**: an inactive one-transfer planner checks loaded inventory ownership, authentic item identity and output capacity but has no item, listener, network, scheduler, persistent receipt or production inventory write. Real Cargo, GPS and programmable Android systems remain Core completion gates.
- Open the existing Rebar-backed Slimeworks guide with `/slimeworks open_guide` or `/sw open_guide` if the short alias is free; `/slimeworks` and `/sw` also work. Permission: `slimeworks.guide.open` (default allowed). The shortcut leads to the existing Core / Addons page, not a second guide folder.

The active source is in [draft PR #2](https://github.com/wickidcow/Rebar_Slimeworks/pull/2). [Foundation PR #1](https://github.com/wickidcow/Rebar_Slimeworks/pull/1) was closed as superseded after its unique historical research was preserved under `docs/foundation-audit/`; no duplicate runtime/guide was merged. The default `main` branch contains the landing page and license; gameplay remains in the draft until integration.

## Core milestone

The active draft now includes a growing Core catalog: the **Gold Pan**, **Sifted Ore**, native crafting stations and processing machines, metal components, rainbow blocks, talismans and Soulbound equipment. Crafting uses bounded inventory transactions, including a deterministic nine-slot shapeless ingredient allocator that preserves scarce ingredients when recipe predicates overlap; experimental mechanics remain separately gated. The original Gold Pan recipe and gravel probabilities remain available. The guide currently follows Rebar Guide → Slimeworks → Core / Addons → Slimeworks Core → all twenty requested categories. Addons are not represented as implemented gameplay.

A pure Java transaction planner checks every input slot, **its exact required ingredient quantity**, and output capacity before any inventory write. Native CI has verified real dispenser processing, an isolated vanilla hopper transfer into a chest, native PDC identity and item quantities across a full server restart, and synthetic player/claim-denial events. These do **not** replace connected-player testing, installed claim-plugin verification, standalone chunk-unload tests, real-client guide/model rendering, or representative load profiling. No performance or duplication-proof guarantee is made.

## Build and testing

Install **JDK 25**, **Gradle 9.1**, and **Python 3.13**. Run:

```bash
gradle --no-daemon clean test installationJar
```

Build outputs (side by side): `build/libs/Slimeworks-0.0.1.jar` (standalone, no outer ZIP) and `build/libs/SlimeworksResourcepack.zip` (the Minecraft resource pack). The source's GitHub Actions also checks the plugin descriptor and GPL notices, and starts/stops a clean Paper 26.3 server with Rebar to verify initialization. This is not the same as testing recipes with an actual Minecraft client.

New build runs now provide the plugin JAR directly without an extra download ZIP. See [direct release files](docs/RELEASE-ASSETS.md) for the two-file artifact and release workflow.

The eventual release must contain **exactly two installation assets**: `Slimeworks-0.0.1.jar` (directly installable JAR) and `SlimeworksResourcepack.zip` (separate resource pack). The owner-provided SlimeworksRPv0.0.2.zip is now the required build output. The staging script reproduces it byte-for-byte from the pinned previous source ZIP or copies the exact new source directly, and refuses a checksum mismatch. Its 565-entry item mapping and credits are inside that ZIP. Third-party artwork licensing remains distinct from the Java source GPL, and connected-client rendering still requires testing.

See [Core completion and addon handoff gates](docs/CORE-RELEASE-GATES.md), [platform compatibility](docs/PLATFORM.md), [implementation and verification checklist](docs/PROGRESS.md), [gameplay baseline](docs/REFERENCE-BASELINE.md), and [resource pack mapping](docs/RESOURCE-PACK.md).

## Licensing

Original source code and project documentation: **GNU GPL v3.0**; see [LICENSE](LICENSE) and [COPYRIGHT.md](COPYRIGHT.md). Third-party art retains its own rights. This repo does not copy Slimefun implementation code.
