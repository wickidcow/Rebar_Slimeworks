# Slimeworks resource pack staged for every build

`SlimeworksResourcepack.zip` is the owner-provided **fixed Slimeworks core resource pack**, including the corrected armor-trim assets, 565 item definitions, internal item-ID mapping CSV, credits and the Slimeworks `pack.png`.

- Git SHA-1 blob: `07c35ac2ca8a92e3bbd9c573f93c8f36b07df302`
- SHA-256 ZIP: `714fe751ee52284b31b2f3c40a8b80c70631a4fca713e353fa4487042b7ab918`
- The plugin remains a normal, standalone `Slimeworks-<version>.jar`.
- `gradle jar`, `gradle build`, and `gradle installationJar` stage the pack beside the JAR in `build/libs/`.
- CI uploads the JAR directly (not inside an outer ZIP) and this resource pack ZIP as **two independent artifacts**. Release drafts attach the same two files.
- Do not extract the resource pack ZIP or copy it into the plugin JAR.
- The pack credits third-party creators. Artwork licenses are separate from the GPL-3.0 Java plugin; do not claim all art is GPL-3.0 or that public redistribution rights have been fully cleared.
