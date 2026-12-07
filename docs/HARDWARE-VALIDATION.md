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
