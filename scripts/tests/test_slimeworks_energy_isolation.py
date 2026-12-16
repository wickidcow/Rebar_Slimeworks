"""Fail closed if Slimeworks Core electricity becomes a Rebar power adapter.

Rebar is still the item/guide framework, NOT the electricity provider.
Earlier electricity network probes are retained as historical diagnostic
source but no longer run in the native smoke. The new original integer
energy model has unit tests and stays inactive until owner/CAS integration.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
PRODUCTION = ROOT / "src/main/java/com/wickidcow/slimeworks"
NATIVE = ROOT / "src/nativeTest/java/com/wickidcow/slimeworks/nativetest/NativeChecks.java"
SMOKE = ROOT / "scripts/native-startup-smoke.sh"
BUILD = ROOT / ".github/workflows/build.yml"
TEST = ROOT / "src/test/java/com/wickidcow/slimeworks/SlimeworksEnergyNetworkTest.java"
ENGINE = PRODUCTION / "SlimeworksEnergyNetwork.java"


class IndependentEnergyTests(unittest.TestCase):
    def test_no_rebar_electricity_import_or_runtime_network_registration(self):
        forbidden = (
            "import io.github.pylonmc.rebar.electricity.",
            "ElectricityManager.addNode(",
            "ElectricityManager.tick(",
            "ElectricityManager.dontAutoTickNetworks(",
            "new ElectricProducerNode(",
            "new ElectricConsumerNode(",
            "new ElectricAcceptorNode(",
        )
        for file in PRODUCTION.glob("*.java"):
            source = file.read_text(encoding="utf-8")
            for symbol in forbidden:
                self.assertNotIn(symbol, source, f"{file.name} must not rely on Rebar electricity")

    def test_own_energy_units_and_bounded_graph_are_the_only_core_power_foundation(self):
        own = ENGINE.read_text(encoding="utf-8")
        self.assertIn("enum Kind { CABLE, GENERATOR, CAPACITOR, CONSUMER }", own)
        self.assertIn("MAX_COMPONENT_NODES = 256", own)
        self.assertIn("MAX_OPERATIONS = 8192", own)
        self.assertIn("UNKNOWN_TOPOLOGY", own)
        self.assertIn("BUDGET_EXCEEDED", own)
        self.assertIn("oneConnectedComponent", own)
        self.assertIn("consumed += consumer.demand()", own)
        self.assertNotIn("import org.bukkit.", own)
        self.assertNotIn("import io.github.pylonmc.rebar.", own)
        self.assertTrue(TEST.is_file(), "Own electricity requires mandatory JUnit regressions")

    def test_rebar_diagnostics_are_not_mandatory_for_slimeworks_core(self):
        native = NATIVE.read_text(encoding="utf-8")
        smoke = SMOKE.read_text(encoding="utf-8")
        self.assertNotIn("ElectricityNativeChecks.run(", native)
        self.assertNotIn("SLIMEWORKS_NATIVE_ELECTRICITY_PROBE_PASS", smoke)
        self.assertNotIn("SLIMEWORKS_NATIVE_REBAR_POWER_GATE_RECORDED", smoke)
        self.assertNotIn("SLIMEWORKS_REBAR_STORAGE_PROBE", smoke)
        self.assertNotIn("SLIMEWORKS_REBAR_COMPETING_LOAD_PROBE", smoke)
        build = BUILD.read_text(encoding="utf-8")
        self.assertRegex(build, r"gradle[^\n]*\btest\b", "Own energy JUnit must run in normal CI")


if __name__ == "__main__":
    unittest.main()
