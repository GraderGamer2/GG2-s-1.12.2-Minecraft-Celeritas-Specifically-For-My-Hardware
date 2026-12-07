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
# CI exercises the actual packaged, downgraded bridge and embedded kernel.
if [[ "${1:-}" == "--jar" ]]; then
  jar="$(realpath "$2")"
  shift 2
  "$javac" -cp "$jar" -d "$tmp" "$root/tests/VectorDistanceBench.java"
  cp="$tmp:$jar"
  "$java" -Dgg2.celeritas.vectorDistances=true -Dgg2.celeritas.vectorParallelKeys=true -Dgg2.celeritas.vectorVisibilityFrames=true -cp "$cp" VectorDistanceBench --fallback
  "$java" --add-modules jdk.incubator.vector -cp "$cp" VectorDistanceBench --fallback
  echo "Vector gather mode"
"$java" --add-modules jdk.incubator.vector -Dgg2.celeritas.vectorDistances=true -Dgg2.celeritas.vectorParallelKeys=true -Dgg2.celeritas.vectorVisibilityFrames=true -cp "$cp" VectorDistanceBench "$@"
  echo "Vector contiguous-load/shuffle mode"
  "$java" --add-modules jdk.incubator.vector -Dgg2.celeritas.vectorDistances=true -Dgg2.celeritas.vectorParallelKeys=true -Dgg2.celeritas.vectorVisibilityFrames=true -Dgg2.celeritas.vectorContiguousLoads=true -cp "$cp" VectorDistanceBench "$@"
  exit 0
fi
# An optional first argument also supports verifying a separately compiled resource.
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
"$java" -Dgg2.celeritas.vectorDistances=true -Dgg2.celeritas.vectorParallelKeys=true -Dgg2.celeritas.vectorVisibilityFrames=true -cp "$tmp" VectorDistanceBench --fallback
"$java" --add-modules jdk.incubator.vector -cp "$tmp" VectorDistanceBench --fallback
echo "Vector gather mode"
"$java" --add-modules jdk.incubator.vector -Dgg2.celeritas.vectorDistances=true -Dgg2.celeritas.vectorParallelKeys=true -Dgg2.celeritas.vectorVisibilityFrames=true -cp "$tmp" VectorDistanceBench "$@"
echo "Vector contiguous-load/shuffle mode"
"$java" --add-modules jdk.incubator.vector -Dgg2.celeritas.vectorDistances=true -Dgg2.celeritas.vectorParallelKeys=true -Dgg2.celeritas.vectorVisibilityFrames=true -Dgg2.celeritas.vectorContiguousLoads=true -cp "$tmp" VectorDistanceBench "$@"
