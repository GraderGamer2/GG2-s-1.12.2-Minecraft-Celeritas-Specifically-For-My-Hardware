# Development handoff (R12)

Repository: https://github.com/GraderGamer2/GG2-s-1.12.2-Minecraft-Celeritas-Specifically-For-My-Hardware

## Owner target and rules
- Minecraft 1.12.2 Cleanroom only; Debian 13 GNOME Wayland, Ryzen 7 7735HS Zen 3+ and Radeon 680M RDNA2 RadeonSI/OpenGL, custom Java 25 JRE.
- Quality and correctness before speed of development. No PGO, quality reductions, forced configuration changes, unnecessary logging, telemetry, or persistent profiling. Preserve Celeritas metadata, original filename and companion compatibility.
- One consolidated workflow per revision, no repeated manual runs/spam. Check existing Actions results first. Do not claim a build passed until verified; do not publish or bypass tests on failure.
- Dynamic Lights 1.12.2 optimization is explicitly for later; keep it in the roadmap but do not modify now. Distant Horizons optimization also deferred. Preserve both add-ons/configs.

## Where to start
Read AGENTS.md, ROADMAP.md, CHANGELOG.md, docs/R8-RENDERER-AUDIT.md, docs/HARDWARE-VALIDATION.md. Check main and latest workflow run; the last confirmed successful revision before R8 is R7, run 47858690624. R8 staged with 144 mandatory exact-context transformations, 27 dedicated JUnit tests, mandatory prior probes plus failure and fallback retention checks. R8 status must be verified live. Never infer performance from patch counts.

## Build architecture
Actual upstream https://git.taumc.org/embeddedt/celeritas.git; matching GTNewHorizons/Celeritas mirror for source review at 550ab505867ecf8ee2f8bb53e7157dd56eea3c68. CI checks upstream HEAD hourly, keys attempts/releases by upstream SHA + policy hash, exact guarded transformations in patches/series.json. Source context drift fails closed; tests, checksums, source and production identity mandatory. Build JDK8/21, packaged vector test JDK25. Original asset naming 01-celeritas-forge-mc12.2-<upstream-version>.jar. Preserve successful releases.

## What has been done
R1–R2: automation, mesh growth boundary, allocation reduction, render batches, mapped copy consolidation. R3–R4: packed stores, visibility lookup, full-ring flush, native ownership tracking, SWAR, partition search, texture atlas, bounded optional scheduling and scratch trimming. R5: optional native pool/indexed arena/intersection cache, shader fallback and worker shutdown. R6: isolated optional Vector API distance kernel, exact terminal single-facing transfer, fence polling and shader attribute fetch. R7: bounded non-exact transfer, alternate contiguous SIMD loads, region locality. R8: optional first-facing multi-facing prefix reuse, relocation exception robustness, idle fallback scratch trimming, remaining scalar fast paths. See revision audits for invariants.

## Next meaningful work
Verify R8 first, fix any failed gates without disabling tests. Then prioritize actual physical profiling: default R7 vs R8, individual opt-in flags from hardware guide, CPU/GPU frametimes and native memory, actual Vector API module availability/throughput/assembly, RadeonSI shader and fence behavior, world reload and Dynamic Lights/DH compatibility. Do not automatically enable experimental switches. Universal zero-copy/multi-facing scatter-gather, broad SIMD geometry/lighting and real RDNA2 specialization need consumer audit and physical measurements. Avoid speculative complexity; no need to chase arbitrary patch counts. User can continue in fresh chat with repository URL and this handoff.

## R9 continuation update
R8 passed CI/release, run 47861270570. R9 staged: 159 mandatory transformations, 32 dedicated JUnit tests, five new tests for packed RGB, all AO directions, active face cache lifecycle, lazy render-list arrays, direct light packing. R9 status must be checked live before claiming completion; R8 is last verified fallback. Read docs/R9-RENDERER-AUDIT.md. User specifically wants remaining core improvements before physical profiling where defensible, but Dynamic Lights and DH later. No new JVM options in R9. No hardware measurements or claims of AVX2/driver gains. Preserve all release gates. Earlier R8 status text above is historical.

## R10 continuation update
R9 CI passed run 47867874005. R10 staged with 172 transformations, 35 dedicated JUnit methods, indirect draw byte probe, optional parallel-projection SIMD and expanded diagnostic scripts. Read docs/R10-RENDERER-AUDIT.md. Verify R10 live before claiming success. R9 is verified fallback. User asked whether aggressive flags apply: no GCC flags for Java bytecode; the separate custom JRE source already uses Zen3 march/mtune, O3, LTO and effective-command audits. Verify installed JRE flags/module separately; no changes to that repo. No physical benchmark, no measured speed claims. Dynamic Lights and Distant Horizons later, not part of core work. Preserve previous gates and one consolidated build per revision.

## R11 continuation update
R10 passed CI run 47928665931; owner tested Minecraft with new Celeritas and reported normal gameplay, logs showed normal shutdown, no apparent Celeritas runtime regression. Exact installed checksum and speed not verified. R11 staged with 187 guarded transformations, 37 dedicated JUnit methods, mandatory metadata memory test double, optional 256-bit visibility frame kernel (local Java21 standalone smoke passed 4097 lengths; Java25 packaged gate pending). Read docs/R11-RENDERER-AUDIT.md. Verify live R11 CI before claiming success. R10 fallback. Core Celeritas first; Dynamic Lights, DH and JRE untouched. User wants consolidated work, not individual builds. No measured speed claims or speculative forced settings. Broader zero-copy, driver ISA and automatic tuning remain open; profile before major redesign.

## R12 continuation update
R11 passed CI (47942271859). R12 staged with 204 guarded transformations, 39 dedicated JUnit methods, optional segmented terminal mesh ownership, direct Java25 native index SIMD, zero-timeout fence poll, exact tint lookup, packed high-precision vertex stores, Forge conversion scratch reuse, shader mask simplification and offline SIMD advisor. Verify R12 live before claiming success; R11 fallback. Read docs/R12-RENDERER-AUDIT.md. User wants consolidated optimization, not many small releases. No physical hardware results available for R12, no universal zero-copy or actual RDNA2 ISA claim. No PGO, forced flags, quality reduction, new external dependency, or edits to Dynamic Lights/DH/JRE. All gates retained.
