#!/usr/bin/env bash
# Standalone diagnostic, never invoked by Minecraft or normal mod initialization.
set -euo pipefail
if [[ $# -lt 1 ]]; then
  echo "Usage: bash scripts/inspect-target-jvm.sh /path/to/bin/java [JVM flags ...]" >&2
  exit 2
fi
java="$(realpath "$1")"
shift
test -x "$java"
echo "Java: $java"
"$java" -version
echo "Effective flags for supplied options (not a running Minecraft process):"
flags="$("$java" "$@" -XX:+PrintFlagsFinal -version 2>&1)"
printf '%s\n' "$flags" | grep -E ' (UseAVX|UseSSE|UseFMA|UseSuperWord|UseBMI1Instructions|UseBMI2Instructions|MaxVectorSize|TieredCompilation|TieredStopAtLevel|ReservedCodeCacheSize|UseZGC|UseCompactObjectHeaders|UseCompressedOops|CICompilerCount|GG2C2LoadScheduling|GG2C2PressureScheduling) ' || true
echo "Vector module:"
modules="$("$java" --list-modules)"
if ! printf '%s\n' "$modules" | grep '^jdk\.incubator\.vector\(@\|$\)'; then
  echo "Not present; leave --add-modules=jdk.incubator.vector off."
fi
if [[ -r /proc/cpuinfo ]]; then
  echo "CPU identity and relevant features:"
  awk -F ': *' '/^vendor_id[[:space:]]/{print $2;exit}' /proc/cpuinfo
  awk -F ': *' '/^model name[[:space:]]/{print $2;exit}' /proc/cpuinfo
  awk -F ': *' '/^flags[[:space:]]/{n=split($2,a," ");for(i=1;i<=n;i++)if(a[i]~/^(avx|avx2|fma|bmi1|bmi2|sse4_1|sse4_2)$/)printf "%s ",a[i];print "";exit}' /proc/cpuinfo
fi
