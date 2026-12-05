# Slimeworks implementation / verification status

This repository is **new**. Previous Rebar Slimefun code, PRs, binaries, and test results are out of scope. The original initial LICENSE and README were preserved.

## Implemented in the initial integration branch (not yet in a tested release)

- [x] Slimeworks plugin entrypoint and Rebar registration, native slimeworks item IDs.
- [x] Rebar Guide > Slimeworks > Core / Addons > Slimeworks Core > all twenty category pages in the requested order.
- [x] Enhanced Crafting Table multiblock recognition (Crafting Table over Dispenser), click handler, shaped recipe dispatch and dispenser output preflight.
- [x] Gold Pan recipe and native Slimeworks Gold Pan/ Sifted Ore item registration.
- [x] Gold Pan gravel processing event path with documented chances.
- [x] Readable, separate multiblock and shaped-recipe guide pages.
- [x] Single named direct-install JAR Gradle target and CI workflow.
- [x] Unit tests for shaped recipe matching.

## Verification checklist

- [ ] GitHub Actions Java 25 compilation and JUnit tests pass on the exact branch head.
- [ ] Paper 26.3 + Rebar 0.46.1-26.3 startup, clean install, and /rebar guide navigation manually checked.
- [ ] Exact shaped recipe works; malformed/rotated/shifted layouts do not.
- [ ] Craft with full dispenser / full input stacks / rapid interactions / hoppers does not dupe or lose contents.
- [ ] Protection plugins, interactions canceled by claims, and Gold Pan gravel checks work.
- [ ] No incorrect drops after denied interactions.
- [ ] Resource pack Gold Pan and Sifted Ore models render in actual Minecraft 26.3 client.
- [ ] User-provided full pack contributor license permissions are cleared for public redistribution.
- [ ] Exactly two assets delivered on GitHub Release and no test/dev/source JARs attached.

## Planned next work

- Output Chest identity / behavior / inventory adjacency checks.
- Ore Washer spatial structure and meaningful Sifted Ore processing.
- Remaining twenty core categories in progression order; do not add unrelated content or addons yet.
- Infinity Expansion 2, Supreme, Fast Machines: postponed until functional core baseline.
- Migration tool: explicitly out of scope.

Known risk: Rebar addon APIs are unstable; compatibility is pinned. InvUI linkage and Paper server thread behavior require live validation.
