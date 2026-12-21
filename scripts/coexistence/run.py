"""Run against a temporary copy of a prepared disposable, isolated Paper fixture."""
import argparse
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import uuid

from client import HOST, PORT, PLAYER, PLAYER_ID, PEER, PEER_ID

HERE = Path(__file__).resolve().parent


def phase(root, name, duo=False, save="both", deposit=False, capacitor=False, interrupt=False):
    target = "RECOVER PASS" if name == "verify" else "CRASH-LAB " + name
    if interrupt and name == "verify":
        target = "QUARANTINE PASS"
    log = root / (name + ".log")
    client = peer = None
    replay_observed = False
    with log.open("wb") as output:
        options = []
        if duo:
            options = [f"-Dsw.operation={(root.parent / 'operation').read_text()}", f"-Dsw.deposit={str(deposit).lower()}",
                       f"-Dsw.capacitor={str(capacitor).lower()}", f"-Dsw.interrupt={str(interrupt).lower()}"]
            receipt = root.parent / "checkpoint"
            if name in ("reconcile", "verify"):
                options.append("-Dsw.commitment=" + receipt.read_text())
        server = subprocess.Popen(["java", "-XX:ActiveProcessorCount=3", "-Xmx1500M",
                                   "-Dsw.fixture=" + name, "-Dsw.save=" + save, "-Dterminal.jline=false",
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
                    if duo and name == "withdraw" and "[WorkshopCheck] HANDOFF " in line:
                        token = line.split("[WorkshopCheck] HANDOFF ", 1)[1]
                        if not re.fullmatch("sw1-[0-9a-f]{64}", token):
                            raise RuntimeError("invalid handoff commitment")
                        with receipt.open("x") as output_file:
                            output_file.write(token)
                            output_file.flush()
                            os.fsync(output_file.fileno())
                    if "Done (" in line and client is None:
                        client = subprocess.Popen([sys.executable, HERE / "client.py", name])
                        if duo:
                            role = "cap" if capacitor and name == "withdraw" else "peer"
                            peer = subprocess.Popen([sys.executable, HERE / "client.py", name, role])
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


def run(seed, plugin, classpath, duo=False, save="both", deposit=False, capacitor=False, stock_only=False, interrupt=False):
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
            (root.parent / "operation").write_text(str(uuid.uuid4()))
            sources = [HERE / "duo" / "WorkshopCheck.java", HERE / "duo" / "Handoff.java"]
        if stock_only:
            (root / "plugins").mkdir(exist_ok=True)
            if any((root / "plugins").iterdir()) or list(root.glob("slimeworks*")):
                raise ValueError("Stock mode requires a fresh seed without plugins or worlds")
            (classes / "paper-plugin.yml").write_text(
                "name: WorkshopCheck\nmain: check.StockCheck\napi-version: '26.3'\nversion: '1'\n")
            sources[0] = HERE / "duo" / "StockCheck.java"
            sources.append(HERE.parents[1] / "src/main/java/com/wickidcow/slimeworks/CoexistenceTransfer.java")
        else:
            shutil.copy2(HERE / "paper-plugin.yml", classes)
            shutil.copy2(plugin, root / "plugins/Slimeworks.jar")
        subprocess.run(["javac", "-proc:none", "-cp", classpath, "-d", classes, *sources], check=True)
        subprocess.run(["jar", "cf", root / "plugins/WorkshopCheck.jar", "-C", classes, "."], check=True)
        if duo:
            sequence = ("load", "player", "world", "flush", "withdraw", "verify")
            if stock_only:
                sequence = ("withdraw", "verify") if interrupt else ("withdraw", "reconcile", "verify")
            for name in sequence:
                phase(root, name, True, save, deposit, capacitor, interrupt)
            return
        for name in ("machine", "player", "world", "flush", "travel", "reverse", "verify"):
            if name != "world":
                phase(root, name)
                continue
            # Suppress move notifications only on the disposable world-save boot.
            defaults = root / "config" / "paper-world-defaults.yml"
            original = defaults.read_bytes()
            flag = b"disable-move-event: false"
            if original.count(flag) != 1:
                raise ValueError("Expected Paper's default hopper move setting")
            defaults.write_bytes(original.replace(flag, b"disable-move-event: true"))
            try:
                phase(root, name)
            finally:
                defaults.write_bytes(original)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("seed", type=Path)
    parser.add_argument("plugin", type=Path)
    parser.add_argument("classpath")
    parser.add_argument("--duo", action="store_true")
    parser.add_argument("--save", choices=("both", "player", "world"), default="both")
    parser.add_argument("--deposit", action="store_true")
    parser.add_argument("--capacitor", action="store_true")
    parser.add_argument("--stock-only", action="store_true")
    parser.add_argument("--interrupt", action="store_true")
    args = parser.parse_args()
    if args.interrupt and not args.stock_only:
        parser.error("--interrupt needs --stock-only")
    if (args.stock_only or args.capacitor or args.deposit) and not args.duo:
        parser.error("transfer options require --duo")
    if args.stock_only and args.capacitor:
        parser.error("capacitor requires the full fixture")
    if not args.duo and args.save != "both":
        parser.error("--save requires --duo")
    run(args.seed, args.plugin, args.classpath, args.duo, args.save, args.deposit, args.capacitor, args.stock_only, args.interrupt)
