#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac -encoding UTF-8 -d "$work" silver/src/{Gestures,DropMath}.java tests/*.java
for t in TestGestures TestEdges;do
  java -ea -cp "$work" "org.example.reachout.silver.$t"
done
