# Hardware validation protocol (optional, no normal-game logging added)

Target: Ryzen 7 7735HS, Radeon 680M, Debian 13, Cleanroom 1.12.2, custom Java25. Use a fixed copied world, identical mods/settings, render distance, texture options, camera route and power/temperature state. Keep fallback R5 JAR outside mods. Replace only one Celeritas JAR at a time. Test default R5 vs default R6 first; repeat at least three runs after warmup, compare median/95th/99th frame time, chunk rebuild throughput, native/total memory and visible errors. Separate CPU-bound chunk loading and GPU-bound static scenes. No claim based solely on CI.

## Single-variable cases

- R3: adaptiveScheduling=true (with maxQueuedPerWorker=8), separately maxAutomaticWorkers=4 vs original auto setting.
- R4: disablePackedColor=true (scalar control), compactArenaBeforeGrowth=true, maxRetainedScratchKiB=1024.
- R5: nativePoolMiB=8, indexFreeSegments=true, cacheIntersections=true.
- R6: transferExactMesh=true, reclaimStagingOnPressure=true, vectorDistances=true with --add-modules=jdk.incubator.vector only if module is present. Use prefix -Dgg2.celeritas. for each property.
- Restore baseline between cases. Do not enable all experimental flags at once before independent tests. Verify reload, cancellation, rapid camera movement, translucent blocks, Dynamic Lights and DH visuals. If any regression, revert switch or JAR.

## SIMD diagnostic

Use full JDK25 (not necessarily stripped game JRE). Check game JRE module list with java --list-modules; if module absent, leave module flag off. Run:
```sh
JAVA_HOME=/path/to/jdk25 bash scripts/benchmark-vector.sh --jar /path/to/01-celeritas-forge-mc12.2-2.6.0-dev.jar
```
The tool checks scalar equivalence and reports median kernel ns/quad for several sizes. No claim of actual AVX2 solely from 256-bit species; C2 may scalarize gathers. Compare actual game results separately. For assembly analysis use a compatible hsdis/profiler only in a diagnostic session; no persistent instrumentation/PGO. 

## R7 additional single-variable cases

- Compare exact mesh transfer alone against exact transfer plus `-Dgg2.celeritas.meshTransferSlackKiB=64`. Monitor native retained memory and rebuild throughput; at most 256 KiB configurable slack per eligible allocation, not a global cap.
- Compare `-Dgg2.celeritas.vectorContiguousLoads=true` with the default gather mode while vectorDistances is enabled. The benchmark script reports both modes separately, each against scalar, on the same JDK.
- Compare mapped staging capacity 8, 16, 32 and 64 MiB via `-Dgg2.celeritas.stagingMiB=N`; use the default 16 MiB baseline. Larger buffers trade memory for potential upload headroom, not guaranteed lower stalls.
- Compare optional pool, arena and worker switches individually using previous instructions. Do not automatically choose defaults from kernel-only benchmarks. Physical game measurements are necessary.

## R8 additional single-variable cases

- With transferExactMesh enabled, compare mergeIntoScratch=false vs true and the same meshTransferSlackKiB setting. Verify multiple facings, upload correctness, native memory and chunk rebuild throughput; first facing copy is skipped only for eligible allocations.
- Compare fallbackRetainMiB=0 vs 1 during a burst of uploads followed by idle flips, then another burst. This affects fallback CPU scratch only and can trade repeated allocations for lower retained memory. Verify pending transfers are never lost.
- Test arena relocation and world reload on real hardware; injected command exceptions are not real-driver validation. Preserve original settings until independent measurements justify a change.

## R10 hardware execution checks

Run `bash scripts/inspect-target-jvm.sh /path/to/bin/java -Xms8G -Xmx8G -XX:+UseZGC -XX:+UseCompactObjectHeaders` (or your actual options). This reports flags for a separate invocation, not the running game. Ryzen 7 7735HS supports AVX2; a normal HotSpot x86 runtime should detect it automatically. Check UseAVX, MaxVectorSize, SuperWord and tiered compilation rather than forcing options. The custom GG2 JRE source selects -march=znver3/-mtune=znver3, O3 and LTO for eligible native code and includes most available modules; installed JRE must still be checked. If AVX2 is automatically selected, -XX:UseAVX=2 is redundant; do not force AVX512 or disable tiered compilation. No -Xcomp or speculative compiler flags in production.

Compare `-Dgg2.celeritas.vectorParallelKeys=true` with false independently, resolving the vector module only if present. The benchmark script now verifies and measures parallel keys as well as squared distances; kernel-only measurements are not FPS. Test scenes with many parallel translucent planes and varied cull masks, native allocation pressure and dense indirect batches. No change to GL fences or quality.

## R11 visibility and metadata checks

Compare default R10 and R11 with identical game settings, particularly translucent regions, atlas filtering, chunk uploads and world reload. Independently test `-Dgg2.celeritas.vectorVisibilityFrames=true` with `--add-modules=jdk.incubator.vector` only if the JRE contains the module. The benchmark now reports visibility frame decoding ns/cell as well as distance and parallel keys. SIMD snapshot decoding moves the same bytes as scalar; the latter may already auto-vectorize. Test whole-game frame times and contention on target; no automatic default selection. Metadata test doubles do not validate real native/GL execution.

## R12 experimental checks

Test `transferExactMesh=true` plus `segmentedMeshes=true` and `meshTransferSlackKiB=64` against the identical transfer configuration without segmentedMeshes. All nonempty facings must fit their individual slack/utilization bounds; otherwise original assembly/prefix reuse applies. It removes the CPU concatenation copy only when all facing owners transfer; mapped/fallback staging remains. Check actual uploads, reload, cancellation, native/total memory and frame-time distribution. Independently compare `clientFencePoll=true`, `tintLookup=true` and `vectorQuadIndices=true` with scalar/default counterparts. Resolve vector module only if present. The native index benchmark uses a ByteBuffer scalar reference, not actual LWJGL calls.

To generate conservative SIMD candidates, use full JDK25 on the target: `JAVA_HOME=/path/to/jdk25 python3 scripts/recommend-vector-flags.py /path/to/01-celeritas-forge-mc12.2-2.6.0-dev.jar`. It runs both existing distance kernel modes and prints flags only for complete, consistently faster samples; no config changes. For native indices use `JAVA_HOME=/path/to/jdk25 bash scripts/benchmark-native-vector.sh /path/to/01-celeritas-forge-mc12.2-2.6.0-dev.jar`. Repeated real Minecraft A/B results decide production use. No recommendation for worker counts, staging or actual GPU scheduling without game measurements.
