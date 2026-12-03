#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
browser="${CHROMIUM:-chromium}"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
flags=(--headless --disable-gpu --disable-dev-shm-usage)
if [[ "${CHROMIUM_NO_SANDBOX:-0}" == 1 ]]; then flags+=(--no-sandbox); fi
"$browser" "${flags[@]}" \
  --user-data-dir="$scratch/profile" --dump-dom "file://$PWD/dom.html" > "$scratch/result" 2>"$scratch/errors" || { cat "$scratch/errors" >&2; exit 1; }
result=$(sed -n 's/.*<pre id="report">\([^<]*\)<\/pre>.*/\1/p' "$scratch/result")
echo "$result"
[[ "$result" = PASS\ * ]]
