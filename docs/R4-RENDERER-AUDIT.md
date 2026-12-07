# R4 consolidated renderer audit

Reviewed upstream commit 550ab505867ecf8ee2f8bb53e7157dd56eea3c68, the same exact source as R1–R3. R3 workflow 47833812423 passed and published on December 7, 2026. CI fetches authoritative upstream. Source review uses matching Git mirror. Target: Minecraft 1.12.2 Cleanroom / Java 25 / Debian 13 / Ryzen 7 7735HS / Radeon 680M RadeonSI. No new production dependency, PGO, quality or mod identity change.

## Implemented changes and limits

| Area | Change | Correctness contract |
|---|---|---|
| NativeBuffer | Store phantom tracking key and remove its entry immediately on explicit free | Synchronized map removal claims allocation once, reachability fence keeps owner alive during release; stale queue entries ignored. Freed flag volatile. Existing GC recovery and leak warnings remain. Borrowed direct views still require owner lifetime; concurrent access/free unsupported. |
| Native copy | Release destination if copy throws | Same bytes on success; no raw-pointer copy substitution or ownership transfer. |
| Scratch | Check growth overflow; optional per-buffer retention threshold and 32-section low-use hysteresis | Only release at start of new section, after prior bytes are obsolete; lazy reallocation; disabled by default. Not a hard memory cap. |
| Arena | Reject impossible fits before scanning free segments; optional compact-before-growth | Existing best-fit ordering and buffer transfer logic unchanged; default upstream growth policy. Opt-in policy may trade repeated copies for smaller allocation. |
| RDH color | Two independent 16-bit lanes per integer with bias 512, 1024-entry exact-rounding table | Each lane remains 2..1022 so no carry/borrow; exact original float rounding used at table construction. Scalar rollback property. No shader/color precision changes. Scalar SWAR, not actual AVX2. |
| PartitionTree | Binary upper bound for sorted planes longer than eight; small scan retained, reuse exclusively owned sort index array | Same <= threshold, tie, signed zero and NaN threshold behavior; same quad order, no altered tolerance. No changed visibility relation. |
| VisibilityEncoding | 64 precomputed incoming masks, fallback to original expression for other values | Exact bit representation; no culling aggressiveness change. |
| AtlasEdgeMask | Owner 0 = none, positive sprite+1, -1 = fallback | One int array rather than int + boolean arrays, no initial fill; exact edge/fallback flags. No atlas format or sampling changes. |
| MappedStagingBuffer | Wrap slices honor source position and preserve limit; coalesce contiguous pending copies on insertion | Original destination identity and contiguous read/write predicates; same GL copy order, fences, ranges and byte accounting. R2 deferred coalescer remains safety net and comparison oracle. |
| Adaptive scheduler | Limit increase to one worker-count per controller update; allow immediate decreases | Optional mode only, same floor/cap and explicit thread configuration. Not a measured optimum. |

## Tests

Retain all 32 previous transformations and tests. 32 new transformations, 64 total. Add eight JUnit methods (21 total): all 1,021 correction factors per channel, 20,000 partition upper-bound cases, 10,064 visibility mask comparisons, arena capacity policy sweep, scheduler growth bounds, 2,000 randomized atlas layouts, positioned wrap slicing and 2,000 randomized early copy-coalescing cases. R2 random color and R3 ring interval tests retained.

Patch engine and original mesh boundary probe remain mandatory. Probe runs with default and 1 KiB opt-in scratch retention, exercising high-use retention, 32 low-use sections, release and lazy allocation. A separate NativeBuffer probe compiles the actual patched class against a deterministic allocation/map/log test double: 10,000 explicit alloc/free cycles, stale enqueued references, simulated leaked buffer reclamation, positioned copy, injected copy failure, and 200 concurrent double-release races. These are Java-side behavioral tests, not real native allocator or actual GC timing tests. The publication gate requires all 21 JUnit tests and successful probes. Compilation pending at staging.

## Remaining hardware-dependent work

Raw mesh copy removal would require changes to scratch/result ownership or pointer lifetime; existing bulk copy remains. The two LWJGL backend address conventions differ. Do not substitute raw pointers blindly. Explicit Vector API/AVX2, GLSL arithmetic, GPU fence waiting, GPU arena compaction defaults, ambient occlusion/shader math and more aggressive visibility require physical profile and compatibility evidence. Upstream already has AMD Mesa indirect multidraw, render-list and shader caching, conservative culling, and smooth-light cached packed data; do not duplicate them. The current batch improves actual color/atlas/visibility preprocessing but leaves dynamic light invalidation and shader calculations unchanged. No claims about FPS or actual native/GPU synchronization from CI.

## Optional tests on target

Start R4 with existing JVM flags and unchanged settings. Compare same camera route and world, power state, modpack and render settings against R3. Separately compare `-Dgg2.celeritas.disablePackedColor=true`, `-Dgg2.celeritas.compactArenaBeforeGrowth=true`, `-Dgg2.celeritas.maxRetainedScratchKiB=1024`, and previous adaptive scheduling properties; don't enable all experimental flags together for the first comparison. Compare frametime percentiles, native memory, GPU allocation/transfer and chunk rebuild rates. Keep old JAR outside mods directory for rollback.
