#!/usr/bin/env bash
set -euo pipefail
mkdir -p .upstream
file=.upstream/rebar-0.46.1-26.3.jar
digest=d4f1d30640b814c26f275ffa5b05686cf25e561518448bd5c4780e9973ef6b13
if [[ ! -f "$file" ]]; then
  curl --fail --location --retry 3 https://github.com/pylonmc/rebar/releases/download/0.46.1-26.3/rebar-0.46.1-26.3.jar -o "$file.tmp"
  printf '%s  %s\n' "$digest" "$file.tmp" | sha256sum -c -
  mv "$file.tmp" "$file"
fi
printf '%s  %s\n' "$digest" "$file" | sha256sum -c -
