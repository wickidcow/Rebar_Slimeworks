"""Run against a temporary copy of a prepared disposable, isolated Paper fixture."""
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

from client import HOST, PORT, PLAYER, PLAYER_ID

HERE = Path(__file__).resolve().parent


def phase(root, name):
    target = "RECOVER PASS" if name == "verify" else "CRASH-LAB " + name
    log = root / (name + ".log")
    client = None
    replay_observed = False
    with log.open("wb") as output:
        server = subprocess.Popen(["java", "-XX:ActiveProcessorCount=3", "-Xmx1500M",
                                   "-Dsw.fixture=" + name, "-Dterminal.jline=false",
                                   "-Dterminal.ansi=false", "-jar", "paper.jar", "nogui"],
                                  cwd=root, stdin=subprocess.DEVNULL, stdout=output, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 120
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
                    if "Slimeworks prevented a stale login inventory transfer" in line:
                        replay_observed = True
                    if "WorkshopCheck]" in line or "AssertionError" in line or "stale login inventory" in line:
                        print(name, line, flush=True)
                    if "AssertionError" in line or "ERROR]: [WorkshopCheck]" in line:
                        raise RuntimeError(line)
                    if "[WorkshopCheck] " + target in line and client is not None:
                        if name in ("reverse", "verify") and not replay_observed:
                            raise RuntimeError("Crash missed the lastWorld mismatch. Repeat the test.")
                        if name == "verify":
                            if server.wait(timeout=45) != 0:
                                raise RuntimeError("unclean final shutdown")
                        else:
                            if client.poll() is not None:
                                raise RuntimeError("client disconnected before crash")
                            server.kill()
                            server.wait(timeout=20)
                        return
            raise TimeoutError(target)
        finally:
            for child in (client, server):
                if child and child.poll() is None:
                    child.kill()
                    child.wait()


def run(seed, plugin, classpath):
    expected = {"server-ip": HOST, "server-port": str(PORT), "white-list": "true",
                "online-mode": "false", "network-compression-threshold": "-1", "level-name": "slimeworks"}
    properties = dict(line.split("=", 1) for line in (seed / "server.properties").read_text().splitlines()
                      if "=" in line and not line.startswith("#"))
    whitelist = json.loads((seed / "whitelist.json").read_text())
    if any(properties.get(k) != v for k, v in expected.items()) or whitelist != [
            {"name": PLAYER, "uuid": str(PLAYER_ID)}]:
        raise ValueError("Private fixture settings and single-player allowlist required")
    if any(p.is_symlink() for p in seed.rglob("*")):
        raise ValueError("Use a standalone seed without external links")
    with tempfile.TemporaryDirectory(prefix="sw-connected-") as temp:
        root = Path(temp) / "paper"
        shutil.copytree(seed, root, ignore=shutil.ignore_patterns("commands", "session.lock", "logs"))
        classes = Path(temp) / "classes"
        classes.mkdir()
        shutil.copy2(HERE / "paper-plugin.yml", classes)
        shutil.copy2(plugin, root / "plugins/Slimeworks.jar")
        subprocess.run(["javac", "-proc:none", "-cp", classpath, "-d", classes,
                        HERE / "WorkshopCheck.java"], check=True)
        subprocess.run(["jar", "cf", root / "plugins/WorkshopCheck.jar", "-C", classes, "."], check=True)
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
    run(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
