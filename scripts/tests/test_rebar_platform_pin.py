"""Fail closed when the compile/runtime/native-test platform pins diverge.

A Rebar register() descriptor change previously allowed compilation against one
release while smoke downloads expected another. Keep the explicit digest and
Paper build pairing independently audited before starting costly JVM boots.
This is an offline source consistency test, not a compatibility certification.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
PINNED_REBAR = "0.47.0-26.3"
REBAR_SHA256 = "89584970efa90c20658dbaf38b0631f2109ec2c0c23082406292af4ecd33ab30"
PINNED_PAPER = "26.3"
PINNED_BUILD = "273"
PAPER_SHA256 = "2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364"


def one(pattern: str, source: str, label: str):
    found = re.findall(pattern, source, flags=re.MULTILINE)
    if len(found) != 1:
        raise ValueError(f"{label}: expected exactly one pinned declaration, found {len(found)}")
    return found[0]


def verify(gradle: str, runtime: str, smoke: str, descriptor: str) -> None:
    property_version = one(r"^rebar\.version=([^\s#]+)$", gradle, "Gradle Rebar version")
    runtime_version = one(
        r'^\s*private static final String SUPPORTED_REBAR_VERSION = "([^"]+)";$',
        runtime, "Runtime Rebar version")
    tag, download_version = one(
        r"https://github\.com/pylonmc/rebar/releases/download/([^/\s]+)/rebar-([^/\s]+)\.jar",
        smoke, "Rebar release download")
    destination_version = one(
        r'^\s*-o "\$TMP/plugins/rebar-([^"/]+)\.jar"$',
        smoke, "Rebar download destination")
    digest, checksum_version = one(
        r'^\s*echo "([0-9a-f]{64})  \$TMP/plugins/rebar-([^"/]+)\.jar" \| sha256sum -c -$',
        smoke, "Rebar checked SHA-256")

    if any(v != PINNED_REBAR for v in
           (property_version, runtime_version, tag, download_version,
            destination_version, checksum_version)):
        raise ValueError("Compile/runtime/Rebar smoke versions diverged from the reviewed pin")
    if digest != REBAR_SHA256:
        raise ValueError("Rebar release SHA-256 changed without explicit review")

    minecraft_version = one(r"^minecraft\.version=([^\s#]+)$", gradle,
                            "Minecraft version")
    api_version, api_build = one(
        r"^paper-api\.version=([0-9]+\.[0-9]+)\.build\.([0-9]+)-stable$",
        gradle, "Paper API version")
    download_mc, download_build = one(
        r"https://fill\.papermc\.io/v3/projects/paper/versions/([0-9]+\.[0-9]+)/builds/([0-9]+)",
        smoke, "Paper test-server build")
    plugin_api = one(r"^api-version: '([^']+)'$", descriptor, "Paper plugin API version")
    paper_digest = one(
        r'^\[\[ "\$PAPER_SHA" == "([0-9a-f]{64})" \]\]$',
        smoke, "Paper test-server digest")

    if any(v != PINNED_PAPER for v in
           (minecraft_version, api_version, download_mc, plugin_api)):
        raise ValueError("Minecraft/Paper API/runtime declarations diverged")
    if api_build != PINNED_BUILD or download_build != PINNED_BUILD:
        raise ValueError("Paper API and test-server build numbers diverged")
    if paper_digest != PAPER_SHA256:
        raise ValueError("Paper build digest changed without explicit review")


class PlatformPinTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.sources = {
            "gradle": (ROOT / "gradle.properties").read_text(encoding="utf-8"),
            "runtime": (ROOT / "src/main/java/com/wickidcow/slimeworks/SlimeworksPlugin.java").read_text(encoding="utf-8"),
            "smoke": (ROOT / "scripts/native-startup-smoke.sh").read_text(encoding="utf-8"),
            "descriptor": (ROOT / "src/main/resources/paper-plugin.yml").read_text(encoding="utf-8"),
        }

    def test_current_pins_match_exact_verified_artifacts(self):
        verify(**self.sources)

    def test_version_path_and_digest_drift_are_rejected(self):
        examples = (
            ("Gradle dependency", "gradle", "rebar.version=0.47.0-26.3",
             "rebar.version=0.46.1-26.3"),
            ("runtime API contract", "runtime", '"0.47.0-26.3"', '"0.46.1-26.3"'),
            ("release URL", "smoke", "/download/0.47.0-26.3/", "/download/0.46.1-26.3/"),
            ("download output", "smoke", '-o "$TMP/plugins/rebar-0.47.0-26.3.jar"',
             '-o "$TMP/plugins/rebar-0.46.1-26.3.jar"'),
            ("Rebar checksum", "smoke", REBAR_SHA256, "0" * 64),
            ("missing checksum verification", "smoke", ' | sha256sum -c -',
             ' | cat'),
            ("Paper server build", "smoke", "/builds/273", "/builds/274"),
            ("Paper Gradle API", "gradle", "build.273-stable", "build.274-stable"),
            ("Paper plugin API", "descriptor", "api-version: '26.3'", "api-version: '26.4'"),
            ("Paper checksum", "smoke", PAPER_SHA256, "0" * 64),
        )
        for label, target, old, replacement in examples:
            with self.subTest(label=label):
                changed = dict(self.sources)
                self.assertIn(old, changed[target], f"Fixture stale: {label}")
                changed[target] = changed[target].replace(old, replacement, 1)
                with self.assertRaises(ValueError, msg=label):
                    verify(**changed)


if __name__ == "__main__":
    unittest.main()
