# Changelog

## Initial candidate (not yet compiled)

- Added hourly direct-upstream source tracking and exact SHA/policy deduplication.
- Added fail-closed, mandatory automatic patching and read-only build / separate release publication.
- Build only Minecraft 1.12.2 using upstream Gradle, Java 8 and Java 21; Java 25 remains the target runtime.
- Avoid unnecessary native chunk mesh buffer reallocation when a primitive fits exactly (including exact boundary).
- Move fixed-scheduler return before unused clock/EMA calculations when adaptive scheduling is off.
- Added patch context tests, actual mesh builder boundary test with LWJGL test double, upstream common unit tests, runnable JAR identity and license checks.
- Attach full corresponding source, source diff, patch/build reports and SHA-256 checksums. Preserve all previous releases and upstream notices.
- No GPU benchmark or physical Minecraft validation performed. No claim of measured FPS improvement.

## R2 candidate

- Retain the two initial patches; optimize sorted scratch builder creation and mesh merging, empty translucency analysis, uniform-color correction and material hash computation.
- Reuse rebuild candidate array prefix as bounded heap, including zero-limit case; preserve exact selection order.
- Use contiguous ArrayList upload queues with stable removal, sum remaining sizes without streams and reject integer overflow.
- Compact mapped staging command runs in place, preserving destination identity, adjacency checks, command order, flush ranges, byte accounting, fences and queue clearing on GL exception.
- Add six dedicated renderer tests (randomized heap/full-sort and copy-range equivalence, uniform/random correction, empty/partial recorder, sorted builder routing, material hash), retain all earlier tests. Test source included in corresponding source and policy hash. Publication rejects missing or skipped custom tests.
- Inspect owner-supplied mod metadata/config; no settings or third-party binary changes. Initial workflow and release verified; R2 compilation and physical testing pending at staging.

## Drop-in packaging

R2 build and publication succeeded (run 47830571003). Preserve the upstream autobuild asset naming pattern and validate mod name/version against the filename. No change to renderer patches or JAR internals. Prior releases remain available. Physical compatibility still requires gameplay testing.

## R3 consolidated candidate (staged)

- Combine pairs of native short vertex stores into aligned 32-bit stores with native-order packing and unaligned fallback; preserve packed formats and shader layouts.
- Simplify quad-relative shift calculation to a single maximum translated extent; preserve rounding and precision.
- Replace axial dot-product loop with equivalent ordered scalar comparisons, preserving finite-input handling and ties; precompute all 128 cull-run plans.
- Skip empty sorted draw commands before offset access and native writes. Preserve nonempty order and both direct/indirect paths.
- Reduce metric iteration boxing, repeated alpha cutoff enum array allocation and redundant handle reads.
- Skip zero-length mapped transfers and correct full-ring flush range selection without changing fences/copy ordering.
- Expose opt-in adaptive queue and automatic worker caps; defaults remain upstream fixed scheduling and automatic worker policy.
- Add seven regression methods; 13 dedicated tests now mandatory. All R1/R2 changes, hourly patching, source checksums and drop-in naming retained.
- R2 and naming build passed. R3 compilation and physical tests pending at staging. No measured FPS claim.

## R4 consolidated candidate (staged)

- NativeBuffer: immediate unregister on explicit free, exactly-once release claim, stale reference handling, volatile freed state and copy failure cleanup.
- Scratch growth: checked capacity arithmetic and opt-in hysteretic release of oversized scratch; no live data dropped.
- Arena: skip impossible free-segment scans and optional same-capacity compaction before growth.
- Packed color: two 16-bit lanes per integer with exact original rounding lookup, scalar rollback switch.
- Translucent partition: hybrid linear/binary upper bound and reuse of sorted index array.
- Visibility: precomputed valid incoming masks, original fallback for out-of-range input.
- Atlas: combine fallback and sprite ownership into one integer array; preserve exact border flags.
- Mapped staging: respect source position in wrapped slices and coalesce contiguous pending copies as they arrive; existing fences and flush accounting unchanged.
- Adaptive scheduler: bound target increases in optional mode; immediate decreases and default fixed behavior retained.
- 64 mandatory transformations; 21 dedicated JUnit tests plus patch/mesh and NativeBuffer lifecycle probes. No hardware performance claims. R3 CI passed (47833812423); R4 CI pending at staging.

## R5 architectural candidate (staged)

- Optional exact-size native allocation reuse (bounded to 0–32 MiB, 64 slots, 1 MiB per allocation); preserve live-plus-cached accounting, exact-once release and GC leak fallback. Trim on renderer deletion and emergency collection.
- Optional size/offset ordered free-segment index for GPU arenas, preserving original best-fit and equal-size tie order through split/merge/resize/delete.
- Optional symmetric intersection bitsets for bounded translucent partition groups, preserving scalar graph degrees and primary-selection order.
- Atomic job submission and shutdown drain close acceptance/cancellation race; preserve priority and FIFO order.
- Cache last shader option/program lookup; clean up partial shader creation failures. Move unused atlas bounds and footprint arithmetic out of fallback shader path without moving derivatives or changing samples.
- Extend tests to 23 dedicated JUnit methods and both pool and arena modes in isolated probes. 89 mandatory transformations, all R1–R4 retained. R4 workflow passed; R5 build pending at staging. No hardware measurements, actual zero-copy transfer or explicit AVX2 backend.

### R5 test harness correction

- Run 47839904169 applied all 89 patches and passed patch, mesh, native lifecycle and optional pool probes. Isolated arena javac omitted upstream PendingBufferCopyCommand.java, causing seven unresolved-symbol errors before Gradle. Include the actual third production source in the isolated probe, retaining both arena modes and every release gate. No renderer patch changes; corrected run pending.

## R6 hardware-oriented candidate (staged)

- Optional 256-bit Vector API dynamic translucent distance kernel, separately compiled resource, lazy bridge with scalar fallback and Java 25 packaged JAR equivalence/fallback gate. Default no incubator module requirement. Actual AVX2 instruction selection unmeasured.
- Optional terminal exact-size single-facing mesh ownership transfer, original repeatable-copy API/default preserved. Free partial vertex/index/group results on assembly failure.
- Optional nonblocking staging pressure poll of already signaled FIFO fences; original fencing and fallback unchanged.
- Bulk merge-sort tails preserve original ordering; single-pass AO lightmap unpack; combine built-in pulled vertex color/light corner reads with custom-format fallback.
- 106 guarded transformations, two runtime sources, 25 dedicated JUnit tests and extended mesh/native adoption probes. Existing arena, pool and all other regression gates retained. R5 corrected workflow passed (47841614490); R6 build pending at staging.

## R7 bounded ownership and locality candidate (staged)

- Optional single-facing non-exact scratch transfer within configured slack and utilization limits; logical mesh length separate from native allocation capacity, physical size tracked through release/reclaim/pool.
- Optional contiguous vector loads and shuffle/blend deinterleaving; both SIMD modes compared with scalar in packaged Java25 checks and benchmark.
- Avoid redundant region origin calculation on cache hits and repeated search-distance squaring; hoist current quad and reject impossible translucency relations earlier.
- Skip empty Forge conversion, reuse layer ordinal, simplify packed light extraction in built-in vertex shaders. Optional bounded mapped staging ring capacity.
- Add 200,000 visibility predicate comparisons and native/scratch prefix lifecycle tests; 129 transformations, 26 dedicated JUnit tests. R6 passed (47855815225); R7 CI pending. No physical performance claims.

## R8 multi-facing mesh reuse and arena robustness candidate (staged)

- Optional first-facing scratch reuse for eligible terminal multi-facing meshes, append remaining facings without copying the existing prefix. Contiguous upload layout unchanged.
- Prepare arena relocation plan before metadata mutation; delete failed destination after allocation/copy submission exception, retain original live offsets/index.
- Optional idle fallback CPU scratch release and mapped-to-fallback flip forwarding; preserve GPU fences and defaults.
- Delay secondary projection for rejected translucent relations; linear minimum fast path for one requested rebuild candidate.
- 15 new guarded transformations (144 total), 27 dedicated JUnit methods; new mesh/arena failure checks and fallback retention probe. R7 successful (47858690624). R8 compilation and tests pending. Dynamic Lights and DH deferred.

## R9 core lighting and render-list candidate (staged)

- Packed RGB single-factor multiplication, original integer rounding and alpha retained.
- Share AO complement arithmetic; invalidate only initialized AO face data at position change.
- Allocate block-entity and dynamic-sort list arrays only when first used.
- Direct packed-light byte extraction in compact and vanilla-like formats.
- 159 transformations (15 new), 32 dedicated JUnit tests (5 new); all earlier tests retained. R8 CI passed (47861270570), R9 pending. No new options or measured performance claims.

## R10 draw commands and hardware execution candidate (staged)

- Nonuniform draw capacity bounded by actual disjoint facing runs; reuse packed run table, skip empty single runs, replace floor division by 16 with exact signed shift.
- Indirect records initialize only emitted entries; preserve complete five-word GL command layout, release native storage if buffer construction fails.
- Linear geometry union offsets, hoisted parallel-order normal loads, smaller initial translucent recorder arrays; compact shader bit extraction simplification.
- Optional 256-bit parallel-plane key/classification SIMD kernel with scalar fallback; extend packaged Java25 checks, diagnostic benchmarks and one-shot JVM flag inspector.
- 13 new guarded transformations (172 total), 35 JUnit methods, indirect batch probe and all prior gates. R9 passed (47867874005), R10 pending. No changes to custom JRE or companion mods. No measured performance claims.

## R11 visibility, upload and metadata candidate (staged)

- Iterate populated sorted facing mask bits, skip redundant staging-command consolidation, hoist atlas row invariants and direct neighbor checks.
- Skip FULL row rebase if valid contiguous mesh base offsets unchanged; bounded primitive metrics ring grows from 128 to 10000; head-job steal fast path; exact quad-relative light packing.
- Optional 256-bit visibility frame decoding, exact 64-to-32-bit conversion, independently reversible and scalar fallback; local Java21 decoder smoke passed 4097 lengths, Java25 packaged gate pending.
- 15 new transformations (187 total), 37 JUnit methods, new byte-addressed metadata probe, prior tests retained. R10 CI passed (47928665931); R11 pending. No measured FPS/driver ISA claims.

## R12 segmented mesh and native vector candidate (staged)

- Optional multi-facing segmented native ownership and contiguous GPU uploads, no CPU concatenation for fully eligible meshes; lazy materialization for legacy API, same ownership/accounting and fallback.
- Optional separately packaged Java25 FFM/256-bit native quad index kernel for direct and triangulated, sequential and mapped orders; scalar fallback.
- Optional zero-timeout fence poll, optional exact legacy tint product lookup, aligned packed high-precision vertex words, worker-local Forge conversion scratch and redundant compact shader mask removal.
- Conservative offline SIMD flag recommendation tool and new native index diagnostic; preserve all previous tests, add mandatory segmented ownership/upload, native vector byte and fence lifecycle checks. 204 guarded transformations, 39 JUnit methods. R11 passed (47942271859), R12 pending. No physical benchmark claim.

## R13 core candidate

R13 adds 6 guarded transformations (210 total) and 2 dedicated JUnit methods (41 total). Mixed-facing terminal mesh ownership is independently opt-in via `-Dgg2.celeritas.hybridSegments=true` together with transferExactMesh and segmentedMeshes; eligible buffers transfer ownership while ineligible facings are copied individually, and all-ineligible meshes keep the existing contiguous fallback. This trades fewer copied bytes for potentially more allocations and GPU upload commands. Compact vertices use three aligned native-endian 64-bit stores with original unaligned layout. Aligned partial-face lighting retains its worker-local face reference across four vertices, preserving float operation order; vanilla-like shader removes a redundant mask. R12 CI succeeded (47955730240). R13 CI and physical validation pending. Full zero-copy, broad explicit SIMD vertex/lighting kernels, RadeonSI ISA changes, deeper GPU overlap, hardware-adaptive worker scheduling and whole-game automatic tuning are not implemented by this batch; those require measured evidence and architectural work. No forced settings, PGO, quality reduction or companion/JRE changes.
