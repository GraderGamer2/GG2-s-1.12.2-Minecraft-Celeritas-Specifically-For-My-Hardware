#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
pkg=org/embeddedt/embeddium/impl/render/chunk/sorting
if [[ -n "${JAVA_HOME:-}" ]]; then
  javac="$JAVA_HOME/bin/javac"
  java="$JAVA_HOME/bin/java"
else
  javac=javac
  java=java
fi
# An optional first argument lets CI exercise the exact shipped Java 21 resource
# under Java 25. Local runs build the same kernel source with the supplied JDK.
if [[ "${1:-}" == "--kernel" ]]; then
  kernel="$2"
  shift 2
  mkdir -p "$tmp/$pkg"
  cp "$kernel" "$tmp/$pkg/vector-distance-kernel.bin"
else
  "$javac" --add-modules jdk.incubator.vector -d "$tmp" "$root/runtime/VectorDistanceKernel.java"
  mv "$tmp/$pkg/VectorDistanceKernel.class" "$tmp/$pkg/vector-distance-kernel.bin"
fi
"$javac" -d "$tmp" "$root/runtime/VectorDistanceBridge.java" "$root/tests/VectorDistanceBench.java"
"$java" -Dgg2.celeritas.vectorDistances=true -cp "$tmp" VectorDistanceBench --fallback
"$java" --add-modules jdk.incubator.vector -cp "$tmp" VectorDistanceBench --fallback
"$java" --add-modules jdk.incubator.vector -Dgg2.celeritas.vectorDistances=true -cp "$tmp" VectorDistanceBench "$@"
