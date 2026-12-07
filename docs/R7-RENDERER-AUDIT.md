# R7 bounded ownership and cache locality audit

Baseline upstream 550ab505867ecf8ee2f8bb53e7157dd56eea3c68; exact matching mirror for inspection, authoritative upstream fetched by CI. R6 workflow 47855815225 passed. Target: Cleanroom Minecraft 1.12.2, Java25, Debian13, Ryzen 7 7735HS/Radeon 680M. 129 guarded transformations (106 prior +23). 26 dedicated JUnit methods; no new external dependency, no PGO, no forced quality or settings changes.

## Changes and invariants

| Area | Change |
|---|---|
| NativeBuffer | Separate initialized logical length from physical allocation bytes; only expose logical prefix, account/release/reclaim and pool by actual capacity. Normal allocations and exact adoption unchanged. |
| Mesh ownership | Optional terminal single-facing transfer can accept non-exact capacity if slack <= configured 0–256 KiB and at least half occupied. Default slack 0 and transfer disabled. Original repeatable-copy and multi-facing contiguous mesh contract unchanged. |
| Vector distance | Optional contiguous loads of three 256-bit vectors for eight xyz triplets, static lane shuffles and masks blend correct components. Ordered mul/add and scalar tail unchanged. Default gather path unchanged. Both modes exercised through packaged Java25 bridge. |
| Occlusion | Region cache hit skips origin calculation, miss still uses exact same classify; precompute search distance square per search. No visibility change, no new cache invalidation. |
| Translucency | Hoist current quad index in DFS; reject first failed projection before computing secondary tolerance. Negated comparison preserves NaN behavior. |
| Forge conversion | Skip empty vanilla buffers before allocation/access, reuse layer ordinal without changing callbacks or layer order. |
| GPU staging | Optional mapped ring size 4–64 MiB, default 16; same allocation/flush/fence policies. |
| Shader | Compact and vanilla-like light extraction directly shifts 16/24 bits then masks 8 bits, exactly equivalent for uint. No change to texture sampling or lighting. |

## Validation

All new contexts verified against pinned source with earlier transformations applied. Extend actual mesh builder test double for bounded prefix, failed slack/utilization, detached lifetime and reallocation. Extend actual NativeBuffer allocation test double for logical vs physical capacity, pool reuse by physical size, simulated leak reclaim and invalid capacity rejection. Add 100,000 seeded pairs in both directions (200,000 predicate checks) against original formula including arbitrary float normals. Existing 25 tests and all probes retained. Java25 packaged bridge verifies both gather and contiguous modes using existing 10,000 seeded input cases per mode, and missing module / disabled fallback. No physical GPU or native memory validation performed at staging. No tests skipped to force release.

## Limits

Multi-facing scatter/gather zero-copy is not implemented: RenderRegionManager and GPU arena consume one contiguous vertex allocation per pass; redesigning this without validating every draw-offset and ownership consumer is unsafe. SIMD expansion here changes the distance kernel's memory access pattern, not all geometry/lighting. No actual assembly, VGPR or RDNA2 specialization claims. Dynamic lighting add-on is not modified. Automatic default tuning requires target measurements and real GL workload, and is not enabled; benchmark both vector modes and use the existing physical A/B protocol for allocator and scheduling switches. Do not infer gains from patch count. Original settings and R6 fallback preserved.
