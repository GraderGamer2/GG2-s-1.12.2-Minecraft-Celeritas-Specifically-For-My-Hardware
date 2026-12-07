#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
if [[ -n "${JAVA_HOME:-}" ]]; then
  javac="$JAVA_HOME/bin/javac"
  java="$JAVA_HOME/bin/java"
else
  javac=javac
  java=java
fi
"$javac" --add-modules jdk.incubator.vector -d "$tmp" "$root/tests/VectorDistanceBench.java"
"$java" --add-modules jdk.incubator.vector -cp "$tmp" VectorDistanceBench "$@"
