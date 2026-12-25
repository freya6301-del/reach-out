#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
t=$(mktemp -d)
trap 'rm -rf "$t"' EXIT
javac --release 8 -encoding UTF-8 -d "$t" src/{Endpoint,HandPolicy,HandForeground,HandImeTail}.java tests/TestPolicy.java
java -ea -cp "$t" org.example.reachout.TestPolicy
if command -v node >/dev/null; then node --check assets/hand.js; fi
