# Slimeworks platform contract (2026-12-14)

This is a new, independent Rebar addon. No Slimefun or Slimefun Legacy dependency or code is shipped.

| Component | Pinned target | Source |
| --- | --- | --- |
| Stable Minecraft Java | 26.3 | Official launcher / Paper support |
| Paper server | 26.3 | https://papermc.io/downloads/paper |
| Paper API | 26.3.build.273-stable | https://docs.papermc.io/paper/dev/project-setup/ |
| Java | 25 | https://docs.papermc.io/paper/getting-started/ |
| Upstream Rebar runtime/API | 0.47.0-26.3 | https://github.com/pylonmc/rebar/releases/tag/0.47.0-26.3 |
| InvUI (provided by Rebar) | 2.5.1 | https://github.com/NichtStudioCode/InvUI |
| Build Gradle | 9.1.0 | GitHub Actions setup-gradle |
| Native namespace | slimeworks | No Slimefun aliases |

Run on Paper 26.3 and upstream Rebar 0.47.0-26.3. Slimeworks explicitly refuses to enable with an older Rebar runtime: Rebar 0.47 changed the Java signature of `RebarItem.register` and reordered `RebarBlock.register`. Rainbow item/block association now uses `RebarItemRegistrationContext.withBlock`; native CI checks Core and preview families. Do not replace the pinned runtime with an older Rebar fork or run this candidate on AlbionMC production. Compatible Paper forks may work, but Folia is **not** supported. No migration from Slimefun is implemented.

Minecraft 26.x Paper Maven API versions changed from legacy `-R0.1-SNAPSHOT` to `26.3.build.NNN-stable`; this project pins the verified stable build 273. CI on the first candidate revealed the old coordinate and it was replaced instead of suppressing the failure.

Upstream Pylon/Rebar documentation explicitly warns that addon APIs remain subject to breaking changes. The initial milestone is a narrow integration candidate until GitHub Actions and in-game tests pass.

Do not claim to support 26.4 or newer until official stable Minecraft, Paper, and Rebar support are verified and integration tests are rerun.

## CI platform-pin drift guard

The dependency declaration, supported runtime API version, official Rebar release URL, exact downloaded JAR name and reviewed SHA-256 must agree before any native Paper boot. The corresponding Minecraft/Paper API version, native server build, descriptor API version and Paper binary SHA-256 must agree too. `scripts/tests/test_rebar_platform_pin.py` runs in the existing dependency-free Python unittest discovery step, with deliberately mismatched version/path/digest cases to prove the gate fails closed.

The reviewed candidate remains **Paper 26.3 build 273 + Java 25 + upstream Rebar 0.47.0-26.3**. Changing this pin requires a fresh dependency and API qualification, updated exact file hashes, tests and native clean-restart validation. Matching pins is not proof of Folia, Minecraft 26.4, installed claims, real-player mechanics or electricity conservation; those remain separate release gates.
