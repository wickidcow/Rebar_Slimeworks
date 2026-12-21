"""Run against a temporary copy of a prepared disposable, isolated Paper fixture."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

from client import HOST, PORT, PLAYER, PLAYER_ID, PEER, PEER_ID

HERE = Path(__file__).resolve().parent


def phase(root, name, duo=False, save="both"):
    target = "RECOVER PASS" if name == "verify" else "CRASH-LAB " + name
    log = root / (name + ".log")
    client = peer = None
    replay_observed = False
    with log.open("wb") as output:
        server = subprocess.Popen(["java", "-XX:ActiveProcessorCount=3", "-Xmx1500M",
                                   "-Dsw.fixture=" + name, "-Dsw.save=" + save, "-Dterminal.jline=false",
                                   "-Dterminal.ansi=false", "-jar", "paper.jar", "nogui"],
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
                        client = subprocess.Popen([sys.executable, HERE / "client.py", name])
                        if duo:
                            peer = subprocess.Popen([sys.executable, HERE / "client.py", name, "peer"])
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


def run(seed, plugin, classpath, duo=False, save="both"):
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
        shutil.copy2(HERE / "paper-plugin.yml", classes)
        shutil.copy2(plugin, root / "plugins/Slimeworks.jar")
        source = HERE / "WorkshopCheck.java"
        if duo:
            source = Path(temp) / "WorkshopCheck.java"
            shutil.copy2(HERE / "duo" / "WorkshopCheck.java", source)
        subprocess.run(["javac", "-proc:none", "-cp", classpath, "-d", classes,
                        source], check=True)
        subprocess.run(["jar", "cf", root / "plugins/WorkshopCheck.jar", "-C", classes, "."], check=True)
        if duo:
            for name in ("load", "player", "world", "flush", "withdraw", "verify"):
                phase(root, name, True, save)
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
    args = parser.parse_args()
    if not args.duo and args.save != "both":
        parser.error("--save requires --duo")
    run(args.seed, args.plugin, args.classpath, args.duo, args.save)
