#!/usr/bin/env bash
set -euo pipefail
root="$(pwd)"
tmp="$(mktemp -d)"
pid=""
cleanup() {
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
  fi
  rm -rf "$tmp"
}
trap cleanup EXIT
mkdir -p "$tmp/plugins"
cp "$root/.upstream/rebar-0.46.1-26.3.jar" "$tmp/plugins/"
cp "$root/build/libs/Slimeworks_v0.2.0.jar" "$tmp/plugins/"
# Verify the precise public Paper release via its official downloads service.
curl --fail --location --retry 3 --max-time 60 -H 'User-Agent: Slimeworks-CI/0.2.0 (https://github.com/wickidcow/Rebar_Slimeworks)' \
  https://fill.papermc.io/v3/projects/paper/versions/26.3/builds/273 > "$tmp/paper.json"
url="$(jq -er '.downloads["server:default"].url' "$tmp/paper.json")"
sha="$(jq -er '.downloads["server:default"].checksums.sha256' "$tmp/paper.json")"
[[ "$url" == https://fill-data.papermc.io/* ]]
[[ "$sha" == "2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364" ]]
curl --fail --location --retry 3 --max-time 120 "$url" -o "$tmp/paper.jar"
printf '%s  %s\n' "$sha" "$tmp/paper.jar" | sha256sum -c -
cd "$tmp"
printf 'eula=true\n' > eula.txt
cat > server.properties <<'PROPERTIES'
server-ip=127.0.0.1
online-mode=true
level-type=minecraft:flat
generate-structures=false
view-distance=3
simulation-distance=3
enable-query=false
enable-rcon=false
PROPERTIES
mkfifo console
exec 3<>console
java -Xms512M -Xmx2G -jar paper.jar nogui <&3 >server.log 2>&1 &
pid=$!
ready=false
for ((i=0; i<240; i++)); do
  if grep -Fq 'Slimeworks native foundation verification: PASS' server.log && grep -Fq 'Done (' server.log; then
    ready=true
    break
  fi
  if ! kill -0 "$pid" 2>/dev/null; then break; fi
  if grep -Eq 'Error occurred while enabling Slimeworks|Could not load plugin.*Slimeworks|Exception.*Slimeworks' server.log; then break; fi
  sleep 1
done
if [[ "$ready" != true ]]; then
  tail -n 200 server.log
  exit 1
fi
printf 'stop\n' >&3
for ((i=0; i<45; i++)); do
  if ! kill -0 "$pid" 2>/dev/null; then break; fi
  sleep 1
done
if kill -0 "$pid" 2>/dev/null; then
  tail -n 200 server.log
  exit 1
fi
wait "$pid"
pid=""
exec 3>&-
tail -n 120 server.log
if grep -Eq 'Error occurred while (enabling|disabling) Slimeworks|Could not load plugin.*Slimeworks|Exception.*Slimeworks' server.log; then
  exit 1
fi
echo 'Native foundation startup and orderly shutdown verified; no client login or gameplay asserted.'
