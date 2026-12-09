# Slimeworks resource pack staged for every build

The December 6 owner upload **SlimeworksRPv0.0.2.zip** supersedes the prior
pack as the required output `build/libs/SlimeworksResourcepack.zip`.

- Required SHA-256: `8c01bc299c50f69df6ca9ed814d7bbb180e25e41f6e6d2f97d725b7cbd5f892f`
- 2,724 ZIP entries, 2,100 JSON documents, 565 mapped item IDs.
- The checked-in binary currently remains the previous pinned input (blob
  `07c35ac2ca8a92e3bbd9c573f93c8f36b07df302`). The Python staging script
  reproduces the new owner archive byte-for-byte, or accepts the exact new
  binary directly if it replaces the source file. No stale pack is published.
- The owner archive contains the head GUI sizing correction but does not
  include the previous extra armor-trim compatibility files. No prototype
  slab/stair assets are in this upload. Do not silently combine the packs.
- All installation builds require Python 3.13, and emit exactly the standalone
  JAR and separate resource pack ZIP. Use `-Pslimeworks.python=python3` if
  needed on Linux. Reconstruction fails closed if compression/runtime differences
  alter the required SHA-256; replace the input ZIP with the exact owner archive
  in that case.
- Third-party artwork rights remain separate from the source-code GPL;
  successful static checks do not establish client rendering or redistribution
  permission.
