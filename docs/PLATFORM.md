# Slimeworks platform contract (2026-12-04)

This is a new, independent Rebar addon. No Slimefun or Slimefun Legacy dependency or code is shipped.

| Component | Pinned target | Source |
| --- | --- | --- |
| Stable Minecraft Java | 26.3 | Official launcher / Paper support |
| Paper server | 26.3 | https://papermc.io/downloads/paper |
| Paper API | 26.3.build.273-stable | https://docs.papermc.io/paper/dev/project-setup/ |
| Java | 25 | https://docs.papermc.io/paper/getting-started/ |
| Upstream Rebar runtime/API | 0.46.1-26.3 | https://github.com/pylonmc/rebar/releases/tag/0.46.1-26.3 |
| InvUI (provided by Rebar) | 2.5.1 | https://github.com/NichtStudioCode/InvUI |
| Build Gradle | 9.1.0 | GitHub Actions setup-gradle |
| Native namespace | slimeworks | No Slimefun aliases |

Run on Paper 26.3 and Rebar 0.46.1-26.3 (not the owner's older Rebar fork whose master is still pinned to Minecraft 26.2). Paper and compatible Paper forks may work, but Folia is **not** supported. No migration from Slimefun is implemented.

Minecraft 26.x Paper Maven API versions changed from legacy `-R0.1-SNAPSHOT` to `26.3.build.NNN-stable`; this project pins the verified stable build 273. CI on the first candidate revealed the old coordinate and it was replaced instead of suppressing the failure.

Upstream Pylon/Rebar documentation explicitly warns that addon APIs remain subject to breaking changes. The initial milestone is a narrow integration candidate until GitHub Actions and in-game tests pass.

Do not claim to support 26.4 or newer until official stable Minecraft, Paper, and Rebar support are verified and integration tests are rerun.
