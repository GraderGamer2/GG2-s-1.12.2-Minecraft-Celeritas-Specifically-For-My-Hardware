# GG2 Celeritas for Minecraft 1.12.2

Independent hardware-targeted patch distribution of [Celeritas](https://git.taumc.org/embeddedt/celeritas). Upstream authors and credits remain intact. This is not an official upstream build.

Target: Minecraft 1.12.2, Cleanroom, Java 25 runtime, Debian 13 GNOME Wayland, AMD Ryzen 7 7735HS (Zen 3+) and Radeon 680M (RDNA 2, RadeonSI OpenGL). Preserve graphics, gameplay and compatibility with Distant Horizons and Celeritas Dynamic Lights. No PGO, no system modifications, no forced graphics settings.

## Automatic updates

GitHub Actions checks the original upstream Git HEAD at minute 23 of every hour (UTC; schedules may be delayed). It also runs on changes to the patch policy on main or manual dispatch. One workflow at a time. The exact upstream SHA plus a SHA-256 of the tracked workflow, scripts and patch manifest identify a build. Unchanged inputs are skipped; a failed combination is not automatically retried every hour. After diagnosing a failure, use Run workflow with retry_failed=true, or commit a corrected patch. Attempt tags record work attempted, not releases.

The patch engine requires exactly one reviewed context per mandatory patch, checks all contexts before writing, and fails closed on drift (including an upstream fix requiring patch retirement). It never publishes an unpatched fallback. A newer upstream change is evaluated independently. Build failures preserve the preceding release. Build job uses a read-only token; release publication occurs in a separate job and verifies hashes again.

Gradle uses upstream JDK 8/21 toolchains and -Pceleritas_target_versions=1.12.2 :common:test :forge122:packageJar. Java 25 is the intended runtime, not a reason to break upstream build toolchains. No third-party Maven publication credentials or mirror binaries required. CI uses standard ubuntu-latest runners.

## Initial optimization batch

- Mesh buffer exact-fit: avoid doubling native scratch capacity when the next primitive fits exactly.
- Fixed scheduling fast path: do not read the clock or update unused frame-time averages if upstream adaptive scheduling is disabled.

These are small source-level candidates, not measured FPS gains. Both contexts were inspected against upstream commit 550ab505867ecf8ee2f8bb53e7157dd56eea3c68 in the GTNewHorizons mirror. CI fetches the actual upstream source, never the mirror. The initial build passed compilation, tests and publication in run 47826496989. Physical Minecraft compatibility and performance have not been measured.

## Installation

Download only the 01-celeritas-forge-mc12.2-*-dev.jar asset from a published release. Remove the original Celeritas JAR before installing (do not use both). Keep the prior working JAR as rollback. The source archive, patch, reports and SHA256SUMS are also provided; these are not mods. Releases are prerelease candidates, not physical-hardware certifications.

## License

Celeritas is LGPL-3.0; modified Celeritas code in this repository and its patch manifest is distributed under the same terms. See original upstream COPYING and COPYING.LESSER and other notices in each corresponding source archive; no upstream credit or notice removal. Source provenance and checksums are attached to each release. The patch layer is not a claim of upstream endorsement.

See ROADMAP.md, AGENTS.md and CHANGELOG.md for the development process.

## R2 renderer optimization batch

The original two optimizations remain mandatory. R2 adds allocation-free material hashing, single-facing scratch builders for sorted passes, two-pass mesh assembly without a temporary list of buffer views, an empty translucency fast path, uniform-color correction fast path, in-place bounded rebuild heap selection, contiguous arena upload queues and in-place mapped staging copy consolidation. Remaining upload sizes are summed with explicit overflow checking. These changes preserve render formats, draw/copy ordering, fences and visibility rules. See [renderer audit](docs/R2-RENDERER-AUDIT.md). Six dedicated common tests are mandatory in addition to upstream tests and the initial mesh boundary probe. No benchmark claim; use previous release as fallback.

## Drop-in naming

Future releases use the autobuild convention `01-` plus the original Gradle production JAR filename (currently `01-celeritas-forge-mc12.2-2.6.0-dev.jar`). The mod ID, display name, version, packages, loader metadata and existing config remain upstream-defined; no metadata rewrite is performed. Packaging verifies the name/version match. Previous releases with `GG2-Celeritas-1.12.2.jar` can be renamed locally without changing bytes. Release titles and reports identify the unofficial modified build, with source and attribution retained. Never install both copies.

## R3 consolidated renderer candidate

R3 retains all 14 previous transformations and adds 18 guarded transformations (32 total), covering paired native vertex stores with byte-order/alignment preservation, quad-relative extent selection, normal classification, precomputed cull-run plans, sorted empty draw avoidance, primitive metrics traversal, cached alpha cutoff values, GL buffer state deletion, and mapped staging full-ring flush handling. Optional bounded adaptive scheduling and automatic worker caps are available; defaults preserve fixed scheduling and the original worker selection. Thirteen dedicated JUnit tests are required, together with upstream tests and the mesh boundary probe. These are correctness candidates, not measured FPS improvements.

Optional JVM system properties (not needed for the default build):

- `-Dgg2.celeritas.adaptiveScheduling=true`: enable upstream adaptive controller with bounded queue depth.
- `-Dgg2.celeritas.maxQueuedPerWorker=8`: cap adaptive queue target per worker (2–64, default 8); ignored by fixed controller.
- `-Dgg2.celeritas.maxAutomaticWorkers=4`: example automatic thread cap (1–10, default 10); explicit thread configuration is untouched. Choose only after measuring with DH and the integrated server.

See [R3 audit](docs/R3-RENDERER-AUDIT.md) for invariants, validation scope and remaining hardware-dependent work.

## R4 consolidated memory and algorithm candidate

R4 retains all 32 previous transformations and adds 32 new exact-context transformations (64 total). Explicit native frees unregister leak-tracking entries immediately, with an exactly-once claim and stale-queue handling. Native copy failure cleanup, checked scratch growth, optional scratch trimming, arena fit rejection and optional compact-before-growth, SWAR packed color correction, partition upper-bound searching, reuse of sorted indices, visibility mask lookup, atlas owner-state compaction, position-correct mapped wrap copies, enqueue-time copy coalescing and bounded adaptive queue growth are included. 21 dedicated JUnit tests plus existing patch/mesh probes and the new isolated NativeBuffer lifecycle probe are mandatory. Actual GPU, native allocator and Minecraft performance require separate physical validation.

Additional optional JVM properties (default rendering settings unchanged):

- `-Dgg2.celeritas.disablePackedColor=true`: use original scalar color correction for A/B tests.
- `-Dgg2.celeritas.compactArenaBeforeGrowth=true`: prefer same-capacity compaction when total space suffices. May increase copy frequency; test before enabling permanently.
- `-Dgg2.celeritas.maxRetainedScratchKiB=1024`: example per-buffer retention target, disabled by default (0). Oversized scratch is released only after 32 consecutive low-usage sections, not while in use; subsequent allocation is lazy.

R3 adaptive scheduling remains opt-in. R4 adds a one-worker-count-per-frame limit on target increases in that optional mode, while allowing immediate decreases. Explicit worker settings remain untouched. See [R4 audit](docs/R4-RENDERER-AUDIT.md).

## R5 architectural candidate

R5 retains all 64 R1–R4 transformations and adds 25 guarded transformations (89 total). It introduces an optional bounded exact-size native allocation cache, optional size/offset-indexed GPU arena free segments, optional bounded translucency intersection bitsets, atomic chunk-job shutdown/drain, last shader-option lookup caching, partial shader compilation cleanup, and an atlas fallback shader fast path. The latter preserves texture filtering, color precision, derivative placement and sample selection. The default allocator, arena selection and translucency policy remain unchanged. No actual RadeonSI benchmark claim.

Additional optional JVM properties (disabled by default):

- `-Dgg2.celeritas.nativePoolMiB=8`: exact-size reuse of explicitly freed native allocations; 0–32 MiB, at most 64 entries, each at most 1 MiB. Total allocated native bytes include cached allocations. The cache is trimmed at renderer deletion and before emergency forced reclamation.
- `-Dgg2.celeritas.indexFreeSegments=true`: indexed best-fit GPU arena search; equal-size ties retain the lowest offset (original traversal order). May trade tree maintenance for faster search.
- `-Dgg2.celeritas.cacheIntersections=true`: bounded symmetric intersection bitsets for translucent partition groups of 32–2048 quads. May trade up to 512 KiB of temporary storage per group for fewer repeated intersection tests.

All three properties are independent. Start with defaults; measure each separately on the actual target. Twenty-three dedicated JUnit methods and isolated native lifecycle/pool, mesh and arena probes are mandatory. See [R5 audit](docs/R5-RENDERER-AUDIT.md).

## R6 hardware-oriented candidate

R6 retains the 89 R1–R5 transformations and adds 17 guarded transformations (106 total), two runtime source files and Java 25 packaged-vector validation. The optional exact-size terminal mesh ownership transfer avoids a scratch-to-result copy when a single facing's allocation is already exactly sized. The public repeatable-copy API remains available; default behavior stays on it. Mesh assembly and grouping release partial results on failure. Merge-sort tails use bulk copies, AO light unpacking reads each packed value once, and the built-in pulled vertex shader formats consolidate corner color/light fetches, preserving custom-format fallback. An optional staging-pressure poll reclaims only already-signaled fenced ranges; no waiting or unsafe fence bypass.

Optional JVM switches, all off by default:

- `-Dgg2.celeritas.transferExactMesh=true`: transfer only a terminal, single-facing, exact-capacity scratch allocation; other meshes still copy. Experimental; verify native lifetime on the target.
- `-Dgg2.celeritas.reclaimStagingOnPressure=true`: nonblocking FIFO fence status poll before a transfer would fall back. Can increase driver calls; measure separately.
- `--add-modules=jdk.incubator.vector -Dgg2.celeritas.vectorDistances=true`: optional 256-bit distance kernel for dynamic translucency groups of at least 128 quads. The JVM must include `jdk.incubator.vector` (check with `java --list-modules`). Disabled/missing module falls back to the scalar path; never add the module flag to a stripped runtime lacking it. Actual SIMD instruction selection and performance depend on C2. No claim of measured AVX2 instructions or speedup.

The kernel is compiled separately under JDK 21, packaged as a non-classpath `.bin` resource, and lazily defined only by the optional bridge. Java 25 CI tests the **packaged JAR** with the module enabled, disabled and missing from the resolved module graph. The regular Forge packaging target is unchanged. To compare scalar and vector kernel throughput on the actual machine, use a full JDK 25: `JAVA_HOME=/path/to/jdk-25 bash scripts/benchmark-vector.sh --jar /path/to/01-celeritas-forge-mc12.2-2.6.0-dev.jar`. This diagnostic measures the distance kernel, not game FPS. See [R6 audit](docs/R6-RENDERER-AUDIT.md) and [hardware validation](docs/HARDWARE-VALIDATION.md).

## R7 bounded ownership and cache locality candidate

R7 adds 23 guarded transformations (129 total), retaining all previous transformations and 26 dedicated JUnit methods. The terminal single-facing mesh transfer supports bounded unused allocation capacity while exposing only initialized bytes; the native pool and reclamation account for the physical size. Alternative contiguous 256-bit vector loads and shuffles avoid indexed gathers without changing distance arithmetic. The default vector gather path and scalar fallback remain intact. Region classification cache hits avoid calculating region origins; squared search distance is computed once per search, translucent dependencies reject impossible relations earlier, empty Forge conversion work is skipped, and built-in shader light decoding is simplified. All original settings are preserved.

Optional JVM properties:

- `-Dgg2.celeritas.transferExactMesh=true -Dgg2.celeritas.meshTransferSlackKiB=64`: allow non-exact single-facing transfers with at most 64 KiB unused capacity (0–256 KiB; default 0), at least 50% utilization. Actual capacity remains accounted for; not multi-facing zero-copy.
- `-Dgg2.celeritas.vectorContiguousLoads=true`: select contiguous-load/shuffle mode when `vectorDistances=true` and the vector module is available. Default remains the R6 gather implementation. Both paths must pass packaged Java25 verification.
- `-Dgg2.celeritas.stagingMiB=32`: example mapped staging ring capacity (4–64 MiB; default 16). No change to fallback or fence semantics.

Use the existing benchmark script to compare both SIMD modes against scalar. See [R7 audit](docs/R7-RENDERER-AUDIT.md) and [hardware validation](docs/HARDWARE-VALIDATION.md). No measured performance claims.

## R8 multi-facing mesh reuse and arena robustness candidate

R8 retains 129 previous transformations and adds 15 guarded transformations (144 total). Eligible terminal multi-facing meshes can reuse the first facing's allocation and append remaining facings into spare capacity; the first facing is not copied, and the GPU still receives the original contiguous layout. Other meshes use the existing copy path. Arena relocation prepares copy commands before changing live segment metadata and deletes the new destination if allocation/copy submission throws. Optional fallback staging retention frees oversized idle CPU scratch after 120 idle flips. Additional translucency rejection and single-candidate selection fast paths preserve ordering.

Optional JVM properties, disabled by default:

- `-Dgg2.celeritas.transferExactMesh=true -Dgg2.celeritas.mergeIntoScratch=true`: reuse the first facing of eligible terminal meshes. `meshTransferSlackKiB` retains its existing bound; other facings are still copied. No universal zero-copy claim.
- `-Dgg2.celeritas.fallbackRetainMiB=1`: release fallback CPU scratch larger than 1 MiB after 120 idle flips with no pending data. Range 0–16 MiB; 0 disables trimming. Does not change mapped GPU memory or fences.

27 dedicated JUnit methods and existing probes remain mandatory, including the new fallback-retention probe and arena relocation failure tests. See [R8 audit](docs/R8-RENDERER-AUDIT.md), [hardware validation](docs/HARDWARE-VALIDATION.md), and [development handoff](docs/DEVELOPMENT-HANDOFF.md). Dynamic Lights and Distant Horizons optimization projects are explicitly deferred. No measured FPS claim.

## R9 core lighting and render-list candidate

R9 adds 15 exact-context transformations (159 total) and five dedicated JUnit methods (32 total). Packed RGB scalar multiplication uses independent integer lanes without altering alpha or rounding. Ambient-occlusion corner weights reuse complements; the worker-local smooth-light cache clears only initialized face slots. Render lists allocate block-entity and dynamic-sort arrays lazily. Compact and vanilla-like vertex encoders use direct packed-light extraction. All R9 changes are active by default; no new options, external dependencies, quality changes or PGO. See [R9 audit](docs/R9-RENDERER-AUDIT.md). R8 CI passed (47861270570); R9 pending. Dynamic Lights and Distant Horizons remain deferred.

## R10 draw commands and hardware execution candidate

R10 adds 13 guarded transformations (172 total), 35 dedicated JUnit methods, and a mandatory actual indirect batch byte/lifecycle probe. Nonuniform culling reuses R3's run plans and reserves at most four commands per section rather than seven; empty single-run commands are skipped. RadeonSI's existing indirect command path initializes only emitted records, preserving their exact five-word layout. Geometry union and parallel normal-dot loops reduce repeated offset/address work; smaller initial translucent recorder arrays grow as required. An optional 256-bit SIMD parallel-plane classification/key kernel is independently enabled by `-Dgg2.celeritas.vectorParallelKeys=true` and `--add-modules=jdk.incubator.vector` (only when present in the actual JRE). Groups below 128 and unavailable kernels use scalar code; nonparallel groups retain the original rejection. No default vector switch enabled. Compact shader removes a redundant integer mask.

Java JARs do not use GCC `-O3`, `-flto` or `-march=znver3` for Java bytecode. The separate GG2 Java25 JRE build already applies these native flags where appropriate; HotSpot C2 selects machine instructions at runtime and RadeonSI compiles GLSL. Do not force unmeasured JVM flags. Use `bash scripts/inspect-target-jvm.sh /path/to/bin/java [game JVM options]` for one-shot effective flag/module checks. See [R10 audit](docs/R10-RENDERER-AUDIT.md) and [hardware validation](docs/HARDWARE-VALIDATION.md). R9 passed CI (47867874005). R10 staged, CI pending; no real FPS or GPU speed claim. Dynamic Lights and Distant Horizons remain deferred.

## R11 visibility, upload and metadata candidate

R11 adds 15 guarded source transformations (187 total) and 37 dedicated JUnit methods. Sorted draw assembly iterates only populated facing-mask bits, mapped staging no longer repeats the merge scan after insertion-time coalescing, atlas classification hoists row invariants and compares adjacent owner cells directly, FULL mesh metadata skips rewriting unchanged base offsets for complete-primitive ranges, and metrics use a bounded primitive ring (128 initial, 10000 maximum). Head-job stealing uses the existing heap head, preserving permit and priority behavior. Quad-relative light packing uses exact shifts and masks. Optional `-Dgg2.celeritas.vectorVisibilityFrames=true` with `--add-modules=jdk.incubator.vector` decodes large visibility frame arrays with 256-bit source vectors and exact 32-bit narrowing; scalar fallback and snapshot semantics unchanged. Existing source-level changes active by default, new SIMD option off by default. No new dependencies, PGO, forced settings, quality changes or new GL fence policy. See [R11 audit](docs/R11-RENDERER-AUDIT.md). R10 passed CI (47928665931); owner reported normal gameplay and shutdown, exact installed artifact identity and FPS not verified. R11 CI pending. Dynamic Lights and Distant Horizons remain deferred.

## R12 segmented mesh and native vector candidate

R12 adds 17 guarded transformations (204 total), 39 dedicated JUnit methods and additional mandatory native ownership, direct-vector and fence tests. Optional segmented CPU mesh ownership removes the concatenation copy for eligible terminal multi-facing meshes. Every nonempty facing must pass capacity/slack preflight; the renderer still allocates one contiguous GPU segment and uploads facing chunks at consecutive byte offsets. Legacy contiguous buffer access lazily materializes on demand. The original repeatable copy path remains available. Optional Java25-only native SIMD writes direct and triangulated quad index buffers into existing native storage with the stable FFM API; no intermediate index array for sequential indices. Existing partition-tree streaming remains scalar. Optional zero-timeout GL fence polling uses no wait or flush flag, only reclaims signaled fences. Optional tint lookup preserves exact legacy float rounding. Default changes include aligned native-endian 64-bit vertex word pairs, Forge conversion scratch reuse and redundant compact shader mask removal.

New experimental JVM options (all off by default):

- `-Dgg2.celeritas.transferExactMesh=true -Dgg2.celeritas.segmentedMeshes=true -Dgg2.celeritas.meshTransferSlackKiB=64`: eligible multi-facing ownership transfer (slack bound applies per facing, minimum 50% utilization). GPU staging still copies. Original contiguous fallback if any facing fails preflight.
- `--add-modules=jdk.incubator.vector -Dgg2.celeritas.vectorQuadIndices=true`: Java25 native-buffer index SIMD (>=128 quads). Check installed module first. Scalar fallback when unavailable; do not force module flag on stripped runtime.
- `-Dgg2.celeritas.clientFencePoll=true`: optional zero-timeout client poll; compare driver cost individually.
- `-Dgg2.celeritas.tintLookup=true`: optional lazily initialized 64 KiB exact tint lookup; compare cache cost against scalar.

The standalone `scripts/recommend-vector-flags.py` runs existing packaged kernel benchmarks on a supplied JAR/JDK and proposes distance/parallel/snapshot SIMD flags only if all tested production-relevant sizes improve by at least 5% and median ratio >=1.15. It does not edit settings, measure game FPS or choose whole-game worker/fence/native index defaults. `scripts/benchmark-native-vector.sh` compares the new index kernel against a ByteBuffer scalar reference, not actual LWJGL throughput. R11 passed CI (47942271859); R12 CI pending at staging. See [R12 audit](docs/R12-RENDERER-AUDIT.md) and [hardware validation](docs/HARDWARE-VALIDATION.md). Dynamic Lights, Distant Horizons and the JRE remain untouched. No PGO or quality changes.

## R13 core candidate

R13 adds 6 guarded transformations (210 total) and 2 dedicated JUnit methods (41 total). Mixed-facing terminal mesh ownership is independently opt-in via `-Dgg2.celeritas.hybridSegments=true` together with transferExactMesh and segmentedMeshes; eligible buffers transfer ownership while ineligible facings are copied individually, and all-ineligible meshes keep the existing contiguous fallback. This trades fewer copied bytes for potentially more allocations and GPU upload commands. Compact vertices use three aligned native-endian 64-bit stores with original unaligned layout. Aligned partial-face lighting retains its worker-local face reference across four vertices, preserving float operation order; vanilla-like shader removes a redundant mask. R12 CI succeeded (47955730240). R13 CI and physical validation pending. Full zero-copy, broad explicit SIMD vertex/lighting kernels, RadeonSI ISA changes, deeper GPU overlap, hardware-adaptive worker scheduling and whole-game automatic tuning are not implemented by this batch; those require measured evidence and architectural work. No forced settings, PGO, quality reduction or companion/JRE changes.
