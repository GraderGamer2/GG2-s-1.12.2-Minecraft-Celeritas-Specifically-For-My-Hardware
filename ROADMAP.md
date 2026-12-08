# Roadmap

## Initial foundation
- [x] Inspect exact December 6 upstream autobuild revision and upstream 1.12.2 packaging/toolchains.
- [x] Implement hourly upstream source resolution, deterministic source/policy key, duplicate prevention, bounded retry, mandatory patch engine, isolated build/publication, artifact fallback and exact source/checksum publication.
- [x] Implement two guarded source optimizations: mesh exact-fit growth and disabled-scheduling timing fast path.
- [x] Add patch engine failure tests, heap-backed test double compiling actual mesh builder, upstream common tests and production JAR structure/license gates.
- [x] Verify initial workflow execution and release assets (run 47826496989, published December 6 upstream SHA).
- [ ] Initial Minecraft compatibility and physical performance measurements remain open.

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

## R2 consolidated source optimization
- [x] Inspect supplied Celeritas 2.6.0-dev and Dynamic Lights 1.2.11 JAR metadata, references, and relevant configuration; installed exact upstream commit remains unknown. No user files committed.
- [x] Review meshing, scratch buffers, translucency, rebuild selection, material hashing, native arena uploads, mapped and fallback staging, vertex layouts, conservative region culling and Forge 1.12.2 meshing.
- [x] Stage source changes with exact guarded contexts, six deterministic common tests and mandatory test execution gate. Original patches retained.
- [x] Verify R2 build, regression gates and publication (47830571003), and original filename convention build (47831279451).
- [ ] Test on physical Radeon 680M with identical settings and compare R1/R2/R3 and original JAR.
- [ ] Further profiling: native buffer lifetime and leak tracking, packed vertex writes and JNI/Unsafe implementation, direct merge/copy bandwidth, region/arena fragmentation, staging ring wrap/full cases, adaptive scheduling and DH contention, shader draw overhead, dynamic light updates, and culling accuracy. Avoid changing ownership, GL synchronization, or graphics output without dedicated regression evidence. No PGO.

## R3 consolidated renderer candidate

- [x] Review native short/int stores and LWJGL2/3 abstractions, compact/quad-relative vertex encoding, normal classification, batch assembly and RadeonSI indirect draw selection, GL state tracking, light cache and shading, sprite cache, native buffer lifetime, staging ring, job metrics and scheduling.
- [x] Stage 18 new guarded transformations, retaining all 14 prior transformations, upstream identity and original autobuild filename.
- [x] Add paired-store packing, quad-relative shift, normal classification, all facing masks, metrics, cutoff and full-ring flush regression tests (13 total dedicated JUnit tests required).
- [x] Provide opt-in adaptive scheduler, conservative queue cap and automatic worker cap without changing fixed-scheduling defaults.
- [x] Verify R3 compile, regression tests and publication (47833812423).
- [ ] Benchmark on physical target and check Dynamic Lights/DH compatibility.
- [ ] Profile direct mesh copying and native allocation lifetime before replacing ownership/phantom reference tracking or introducing scratch trimming. Existing copy path already bulk copies; LWJGL positioned addresses have different implementation assumptions, so no raw-copy replacement without bounds/position/native tests.
- [ ] Profile real OpenGL fence waits, mapped buffer coherency and draw-batch cache reuse; real-context integration tests required before wider changes to GPU synchronization or buffer arena fragmentation policy.
- [ ] Profile lighting/atlas/sprite cache behavior, translucent sorting and occlusion traversal before changing invalidation, geometry or visibility semantics. Existing upstream caching, vectorization-friendly blending, compact layouts and indirect multidraw already cover many targets.
- [ ] Inspect generated Java 25 C2 assembly and use actual throughput/frametime data before adding explicit incubator Vector API, SIMD backend or changing shader arithmetic. No PGO or quality reductions.

## R4 consolidated memory and algorithm candidate

- [x] Audit native memory tracking, mesh scratch growth and retention, arena allocation, packed color correction, translucent partitioning, visibility masks, mapped staging, atlas cell state, adaptive scheduling, current lighting and shader/batch caches.
- [x] Implement 32 guarded transformations; total 64. Preserve previous patches, source identity and naming.
- [x] Stage 21 dedicated JUnit tests, existing boundary/patch probes, additional opt-in scratch trim probe and standalone actual NativeBuffer Java-side lifecycle probe with deterministic allocation test double.
- [x] Add opt-in compact-before-growth and scratch memory retention policy; preserve default policies. Add packed color scalar fallback and bound optional adaptive controller growth.
- [x] Verify R4 full CI build, tests and release (47836963005).
- [ ] Verify physical gameplay, Dynamic Lights/DH, and frame pacing with unchanged settings.
- [ ] Compare packed color scalar vs SWAR throughput with JMH or physical profiler, inspect Java 25 C2 generated code and measure explicit SIMD candidates before introducing incubator API dependencies or native ISA-specific code. SWAR is scalar packed-lane arithmetic, not AVX2.
- [ ] Profile real native memory copying and allocator behavior, GL fence waits, arena compaction vs growth, shader/draw cache and upload stalls. Do not transfer ownership or remove required mesh copies, change fences, or force new allocator/worker policies without evidence.
- [ ] Profile lighting, texture uploads, translucent dependency traversal and occlusion traversal before changing actual visibility, shading or invalidation semantics. No quality reductions, no PGO. Distant Horizons project remains deferred.

## R5 architectural candidate

- [x] Inspect the exact upstream native allocator, GPU arena, translucent partition/dependency paths, shader cache and GLSL sampling, worker queue and metrics, existing lighting and GL fence handling.
- [x] Stage 25 additional mandatory transformations; retain all 64 prior transformations. Optional bounded native pool, indexed arena and intersection cache, with original default policies; shader fallback and cleanup, last-option lookup cache and queue shutdown race correction.
- [x] Extend isolated NativeBuffer test-double probe for pool reuse, limits, stale keys, failed copy, leaked allocation and concurrent release; add actual arena/segment test-double probe for both indexed and linear search, upload and relocation; add graph and queue tests (23 dedicated JUnit methods total).
- [x] Verify corrected R5 CI and release (47841614490).
- [ ] Test default R5 with actual modpack and compare each optional policy independently.
- [ ] Explicit Java 25 Vector API/AVX2: compare actual C2-generated assembly/throughput, validate compatible packaging and exact arithmetic before introducing incubator modules or native ISA-specific code. R4 SWAR is already implemented, but is not AVX2.
- [ ] Zero-copy mesh ownership: current createMesh contract allows repeated independent copies and worker scratch reuse; redesign only after auditing every consumer and borrowed-view lifetime, and testing real native memory. Pooling reuses released allocation storage, not zero-copy transfer.
- [ ] GPU synchronization and RDNA2 shader performance: profile real OpenGL fence waits, driver shader assembly, fragment workloads, cache hit rate and bandwidth. R5 removes unused fallback shader work but does not alter fences, lighting arithmetic, texture sample count or visibility semantics. Test actual GL variants, dynamic lights and DH.
- [ ] Profile allocator/arena and graph policy tradeoffs and contention before changing defaults. Do not force worker or shader settings. Distant Horizons project remains deferred.

## R6 hardware-oriented candidate

- [x] Audit exact upstream scratch/result ownership, LWJGL2 and LWJGL3 allocation/free contracts, terminal Forge 1.12.2 mesh finalization, FIFO staging reclamation, merge sort, AO unpacking and built-in vertex shader corner fetches.
- [x] Add optional exact-capacity ownership transfer at the terminal single-facing mesh boundary, preserve default and repeatable-copy path, add partial-result failure cleanup.
- [x] Add optional nonblocking staging-pressure reclamation, bulk merge tails, single-pass light unpack and combined built-in GLSL corner fetch with custom layout fallback.
- [x] Implement optional 256-bit Vector API distance kernel, isolated resource loader with scalar fallback and mandatory packaged JAR verification under Java 25. No production module dependency in default path. Local Java 21 equivalent bridge/kernel smoke test passed 10,000 input cases; actual packaged Java 25 CI still pending at staging.
- [x] Extend dedicated JUnit regression methods to 25, native/mesh test doubles for adoption/detach, preserve earlier gates. Include runtime sources in automatic patch policy and corresponding source.
- [x] Verify R6 full CI and publication (47855815225).
- [ ] Check actual shader variants, world reload, dynamic lights and Distant Horizons compatibility; native and GL tests remain simulated.
- [ ] Run hardware A/B protocol for R3–R6 switches and compare R5/R6 default. Confirm target Vector API module availability and generated SIMD instructions; compare kernel throughput and whole-game frame times. Tune defaults only with evidence.
- [ ] More general zero-copy for non-exact and multi-facing meshes would need new ownership and upload layout contracts; do not conflate R6 exact-fit path with universal zero-copy.
- [ ] Profile RadeonSI compiled shaders, fence stalls, dynamic lighting, occlusion traversal and worker contention before additional changes or defaults. Distant Horizons development remains deferred; no PGO or visual quality reduction.

## R7 bounded ownership and locality candidate

- [x] Audit native capacity/accounting, terminal single-facing mesh lifecycle, vector gathers, visibility cache and graph traversal, Forge conversion and built-in GLSL decoding.
- [x] Add bounded non-exact single-facing ownership transfer, logical/physical size separation and pool/reclaim accounting. Preserve exact transfer and default repeatable copy path.
- [x] Add alternative contiguous vector loads/shuffles with packaged Java25 equivalence checks for both modes, and benchmark both against scalar.
- [x] Add cached region-origin and squared-distance fast paths, translucent early rejection and current-quad hoisting, empty Forge conversion and ordinal reuse, packed-light shader decoding, bounded optional staging ring capacity.
- [x] Add native prefix adoption, pool reuse and simulated leak reclamation, scratch detachment/slack/utilization checks, 200,000 visibility predicate comparisons; 26 dedicated JUnit methods total, all existing gates retained.
- [x] Verify R7 CI and release (47858690624).
- [ ] Physical game validation of default and each opt-in path.
- [ ] Multi-facing zero-copy needs a scatter/gather arena and draw-offset contract redesign; keep contiguous copy path until upload and rendering consumers are validated. General SIMD geometry/lighting, actual RDNA2 ISA specialization, dynamic lighting mod changes and automatic hardware tuning require physical measurements. No speculative default settings or PGO. Distant Horizons project remains deferred.

## R8 multi-facing mesh reuse and arena robustness candidate

- [x] Implement optional terminal first-facing prefix reuse, append remaining facings only when total fits, maintain physical memory accounting, facing order and contiguous layout; default and public repeatable-copy API unchanged.
- [x] Prepare relocation plan before mutating live segment metadata; clean up failed destination on allocation/copy submission exception, preserving original arena state in those failure paths.
- [x] Add optional fallback CPU scratch trimming after 120 idle flips and forward mapped flip to fallback; no pending-data release or fence changes.
- [x] Delay secondary translucent projection and optimize one-element rebuild candidate selection, preserve equivalence and unread array tail.
- [x] Add mesh append success/failure checks, simulated arena allocation/copy failure injection in both modes, fallback idle-retention probe and one dedicated selection test (27 total, 144 transformations).
- [x] Verify R8 CI/release (47861270570).
- [ ] Physical game and real GL/native validation.
- [ ] Measure R3–R8 independent options, kernel throughput/assembly, actual frame times, GPU stalls and allocator tradeoffs before choosing defaults. Broader SIMD, full multi-facing scatter/gather and RDNA2 shader specialization need target evidence; no arbitrary quality reductions or PGO.

## Explicitly deferred companion projects

- [ ] Celeritas Dynamic Lights 1.12.2: optimize separately later, after core Celeritas work; preserve existing add-on compatibility. Do not modify it during R8 or subsequent core-only revisions unless the owner directs otherwise.
- [ ] Distant Horizons 1.12.2: separate future project; keep current configuration and compatibility, no changes without owner direction.

Read `docs/DEVELOPMENT-HANDOFF.md` when continuing in a new chat.

## R9 core lighting and render-list candidate

- [x] Packed RGB multiplier, shared AO complement arithmetic, active-face invalidation mask, lazy rare render-list arrays, direct packed light extraction. 15 new guarded transformations; 159 total.
- [x] Add five dedicated equivalence/lifecycle tests (32 total), retain all prior CI gates.
- [x] Verify R9 CI/release (47867874005).
- [ ] Physical profiling and in-game compatibility remain outstanding.
- [ ] Continue only evidence-based improvements; no forced SIMD for four-element AO weights, no speculative RDNA2 instructions or GPU synchronization changes. Dynamic Lights and DH remain deferred until explicitly requested.

## R10 draw commands and hardware execution candidate

- [x] Reuse precomputed cull runs and tight nonuniform capacity bound; skip empty single runs; initialize only emitted indirect commands; preserve exact record layout and constructor failure cleanup.
- [x] Linear geometry union offsets, hoisted parallel normal reference/array, smaller initial recorder capacity and redundant GLSL mask elimination.
- [x] Optional vector parallel-plane classification/projection kernel and packaged Java25 equivalence/fallback check; diagnostic benchmark and one-shot target JVM flag inspection.
- [x] 172 transformations, 35 dedicated JUnit tests and mandatory indirect batch byte/lifecycle probe; previous gates retained.
- [x] Verify R10 CI and release (47928665931).
- [ ] Physical A/B of optional SIMD, recorder growth/retention, direct versus indirect CPU/GPU time and shared-memory contention.
- [ ] Further full scatter/gather zero-copy, native/GPU synchronization, actual RDNA2 ISA specialization and additional broad SIMD only with measured evidence. Core Celeritas first; Dynamic Lights and DH remain deferred. No PGO or forced flags.

## R11 visibility, upload and metadata candidate

- [x] Sorted facing mask traversal, insertion-coalesced staging queue, atlas owner-row and neighbor fast paths, FULL metadata unchanged-base fast path, bounded primitive metrics ring, priority head steal and quad-relative light packing.
- [x] Optional 256-bit visibility frame decoder with exact narrowing and scalar fallback, local Java21 decoder smoke across 4097 lengths; packaged Java25 equivalence/fallback gate and benchmark extended.
- [x] 187 guarded transformations, 37 dedicated JUnit methods, mandatory mesh metadata byte-addressed test double plus all previous gates; no test bypass.
- [x] Verify R11 CI/release (47942271859).
- [ ] Physical game validation of R11 and later revisions.
- [ ] Measure optional paths independently and tune only with physical evidence. Universal zero-copy, true driver ISA specialization, GPU fence redesign and automatic whole-game tuning remain unimplemented. Existing scalar snapshot may already auto-vectorize; no claim of reduced copy bytes. Dynamic Lights and DH remain deferred.

## R12 consolidated architectural candidates

- [x] Optional segmented terminal mesh ownership with all-facing eligibility preflight, native accounting/lazy legacy materialization and one contiguous GPU upload allocation. Eliminates CPU concatenation for eligible cases; not universal zero-copy.
- [x] Optional Java25 native-buffer SIMD quad index generation, aligned packed 64-bit high-precision vertex writes, worker-local Forge conversion scratch and exact optional tint table, compact shader mask simplification.
- [x] Optional nonblocking fence status query without stack buffer, wait or flush flag; original default preserved.
- [x] Offline conservative SIMD flag recommendation tool and direct native index benchmark, test policy and mandatory packaged verification. 204 transformations, 39 dedicated JUnit methods, all earlier gates retained.
- [x] Verify R12 CI (47955730240); R12 is the last verified CI baseline. Physically validate segmented upload with normal modpack, sorted/unsorted meshes, world reload and memory retention; compare each option separately.
- [ ] Unconditional zero-copy all layouts, broad SIMD vertex/lighting transformation, actual RDNA2 shader ISA specialization, automatic whole-game tuning and deeper GPU overlap need redesign and target measurements. Do not force speculative options or claim completion from source changes. Core development only; Dynamic Lights/DH deferred.

## R13 core candidate

- [x] Mixed-facing opt-in segmented ownership, compact native-word pairs, aligned partial lighting cache hoist, vanilla-like shader mask.
- [x] Two JUnit regression methods; raise both release gates to 41; 210 guarded transformations.
- [ ] Verify R13 CI and compare on actual hardware; R12 fallback.
- [ ] Profile remaining explicit SIMD, driver shader specialization, CPU/GPU overlap, worker scheduling and true zero-copy before further invasive changes. Whole-game tuning remains outstanding. No claims of physical performance.
