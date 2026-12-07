# R9 core lighting and render-list audit

Pinned upstream 550ab505867ecf8ee2f8bb53e7157dd56eea3c68. R8 passed CI run 47861270570. Target Cleanroom 1.12.2, custom Java25, Ryzen 7 7735HS, Radeon 680M, Debian13. R9 15 new exact-context transformations, 159 total; 32 dedicated JUnit tests. No new switches or external dependencies.

## Changes
- ColorMixer.mulSingleWithoutAlpha: independent 16-bit red/blue lanes, green separately; maximum lane value 255*255+255=65280 <65536, no carry between lanes. Original alpha and masked factor retained; exact integer rounding.
- AoNeighborInfo: reuse complements for all six directions, preserve original multiplication operand order, corner mapping and floating-point arithmetic. Five shared VU paths, POS_Z original UV ordering retained.
- SmoothLightPipeline: 12-bit active face mask tracks initialized slots after successful init; on position change invalidate only those flags, then clear mask. Cache still worker-local, same offsets and lazy lookup. No change to neighbor queries or shading.
- ChunkRenderList: block entity and dynamic-sort arrays allocated on first matching flag. Same counts and byte order; iterator null for zero count. Geometry and sprite arrays remain original. No reuse of arrays across published asynchronous render lists.
- Compact and VanillaLike vertex encodeLight: directly extract block and sky bytes using shifts and masks, preserve all original values and format.

## Verification
All 15 new exact contexts verified with previous transformations. Five new JUnit tests: 100,000 randomized RGB comparisons and exhaustive channel/factor pairs; 60,000 AO weight comparisons including arbitrary floats; 1,000 position changes with randomized faces and inset/outset flags; 300 full render-list cases with absent and populated categories; 200,000 packed-light comparisons. All previous gates retained. Tests staged, full CI pending. No actual GPU/runtime benchmark. Reductions in allocations/operations are source-level, not measured FPS. AO shared helper may be inlined and C2 may already optimize some arithmetic. Lazy allocation trades branches for reduced heap allocation.

## Deferred
Further vectorization of tiny four-vertex lighting operations may be slower due to dispatch and gather costs. Broader SIMD, universal zero-copy, GPU fence scheduling and actual RDNA2 shader ISA specialization require physical profiling or further ownership validation. Do not change Dynamic Lights or DH now. No PGO or graphical reduction.
