# InfinityExpansion2 artwork extension

This is an asset-only preparation for the future independently implemented
Slimeworks IE2 module. It is not a port of the Java/Kotlin addon.

## Exact owner-supplied sources

- Core v0.0.2 ZIP: SHA-256 `8c01bc299c50f69df6ca9ed814d7bbb180e25e41f6e6d2f97d725b7cbd5f892f`.
- `Slimefun 1.21.5+ v2.4(1).zip`: SHA-256 `5fa7b0b2ff998e5acd51e3f2c2f4262eff2cda0581c7030069d2b790cc386af9`; original modern IE2 item selectors.
- `SlimefunLegacyRP-IE2-test.zip`: SHA-256 `94b209a6cbe6ffaa531330dbe332bbd46b7f11fbf947cb6b987eb8ba9932c7ac`; corrected IE2 models and texture artwork.
- Expanded `SlimeworksResourcepack-IE2.zip`: SHA-256 `1e24de8194bb3f4c06678e08fa1c415dbcb65c6b24f716910c3490beb5645be7`; 1,695,470 bytes, 3,210 ZIP entries.

## Scope

Preserve all 565 core mapping rows and original runtime member bytes except
the two Minecraft atlas documents (append-only texture registration) and the
mapping CSV (append-only rows). Import all 357 IE2 artwork files, add 125 direct
item-model definitions and three equipment assets; add an import report.
The 125 new identifiers retain the original lowercase IE_ prefix as
`slimeworks:ie_*`. Numeric mapping reservations 2303000–2303124 are
documentation only, not legacy routing. Data cards intentionally reserve
PAPER as their proposed carrier instead of multiple wearable chestplates.
The report records original carriers. Infinity equipment reserves
`slimeworks:ie2_infinity` for the future EQUIPPABLE component.
Dynamic legacy oscillator alias collapses to target-specific IDs. Five
unrouted model variants are retained as assets, not claimed as gameplay items.
No vanilla item dispatcher, unrelated addon namespace, or legacy Java
implementation is imported. Credits in the base and model author metadata
are retained; licensing and connected-client rendering need separate review.

## Normal two-file distribution and combined preview

The exact expanded ZIP has been generated locally. It is not yet tracked in
GitHub. For an authorized local build, put the provided expanded ZIP in
`release-assets/SlimeworksResourcepack-IE2.zip` (or explicitly pass
`-Pslimeworks.ie2Pack=/path/to/SlimeworksResourcepack-IE2.zip`).

```sh
gradle --no-daemon clean test installationJar
gradle --no-daemon rainbowPreviewDistribution
```

Every standard build now selects the exact reviewed IE2 input when present,
checks its checksum and the original core member/mapping preservation, and
outputs just the standard JAR and `build/libs/SlimeworksResourcepack.zip`.
An invalid file or an explicitly requested missing input fails. If the default
input is absent, the original v0.0.2 pack is staged with a clear notice.
The existing `ie2AssetDistribution` task is a compatibility alias requiring
the expanded ZIP and uses the same two standard output paths.

The Rainbow preview adds its 8 inventory mappings and 688 render definitions
to whichever verified base was selected. Its own JAR embeds the digest of the
combined pack; do not mix it with a previous preview JAR. CI and release
verification check the selected source rather than accepting arbitrary pack
hashes. Test both the ordinary and expanded paths before distribution.
The original artwork is third-party; confirm redistribution permission before
committing it to a public repository or publishing releases. No IE2 item
registration or production gameplay is enabled by this artwork extension.

## December 7: broader Legacy addon artwork

The owner-supplied `SlimefunLegacyRP-v84-Addon-Expansion-TEST(1).zip`
(SHA-256 `225b62a8ee1c02386a02b50435719a2ce5eeb069a9633909dbe87401d13a131d`)
was imported into the exact approved ordinary IE2 pack without replacing
any existing model, dispatcher, pack metadata or existing mapping row.
The matching Legacy item-models mapping was used to identify direct items.
The expanded ZIP has SHA-256 `beb721d5b8072c9bdf69a67ec1b33cdf26183ca437c2c4f6b23583bba0b317ec`, 11,195 entries,
2,515 mappings (1,825 new), 1,846 new unique PNG files, 60 animation
metadata files and 4,252 imported models. Source paths, skipped broken
models (16) and multiple-carrier candidates (153) are documented in
`docs/legacy-addon-import-report.json` inside the ZIP.
All additions use the Slimeworks namespace; numeric reservations are
documentation only. New item carrier proposals require gameplay verification.
Unrelated merged plugin namespaces were excluded; no gameplay is imported.

Place the exact ZIP at `release-assets/SlimeworksResourcepack-Addon-Expansion.zip`
for normal builds, or supply its path using `-Pslimeworks.ie2Pack=/path/to/pack.zip`.
The normal selection prefers the expanded pack if present; otherwise the
previous IE2/core fallback remains explicit. Unknown or invalid input is
rejected. Preview generation retains separate digest pairing and eight
reserved shape mappings (2,523 total for this source).
The binary is available as a local artifact, not yet repository-tracked.
Public redistribution clearance and actual client rendering remain open.
