# R2 renderer review

Reviewed exact upstream source commit: https://git.taumc.org/embeddedt/celeritas/commit/550ab505867ecf8ee2f8bb53e7157dd56eea3c68 (verified matching Git object in GTNewHorizons mirror and R1 release). The initial automated build and publication succeeded in run 47826496989. Direct upstream is the authoritative CI input. The local analysis environment cannot fetch the upstream network directly; full build validation is performed by CI.

## Compatibility scope

Owner-provided Celeritas reports 2.6.0-dev; no Git SHA in its manifest and SHA-256 differs from recent autobuild assets. Dynamic Lights reports 1.2.11. Bytecode contains direct references to Celeritas option/event APIs and Embeddium GUI text classes, not the changed internal meshing/upload classes; vanilla light and render mixins still require an actual gameplay test. Existing configuration enables compact format, advanced staging, render-pass consolidation, raster occlusion, async EVERYTHING and automatic worker count; CPU render-ahead limit 3. DH uses a 256-chunk LOD radius and 12 threads at full duty cycle. Do not force configuration changes or extra threads. This is a shared-memory APU where CPU copying, GPU uploads and background generation can compete. No owner binary or configuration is stored here.

## Changes

| Path | R2 candidate | Invariant / limit |
|---|---|---|
| ChunkMeshBufferBuilder | R1 exact-fit fix retained | No native allocation when primitive fits; boundary probe retained |
| ChunkBuilder | R1 fixed-scheduler fast path retained | Adaptive controller remains off by upstream default |
| BakedChunkModelBuilder | Allocate only UNASSIGNED for sorted passes | Every facing already routes to that buffer; lifecycle checks handle null. Six fewer unused builder objects per sorted pass/worker, not six native allocations |
| ChunkBuildBuffers | Calculate ranges, then copy buffers in same facing order | Same vertex bytes, range offsets and final independent native mesh; still one copy per nonempty facing. A second tiny facing loop replaces temporary list |
| TranslucentQuadRecorder | Return NONE immediately for zero complete quads | Original analyzer returns NONE at count zero; no changed sort for nonempty geometry |
| RdhFactor | Return 0 for four identical colors | Exact channel correction; other arithmetic and rounding unchanged |
| Material | Replace Objects.hash varargs/boxing with its exact formula | Equal hash values, integer overflow semantics retained |
| VisibleChunkCollector | Use candidate array prefix as bounded max-heap | Unread tail untouched, same signed long comparison and ordering; zero limit safe |
| GlBufferArena | ArrayList instead of LinkedList, direct sum of remaining elements | Stable removeIf, unchanged upload order/allocation/retry rules; reject unrepresentable element count |
| MappedStagingBuffer | Compact owned pending command queue in place | Same destination-identity and read/write adjacency conditions; same flush ranges, fence creation, copy order and accounting. Queue cleared on exception as before. No change to mapped memory flags or ring behavior |

## Reviewed but not modified

Forge 1.12.2 meshing performs block-state lookup, mod layer queries, tile entity checks, fluidlogged rendering, visibility and context cleanup. Do not cache state-dependent mod callbacks or skip geometry/light work. Compact and quad-relative vertex encoders preserve packed precision, light and color data; paired native writes require endian/alignment and byte-equivalence validation on actual native backend. NativeBuffer phantom-reference ownership and allocation tracking are safety-critical and should not be changed without lifecycle/concurrency tests. Existing region classification uses conservative frustum/distance slack; do not make occlusion more aggressive. Upstream already uses adaptive scheduling code (disabled), mapped staging, contiguous fallback copy coalescing, render-list bitsets and optimized translucent sorting. Review potential staging full-ring/wrap behavior separately under real GL tests; R2 intentionally preserves flush/fence logic. Do not increase worker count on a CPU shared with DH and integrated server without profiling. Preserve shaders, dynamic lights, DH hooks and public interfaces.

## Gates and limits

The mandatory patch manifest is checked against exact unique contexts and aborts on drift. R2 adds six actual Java/JUnit regression methods, including 2,000 randomized heap cases, 100,000 color-correction comparisons and 1,500 command compaction cases. Command tests use a null destination identity and do not execute GL; identity comparison is unchanged. Test also covers scratch builder routing/lifecycle without native writes, material hashes, empty/partial translucency. Previous mock-backed mesh boundary probe and upstream common tests remain mandatory. Full Minecraft integration, GPU synchronization, allocation rate, FPS, tail frametimes and thermal performance are not established by these tests. R2 is an experimental candidate and previous release remains fallback.
