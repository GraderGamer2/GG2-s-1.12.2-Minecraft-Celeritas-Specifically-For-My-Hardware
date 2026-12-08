#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
upstream="$(realpath "$1")"
pkg=org/embeddedt/embeddium/impl/render/chunk/sorting
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
javac --add-modules jdk.incubator.vector -d "$tmp" "$root/runtime/VectorDistanceKernel.java"
bridge="common/src/main/java/$pkg/VectorDistanceBridge.java"
kernel="common/src/main/resources/$pkg/vector-distance-kernel.bin"
source="gg2-vector/VectorDistanceKernel.java"
for path in "$bridge" "$kernel" "$source"; do test ! -e "$upstream/$path"; done
install -D "$root/runtime/VectorDistanceBridge.java" "$upstream/$bridge"
install -D "$tmp/$pkg/VectorDistanceKernel.class" "$upstream/$kernel"
install -D "$root/runtime/VectorDistanceKernel.java" "$upstream/$source"
git -C "$upstream" add -N -f "$bridge" "$kernel" "$source"
# Java25 FFM is stable; keep the new kernel separate from the Java21 resource.
: "${JAVA_HOME_25_X64:?Java 25 is required for the native vector resource}"
"$JAVA_HOME_25_X64/bin/javac" --add-modules jdk.incubator.vector -d "$tmp" "$root/runtime/NativeVectorKernel.java"
bridge="common/src/main/java/$pkg/NativeVectorBridge.java"
kernel="common/src/main/resources/$pkg/native-vector-kernel.bin"
source="gg2-vector/NativeVectorKernel.java"
for path in "$bridge" "$kernel" "$source"; do test ! -e "$upstream/$path"; done
install -D "$root/runtime/NativeVectorBridge.java" "$upstream/$bridge"
install -D "$tmp/$pkg/NativeVectorKernel.class" "$upstream/$kernel"
install -D "$root/runtime/NativeVectorKernel.java" "$upstream/$source"
git -C "$upstream" add -N -f "$bridge" "$kernel" "$source"
