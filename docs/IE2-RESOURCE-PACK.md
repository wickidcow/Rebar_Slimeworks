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

## Local two-file distribution

The exact expanded ZIP was generated and statically validated locally. The
GitHub connection does not provide a direct binary upload of that local
artifact, so it is not yet tracked in the repository. Place the provided
expanded ZIP at `release-assets/SlimeworksResourcepack-IE2.zip` or pass its
path explicitly:

```sh
gradle --no-daemon ie2AssetDistribution -Pslimeworks.ie2Pack=/path/to/SlimeworksResourcepack-IE2.zip
```

The task stages the standard direct-install JAR and verified expanded
`SlimeworksResourcepack.zip` in `build/ie2-assets/`. Ordinary CI still
stages the exact v0.0.2 pack. Do not substitute the expanded pack into the
Rainbow Shape preview JAR: that profile has a different paired digest and
requires an explicit combined rebuild.

No IE2 item registration or production gameplay is enabled by this artwork
extension.
