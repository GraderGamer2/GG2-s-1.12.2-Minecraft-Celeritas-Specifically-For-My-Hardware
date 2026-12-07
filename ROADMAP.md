# Roadmap

## Initial foundation
- [x] Inspect exact December 6 upstream autobuild revision and upstream 1.12.2 packaging/toolchains.
- [x] Implement hourly upstream source resolution, deterministic source/policy key, duplicate prevention, bounded retry, mandatory patch engine, isolated build/publication, artifact fallback and exact source/checksum publication.
- [x] Implement two guarded source optimizations: mesh exact-fit growth and disabled-scheduling timing fast path.
- [x] Add patch engine failure tests, heap-backed test double compiling actual mesh builder, upstream common tests and production JAR structure/license gates.
- [ ] Verify actual workflow execution, release assets, and initial Minecraft compatibility with owner modpack. No performance measurements yet.

## Renderer source audit and follow-up optimization (one consolidated batch where possible)
- [ ] Identify exact currently installed Celeritas JAR and Dynamic Lights build; review relevant Minecraft config and existing logs. Do not require world saves or credentials. Confirm Distant Horizons integration ABI and render settings.
- [ ] Audit common and forge122 sources (hot mesh construction, native buffer arenas, staging uploads, GL synchronization, draw batching, culling, translucency sorting, atlas/lighting and worker scheduling). Record existing upstream optimization paths and candidate risks. Do not assume duplicate optimizations are needed.
- [ ] Evaluate reduced temporary mesh allocations and native-to-native copies, bounded scratch buffer reuse and trimming, vertex layout/memory bandwidth and redundant GL state transitions. Preserve vertex bytes, mesh ordering, allocation lifetime, barriers and shader compatibility. Add deterministic regression checks for every change.
- [ ] Investigate adaptive scheduling on 8C/16T shared-memory APU: compare frame pacing and throughput, bound queue depth and avoid starving visible geometry or integrated server. No default changes without evidence.
- [ ] Evaluate culling and batching on RadeonSI; preserve visibility, translucency and shader/DH/dynamic light semantics. No aggressive untested culling.
- [ ] Evaluate optional Java Vector API only if compatible with upstream 1.12.2 bytecode/downgrade packaging and user Java 25; prefer conventional portable code when JIT already optimizes it.
- [ ] Profile on actual hardware with same mods, render distance, graphics settings, world copy, camera route, power/thermal state. Compare median and tail frametimes, chunk rebuild time, GPU uploads, CPU/GPU usage, allocations and RSS. No claims based on CI alone.
- [ ] Keep autobuild patches durable across upstream updates; record conflict resolutions and source/test results, keep prior releases.

Distant Horizons fork is intentionally deferred by owner.
