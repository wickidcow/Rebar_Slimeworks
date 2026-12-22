"""Run against a temporary copy of a prepared disposable, isolated Paper fixture."""
import argparse
import json
import re
from contextlib import contextmanager, nullcontext
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

if __package__:
    from .client import HOST, PORT, PLAYER, PLAYER_ID, PEER, PEER_ID
else:
    from client import HOST, PORT, PLAYER, PLAYER_ID, PEER, PEER_ID

HERE = Path(__file__).resolve().parent


def phase(root, name, *, duo=False, save="both", deposit=False, slot=1, interrupt=False,
          stop_after_claim=False, stop_after_write=False, cancel_click=False, full=False,
          interfere=False, frames=False, world_first=False):
    target = "RECOVER PASS" if name == "verify" else "CRASH-LAB " + name
    if cancel_click and name == "verify":
        target = "VETO PASS"
    if stop_after_write and name == "reconcile":
        target = "CRASH-LAB reconcile before world save"
    if (interrupt or interfere or stop_after_claim or stop_after_write) and name == "verify":
        target = "QUARANTINE PASS"
    log = root / (name + ".log")
    client = peer = None
    replay_observed = False
    with log.open("wb") as output:
        options = []
        if duo:
            options = [f"-Dsw.interrupt={str(interrupt).lower()}", f"-Dsw.stopAfterClaim={str(stop_after_claim).lower()}",
                       f"-Dsw.stopAfterWrite={str(stop_after_write).lower()}",
                       f"-Dsw.full={str(full).lower()}", f"-Dsw.interfere={str(interfere).lower()}",
                       f"-Dsw.cancelClick={str(cancel_click).lower()}"]
            if name == "withdraw":
                options.extend([f"-Dsw.worldFirst={str(world_first).lower()}",
                                f"-Dsw.deposit={str(deposit).lower()}", f"-Dsw.slot={slot}", "-Dsw.save=" + save])
        server = subprocess.Popen(["java", "-XX:ActiveProcessorCount=3", "-Xmx1500M",
                                   "-Dsw.fixture=" + name, "-Dterminal.jline=false",
                                   "-Dterminal.ansi=false", *options, "-jar", "paper.jar", "nogui"],
                                  cwd=root, stdin=subprocess.DEVNULL, stdout=output, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + (200 if name == "load" else 120)
            with log.open(errors="replace") as lines:
                pending = ""
                while time.monotonic() < deadline:
                    pending += lines.readline()
                    if not pending.endswith("\n"):
                        if server.poll() is not None:
                            raise RuntimeError("server stopped before " + target)
                        time.sleep(0.025)
                        continue
                    line, pending = pending.rstrip(), ""
                    if "Done (" in line and client is None:
                        probe = ["--frames"] if frames and name in ("reconcile", "verify") else []
                        client = subprocess.Popen([sys.executable, HERE / "client.py", name, *probe])
                        if duo:
                            role = "slot8" if slot == 8 and name == "withdraw" else "peer"
                            peer = subprocess.Popen([sys.executable, HERE / "client.py", name, role, *probe])
                    if "Slimeworks prevented a stale login inventory transfer" in line:
                        replay_observed = True
                    if "WorkshopCheck]" in line or "AssertionError" in line or "stale login inventory" in line:
                        print(name, line, flush=True)
                    if "AssertionError" in line or "ERROR]: [WorkshopCheck]" in line:
                        raise RuntimeError(line)
                    if "[WorkshopCheck] " + target in line and client is not None:
                        if not duo and name in ("reverse", "verify") and not replay_observed:
                            raise RuntimeError("Crash missed the lastWorld mismatch. Repeat the test.")
                        if name == "verify":
                            if server.wait(timeout=45) != 0:
                                raise RuntimeError("unclean final shutdown")
                        else:
                            if client.poll() is not None or (peer and peer.poll() is not None):
                                raise RuntimeError("client disconnected before crash")
                            server.kill()
                            server.wait(timeout=20)
                        return
            raise TimeoutError(target)
        finally:
            for child in (client, peer, server):
                if child and child.poll() is None:
                    child.kill()
                    child.wait()


def check_checkpoint(lines, save, world_first):
    """Verify actual save calls and their order independently of the recovered counts."""
    expected = [save, "gap"]
    if save == "both":
        expected = ["world", "gap", "player"] if world_first else ["player", "gap", "world"]
    events = []
    ticks = []
    for line in lines:
        message = line.partition("[WorkshopCheck] ")[2].strip()
        if not message.startswith(("HANDOFF saved", "HANDOFF gap")):
            continue
        match = re.fullmatch(r"HANDOFF (?:saved=(player|world)|(gap)) tick=(\d+)", message)
        if not match:
            raise RuntimeError("Malformed checkpoint evidence: " + message)
        events.append(match[1] or match[2])
        ticks.append(int(match[3]))
    if events != expected or ticks[1] - ticks[0] < 10 or (save == "both" and ticks[2] < ticks[1]):
        raise RuntimeError(f"Unexpected checkpoint events {events} at {ticks}, expected {expected}")


def check_recovery(lines, name, save, deposit, slot, *, cancelled=False, interrupted=False,
                   stopped_claim=False, stopped_write=False, conflict=False):
    """Compare the stopped child's evidence without supplying its expected outcome."""
    actual = []
    for line in lines:
        message = line.partition("[WorkshopCheck] ")[2].strip()
        if message.startswith(("HANDOFF restored ", "HANDOFF settled ", "STOCK quarantine ")):
            actual.append(message)
    verifying = name == "verify"
    quarantined = interrupted or (verifying and (stopped_claim or stopped_write or conflict))
    held = (save != "world" and not cancelled) != deposit
    if quarantined:
        state = "QUARANTINE"
    elif cancelled or (verifying and save == "world"):
        state = "UNCHANGED"
    elif verifying or save == "both":
        state = "COMMITTED"
    else:
        state = "CLEAR_STALE_SLOT" if held else "RETURN_ESCROW"
    expected = [f"HANDOFF restored slot={slot} deposit={str(deposit).lower()} state={state}"]
    if quarantined:
        tray = (save == "player") != deposit
        expected.append(f"STOCK quarantine held={str(held).lower()} tray={str(tray).lower()}")
    elif not (stopped_claim or conflict):
        expected.append(f"HANDOFF settled held={str(held).lower()}")
    if actual != expected:
        raise RuntimeError(f"Unexpected {name} ownership evidence: {actual}, expected {expected}")


def run(seed, plugin, classpath, duo=False, save="both", deposit=False, capacitor=False,
        stock_only=False, interrupt=False, stop_after_claim=False, stop_after_write=False,
        cancel_click=False, full=False, interfere=False, *, stock_slot=None, world_first=False):
    if world_first and (not duo or save != "both"):
        raise ValueError("--world-first requires --duo --save both")
    expected = {"server-ip": HOST, "server-port": str(PORT), "white-list": "true",
                "online-mode": "false", "network-compression-threshold": "-1", "level-name": "slimeworks"}
    properties = dict(line.split("=", 1) for line in (seed / "server.properties").read_text().splitlines()
                      if "=" in line and not line.startswith("#"))
    whitelist = json.loads((seed / "whitelist.json").read_text())
    allowed = [{"name": PLAYER, "uuid": str(PLAYER_ID)}]
    if duo:
        allowed.append({"name": PEER, "uuid": str(PEER_ID)})
    if any(properties.get(k) != v for k, v in expected.items()) or whitelist != allowed:
        raise ValueError("Private fixture settings and matching test allowlist required")
    if any(p.is_symlink() for p in seed.rglob("*")):
        raise ValueError("Use a standalone seed without external links")
    with tempfile.TemporaryDirectory(prefix="sw-connected-") as temp:
        root = Path(temp) / "paper"
        shutil.copytree(seed, root, ignore=shutil.ignore_patterns("commands", "session.lock", "logs"))
        classes = Path(temp) / "classes"
        classes.mkdir()
        sources = [HERE / "WorkshopCheck.java"]
        if duo:
            sources = [HERE / "duo" / "WorkshopCheck.java", HERE / "duo" / "Handoff.java"]
        if stock_only:
            (root / "plugins").mkdir(exist_ok=True)
            if any((root / "plugins").iterdir()) or list(root.glob("slimeworks*")):
                raise ValueError("Stock mode requires a fresh seed without plugins or worlds")
            (classes / "paper-plugin.yml").write_text(
                "name: WorkshopCheck\nmain: check.StockCheck\napi-version: '26.3'\nversion: '1'\n")
            sources[0] = HERE / "duo" / "StockCheck.java"
            package = HERE.parents[1] / "src/main/java/com/wickidcow/slimeworks"
            sources.extend([package / "CoexistenceTransfer.java", package / "CoexistenceTransferJournal.java",
                            package / "CoexistenceTransferGuard.java"])
        else:
            shutil.copy2(HERE / "paper-plugin.yml", classes)
            shutil.copy2(plugin, root / "plugins/Slimeworks.jar")
        subprocess.run(["javac", "-proc:none", "-cp", classpath, "-d", classes, *sources], check=True)
        subprocess.run(["jar", "cf", root / "plugins/WorkshopCheck.jar", "-C", classes, "."], check=True)
        if duo:
            slot = 8 if capacitor else (stock_slot or 1)
            sequence = ("load", "player", "world", "flush", "withdraw", "reconcile", "verify")
            if stock_only:
                sequence = ("withdraw", "verify") if interrupt else ("withdraw", "reconcile", "verify")
            folder = root / "plugins" / "WorkshopCheck"
            intent, claim = folder / "transfer.intent", folder / "transfer.claim"
            original = decided = None
            for name in sequence:
                with suppressed_moves(root) if stock_only and name == "verify" else nullcontext():
                    phase(root, name, duo=True, save=save, deposit=deposit, slot=slot,
                          interrupt=interrupt, stop_after_claim=stop_after_claim,
                          stop_after_write=stop_after_write, cancel_click=cancel_click,
                          full=full, interfere=interfere, frames=stock_only, world_first=world_first)
                # Observe the stopped server only. Never supply recovery inputs to a later boot.
                if name == "withdraw":
                    with (root / "withdraw.log").open(errors="replace") as lines:
                        check_checkpoint(lines, save, world_first)
                    original = intent.read_bytes()
                    if len(original) != 85 or claim.exists():
                        raise RuntimeError("Expected a pending server receipt")
                elif name in ("reconcile", "verify"):
                    with (root / (name + ".log")).open(errors="replace") as lines:
                        check_recovery(lines, name, save, deposit, slot, cancelled=cancel_click,
                                       interrupted=interrupt, stopped_claim=stop_after_claim,
                                       stopped_write=stop_after_write, conflict=interfere)
                    image = intent.read_bytes()
                    if interrupt:
                        if image != original or claim.exists():
                            raise RuntimeError("Unconfirmed transfer consumed authority")
                    elif (len(image) != 118 or not image.startswith(original) or claim.read_bytes() != image
                          or (decided is not None and image != decided)):
                        raise RuntimeError("Missing or changed transfer decision")
                    else:
                        decided = image
            return
        for name in ("machine", "player", "world", "flush", "travel", "reverse", "verify"):
            if name != "world":
                phase(root, name)
                continue
            with suppressed_moves(root):
                phase(root, name)


@contextmanager
def suppressed_moves(root):
    # Change only a stopped, disposable server and restore its exact original bytes.
    defaults = root / "config" / "paper-world-defaults.yml"
    original = defaults.read_bytes()
    flag = b"disable-move-event: false"
    if original.count(flag) != 1:
        raise ValueError("Expected Paper's default hopper move setting")
    defaults.write_bytes(original.replace(flag, b"disable-move-event: true"))
    try:
        yield
    finally:
        defaults.write_bytes(original)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("seed", type=Path)
    parser.add_argument("plugin", type=Path)
    parser.add_argument("classpath")
    parser.add_argument("--duo", action="store_true")
    parser.add_argument("--save", choices=("both", "player", "world"), default="both")
    parser.add_argument("--world-first", action="store_true", help="save world before player with --duo --save both")
    parser.add_argument("--deposit", action="store_true")
    parser.add_argument("--capacitor", action="store_true")
    parser.add_argument("--stock-only", action="store_true")
    parser.add_argument("--stock-slot", type=int, choices=(1, 8))
    parser.add_argument("--full", action="store_true")
    stop = parser.add_mutually_exclusive_group()
    stop.add_argument("--interfere", action="store_true")
    stop.add_argument("--interrupt", action="store_true")
    stop.add_argument("--cancel-click", action="store_true")
    stop.add_argument("--stop-after-claim", action="store_true")
    stop.add_argument("--stop-after-write", action="store_true")
    args = parser.parse_args()
    if args.stock_slot is not None and not args.stock_only:
        parser.error("--stock-slot needs --stock-only")
    if args.full and not args.stock_only:
        parser.error("--full needs --stock-only")
    if (args.interfere or args.stop_after_claim or args.stop_after_write) and (args.interrupt or not args.stock_only or args.save == "both"):
        parser.error("Stopping during reconciliation requires an independent --stock-only save without --interrupt")
    if args.cancel_click and not args.stock_only:
        parser.error("--cancel-click needs --stock-only")
    if args.interrupt and not args.stock_only:
        parser.error("--interrupt needs --stock-only")
    if (args.stock_only or args.capacitor or args.deposit) and not args.duo:
        parser.error("transfer options require --duo")
    if args.stock_only and args.capacitor:
        parser.error("capacitor requires the full fixture")
    if not args.duo and args.save != "both":
        parser.error("--save requires --duo")
    run(**vars(args))
