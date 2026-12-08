#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
jar="$(realpath "$1")"
shift
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
if [[ -n "${JAVA_HOME:-}" ]]; then
  java="$JAVA_HOME/bin/java"
  javac="$JAVA_HOME/bin/javac"
else
  java=java
  javac=javac
fi
"$javac" -cp "$jar" -d "$tmp" "$root/tests/VectorNativeBench.java"
cp="$tmp:$jar"
"$java" -Dgg2.celeritas.vectorQuadIndices=true -cp "$cp" VectorNativeBench --fallback
"$java" --add-modules jdk.incubator.vector -cp "$cp" VectorNativeBench --fallback
"$java" --add-modules jdk.incubator.vector -Dgg2.celeritas.vectorQuadIndices=true -cp "$cp" VectorNativeBench "$@"
